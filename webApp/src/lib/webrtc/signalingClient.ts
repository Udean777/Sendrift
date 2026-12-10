import type { WebPeerDevice } from '../transfer/models';
import {
  decodeRelayBinaryEnvelope,
  encodeRelayBinaryEnvelope,
} from '../transfer/wireProtocol';

export type RoomMode = 'lan' | 'code';
export type SignalingConnectionStatus = 'connecting' | 'connected' | 'reconnecting' | 'disconnected';

export type SignalPayload =
  | { kind: 'offer'; sdp: string }
  | { kind: 'answer'; sdp: string }
  | { kind: 'ice'; candidate: RTCIceCandidateInit | null };

type ServerMessage =
  | { type: 'welcome'; peerId: string; roomId: string; roomMode: RoomMode }
  | { type: 'peers'; peers: WebPeerDevice[] }
  | { type: 'peer-joined'; peer: WebPeerDevice }
  | { type: 'peer-updated'; peer: WebPeerDevice }
  | { type: 'peer-left'; peerId: string }
  | { type: 'signal'; fromPeerId: string; payload: SignalPayload }
  | { type: 'relay-control'; fromPeerId: string; payload: unknown }
  | { type: 'error'; message: string }
  | { type: 'pong' };

export interface SignalingClientOptions {
  signalingUrl: string;
  deviceName: string;
  deviceOs: string;
  roomCode?: string | null;
  onStatusChange: (status: SignalingConnectionStatus) => void;
  onWelcome: (info: { peerId: string; roomId: string; roomMode: RoomMode }) => void;
  onPeersChange: (peers: WebPeerDevice[]) => void;
  onSignal: (fromPeerId: string, payload: SignalPayload) => void;
  onRelayControl?: (fromPeerId: string, payload: unknown) => void;
  onRelayBinary?: (fromPeerId: string, payloadBuffer: ArrayBuffer) => void;
  onError: (message: string) => void;
}

export class SignalingClient {
  private ws: WebSocket | null = null;
  private peers: WebPeerDevice[] = [];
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
    this.closedByUser = false;
    this.openSocket(false);
  }

  disconnect(): void {
    this.closedByUser = true;
    this.clearTimers();
    if (this.ws) {
      try {
        this.ws.close(1000, 'Client disconnected');
      } catch {
        // Ignore close error
      }
      this.ws = null;
    }
    this.peers = [];
    this.options.onPeersChange([]);
    this.options.onStatusChange('disconnected');
  }

  switchRoom(roomCode: string | null): void {
    this.roomCode = roomCode ? roomCode.trim().toUpperCase() : null;
    this.reconnectAttempt = 0;
    this.clearTimers();
    if (this.ws) {
      try {
        this.ws.close(1000, 'Switching room');
      } catch {
        // Ignore close error
      }
      this.ws = null;
    }
    this.peers = [];
    this.options.onPeersChange([]);
    if (!this.closedByUser) {
      this.openSocket(false);
    }
  }

  rename(name: string): void {
    const trimmed = name.trim();
    if (!trimmed) return;
    this.deviceName = trimmed;
    this.sendRaw({ type: 'rename', name: trimmed });
  }

  sendSignal(targetPeerId: string, payload: SignalPayload): void {
    this.sendRaw({ type: 'signal', targetPeerId, payload });
  }

  sendRelayControl(targetPeerId: string, payload: unknown): boolean {
    if (this.ws?.readyState !== WebSocket.OPEN) return false;
    this.ws.send(JSON.stringify({ type: 'relay-control', targetPeerId, payload }));
    return true;
  }

  sendRelayBinary(targetPeerId: string, chunkFrame: Uint8Array): boolean {
    if (this.ws?.readyState !== WebSocket.OPEN) return false;
    const envelope = encodeRelayBinaryEnvelope(targetPeerId, chunkFrame);
    this.ws.send(envelope);
    return true;
  }

  getRelayBufferedAmount(): number {
    return this.ws?.bufferedAmount ?? 0;
  }

  private buildSocketUrl(): string {
    const base = new URL(this.options.signalingUrl, window.location.href);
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
      socket = new WebSocket(this.buildSocketUrl());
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
          this.options.onRelayBinary?.(envelope.peerId, envelope.payload);
        }
        return;
      }
      if (typeof event.data !== 'string') return;
      let msg: ServerMessage;
      try {
        msg = JSON.parse(event.data) as ServerMessage;
      } catch {
        return;
      }
      this.handleServerMessage(msg);
    };

    socket.onerror = () => {
      if (this.ws !== socket) return;
      this.retrySocket(socket);
    };

    socket.onclose = () => this.retrySocket(socket);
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
        });
        break;
      }

      case 'peers':
        this.peers = msg.peers;
        this.options.onPeersChange([...this.peers]);
        break;

      case 'peer-joined':
        this.peers = [...this.peers.filter((p) => p.peerId !== msg.peer.peerId), msg.peer];
        this.options.onPeersChange([...this.peers]);
        break;

      case 'peer-updated':
        this.peers = this.peers.map((p) => (p.peerId === msg.peer.peerId ? msg.peer : p));
        this.options.onPeersChange([...this.peers]);
        break;

      case 'peer-left':
        this.peers = this.peers.filter((p) => p.peerId !== msg.peerId);
        this.options.onPeersChange([...this.peers]);
        break;

      case 'signal':
        this.options.onSignal(msg.fromPeerId, msg.payload);
        break;

      case 'relay-control':
        this.options.onRelayControl?.(msg.fromPeerId, msg.payload);
        break;

      case 'error':
        this.options.onError(msg.message);
        break;

      case 'pong':
        if (this.pongTimeout !== null) {
          window.clearTimeout(this.pongTimeout);
          this.pongTimeout = null;
        }
        break;
    }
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
