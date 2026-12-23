import type { WebPeerDevice } from '../transfer/models';
import { isPrivateRelayPeer, parsePrivateInvite, privatePayload, PrivateRelayCipher, resolveLocalSignalingUrl } from './privateRelay';
import {
  decodeRelayBinaryEnvelope,
  encodeRelayBinaryEnvelope,
} from '../transfer/wireProtocol';

export type RoomMode = 'lan' | 'code';
export type SignalingConnectionStatus = 'connecting' | 'connected' | 'reconnecting' | 'disconnected';

const CLIENT_INSTANCE_KEY = 'sendrift-nearby-instance';
const CONNECTION_REPLACED = 4001;
let documentInstance: string | undefined;

function getClientInstance(): string {
  if (documentInstance) return documentInstance;

  // WebKit copies cookies when creating a web app. Its standalone storage starts separately.
  const appleDevice = /Macintosh|iPhone|iPad|iPod/.test(navigator.userAgent);
  const copiedInstance = appleDevice
    ? document.cookie.match(/(?:^|;\s*)sendrift-nearby-instance=([a-f0-9]{32})(?:;|$)/)?.[1]
    : undefined;
  let savedInstance: string | null = null;
  try {
    savedInstance = localStorage.getItem(CLIENT_INSTANCE_KEY);
  } catch {
    // Storage restrictions should not prevent discovery.
  }

  documentInstance = copiedInstance ?? (savedInstance && /^[a-f0-9]{32}$/.test(savedInstance)
    ? savedInstance
    : Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join(''));
  try {
    localStorage.setItem(CLIENT_INSTANCE_KEY, documentInstance);
  } catch {
    // Keep the identity in memory until the document closes.
  }
  if (appleDevice && !copiedInstance) {
    const secure = window.location.protocol === 'https:' ? '; Secure' : '';
    document.cookie = `${CLIENT_INSTANCE_KEY}=${documentInstance}; Path=/app; Max-Age=31536000; SameSite=Strict${secure}`;
  }
  return documentInstance;
}

const GENERIC_TRANSFER_ERROR = 'Unable to complete the transfer right now. Please try again.';
export const RELAY_LIMIT_ERROR =
  'Total file size is too large for relay transfer. Compress the files or send fewer at once.';

export type SignalPayload =
  | { kind: 'offer'; sdp: string }
  | { kind: 'answer'; sdp: string }
  | { kind: 'ice'; candidate: RTCIceCandidateInit | null };

type ServerMessage =
  | { type: 'welcome'; peerId: string; roomId: string; roomMode: RoomMode; resumeToken?: string; privateRelayEnabled?: boolean }
  | { type: 'peers'; peers: WebPeerDevice[] }
  | { type: 'peer-joined'; peer: WebPeerDevice }
  | { type: 'peer-updated'; peer: WebPeerDevice }
  | { type: 'peer-left'; peerId: string }
  | { type: 'signal'; fromPeerId: string; payload: SignalPayload }
  | { type: 'relay-control'; fromPeerId: string; payload: unknown }
  | { type: 'error'; message: string }
  | { type: 'pong' };

