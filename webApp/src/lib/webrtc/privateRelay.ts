export interface PrivateRelayInvitation {
  pairId: string;
  token: string;
  key: string;
  host: boolean;
}

const TOKEN = /^[A-Za-z0-9_-]{43}$/;
const PAIR = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;
const PEER_ID = /^[hg][a-f0-9]{32}$/;
export const isPrivateRelayPeer = (peerId: string): boolean => PEER_ID.test(peerId);
const encoder = new TextEncoder();
const alphabet = '0123456789abcdef';

function randomToken(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(32));
  return btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}

export function formatPrivateInvite(invite: PrivateRelayInvitation): string {
  return `${invite.host ? 'SD2H' : 'SD2'}.${invite.pairId}.${invite.token}.${invite.key}`;
}

export function parsePrivateInvite(raw: string): PrivateRelayInvitation | null {
  if (raw.length > 2048) return null;
  let candidate = raw.trim();
  if (candidate.startsWith('#invite=')) {
    candidate = candidate.slice('#invite='.length);
  } else if (candidate.includes('#invite=')) {
    try {
      const url = new URL(candidate);
      const validLocation =
        ((url.protocol === 'http:' || url.protocol === 'https:') && Boolean(url.hostname) && /^\/app\/?$/.test(url.pathname)) ||
        (url.protocol === 'sendrift:' && url.hostname === 'join' && /^\/?$/.test(url.pathname));
      if (!validLocation || url.username || url.password || !url.hash.startsWith('#invite=')) return null;
      candidate = url.hash.slice('#invite='.length);
    } catch {
      return null;
    }
  }
  const [prefix, pairId, token, key, extra] = candidate.split('.');
  if (extra !== undefined || (prefix !== 'SD2' && prefix !== 'SD2H') ||
      !PAIR.test(pairId ?? '') || !TOKEN.test(token ?? '') || !TOKEN.test(key ?? '')) return null;
  return { pairId, token, key, host: prefix === 'SD2H' };
}

const LOCAL_HOSTS = new Set(['localhost', '127.0.0.1']);

function isPrivateLanIpv4(hostname: string): boolean {
  const parts = hostname.split('.').map(Number);
  if (parts.length !== 4 || parts.some((part) => !Number.isInteger(part) || part < 0 || part > 255)) {
    return false;
  }
  const [a, b] = parts;
  return a === 10 || (a === 172 && b >= 16 && b <= 31) || (a === 192 && b === 168);
}

/**
 * Rewrites a `ws://<LAN_IP>` signaling URL to `ws://localhost` when the page itself
 * is served on `localhost` or `127.0.0.1` (e.g. `make web` dev sessions).
 */
export function resolveLocalSignalingUrl(signalingUrl: string): string {
  if (typeof window === 'undefined') return signalingUrl;
  const pageHost = window.location.hostname;
  if (!LOCAL_HOSTS.has(pageHost)) return signalingUrl;
  try {
    const resolved = new URL(signalingUrl, window.location.href);
    if (resolved.protocol === 'ws:' && isPrivateLanIpv4(resolved.hostname)) {
      resolved.hostname = pageHost;
      return resolved.toString();
    }
  } catch {
    return signalingUrl;
  }
  return signalingUrl;
}

export function isPrivateRelaySupported(signalingUrl: string): boolean {
  if (typeof window === 'undefined' || !window.isSecureContext || !globalThis.crypto?.subtle) {
    return false;
  }
  try {
    const endpoint = new URL(resolveLocalSignalingUrl(signalingUrl), window.location.href);
    return (
      endpoint.protocol === 'wss:' ||
      endpoint.protocol === 'https:' ||
      LOCAL_HOSTS.has(endpoint.hostname)
    );
  } catch {
    return false;
  }
}

export async function createPrivateInvite(signalingUrl: string) {
  const endpoint = new URL(resolveLocalSignalingUrl(signalingUrl), window.location.href);
  endpoint.protocol = endpoint.protocol === 'wss:' ? 'https:' : 'http:';
  endpoint.pathname = '/v2/pairs';
  endpoint.search = '';
  endpoint.hash = '';
  if (endpoint.protocol !== 'https:' && !LOCAL_HOSTS.has(endpoint.hostname)) {
    throw new Error('Private rooms require a secure signaling connection.');
  }
  const response = await fetch(endpoint, { method: 'POST', credentials: 'omit', cache: 'no-store' });
  if (!response.ok) throw new Error('Couldn’t create a private room.');
  const { pair, hostToken, guestToken } = await response.json();
  if (typeof pair !== 'string' || !PAIR.test(pair) ||
      typeof hostToken !== 'string' || !TOKEN.test(hostToken) ||
      typeof guestToken !== 'string' || !TOKEN.test(guestToken)) {
    throw new Error('Invalid private room response.');
  }
  const key = randomToken();
  return {
    host: formatPrivateInvite({ pairId: pair, token: hostToken, key, host: true }),
    guest: formatPrivateInvite({ pairId: pair, token: guestToken, key, host: false }),
  };
}

