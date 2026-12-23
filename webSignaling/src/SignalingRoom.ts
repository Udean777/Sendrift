import { DurableObject } from 'cloudflare:workers';
import type { Env } from './index';
import { allowRoomMessage, allowSocketMessage, emptyUsage, MAX_ROOM_CONNECTIONS, type Usage } from './roomQuota';
import {
  MAX_BINARY_RELAY_BYTES,
  type PeerSummary,
  type ClientMessage,
  type RoomMode,
  type ServerMessage,
  decodeRelayBinaryEnvelope,
  encodeRelayBinaryEnvelope,
  parseClientMessage,
  sanitizeDisplayName,
  sanitizeOsLabel,
  sanitizeTransport,
} from './protocol';

const CONNECTION_REPLACED = 4001;
const PEER_TIMEOUT_MS = 75_000;
const ACTIVITY_UPDATE_INTERVAL_MS = 15_000;
const ROOM_TOTALS_KEY = 'relay-totals';

type RoomTotals = Pick<Usage, 'totalBytes' | 'totalFrames'>;

interface PeerAttachment extends PeerSummary {
  roomId: string;
  roomMode: RoomMode;
  lastSeenAtMs?: number;
  clientInstance?: string;
}

export class SignalingRoom extends DurableObject<Env> {
  private readonly peerSockets = new Map<string, WebSocket>();
  private readonly socketUsage = new WeakMap<WebSocket, Usage>();
  private roomUsage = this.loadRoomUsage();

  private loadRoomUsage(): Usage {
    const totals = this.ctx.storage.kv.get<RoomTotals>(ROOM_TOTALS_KEY);
    return emptyUsage(totals?.totalBytes, totals?.totalFrames);
  }

  async fetch(request: Request): Promise<Response> {
    if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
      return new Response('Expected WebSocket upgrade', { status: 426 });
    }

    const url = new URL(request.url);
    const roomId = request.headers.get('X-Sendrift-Room-Id') ?? 'lan:default';
    const roomMode: RoomMode =
      request.headers.get('X-Sendrift-Room-Mode') === 'code' ? 'code' : 'lan';

    const pair = new WebSocketPair();
    const [client, server] = Object.values(pair) as [WebSocket, WebSocket];

    const now = Date.now();
    const transport = sanitizeTransport(url.searchParams.get('transport'));
    const clientInstance = transport === 'webrtc' ? parseClientInstance(url.searchParams.get('clientInstance')) : undefined;
    const peer: PeerAttachment = {
      peerId: crypto.randomUUID(),
      name: sanitizeDisplayName(url.searchParams.get('name')),
      os: sanitizeOsLabel(url.searchParams.get('os')),
      transport,
      clientInstance,
      joinedAtMs: now,
      lastSeenAtMs: now,
      roomId,
      roomMode,
    };

    const existingPeers = this.livePeers(now);
    const superseded = clientInstance
      ? existingPeers.filter((existing) => existing.clientInstance === clientInstance)
      : [];
    const visiblePeers = existingPeers.filter((existing) => !superseded.includes(existing));
    if (visiblePeers.length >= MAX_ROOM_CONNECTIONS) {
      return new Response('Room is full', { status: 429, headers: { 'Retry-After': '10' } });
    }
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment(peer);
    this.peerSockets.set(peer.peerId, server);

    this.send(server, {
      type: 'welcome',
      peerId: peer.peerId,
      roomId: peer.roomId,
      roomMode: peer.roomMode,
      privateRelayEnabled: this.env.PRIVATE_RELAY_ENABLED === 'true' || this.env.LOCAL_LAN === 'true',
    });
    this.send(server, {
      type: 'peers',
      peers: visiblePeers.map(toPeerSummary),
    });

    for (const previous of superseded) {
      const socket = this.findSocketByPeerId(previous.peerId);
      if (socket) this.handleDisconnect(socket, 'Connection replaced', CONNECTION_REPLACED);
    }
    this.broadcastExcept(server, {
      type: 'peer-joined',
      peer: toPeerSummary(peer),
    });

    await this.ensureExpiryAlarm(now + PEER_TIMEOUT_MS);
    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    const attachment = this.getAttachment(ws);
    if (!attachment) {
      this.send(ws, { type: 'error', message: 'Peer session not initialized' });
      return;
    }

