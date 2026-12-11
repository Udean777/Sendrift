export const MAX_SIGNAL_PAYLOAD_BYTES = 32 * 1024;
export const MAX_BINARY_RELAY_BYTES = 256 * 1024;
export const MAX_DISPLAY_NAME_LENGTH = 48;
export const MAX_OS_LABEL_LENGTH = 24;
export const ROOM_CODE_REGEX = /^[A-Z0-9]{6}$/;

export type RoomMode = 'lan' | 'code';
export type PeerTransport = 'webrtc' | 'relay';

export interface PeerSummary {
  peerId: string;
  name: string;
  os: string;
  transport: PeerTransport;
  joinedAtMs: number;
}

export type SignalPayload =
  | { kind: 'offer'; sdp: string }
  | { kind: 'answer'; sdp: string }
  | { kind: 'ice'; candidate: unknown };

export type ClientMessage =
  | { type: 'join'; name?: string; os?: string }
  | { type: 'rename'; name: string }
  | { type: 'signal'; targetPeerId: string; payload: SignalPayload }
  | { type: 'relay-control'; targetPeerId: string; payload: unknown }
  | { type: 'ping' };

export type ServerMessage =
  | { type: 'welcome'; peerId: string; roomId: string; roomMode: RoomMode }
  | { type: 'peers'; peers: PeerSummary[] }
  | { type: 'peer-joined'; peer: PeerSummary }
  | { type: 'peer-updated'; peer: PeerSummary }
  | { type: 'peer-left'; peerId: string }
  | { type: 'signal'; fromPeerId: string; payload: SignalPayload }
  | { type: 'relay-control'; fromPeerId: string; payload: unknown }
  | { type: 'error'; message: string }
  | { type: 'pong' };

const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

export function normalizeRoomCode(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const normalized = raw.trim().toUpperCase();
  return ROOM_CODE_REGEX.test(normalized) ? normalized : null;
}

export function sanitizeDisplayName(raw: unknown, fallback = 'Web Device'): string {
  if (typeof raw !== 'string') return fallback;
  const cleaned = raw
    .replace(/[\u0000-\u001F\u007F]/g, '')
    .replace(/\s+/g, ' ')
    .trim();
  if (!cleaned) return fallback;
  return cleaned.slice(0, MAX_DISPLAY_NAME_LENGTH);
}

export function sanitizeOsLabel(raw: unknown, fallback = 'WEB'): string {
  if (typeof raw !== 'string') return fallback;
  const cleaned = raw
    .replace(/[\u0000-\u001F\u007F]/g, '')
    .trim()
    .toUpperCase();
  if (!cleaned) return fallback;
  return cleaned.slice(0, MAX_OS_LABEL_LENGTH);
}

export function sanitizeTransport(raw: unknown): PeerTransport {
  return raw === 'relay' ? 'relay' : 'webrtc';
}

export function encodeRelayBinaryEnvelope(peerId: string, payload: Uint8Array): Uint8Array {
  const idBytes = textEncoder.encode(peerId);
  if (idBytes.byteLength === 0 || idBytes.byteLength > 255) {
    throw new Error('peerId length must be between 1 and 255 bytes');
  }
  const frame = new Uint8Array(2 + idBytes.byteLength + payload.byteLength);
  frame[0] = 0x01;
  frame[1] = idBytes.byteLength;
  frame.set(idBytes, 2);
  frame.set(payload, 2 + idBytes.byteLength);
  return frame;
}

export function decodeRelayBinaryEnvelope(
  buffer: ArrayBuffer,
): { peerId: string; payload: Uint8Array } | null {
  if (buffer.byteLength < 3 || buffer.byteLength > MAX_BINARY_RELAY_BYTES) {
    return null;
  }
  const bytes = new Uint8Array(buffer);
  if (bytes[0] !== 0x01) {
    return null;
  }
  const idLen = bytes[1];
  if (idLen <= 0 || 2 + idLen > bytes.byteLength) {
    return null;
  }
  const peerId = textDecoder.decode(bytes.subarray(2, 2 + idLen));
  const payload = bytes.subarray(2 + idLen);
  return { peerId, payload };
}

/**
 * Computes a privacy-preserving room key for same-network auto-discovery by hashing
 * the connecting IP with a rotating daily UTC salt so raw IPs are never stored or exposed.
 */
export async function deriveLanRoomKey(
  clientIp: string,
  utcDate = new Date().toISOString().slice(0, 10),
): Promise<string> {
  const input = textEncoder.encode(`sendrift:lan:${utcDate}:${clientIp.trim()}`);
  const digest = await crypto.subtle.digest('SHA-256', input);
  const bytes = new Uint8Array(digest);
  let hex = '';
  for (let i = 0; i < 12; i += 1) {
    hex += bytes[i].toString(16).padStart(2, '0');
  }
  return `lan:${hex}`;
}