type Channel = { key: Promise<CryptoKey>; sequence: number };

export class PrivateRelayCipher {
  readonly localPeerId: string;
  private readonly material: Promise<CryptoKey>;
  private readonly outgoing = new Map<string, Channel>();
  private readonly incoming = new Map<string, Channel>();

  constructor(private readonly invitation: PrivateRelayInvitation, peerId?: string) {
    const id = Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) =>
      `${alphabet[byte >> 4]}${alphabet[byte & 15]}`).join('');
    this.localPeerId = peerId ?? (invitation.host ? 'h' : 'g') + id;
    const secret = Uint8Array.from(atob(invitation.key.replaceAll('-', '+').replaceAll('_', '/') + '='), (char) => char.charCodeAt(0));
    this.material = crypto.subtle.importKey('raw', secret, 'HKDF', false, ['deriveKey']);
  }

  async seal(peerId: string, plaintext: Uint8Array<ArrayBuffer>): Promise<Uint8Array<ArrayBuffer>> {
    const channel = this.channel(peerId, true);
    const header = this.header(channel.sequence++);
    const ciphertext = await crypto.subtle.encrypt(
      { name: 'AES-GCM', iv: this.nonce(header), additionalData: header },
      await channel.key, plaintext,
    );
    const packet = new Uint8Array(header.length + ciphertext.byteLength);
    packet.set(header);
    packet.set(new Uint8Array(ciphertext), header.length);
    return packet;
  }

  async open(peerId: string, packet: Uint8Array<ArrayBuffer>): Promise<Uint8Array<ArrayBuffer>> {
    if (packet.length < 21 || packet[0] !== 2) throw new Error('Invalid private relay packet.');
    const channel = this.channel(peerId, false);
    const header = this.header(channel.sequence);
    if (!header.every((byte, index) => byte === packet[index])) throw new Error('Unexpected private relay sequence.');
    const result = await crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: this.nonce(header), additionalData: header },
      await channel.key, packet.subarray(5),
    );
    channel.sequence++;
    return new Uint8Array(result);
  }

  private channel(peerId: string, outgoing: boolean): Channel {
    if (!PEER_ID.test(peerId) || peerId[0] === this.localPeerId[0]) throw new Error('Invalid private relay peer.');
    const channels = outgoing ? this.outgoing : this.incoming;
    const existing = channels.get(peerId);
    if (existing) return existing;
    if (channels.size >= 32) throw new Error('Too many private relay connections.');
    const from = outgoing ? this.localPeerId : peerId;
    const to = outgoing ? peerId : this.localPeerId;
    const key = this.material.then((material) => crypto.subtle.deriveKey({
      name: 'HKDF',
      hash: 'SHA-256',
      salt: encoder.encode(this.invitation.pairId),
      info: encoder.encode(`sendrift/relay/v2/${from}/${to}`),
    }, material, { name: 'AES-GCM', length: 256 }, false, [outgoing ? 'encrypt' : 'decrypt']));
    const channel = { key, sequence: 0 };
    channels.set(peerId, channel);
    return channel;
  }

  private header(sequence: number): Uint8Array<ArrayBuffer> {
    if (sequence > 0xffffffff) throw new Error('Private relay message limit reached.');
    const header = new Uint8Array(5);
    header[0] = 2;
    new DataView(header.buffer).setUint32(1, sequence);
    return header;
  }

  private nonce(header: Uint8Array<ArrayBuffer>): Uint8Array<ArrayBuffer> {
    const nonce = new Uint8Array(12);
    nonce.set(header.subarray(1), 8);
    return nonce;
  }
}

export function privatePayload(kind: number, bytes: Uint8Array): Uint8Array<ArrayBuffer> {
  const framed = new Uint8Array(1 + bytes.length);
  framed[0] = kind;
  framed.set(bytes, 1);
  return framed;
}
