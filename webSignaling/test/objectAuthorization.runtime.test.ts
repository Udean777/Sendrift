import { env } from 'cloudflare:workers';
import { createExecutionContext, evictDurableObject, runInDurableObject } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import worker, { type Env } from '../src/index';
import { decodeRelayBinaryEnvelope, encodeRelayBinaryEnvelope, type ServerMessage } from '../src/protocol';
import { TOTAL_FRAME_ROOM_LIMIT } from '../src/roomQuota';

const service = 'https://signaling.example';
const headers = { Origin: 'https://sendrift.pages.dev', 'CF-Connecting-IP': '192.0.2.82' };

function request(path: string, init: RequestInit = {}) {
  return worker.fetch(new Request(service + path, init), env as unknown as Env, createExecutionContext());
}

function message<T extends ServerMessage['type']>(socket: WebSocket, type: T) {
  return new Promise<Extract<ServerMessage, { type: T }>>((resolve) => {
    function receive(event: MessageEvent) {
      if (typeof event.data !== 'string') return;
      const value = JSON.parse(event.data) as ServerMessage;
      if (value.type !== type) return;
      socket.removeEventListener('message', receive);
      resolve(value as Extract<ServerMessage, { type: T }>);
    }
    socket.addEventListener('message', receive);
  });
}

async function join(ip: string) {
  const response = await request('/ws', {
    headers: {
      ...headers, 'CF-Connecting-IP': ip, Upgrade: 'websocket',
      'X-Sendrift-Room-Id': 'forged-room', 'X-Sendrift-Room-Mode': 'code',
    },
  });
  expect(response.status).toBe(101);
  const socket = response.webSocket!;
  const welcome = message(socket, 'welcome');
  socket.binaryType = 'arraybuffer';
  socket.accept();
  return { socket, welcome: await welcome };
}

