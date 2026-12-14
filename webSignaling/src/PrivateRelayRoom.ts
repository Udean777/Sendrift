import { DurableObject } from 'cloudflare:workers';
import type { Env } from './index';
import { decodeRelayBinaryEnvelope, encodeRelayBinaryEnvelope, type ServerMessage } from './protocol';
import { allowRoomMessage, allowSocketMessage, emptyUsage, type Usage } from './roomQuota';

const INVITE_LIFETIME_MS = 10 * 60_000;
const PAIR_LIFETIME_MS = 24 * 60 * 60_000;
const RECONNECT_WINDOW_MS = 10 * 60_000;
const MAX_RECONNECTS_PER_ROLE = 10;
const CHECKPOINT_BYTES = 4 * 1024 ** 2;
const CHECKPOINT_FRAMES = 100;
const TOKEN = /^[A-Za-z0-9_-]{43}$/;

interface Member {
  inviteDigest: string | null;
  resumeDigest: string | null;
  disconnectedAt: number | null;
  reconnectCount?: number;
}

interface Pair {
  expiresAt: number;
  inviteExpiresAt: number;
  host: Member;
  guest: Member;
  totalBytes?: number;
  totalFrames?: number;
}

type Role = 'host' | 'guest';
interface SocketMember {
  role: Role;
  peerId: string;
  transport: "webrtc" | "relay";
}

function randomToken(): string {
  return bytesToBase64Url(crypto.getRandomValues(new Uint8Array(32)));
}

function bytesToBase64Url(bytes: Uint8Array): string {
  return btoa(String.fromCharCode(...bytes)).replaceAll('+', '-').replaceAll('/', '_').replace(/=+$/, '');
}

async function digest(value: string): Promise<string> {
  return bytesToBase64Url(new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(value))));
}

function memberOf(socket: WebSocket): SocketMember | null {
  const raw: unknown = socket.deserializeAttachment();
  if (!raw || typeof raw !== 'object' || Array.isArray(raw)) return null;
  const { role, peerId, transport } = raw as Record<string, unknown>;
  if (
    (role !== 'host' && role !== 'guest') ||
    typeof peerId !== 'string' || !peerId.trim() ||
    (transport !== 'webrtc' && transport !== 'relay')
  ) return null;
  return { role, peerId, transport };
}

function sendJson(socket: WebSocket, payload: unknown): void {
  try {
    socket.send(JSON.stringify(payload));
  } catch {
    // Ignore send failure on closing socket
  }
}