function matchOriginPattern(origin: string, pattern: string): boolean {
  if (pattern === '*') return true;
  if (!pattern.includes('*')) {
    return origin === pattern;
  }
  // Support single or multi-level subdomain wildcards like https://*.pages.dev
  const escaped = pattern
    .replace(/[.+?^${}()|[\]\\]/g, '\\$&')
    .replace(/\*/g, '[a-z0-9-]+(?:\\.[a-z0-9-]+)*');
  return new RegExp(`^${escaped}$`, 'i').test(origin);
}

function isPrivateLanHostname(hostname: string): boolean {
  if (hostname === 'localhost' || hostname === '127.0.0.1' || hostname.endsWith('.local')) {
    return true;
  }
  if (/^192\.168\.\d{1,3}\.\d{1,3}$/.test(hostname)) return true;
  if (/^10\.\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(hostname)) return true;
  const match172 = /^172\.(\d{1,3})\.\d{1,3}\.\d{1,3}$/.exec(hostname);
  if (match172) {
    const second = Number(match172[1]);
    return second >= 16 && second <= 31;
  }
  return false;
}

export function isOriginAllowed(origin: string | null, allowedOriginsRaw: string): boolean {
  if (!origin) return false;
  let parsed: URL;
  try {
    parsed = new URL(origin);
  } catch {
    return false;
  }

  if (
    (parsed.protocol === 'http:' || parsed.protocol === 'https:') &&
    isPrivateLanHostname(parsed.hostname)
  ) {
    return true;
  }

  const patterns = allowedOriginsRaw
    .split(',')
    .map((item) => item.trim())
    .filter(Boolean);

  return patterns.some((pattern) => matchOriginPattern(parsed.origin, pattern));
}

function isSignalPayload(value: unknown): value is SignalPayload {
  if (!value || typeof value !== 'object') return false;
  const candidate = value as Record<string, unknown>;
  if (candidate.kind === 'offer' || candidate.kind === 'answer') {
    return typeof candidate.sdp === 'string' && candidate.sdp.length > 0;
  }
  if (candidate.kind === 'ice') {
    return 'candidate' in candidate;
  }
  return false;
}

export function parseClientMessage(
  raw: string,
): { ok: true; message: ClientMessage } | { ok: false; error: string } {
  if (textEncoder.encode(raw).byteLength > MAX_SIGNAL_PAYLOAD_BYTES) {
    return { ok: false, error: 'Payload exceeds 32 KB limit' };
  }

  let parsed: unknown;
  try {
    parsed = JSON.parse(raw);
  } catch {
    return { ok: false, error: 'Malformed JSON payload' };
  }

  if (!parsed || typeof parsed !== 'object') {
    return { ok: false, error: 'Message must be a JSON object' };
  }

  const obj = parsed as Record<string, unknown>;
  switch (obj.type) {
    case 'ping':
      return { ok: true, message: { type: 'ping' } };

    case 'join':
      return {
        ok: true,
        message: {
          type: 'join',
          name: typeof obj.name === 'string' ? sanitizeDisplayName(obj.name) : undefined,
          os: typeof obj.os === 'string' ? sanitizeOsLabel(obj.os) : undefined,
        },
      };

    case 'rename':
      if (typeof obj.name !== 'string' || !obj.name.trim()) {
        return { ok: false, error: 'Rename requires a non-empty name' };
      }
      return {
        ok: true,
        message: {
          type: 'rename',
          name: sanitizeDisplayName(obj.name),
        },
      };

    case 'signal':
      if (typeof obj.targetPeerId !== 'string' || !obj.targetPeerId.trim()) {
        return { ok: false, error: 'Signal requires targetPeerId' };
      }
      if (!isSignalPayload(obj.payload)) {
        return { ok: false, error: 'Invalid signal payload' };
      }
      return {
        ok: true,
        message: {
          type: 'signal',
          targetPeerId: obj.targetPeerId.trim(),
          payload: obj.payload,
        },
      };

    case 'relay-control':
      if (typeof obj.targetPeerId !== 'string' || !obj.targetPeerId.trim()) {
        return { ok: false, error: 'Relay control requires targetPeerId' };
      }
      if (!obj.payload || typeof obj.payload !== 'object') {
        return { ok: false, error: 'Invalid relay-control payload' };
      }
      return {
        ok: true,
        message: {
          type: 'relay-control',
          targetPeerId: obj.targetPeerId.trim(),
          payload: obj.payload,
        },
      };

    default:
      return { ok: false, error: 'Unsupported message type' };
  }
}
