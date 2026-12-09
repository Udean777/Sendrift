import { DurableObject } from 'cloudflare:workers';
import {
  MAX_BINARY_RELAY_BYTES,
  type PeerSummary,
  type RoomMode,
  type ServerMessage,
  decodeRelayBinaryEnvelope,
  encodeRelayBinaryEnvelope,
  parseClientMessage,
  sanitizeDisplayName,
  sanitizeOsLabel,
  sanitizeTransport,
} from './protocol';

interface PeerAttachment extends PeerSummary {
  roomId: string;
  roomMode: RoomMode;
}

export class SignalingRoom extends DurableObject {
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

    const peer: PeerAttachment = {
      peerId: crypto.randomUUID(),
      name: sanitizeDisplayName(url.searchParams.get('name')),
      os: sanitizeOsLabel(url.searchParams.get('os')),
      transport: sanitizeTransport(url.searchParams.get('transport')),
      joinedAtMs: Date.now(),
      roomId,
      roomMode,
    };

    const existingPeers = this.listPeers();
    this.ctx.acceptWebSocket(server);
    server.serializeAttachment(peer);

    this.send(server, {
      type: 'welcome',
      peerId: peer.peerId,
      roomId: peer.roomId,
      roomMode: peer.roomMode,
    });
    this.send(server, {
      type: 'peers',
      peers: existingPeers,
    });

    this.broadcastExcept(server, {
      type: 'peer-joined',
      peer: toPeerSummary(peer),
    });

    return new Response(null, { status: 101, webSocket: client });
  }

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    const sender = this.getAttachment(ws);
    if (!sender) {
      this.send(ws, { type: 'error', message: 'Peer session not initialized' });
      return;
    }

    if (typeof message !== 'string') {
      const buffer = message instanceof ArrayBuffer ? message : (message as ArrayBufferLike);
      if (buffer.byteLength > MAX_BINARY_RELAY_BYTES) {
        this.send(ws, { type: 'error', message: 'Binary relay payload exceeds 128 KB limit' });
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

    const parsed = parseClientMessage(message);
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

  private handleDisconnect(ws: WebSocket): void {
    const attachment = this.getAttachment(ws);
    try {
      ws.close(1000, 'Closed');
    } catch {
      // Ignore already-closed WebSocket
    }
    if (attachment) {
      this.broadcastExcept(ws, {
        type: 'peer-left',
        peerId: attachment.peerId,
      });
    }
  }

  private getAttachment(ws: WebSocket): PeerAttachment | null {
    const raw = ws.deserializeAttachment() as PeerAttachment | null;
    return raw && typeof raw.peerId === 'string' ? raw : null;
  }

  private listPeers(): PeerSummary[] {
    const peers: PeerSummary[] = [];
    for (const socket of this.ctx.getWebSockets()) {
      const attachment = this.getAttachment(socket);
      if (attachment) {
        peers.push(toPeerSummary(attachment));
      }
    }
    return peers;
  }

  private findSocketByPeerId(peerId: string): WebSocket | null {
    for (const socket of this.ctx.getWebSockets()) {
      const attachment = this.getAttachment(socket);
      if (attachment?.peerId === peerId) {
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

function toPeerSummary(attachment: PeerAttachment): PeerSummary {
  return {
    peerId: attachment.peerId,
    name: attachment.name,
    os: attachment.os,
    transport: attachment.transport,
    joinedAtMs: attachment.joinedAtMs,
  };
}