describe('object authorization', () => {
  it('isolates signaling and relay targets across rooms and binds sender identity to the socket', async () => {
    const sender = await join('192.0.2.80');
    const receiver = await join('192.0.2.80');
    const outsider = await join('192.0.2.81');
    try {
      expect(sender.welcome.roomId).toBe(receiver.welcome.roomId);
      expect(outsider.welcome.roomId).not.toBe(receiver.welcome.roomId);
      expect(sender.welcome.roomMode).toBe('lan');
      const payload = { kind: 'offer', sdp: 'test-sdp' };
      for (const control of [
        { type: 'signal', payload },
        { type: 'relay-control', payload: { type: 'CANCEL', sessionId: 'victim' } },
      ]) {
        const denied = message(outsider.socket, 'error');
        outsider.socket.send(JSON.stringify({ ...control, targetPeerId: receiver.welcome.peerId }));
        expect((await denied).message).toBe('Target peer unavailable');
      }
      const deniedBinary = message(outsider.socket, 'error');
      outsider.socket.send(encodeRelayBinaryEnvelope(receiver.welcome.peerId, new Uint8Array([1])));
      expect((await deniedBinary).message).toBe('Target peer unavailable');

      const forwarded = message(receiver.socket, 'signal');
      sender.socket.send(JSON.stringify({
        type: 'signal', targetPeerId: receiver.welcome.peerId,
        fromPeerId: outsider.welcome.peerId, payload,
      }));
      expect(await forwarded).toEqual({ type: 'signal', fromPeerId: sender.welcome.peerId, payload });
      const forwardedControl = message(receiver.socket, 'relay-control');
      sender.socket.send(JSON.stringify({
        type: 'relay-control', targetPeerId: receiver.welcome.peerId,
        fromPeerId: outsider.welcome.peerId, payload: { type: 'CANCEL', sessionId: 'test' },
      }));
      expect((await forwardedControl).fromPeerId).toBe(sender.welcome.peerId);
      const binary = new Promise<ArrayBuffer>((resolve) => {
        function receive(event: MessageEvent) {
          if (!(event.data instanceof ArrayBuffer)) return;
          receiver.socket.removeEventListener('message', receive);
          resolve(event.data);
        }
        receiver.socket.addEventListener('message', receive);
      });
      sender.socket.send(encodeRelayBinaryEnvelope(receiver.welcome.peerId, new Uint8Array([7])));
      expect(decodeRelayBinaryEnvelope(await binary)).toEqual({
        peerId: sender.welcome.peerId, payload: new Uint8Array([7]),
      });
    } finally {
      for (const peer of [sender, receiver, outsider]) peer.socket.close(1000);
    }
  });

  it('retains the last legacy room charge across Durable Object eviction', async () => {
    const sender = await join('192.0.2.83');
    const receiver = await join('192.0.2.83');
    const stub = (env as unknown as Env).SIGNALING_ROOM.getByName(sender.welcome.roomId);
    try {
      await runInDurableObject(stub, async (_room, state) => {
        await state.storage.put('relay-totals', { totalFrames: TOTAL_FRAME_ROOM_LIMIT - 1, totalBytes: 0 });
      });
      await evictDurableObject(stub);
      const forwarded = new Promise<ArrayBuffer>((resolve) => {
        receiver.socket.addEventListener('message', function receive(event) {
          if (!(event.data instanceof ArrayBuffer)) return;
          receiver.socket.removeEventListener('message', receive);
          resolve(event.data);
        });
      });
      const frame = encodeRelayBinaryEnvelope(receiver.welcome.peerId, new Uint8Array([7]));
      sender.socket.send(frame);
      expect(decodeRelayBinaryEnvelope(await forwarded)?.peerId).toBe(sender.welcome.peerId);

      await evictDurableObject(stub);
      const closed = new Promise<number>((resolve) => {
        sender.socket.addEventListener('close', (event) => resolve(event.code), { once: true });
      });
      sender.socket.send(frame);
      expect(await closed).toBe(1013);
      await runInDurableObject(stub, async (_room, state) => {
        expect(await state.storage.get('relay-totals')).toEqual({
          totalFrames: TOTAL_FRAME_ROOM_LIMIT, totalBytes: frame.byteLength,
        });
      });
    } finally {
      for (const { socket } of [sender, receiver]) {
        if (socket.readyState === WebSocket.OPEN) socket.close(1000);
      }
    }
  });

  it('binds invitation and resume credentials to the pair and role', async () => {
    async function createPair() {
      const response = await request('/v2/pairs', { method: 'POST', headers });
      expect(response.status).toBe(200);
      return response.json<{ pair: string; hostToken: string; guestToken: string }>();
    }
    const first = await createPair();
    const second = await createPair();
    const host = 'h' + '01'.repeat(16);
    const guest = 'g' + '02'.repeat(16);
    const connect = (pair: string, connection: string, token: string) =>
      request('/v2/ws?pair=' + pair + '&connection=' + connection, {
        headers: { ...headers, Upgrade: 'websocket', 'Sec-WebSocket-Protocol': 'sendrift.v2, ' + token },
      });

    expect((await connect(second.pair, host, first.hostToken)).status).toBe(403);
    expect((await connect(first.pair, guest, second.guestToken)).status).toBe(403);
    const hostSocket = (await connect(first.pair, host, first.hostToken)).webSocket!;
    const guestSocket = (await connect(first.pair, guest, first.guestToken)).webSocket!;
    try {
      hostSocket.accept();
      const welcome = new Promise<string>((resolve) => {
        guestSocket.addEventListener('message', (event) => {
          if (typeof event.data !== 'string') return;
          const data = JSON.parse(event.data);
          if (data.type === 'welcome') resolve(data.resumeToken);
        });
      });
      guestSocket.accept();
      const resume = await welcome;
      expect((await connect(first.pair, guest, resume)).status).toBe(403);
      const left = message(hostSocket, 'peer-left');
      guestSocket.close(1000);
      await left;
      expect((await connect(second.pair, guest, resume)).status).toBe(403);
      expect((await connect(first.pair, host, resume)).status).toBe(403);
      const resumed = await connect(first.pair, 'g' + '03'.repeat(16), resume);
      expect(resumed.status).toBe(101);
      resumed.webSocket?.accept();
      const resumedLeft = message(hostSocket, 'peer-left');
      resumed.webSocket?.close(1000);
      await resumedLeft;
      expect((await connect(first.pair, guest, resume)).status).toBe(403);
    } finally {
      hostSocket.close(1000);
      guestSocket.close(1000);
    }
  });
});