    if (this.env.LEGACY_RELAY_ENABLED === 'false' && attachment.roomMode === 'code') {
      this.handleDisconnect(ws, 'Update Sendrift to use private invitations', 1008);
      return;
    }
    const now = Date.now();
    if (attachment.lastSeenAtMs !== undefined && now >= attachment.lastSeenAtMs + PEER_TIMEOUT_MS) {
      this.handleDisconnect(ws, 'Peer timed out');
      return;
    }
    const usage = this.socketUsage.get(ws) ?? emptyUsage();
    this.socketUsage.set(ws, usage);
    const parsed = typeof message === 'string' ? parseClientMessage(message) : null;
    const bytes =
      typeof message !== 'string' ? message.byteLength
        : parsed?.ok && isTransferTraffic(parsed.message) ? message.length
        : null;
    if (!allowSocketMessage(usage, now, bytes)) {
      this.handleDisconnect(ws, 'Connection quota reached', 1008);
      return;
    }
    if (!allowRoomMessage(this.roomUsage, now, bytes)) {
      this.handleDisconnect(ws, 'Room quota reached', 1013);
      return;
    }
    if (bytes !== null) {
      this.ctx.storage.kv.put(ROOM_TOTALS_KEY, {
        totalBytes: this.roomUsage.totalBytes,
        totalFrames: this.roomUsage.totalFrames,
      } satisfies RoomTotals);
    }
    let sender = attachment;
    if (attachment.lastSeenAtMs === undefined || now - attachment.lastSeenAtMs >= ACTIVITY_UPDATE_INTERVAL_MS) {
      sender = { ...attachment, lastSeenAtMs: now };
      ws.serializeAttachment(sender);
      if (attachment.lastSeenAtMs === undefined) {
        await this.ensureExpiryAlarm(now + PEER_TIMEOUT_MS);
      }
    }

    if (typeof message !== 'string') {
      if (this.env.LEGACY_RELAY_ENABLED === 'false') return;
      const buffer = message instanceof ArrayBuffer ? message : (message as ArrayBufferLike);
      if (buffer.byteLength > MAX_BINARY_RELAY_BYTES) {
        this.send(ws, {
          type: 'error',
          message: `Binary relay payload exceeds ${Math.floor(MAX_BINARY_RELAY_BYTES / 1024)} KB limit`,
        });
        return;
      }
      const envelope = decodeRelayBinaryEnvelope(buffer as ArrayBuffer);
      if (!envelope) {
        this.send(ws, { type: 'error', message: 'Malformed binary relay envelope' });
        return;
      }
      const targetSocket = this.findSocketByPeerId(envelope.peerId);
      if (!targetSocket) {
        this.send(ws, { type: 'error', message: 'Target peer unavailable' });
        return;
      }
      try {
        targetSocket.send(encodeRelayBinaryEnvelope(sender.peerId, envelope.payload));
      } catch {
        this.send(ws, { type: 'error', message: 'Failed to forward binary relay chunk' });
      }
      return;
    }

    if (!parsed) return;
    if (!parsed.ok) {
      this.send(ws, { type: 'error', message: parsed.error });
      return;
    }

