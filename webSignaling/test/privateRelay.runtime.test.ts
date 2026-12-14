import { env } from 'cloudflare:workers';
import { createExecutionContext, runInDurableObject } from 'cloudflare:test';
import worker, { type Env } from '../src/index';
import { describe, expect, it } from 'vitest';
import { decodeRelayBinaryEnvelope, encodeRelayBinaryEnvelope } from '../src/protocol';

const origin = 'https://sendrift.pages.dev';
const service = 'https://signaling.example';
const hostId = 'h' + '01'.repeat(16);
const guestId = 'g' + '02'.repeat(16);
const headers = { Origin: origin, 'CF-Connecting-IP': '192.0.2.1' };

async function createPair() {
  const response = await workerFetch(service + '/v2/pairs', { method: 'POST', headers });
  expect(response.status).toBe(200);
  expect(response.headers.get('Cache-Control')).toBe('no-store');
  return response.json<{ pair: string; hostToken: string; guestToken: string }>();
}

function workerFetch(url: string, init: RequestInit): Promise<Response> {
  return worker.fetch(new Request(url, init), env as unknown as Env, createExecutionContext());
}

function connect(pair: string, peerId: string, token: string) {
  return workerFetch(`${service}/v2/ws?pair=${pair}&connection=${peerId}`, {
    headers: {
      ...headers,
      Upgrade: 'websocket',
      'Sec-WebSocket-Protocol': `sendrift.v2, ${token}`,
    },
  });
}

function nextMessage<T>(socket: WebSocket, accept: (data: string | ArrayBuffer) => T | undefined): Promise<T> {
  return new Promise((resolve) => {
    function listen(event: MessageEvent) {
      const data: unknown = event.data;
      if (typeof data !== 'string' && !(data instanceof ArrayBuffer)) return;
      const value = accept(data);
      if (value !== undefined) {
        socket.removeEventListener('message', listen);
        resolve(value);
      }
    }
    socket.addEventListener('message', listen);
  });
}

