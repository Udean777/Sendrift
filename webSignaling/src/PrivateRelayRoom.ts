import { DurableObject } from 'cloudflare:workers';
import { decodeRelayBinaryEnvelope, encodeRelayBinaryEnvelope, type ServerMessage } from './protocol';
import { allowRoomMessage, allowSocketMessage, emptyUsage, type Usage } from './roomQuota';

const INVITE_LIFETIME_MS = 10 * 60_000;
const PAIR_LIFETIME_MS = 24 * 60 * 60_000;
const RECONNECT_WINDOW_MS = 10 * 60_000;
const TOKEN = /^[A-Za-z0-9_-]{43}$/;

interface Member {
  inviteDigest: string | null;
  resumeDigest: string | null;
  disconnectedAt: number | null;
}

interface Pair {
  expiresAt: number;
  inviteExpiresAt: number;
  host: Member;
  guest: Member;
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
  return socket.deserializeAttachment() as SocketMember | null;
}

export class PrivateRelayRoom extends DurableObject {
  private readonly roomUsage = emptyUsage();
  private readonly usage = new WeakMap<WebSocket, Usage>();

  async fetch(request: Request): Promise<Response> {
    const url = new URL(request.url);
    if (request.method === 'POST' && url.pathname === '/v2/pairs') return this.initialize();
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
        now - member.disconnectedAt <= RECONNECT_WINDOW_MS;
      if (!validInvite && !validResume) return new Response('Invitation expired or already used', { status: 403 });

      member.inviteDigest = null;
      member.resumeDigest = resumeDigest;
      member.disconnectedAt = null;
      await this.ctx.storage.put('pair', record);

      const sockets = new WebSocketPair();
      const [client, server] = Object.values(sockets);
      this.ctx.acceptWebSocket(server);
      server.serializeAttachment({ role, peerId, transport } satisfies SocketMember);
      server.send(JSON.stringify({
        type: 'welcome', peerId, roomId: url.searchParams.get('pair'), roomMode: 'code', resumeToken, privateRelayEnabled: true,
      }));
      server.send(JSON.stringify({
        type: 'peers',
        peers: connected.map(memberOf).filter((peer) => peer !== null).map(toPeerSummary),
      } satisfies ServerMessage));
      for (const socket of connected) {
        socket.send(JSON.stringify({ type: 'peer-joined', peer: toPeerSummary({ role, peerId, transport }) } satisfies ServerMessage));
      }
      return new Response(null, { status: 101, webSocket: client, headers: { 'Sec-WebSocket-Protocol': 'sendrift.v2' } });
    });
  }

  webSocketMessage(socket: WebSocket, message: string | ArrayBuffer): void {
    const peer = memberOf(socket);
    if (!peer) return;
    const now = Date.now();
    const bytes = typeof message === 'string' ? null : message.byteLength;
    const usage = this.usage.get(socket) ?? emptyUsage();
    this.usage.set(socket, usage);
    if (!allowSocketMessage(usage, now, bytes) || !allowRoomMessage(this.roomUsage, now, bytes)) {
      socket.close(1008, 'Private room quota reached');
      return;
    }
    if (typeof message === 'string') {
      if (message === '{"type":"ping"}') socket.send('{"type":"pong"}');
      else socket.close(1008, 'Private rooms accept encrypted frames');
      return;
    }
    const frame = decodeRelayBinaryEnvelope(message);
    if (!frame || frame.payload.byteLength < 21 || frame.payload[0] !== 2) {
      socket.close(1008, 'Invalid private relay frame');
      return;
    }
    for (const target of this.ctx.getWebSockets()) {
      const receiver = memberOf(target);
      if (receiver?.role !== peer.role && receiver?.peerId === frame.peerId && target.readyState === WebSocket.OPEN) {
        target.send(encodeRelayBinaryEnvelope(peer.peerId, frame.payload));
        return;
      }
    }
    socket.close(1013, 'Paired device disconnected');
  }

  async webSocketClose(socket: WebSocket): Promise<void> {
    const peer = memberOf(socket);
    if (!peer) return;
    socket.serializeAttachment(null);
    await this.ctx.storage.transaction(async (txn) => {
      const pair = await txn.get<Pair>('pair');
      if (pair) {
        pair[peer.role].disconnectedAt = Date.now();
        await txn.put('pair', pair);
      }
    });
    for (const target of this.ctx.getWebSockets()) {
      if (target !== socket && target.readyState === WebSocket.OPEN) {
        target.send(JSON.stringify({ type: 'peer-left', peerId: peer.peerId } satisfies ServerMessage));
      }
    }
    socket.close();
  }

  async webSocketError(socket: WebSocket): Promise<void> {
    await this.webSocketClose(socket);
  }

  async alarm(): Promise<void> {
    for (const socket of this.ctx.getWebSockets()) socket.close(1000, 'Private room expired');
    await this.ctx.storage.deleteAll();
  }

  private async initialize(): Promise<Response> {
    const hostToken = randomToken();
    const guestToken = randomToken();
    const host = { inviteDigest: await digest(hostToken), resumeDigest: null, disconnectedAt: null };
    const guest = { inviteDigest: await digest(guestToken), resumeDigest: null, disconnectedAt: null };
    return this.ctx.blockConcurrencyWhile(async () => {
      if (await this.ctx.storage.get('pair')) return new Response('Pair already exists', { status: 409 });
      const expiresAt = Date.now() + PAIR_LIFETIME_MS;
      const inviteExpiresAt = Date.now() + INVITE_LIFETIME_MS;
      await this.ctx.storage.put('pair', { host, guest, expiresAt, inviteExpiresAt } satisfies Pair);
      await this.ctx.storage.setAlarm(expiresAt);
      return Response.json({ hostToken, guestToken, inviteExpiresAt }, { headers: { 'Cache-Control': 'no-store' } });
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