    const msg = parsed.message;
    switch (msg.type) {
      case 'ping':
        this.send(ws, { type: 'pong' });
        break;

      case 'join': {
        const updated: PeerAttachment = {
          ...sender,
          name: msg.name ?? sender.name,
          os: msg.os ?? sender.os,
        };
        ws.serializeAttachment(updated);
        this.broadcastExcept(ws, {
          type: 'peer-updated',
          peer: toPeerSummary(updated),
        });
        break;
      }

      case 'rename': {
        const updated: PeerAttachment = {
          ...sender,
          name: msg.name,
        };
        ws.serializeAttachment(updated);
        this.broadcastExcept(ws, {
          type: 'peer-updated',
          peer: toPeerSummary(updated),
        });
        break;
      }

      case 'signal': {
        if (this.env.LEGACY_RELAY_ENABLED === 'false') return;
        const targetSocket = this.findSocketByPeerId(msg.targetPeerId);
        if (!targetSocket) {
          this.send(ws, { type: 'error', message: 'Target peer unavailable' });
          return;
        }
        this.send(targetSocket, {
          type: 'signal',
          fromPeerId: sender.peerId,
          payload: msg.payload,
        });
        break;
      }

      case 'relay-control': {
        if (this.env.LEGACY_RELAY_ENABLED === 'false') return;
        const targetSocket = this.findSocketByPeerId(msg.targetPeerId);
        if (!targetSocket) {
          this.send(ws, { type: 'error', message: 'Target peer unavailable' });
          return;
        }
        this.send(targetSocket, {
          type: 'relay-control',
          fromPeerId: sender.peerId,
          payload: msg.payload,
        });
        break;
      }
    }
  }

  async webSocketClose(ws: WebSocket): Promise<void> {
    this.handleDisconnect(ws);
  }

  async webSocketError(ws: WebSocket): Promise<void> {
    this.handleDisconnect(ws);
  }

  async alarm(): Promise<void> {
    const peers = this.livePeers(Date.now());
    if (peers.length > 0) {
      const deadline = Math.min(...peers.map((peer) => peer.lastSeenAtMs + PEER_TIMEOUT_MS));
      await this.ctx.storage.setAlarm(deadline);
    } else {
      this.ctx.storage.kv.delete(ROOM_TOTALS_KEY);
      this.roomUsage = emptyUsage();
    }
  }

  private async ensureExpiryAlarm(deadline: number): Promise<void> {
    const scheduled = await this.ctx.storage.getAlarm();
    if (scheduled === null || scheduled > deadline) await this.ctx.storage.setAlarm(deadline);
  }

  private handleDisconnect(ws: WebSocket, reason = 'Closed', code = 1000): void {
    const attachment = this.getAttachment(ws);
    if (!attachment) return;
    if (this.peerSockets.get(attachment.peerId) === ws) {
      this.peerSockets.delete(attachment.peerId);
    }
    ws.serializeAttachment(null);
    try {
      ws.close(code, reason);
    } catch {
      // Ignore already-closed WebSocket
    }
    this.broadcastExcept(ws, {
      type: 'peer-left',
      peerId: attachment.peerId,
    });
    if (this.ctx.getWebSockets().every((socket) => socket === ws || socket.readyState !== WebSocket.OPEN)) {
      this.ctx.waitUntil(this.ctx.storage.deleteAlarm().catch(() => undefined));
    }
  }

  private getAttachment(ws: WebSocket): PeerAttachment | null {
    const raw: unknown = ws.deserializeAttachment();
    if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
    const { peerId, name, os, transport, roomId, roomMode, joinedAtMs, lastSeenAtMs, clientInstance } =
      raw as Record<string, unknown>;
    if (
      typeof peerId !== 'string' || !peerId.trim() ||
      typeof roomId !== 'string' || !roomId.trim() ||
      typeof name !== 'string' || typeof os !== 'string' ||
      (transport !== 'webrtc' && transport !== 'relay') ||
      (roomMode !== 'lan' && roomMode !== 'code') ||
      typeof joinedAtMs !== 'number' || !Number.isFinite(joinedAtMs) || joinedAtMs < 0 ||
      (lastSeenAtMs !== undefined &&
        (typeof lastSeenAtMs !== 'number' || !Number.isFinite(lastSeenAtMs) || lastSeenAtMs < 0))
    ) return null;
    return { peerId, name, os, transport, roomId, roomMode, joinedAtMs, lastSeenAtMs, clientInstance: parseClientInstance(clientInstance) };
  }

  private livePeers(now: number): (PeerAttachment & { lastSeenAtMs: number })[] {
    const peers: (PeerAttachment & { lastSeenAtMs: number })[] = [];
    for (const socket of this.ctx.getWebSockets()) {
      const attachment = this.getAttachment(socket);
      if (!attachment) continue;
      const lastSeenAtMs = attachment.lastSeenAtMs ?? now;
      if (socket.readyState !== WebSocket.OPEN || now >= lastSeenAtMs + PEER_TIMEOUT_MS) {
        this.handleDisconnect(socket, 'Peer timed out');
        continue;
      }
      const peer = { ...attachment, lastSeenAtMs };
      if (attachment.lastSeenAtMs === undefined) socket.serializeAttachment(peer);
      peers.push(peer);
    }
    return peers;
  }

  private findSocketByPeerId(peerId: string): WebSocket | null {
    const cached = this.peerSockets.get(peerId);
    if (cached) {
      if (cached.readyState === WebSocket.OPEN) {
        return cached;
      }
      this.peerSockets.delete(peerId);
    }

    for (const socket of this.ctx.getWebSockets()) {
      const attachment = this.getAttachment(socket);
      if (!attachment || socket.readyState !== WebSocket.OPEN) continue;
      this.peerSockets.set(attachment.peerId, socket);
      if (attachment.peerId === peerId) {
        return socket;
      }
    }
    return null;
  }

  private broadcastExcept(excluded: WebSocket, payload: ServerMessage): void {
    const serialized = JSON.stringify(payload);
    for (const socket of this.ctx.getWebSockets()) {
      if (socket === excluded) continue;
      try {
        socket.send(serialized);
      } catch {
        // Ignore dead sockets during broadcast; webSocketClose/Error handles cleanup
      }
    }
  }

  private send(ws: WebSocket, payload: ServerMessage): void {
    try {
      ws.send(JSON.stringify(payload));
    } catch {
      // Ignore send failure on closing socket
    }
  }
}

function parseClientInstance(value: unknown): string | undefined {
  return typeof value === 'string' && /^[a-f0-9]{32}$/.test(value) ? value : undefined;
}

function toPeerSummary(attachment: PeerAttachment): PeerSummary {
  return {
    peerId: attachment.peerId,
    name: attachment.name,
    os: attachment.os,
    transport: attachment.transport,
    joinedAtMs: attachment.joinedAtMs,
  };
}


// File delimiters and progress acknowledgements use the transfer budget so fast
// transfers can keep sending acknowledgements without using the presence quota.
function isTransferTraffic(message: ClientMessage): boolean {
  if (message.type !== 'relay-control' || !message.payload || typeof message.payload !== 'object') return false;
  const body = message.payload as Record<string, unknown>;
  if (typeof body.sessionId !== 'string' || typeof body.itemId !== 'string') return false;
  return body.type === 'FILE_START' || body.type === 'FILE_END' ||
    (body.type === 'PROGRESS_ACK' && typeof body.bytesReceived === 'number' &&
      Number.isSafeInteger(body.bytesReceived) && body.bytesReceived >= 0);
}