export class PrivateRelayRoom extends DurableObject<Env> {
  private readonly roomUsage = emptyUsage();
  private readonly usage = new WeakMap<WebSocket, Usage>();
  private hydrated = false;
  private lastCheckpointBytes = 0;
  private lastCheckpointFrames = 0;

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
      return new Response('Upgrade required', { status: 426 });
    }

    const offeredProtocols = request.headers.get('Sec-WebSocket-Protocol')?.split(',').map((value) => value.trim());
    const peerId = url.searchParams.get('connection') ?? '';
    if (offeredProtocols?.length !== 2 || offeredProtocols[0] !== 'sendrift.v2' || !TOKEN.test(offeredProtocols[1])) {
      return new Response('Private room credentials required', { status: 403 });
    }
    if (!/^[hg][a-f0-9]{32}$/.test(peerId)) return new Response('Invalid connection ID', { status: 400 });

    const transport = url.searchParams.get('transport') === 'webrtc' ? 'webrtc' : 'relay';
    const role: Role = peerId.startsWith('h') ? 'host' : 'guest';
    const tokenDigest = await digest(offeredProtocols[1]);
    const resumeToken = randomToken();
    const resumeDigest = await digest(resumeToken);

    return this.ctx.blockConcurrencyWhile(async () => {
      const now = Date.now();
      const record = await this.ctx.storage.get<Pair>('pair');
      const member = record?.[role];
      const connected = this.ctx.getWebSockets().filter((socket) => socket.readyState === WebSocket.OPEN);
      if (
        !record || !member || record.expiresAt <= now ||
        connected.some((socket) => memberOf(socket)?.role === role)
      ) return new Response('Private room unavailable', { status: 403 });

      const validInvite = member.inviteDigest === tokenDigest && record.inviteExpiresAt > now;
      const validResume = member.resumeDigest === tokenDigest && member.disconnectedAt !== null &&
        now - member.disconnectedAt <= RECONNECT_WINDOW_MS &&
        (member.reconnectCount ?? 0) < MAX_RECONNECTS_PER_ROLE;
      if (!validInvite && !validResume) return new Response('Invitation expired or already used', { status: 403 });

      if (validResume) {
        member.reconnectCount = (member.reconnectCount ?? 0) + 1;
      }
      member.inviteDigest = null;
      member.resumeDigest = resumeDigest;
      member.disconnectedAt = null;
      this.hydrateFromRecord(record);
      await this.ctx.storage.put('pair', record);

      const sockets = new WebSocketPair();
      const [client, server] = Object.values(sockets);
      this.ctx.acceptWebSocket(server);
      server.serializeAttachment({ role, peerId, transport } satisfies SocketMember);
      sendJson(server, {
        type: 'welcome', peerId, roomId: url.searchParams.get('pair'), roomMode: 'code', resumeToken, privateRelayEnabled: true,
      });
      sendJson(server, {
        type: 'peers',
        peers: connected.map(memberOf).filter((peer) => peer !== null).map(toPeerSummary),
      } satisfies ServerMessage);
      for (const socket of connected) {
        sendJson(socket, { type: 'peer-joined', peer: toPeerSummary({ role, peerId, transport }) } satisfies ServerMessage);
      }
      return new Response(null, { status: 101, webSocket: client, headers: { 'Sec-WebSocket-Protocol': 'sendrift.v2' } });
    });
  }

  async webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): Promise<void> {
    const peer = memberOf(socket);
    if (!peer) return;
    await this.ensureHydrated();
    const now = Date.now();
    const bytes = typeof message === 'string' ? null : message.byteLength;
    const usage = this.usage.get(socket) ?? emptyUsage();
    this.usage.set(socket, usage);
    if (!allowSocketMessage(usage, now, bytes) || !allowRoomMessage(this.roomUsage, now, bytes)) {
      await this.disconnectSocket(socket, 1008, 'Private room quota reached');
      return;
    }
    if (
      bytes !== null &&
      (this.roomUsage.totalBytes - this.lastCheckpointBytes >= CHECKPOINT_BYTES ||
        this.roomUsage.totalFrames - this.lastCheckpointFrames >= CHECKPOINT_FRAMES)
    ) {
      this.lastCheckpointBytes = this.roomUsage.totalBytes;
      this.lastCheckpointFrames = this.roomUsage.totalFrames;
      this.ctx.waitUntil(this.persistUsage().catch(() => undefined));
    }
    if (typeof message === 'string') {
      if (message === '{"type":"ping"}') sendJson(socket, { type: 'pong' });
      else await this.disconnectSocket(socket, 1008, 'Private rooms accept encrypted frames');
      return;
    }
    const frame = decodeRelayBinaryEnvelope(message);
    if (!frame || frame.payload.byteLength < 21 || frame.payload[0] !== 2) {
      await this.disconnectSocket(socket, 1008, 'Invalid private relay frame');
      return;
    }
    for (const target of this.ctx.getWebSockets()) {
      const receiver = memberOf(target);
      if (receiver?.role !== peer.role && receiver?.peerId === frame.peerId && target.readyState === WebSocket.OPEN) {
        try {
          target.send(encodeRelayBinaryEnvelope(peer.peerId, frame.payload));
        } catch {
          await this.disconnectSocket(target, 1013, 'Peer connection failed');
        }
        return;
      }
    }
    await this.disconnectSocket(socket, 1013, 'Paired device disconnected');
  }

  async webSocketClose(socket: WebSocket): Promise<void> {
    await this.disconnectSocket(socket);
  }

  async webSocketError(socket: WebSocket): Promise<void> {
    await this.disconnectSocket(socket);
  }

  private async disconnectSocket(socket: WebSocket, code = 1000, reason = 'Closed'): Promise<void> {
    const peer = memberOf(socket);
    if (!peer) return;
    socket.serializeAttachment(null);
    await this.ctx.storage.transaction(async (txn) => {
      const pair = await txn.get<Pair>('pair');
      if (pair) {
        pair[peer.role].disconnectedAt = Date.now();
        pair.totalBytes = Math.max(pair.totalBytes ?? 0, this.roomUsage.totalBytes);
        pair.totalFrames = Math.max(pair.totalFrames ?? 0, this.roomUsage.totalFrames);
        await txn.put('pair', pair);
      }
    });
    for (const target of this.ctx.getWebSockets()) {
      if (target !== socket && target.readyState === WebSocket.OPEN) {
        sendJson(target, { type: 'peer-left', peerId: peer.peerId } satisfies ServerMessage);
      }
    }
    try {
      socket.close(code, reason);
    } catch {
      // Ignore already-closed WebSocket
    }
  }

  async alarm(): Promise<void> {
    const pair = await this.ctx.storage.get<Pair>('pair');
    const now = Date.now();
    const unredeemedAndIdle =
      pair !== undefined &&
      this.ctx.getWebSockets().length === 0 &&
      pair.host.inviteDigest !== null &&
      pair.guest.inviteDigest !== null;
    if (pair && now < pair.expiresAt && !unredeemedAndIdle) {
      await this.ctx.storage.setAlarm(pair.expiresAt);
      return;
    }
    for (const socket of this.ctx.getWebSockets()) {
      try {
        socket.close(1000, 'Private room expired');
      } catch {
        // Ignore already-closed WebSocket
      }
    }
    await this.ctx.storage.deleteAll();
  }

  async initializePair(): Promise<{ hostToken: string; guestToken: string; inviteExpiresAt: number } | null> {
    const hostToken = randomToken();
    const guestToken = randomToken();
    const host = { inviteDigest: await digest(hostToken), resumeDigest: null, disconnectedAt: null };
    const guest = { inviteDigest: await digest(guestToken), resumeDigest: null, disconnectedAt: null };
    return this.ctx.blockConcurrencyWhile(async () => {
      if (await this.ctx.storage.get('pair')) return null;
      const expiresAt = Date.now() + PAIR_LIFETIME_MS;
      const inviteExpiresAt = Date.now() + INVITE_LIFETIME_MS;
      await this.ctx.storage.put('pair', {
        host,
        guest,
        expiresAt,
        inviteExpiresAt,
        totalBytes: 0,
        totalFrames: 0,
      } satisfies Pair);
      this.hydrated = true;
      await this.ctx.storage.setAlarm(inviteExpiresAt);
      return { hostToken, guestToken, inviteExpiresAt };
    });
  }

  private hydrateFromRecord(record: Pair): void {
    this.roomUsage.totalBytes = Math.max(this.roomUsage.totalBytes, record.totalBytes ?? 0);
    this.roomUsage.totalFrames = Math.max(this.roomUsage.totalFrames, record.totalFrames ?? 0);
    this.lastCheckpointBytes = this.roomUsage.totalBytes;
    this.lastCheckpointFrames = this.roomUsage.totalFrames;
    this.hydrated = true;
  }

  private async ensureHydrated(): Promise<void> {
    if (this.hydrated) return;
    await this.ctx.blockConcurrencyWhile(async () => {
      if (this.hydrated) return;
      const record = await this.ctx.storage.get<Pair>('pair');
      if (record) this.hydrateFromRecord(record);
      else this.hydrated = true;
    });
  }

  private async persistUsage(): Promise<void> {
    await this.ctx.storage.transaction(async (txn) => {
      const pair = await txn.get<Pair>('pair');
      if (!pair) return;
      pair.totalBytes = Math.max(pair.totalBytes ?? 0, this.roomUsage.totalBytes);
      pair.totalFrames = Math.max(pair.totalFrames ?? 0, this.roomUsage.totalFrames);
      await txn.put('pair', pair);
    });
  }
}

function toPeerSummary(peer: SocketMember) {
  return {
    peerId: peer.peerId,
    name: peer.role === 'host' ? 'Inviting device' : 'Invited device',
    os: 'UNKNOWN',
    transport: peer.transport,
    joinedAtMs: Date.now(),
  };
}