function isObject(value: unknown): value is Record<string, unknown> {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isPeerId(value: unknown): value is string {
  return typeof value === 'string' && Boolean(value.trim()) && value.length <= 255 &&
    !/[\u0000-\u001f\u007f]/.test(value);
}

function isPeer(value: unknown): value is WebPeerDevice {
  return isObject(value) && isPeerId(value.peerId) &&
    typeof value.name === 'string' && value.name.length <= 48 &&
    typeof value.os === 'string' && value.os.length <= 24 &&
    (value.transport === undefined || value.transport === 'webrtc' || value.transport === 'relay') &&
    typeof value.joinedAtMs === 'number' && Number.isFinite(value.joinedAtMs) && value.joinedAtMs >= 0;
}

function isSignal(value: unknown): value is SignalPayload {
  if (!isObject(value)) return false;
  if (value.kind === 'offer' || value.kind === 'answer') {
    return typeof value.sdp === 'string' && value.sdp.length > 0 && value.sdp.length <= 256 * 1024;
  }
  if (value.kind !== 'ice') return false;
  const ice = value.candidate;
  return ice === null || (isObject(ice) && typeof ice.candidate === 'string' &&
    (ice.sdpMid == null || typeof ice.sdpMid === 'string') &&
    (ice.sdpMLineIndex == null || (typeof ice.sdpMLineIndex === 'number' &&
      Number.isInteger(ice.sdpMLineIndex) && ice.sdpMLineIndex >= 0 && ice.sdpMLineIndex <= 65535)) &&
    (ice.usernameFragment == null || typeof ice.usernameFragment === 'string'));
}

function isServerMessage(value: unknown): value is ServerMessage {
  if (!isObject(value)) return false;
  switch (value.type) {
    case 'welcome':
      return isPeerId(value.peerId) && isPeerId(value.roomId) &&
        (value.roomMode === 'lan' || value.roomMode === 'code') &&
        (value.resumeToken === undefined || (typeof value.resumeToken === 'string' && /^[A-Za-z0-9_-]{43}$/.test(value.resumeToken))) &&
        (value.privateRelayEnabled === undefined || typeof value.privateRelayEnabled === 'boolean');
    case 'peers':
      return Array.isArray(value.peers) && value.peers.length <= 16 && value.peers.every(isPeer);
    case 'peer-joined':
    case 'peer-updated':
      return isPeer(value.peer);
    case 'peer-left':
      return isPeerId(value.peerId);
    case 'signal':
      return isPeerId(value.fromPeerId) && isSignal(value.payload);
    case 'relay-control':
      return isPeerId(value.fromPeerId) && isObject(value.payload);
    case 'error':
      return typeof value.message === 'string';
    case 'pong':
      return true;
    default:
      return false;
  }
}

export interface SignalingClientOptions {
  signalingUrl: string;
  deviceName: string;
  deviceOs: string;
  roomCode?: string | null;
  onStatusChange: (status: SignalingConnectionStatus) => void;
  onWelcome: (info: { peerId: string; roomId: string; roomMode: RoomMode; privateRelayEnabled: boolean }) => void;
  onPeersChange: (peers: WebPeerDevice[]) => void;
  onSignal: (fromPeerId: string, payload: SignalPayload) => void;
  onRelayControl?: (fromPeerId: string, payload: unknown) => void;
  onRelayBinary?: (fromPeerId: string, payloadBuffer: ArrayBuffer) => void;
  onError: (message: string, isLimitError?: boolean) => void;
}

export class SignalingClient {
  private ws: WebSocket | null = null;
  private privateCipher: PrivateRelayCipher | null = null;
  private resumeToken: string | null = null;
  private sendQueue = Promise.resolve();
  private receiveQueue = Promise.resolve();
  private pendingSendBytes = 0;
  private pendingReceiveBytes = 0;
  private readonly verifiedPeers = new Set<string>();
  private peers: WebPeerDevice[] = [];
  private selfPeerId: string | null = null;
  private deviceName: string;
  private deviceOs: string;
  private roomCode: string | null;
  private closedByUser = false;
  private reconnectAttempt = 0;
  private reconnectTimer: number | null = null;
  private heartbeatTimer: number | null = null;
  private connectionTimeout: number | null = null;
  private pongTimeout: number | null = null;

  constructor(private readonly options: SignalingClientOptions) {
    this.deviceName = options.deviceName;
    this.deviceOs = options.deviceOs;
    this.roomCode = options.roomCode ?? null;
  }

  connect(): void {
    if (this.ws) return;
    this.closedByUser = false;
    this.openSocket(false);
  }

  disconnect(): void {
    this.closedByUser = true;
    this.clearTimers();
    this.closeSocket('Client disconnected');
    this.peers = [];
    this.options.onPeersChange([]);
    this.options.onStatusChange('disconnected');
  }

  switchRoom(roomCode: string | null): void {
    const next = roomCode?.trim() || null;
    if (this.roomCode === next && this.ws?.readyState === WebSocket.OPEN) return;
    this.roomCode = next;
    this.resumeToken = null;
    this.reconnectAttempt = 0;
    this.clearTimers();
    this.closeSocket('Switching room');
    this.peers = [];
    this.options.onPeersChange([]);
    if (!this.closedByUser) {
      this.openSocket(false);
    }
  }

  private closeSocket(reason: string): void {
    if (!this.ws) return;
    try {
      this.ws.close(1000, reason);
    } catch {
      // Closing an already-closing or errored WebSocket is safe to ignore.
    }
    this.ws = null;
  }

  rename(name: string): void {
    const trimmed = name.trim();
    if (!trimmed) return;
    this.deviceName = trimmed;
    if (!this.privateCipher) this.sendRaw({ type: 'rename', name: trimmed });
  }

  sendSignal(targetPeerId: string, payload: SignalPayload): void {
    if (Boolean(this.privateCipher) !== isPrivateRelayPeer(targetPeerId)) return;
    if (this.privateCipher) {
      this.sendPrivate(targetPeerId, privatePayload(3, new TextEncoder().encode(JSON.stringify(payload))));
    } else {
      this.sendRaw({ type: 'signal', targetPeerId, payload });
    }
  }

  sendRelayControl(targetPeerId: string, payload: unknown): boolean {
    if (this.ws?.readyState !== WebSocket.OPEN || Boolean(this.privateCipher) !== isPrivateRelayPeer(targetPeerId)) return false;
    if (this.privateCipher) return this.sendPrivate(targetPeerId, privatePayload(1, new TextEncoder().encode(JSON.stringify(payload))));
    this.ws.send(JSON.stringify({ type: 'relay-control', targetPeerId, payload }));
    return true;
  }

  sendRelayBinary(targetPeerId: string, chunkFrame: Uint8Array): boolean {
    if (this.ws?.readyState !== WebSocket.OPEN || Boolean(this.privateCipher) !== isPrivateRelayPeer(targetPeerId)) return false;
    if (this.privateCipher) return this.sendPrivate(targetPeerId, privatePayload(2, chunkFrame));
    const envelope = encodeRelayBinaryEnvelope(targetPeerId, chunkFrame);
    this.ws.send(envelope);
    return true;
  }

  getRelayBufferedAmount(): number {
    return (this.ws?.bufferedAmount ?? 0) + this.pendingSendBytes;
  }

  private buildSocketUrl(): string {
    const base = new URL(resolveLocalSignalingUrl(this.options.signalingUrl), window.location.href);
    const invite = parsePrivateInvite(this.roomCode ?? '');
    if (invite && this.privateCipher) {
      if (base.protocol !== 'wss:' && !['localhost', '127.0.0.1'].includes(base.hostname)) {
        throw new Error('Private rooms require a secure signaling connection.');
      }
      base.pathname = '/v2/ws';
      base.search = '';
      base.hash = '';
      base.searchParams.set('pair', invite.pairId);
      base.searchParams.set('connection', this.privateCipher.localPeerId);
      base.searchParams.set('transport', 'webrtc');
      return base.toString();
    }
    base.searchParams.set('clientInstance', getClientInstance());
    base.searchParams.set('name', this.deviceName);
    base.searchParams.set('os', this.deviceOs);
    if (this.roomCode) {
      base.searchParams.set('room', this.roomCode);
    } else {
      base.searchParams.delete('room');
    }
    return base.toString();
  }

  private openSocket(isReconnect: boolean): void {
    this.clearTimers();
    this.options.onStatusChange(isReconnect ? 'reconnecting' : 'connecting');

    let socket: WebSocket;
    try {
      this.selfPeerId = null;
      this.pendingSendBytes = 0;
      this.pendingReceiveBytes = 0;
      this.verifiedPeers.clear();
      this.sendQueue = Promise.resolve();
      this.receiveQueue = Promise.resolve();
      const invite = parsePrivateInvite(this.roomCode ?? '');
      this.privateCipher = invite ? new PrivateRelayCipher(invite) : null;
      socket = invite
        ? new WebSocket(this.buildSocketUrl(), ['sendrift.v2', this.resumeToken ?? invite.token])
        : new WebSocket(this.buildSocketUrl());
    } catch {
      this.scheduleReconnect();
      return;
    }

    this.ws = socket;
    socket.binaryType = 'arraybuffer';
    this.connectionTimeout = window.setTimeout(() => {
      if (this.ws === socket) this.retrySocket(socket);
    }, 10_000);

    socket.onmessage = (event) => {
      if (this.ws !== socket) return;
      if (event.data instanceof ArrayBuffer) {
        const envelope = decodeRelayBinaryEnvelope(event.data);
        if (envelope) {
          if (this.privateCipher) this.receivePrivate(socket, envelope.peerId, envelope.payload);
          else this.options.onRelayBinary?.(envelope.peerId, envelope.payload);
        }
        return;
      }
      if (typeof event.data !== 'string' || event.data.length > 256 * 1024 ||
          new TextEncoder().encode(event.data).length > 256 * 1024) return;
      let msg: unknown;
      try {
        msg = JSON.parse(event.data);
      } catch {
        return;
      }
      if (isServerMessage(msg)) this.handleServerMessage(msg);
    };

    socket.onerror = () => {
      if (this.ws !== socket) return;
      this.retrySocket(socket);
    };

    socket.onclose = (event) => {
      if (event.code === CONNECTION_REPLACED || event.code === 1008 || event.code === 1013) {
        this.stopOnTerminalClose(socket, event.code === CONNECTION_REPLACED);
        return;
      }
      this.retrySocket(socket);
    };
  }

  private stopOnTerminalClose(socket: WebSocket, replaced: boolean): void {
    if (this.ws !== socket) return;
    this.ws = null;
    this.clearTimers();
    this.peers = [];
    this.options.onPeersChange([]);
    this.options.onStatusChange('disconnected');
    if (replaced) {
      this.options.onError('Nearby is active in another Sendrift window. Refresh discovery to use this window.');
    } else {
      this.options.onError(RELAY_LIMIT_ERROR, true);
    }
  }

  private retrySocket(socket: WebSocket): void {
    if (this.ws !== socket) return;
    this.ws = null;
    socket.close();
    this.clearTimers();
    this.peers = [];
    this.options.onPeersChange([]);
    this.scheduleReconnect();
  }

  private handleServerMessage(msg: ServerMessage): void {
    switch (msg.type) {
      case 'welcome': {
        if (this.privateCipher) {
          if (msg.peerId !== this.privateCipher.localPeerId || !/^[A-Za-z0-9_-]{43}$/.test(msg.resumeToken ?? '')) {
            if (this.ws) this.retrySocket(this.ws);
            return;
          }
          this.resumeToken = msg.resumeToken ?? null;
        }
        this.selfPeerId = msg.peerId;
        const socket = this.ws;
        if (socket && this.connectionTimeout !== null) {
          window.clearTimeout(this.connectionTimeout);
          this.connectionTimeout = null;
          this.reconnectAttempt = 0;
          this.options.onStatusChange('connected');
          this.heartbeatTimer = window.setInterval(() => {
            this.sendRaw({ type: 'ping' });
            this.pongTimeout = window.setTimeout(() => this.retrySocket(socket), 10_000);
          }, 25_000);
        }
        this.options.onWelcome({
          peerId: msg.peerId,
          roomId: msg.roomId,
          roomMode: msg.roomMode,
          privateRelayEnabled: msg.privateRelayEnabled === true,
        });
        break;
      }

      case 'peers':
        this.peers = [...new Map(
          msg.peers.filter((peer) => peer.peerId !== this.selfPeerId).map((peer) => [peer.peerId, peer]),
        ).values()];
        if (this.privateCipher) {
          for (const peer of this.peers) this.sendPrivate(peer.peerId, privatePayload(4, new Uint8Array()));
        }
        this.publishPeers();
        break;

      case 'peer-joined':
        if (msg.peer.peerId === this.selfPeerId) break;
        this.peers = [...this.peers.filter((p) => p.peerId !== msg.peer.peerId), msg.peer];
        if (this.privateCipher) this.sendPrivate(msg.peer.peerId, privatePayload(4, new Uint8Array()));
        this.publishPeers();
        break;

      case 'peer-updated':
        if (this.privateCipher) return;
        this.peers = this.peers.map((p) => (p.peerId === msg.peer.peerId ? msg.peer : p));
        this.publishPeers();
        break;

      case 'peer-left':
        this.peers = this.peers.filter((p) => p.peerId !== msg.peerId);
        this.verifiedPeers.delete(msg.peerId);
        this.publishPeers();
        break;

      case 'signal':
        if (this.privateCipher) return;
        this.options.onSignal(msg.fromPeerId, msg.payload);
        break;

      case 'relay-control':
        if (this.privateCipher) return;
        this.options.onRelayControl?.(msg.fromPeerId, msg.payload);
        break;

      case 'error':
        this.options.onError(GENERIC_TRANSFER_ERROR);
        break;

      case 'pong':
        if (this.pongTimeout !== null) {
          window.clearTimeout(this.pongTimeout);
          this.pongTimeout = null;
        }
        break;
    }
  }

  private publishPeers(): void {
    this.options.onPeersChange(this.peers.filter((peer) => !this.privateCipher || this.verifiedPeers.has(peer.peerId)));
  }

  private sendPrivate(peerId: string, payload: Uint8Array<ArrayBuffer>): boolean {
    const { ws, privateCipher } = this;
    if (!ws || ws.readyState !== WebSocket.OPEN || !privateCipher || this.pendingSendBytes + payload.byteLength > 8 * 1024 ** 2) return false;
    this.pendingSendBytes += payload.byteLength;
    this.sendQueue = this.sendQueue.then(async () => {
      if (this.ws !== ws) return;
      const packet = await privateCipher.seal(peerId, payload);
      if (this.ws === ws && ws.readyState === WebSocket.OPEN) ws.send(encodeRelayBinaryEnvelope(peerId, packet));
    }).catch(() => {
      if (this.ws !== ws) return;
      this.options.onError('Couldn’t send encrypted data. The private connection was closed.');
      this.retrySocket(ws);
    }).finally(() => {
      if (this.ws === ws) this.pendingSendBytes -= payload.byteLength;
    });
    return true;
  }

  private receivePrivate(socket: WebSocket, peerId: string, packet: ArrayBuffer): void {
    const cipher = this.privateCipher;
    if (!cipher || !this.peers.some((peer) => peer.peerId === peerId)) return;
    if (this.pendingReceiveBytes + packet.byteLength > 8 * 1024 ** 2) {
      this.retrySocket(socket);
      return;
    }
    this.pendingReceiveBytes += packet.byteLength;
    this.receiveQueue = this.receiveQueue.then(async () => {
      if (this.ws !== socket) return;
      const plaintext = await cipher.open(peerId, new Uint8Array(packet));
      if (this.ws !== socket) return;
      const payload = plaintext.slice(1);
      if (plaintext[0] !== 4 && !this.verifiedPeers.has(peerId)) throw new Error('Private peer not verified.');
      switch (plaintext[0]) {
        case 1:
          this.options.onRelayControl?.(peerId, JSON.parse(new TextDecoder().decode(payload)));
          break;
        case 2:
          this.options.onRelayBinary?.(peerId, payload.buffer);
          break;
        case 3: {
          const signal: unknown = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(payload));
          if (isSignal(signal)) {
            this.options.onSignal(peerId, signal);
          }
          break;
        }
        case 4:
          if (payload.length !== 0) throw new Error('Invalid private peer verification.');
          this.verifiedPeers.add(peerId);
          this.publishPeers();
          break;
        default:
          throw new Error('Invalid private relay payload.');
      }
    }).catch(() => {
      if (this.ws !== socket) return;
      this.options.onError('Private room verification failed. The connection was closed.');
      this.retrySocket(socket);
    }).finally(() => {
      if (this.ws === socket) this.pendingReceiveBytes -= packet.byteLength;
    });
  }

  private sendRaw(payload: unknown): void {
    if (this.ws?.readyState === WebSocket.OPEN) {
      this.ws.send(JSON.stringify(payload));
    }
  }

  private scheduleReconnect(): void {
    this.options.onStatusChange('reconnecting');
    const delayMs = Math.min(10_000, 1000 * 2 ** this.reconnectAttempt);
    this.reconnectAttempt += 1;
    this.reconnectTimer = window.setTimeout(() => {
      if (!this.closedByUser) {
        this.openSocket(true);
      }
    }, delayMs);
  }

  private clearTimers(): void {
    if (this.heartbeatTimer !== null) {
      window.clearInterval(this.heartbeatTimer);
      this.heartbeatTimer = null;
    }
    if (this.connectionTimeout !== null) {
      window.clearTimeout(this.connectionTimeout);
      this.connectionTimeout = null;
    }
    if (this.pongTimeout !== null) {
      window.clearTimeout(this.pongTimeout);
      this.pongTimeout = null;
    }
    if (this.reconnectTimer !== null) {
      window.clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
  }
}