describe('private relay Worker', () => {
  it('admits both invited participants, forwards only opaque frames, and rotates resume credentials', async () => {
    const { pair, hostToken, guestToken } = await createPair();
    const host = (await connect(pair, hostId, hostToken)).webSocket;
    const guest = (await connect(pair, guestId, guestToken)).webSocket;
    expect(host).not.toBeNull();
    expect(guest).not.toBeNull();
    const hostSocket = host!;
    const guestSocket = guest!;
    hostSocket.accept();
    const welcome = nextMessage(guestSocket, (data) => {
      if (typeof data !== 'string') return;
      const message = JSON.parse(data);
      return message.type === 'welcome' ? String(message.resumeToken) : undefined;
    });
    guestSocket.binaryType = 'arraybuffer';
    guestSocket.accept();
    const resume = await welcome;
    expect(resume).not.toBe(guestToken);

    const received = nextMessage(guestSocket, (data) => typeof data !== 'string' ? data : undefined);
    const packet = Uint8Array.from(
      '02000000004cca9509899fc461fcfe5a1fb1bbfee4b6c4c3962363362958ff98'.match(/../g)!.map((hex) => parseInt(hex, 16)),
    );
    hostSocket.send(encodeRelayBinaryEnvelope(guestId, packet));
    expect(decodeRelayBinaryEnvelope(await received)).toEqual({ peerId: hostId, payload: packet });

    const left = nextMessage(hostSocket, (data) => {
      if (typeof data !== 'string') return;
      const message = JSON.parse(data);
      return message.type === 'peer-left' ? message.peerId : undefined;
    });
    guestSocket.close(1000, 'Test reconnect');
    expect(await left).toBe(guestId);
    expect((await connect(pair, guestId, guestToken)).status).toBe(403);
    const reconnected = await connect(pair, 'g' + '03'.repeat(16), resume);
    expect(reconnected.status).toBe(101);
    reconnected.webSocket?.accept();
    reconnected.webSocket?.close(1000);
    hostSocket.close(1000);
  });

  it('denies expired invitations and keeps legacy code rooms disabled after cutover', async () => {
    const { pair, guestToken } = await createPair();
    const binding = (env as unknown as Env).PRIVATE_RELAY_ROOM;
    await runInDurableObject(binding.getByName(pair), async (_room, state) => {
      const record = await state.storage.get<Record<string, unknown>>('pair');
      await state.storage.put('pair', { ...record, inviteExpiresAt: Date.now() - 1 });
    });
    expect((await connect(pair, guestId, guestToken)).status).toBe(403);
    const blocked = await workerFetch(service + '/ws?room=ABC123', {
      headers: { ...headers, Upgrade: 'websocket' },
    });
    expect(blocked.status).toBe(410);
  });

  it('accepts only the configured production web origin and handles CORS preflight', async () => {
    const response = await workerFetch(service + '/v2/pairs', {
      method: 'POST',
      headers: { ...headers, Origin: 'https://unrelated.pages.dev' },
    });
    expect(response.status).toBe(403);

    const preflight = await workerFetch(service + '/v2/pairs', {
      method: 'OPTIONS',
      headers,
    });
    expect(preflight.status).toBe(204);
    expect(preflight.headers.get('Access-Control-Allow-Origin')).toBe(origin);
    expect(preflight.headers.get('Access-Control-Allow-Methods')).toBe('POST, OPTIONS');
  });

  it('caps pair creation per IP address and rejects non-empty POST bodies', async () => {
    const emptyBody = await workerFetch(service + '/v2/pairs', {
      method: 'POST',
      headers: { ...headers, 'CF-Connecting-IP': '198.51.100.78' },
      body: new ReadableStream({ start(controller) { controller.close(); } }),
    });
    expect(emptyBody.status).toBe(200);

    const badBody = await workerFetch(service + '/v2/pairs', {
      method: 'POST',
      headers,
      body: '{"junk":true}',
    });
    expect(badBody.status).toBe(400);

    const creationHeaders = { ...headers, 'CF-Connecting-IP': '198.51.100.77' };
    const statuses: number[] = [];
    for (let attempt = 0; attempt < 6; attempt += 1) {
      const response = await workerFetch(service + '/v2/pairs', { method: 'POST', headers: creationHeaders });
      statuses.push(response.status);
    }

    expect(statuses.slice(0, 5).every((status) => status === 200)).toBe(true);
    expect(statuses.at(-1)).toBe(429);
  });

  it('closes WebSocket with 1008 when relay quota is exceeded and notifies paired peer', async () => {
    const { pair, hostToken, guestToken } = await createPair();
    const host = (await connect(pair, hostId, hostToken)).webSocket!;
    const guest = (await connect(pair, guestId, guestToken)).webSocket!;
    host.accept();
    guest.accept();

    const closed = new Promise<number>((resolve) => {
      host.addEventListener('close', (event) => resolve(event.code));
    });
    const peerLeft = nextMessage(guest, (data) => {
      if (typeof data !== 'string') return;
      const msg = JSON.parse(data);
      return msg.type === 'peer-left' ? msg.peerId : undefined;
    });

    const packet = new Uint8Array(100_000);
    packet[0] = 2;
    const frame = encodeRelayBinaryEnvelope(guestId, packet);
    for (let i = 0; i < 180; i += 1) {
      try {
        host.send(frame);
      } catch {
        break;
      }
    }

    expect(await closed).toBe(1008);
    expect(await peerLeft).toBe(hostId);
    guest.close(1000);
  });

  it('cleans up unredeemed invitations when the 10-minute invite alarm fires', async () => {
    const { pair } = await createPair();
    const binding = (env as unknown as Env).PRIVATE_RELAY_ROOM;
    await runInDurableObject(binding.getByName(pair), async (room) => {
      await room.alarm();
    });
    await runInDurableObject(binding.getByName(pair), async (_room, state) => {
      expect(await state.storage.get('pair')).toBeUndefined();
    });
  });
});
