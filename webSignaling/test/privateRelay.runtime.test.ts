import { env } from 'cloudflare:workers';
import { createExecutionContext, evictDurableObject, runInDurableObject } from 'cloudflare:test';
import worker, { type Env } from '../src/index';
import { describe, expect, it } from 'vitest';
import { decodeRelayBinaryEnvelope, encodeRelayBinaryEnvelope } from '../src/protocol';
import { TOTAL_FRAME_ROOM_LIMIT } from '../src/roomQuota';

const origin = 'https://sendrift.pages.dev';
const service = 'https://signaling.example';
const hostId = 'h' + '01'.repeat(16);
const guestId = 'g' + '02'.repeat(16);
const headers = { Origin: origin, 'CF-Connecting-IP': '192.0.2.1' };

async function createPair(requestHeaders = headers) {
  const response = await workerFetch(service + '/v2/pairs', { method: 'POST', headers: requestHeaders });
  expect(response.status).toBe(200);
  expect(response.headers.get('Cache-Control')).toBe('no-store');
  return response.json<{ pair: string; hostToken: string; guestToken: string }>();
}

function workerFetch(url: string, init: RequestInit): Promise<Response> {
  return worker.fetch(new Request(url, init), env as unknown as Env, createExecutionContext());
}

function connect(pair: string, peerId: string, token: string, requestHeaders = headers) {
  return workerFetch(`${service}/v2/ws?pair=${pair}&connection=${peerId}`, {
    headers: {
      ...requestHeaders,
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

  it('keeps exactly one connection for each participant across overlapping connects and reconnects', async () => {
    const requestHeaders = { ...headers, 'CF-Connecting-IP': '192.0.2.2' };
    const { pair, hostToken, guestToken } = await createPair(requestHeaders);
    const initial = await Promise.all([
      connect(pair, hostId, hostToken, requestHeaders),
      connect(pair, guestId, guestToken, requestHeaders),
      connect(pair, guestId, guestToken, requestHeaders),
    ]);
    expect(initial[0].status).toBe(101);
    expect(initial.slice(1).map((result) => result.status).sort()).toEqual([101, 403]);

    const host = initial[0].webSocket!;
    const guest = initial.slice(1).find((result) => result.status === 101)!.webSocket!;
    host.accept();
    const welcome = nextMessage(guest, (data) => {
      if (typeof data !== 'string') return;
      const message = JSON.parse(data);
      return message.type === 'welcome' ? String(message.resumeToken) : undefined;
    });
    guest.accept();
    const resume = await welcome;
    const left = nextMessage(host, (data) => {
      if (typeof data !== 'string') return;
      const message = JSON.parse(data);
      return message.type === 'peer-left' ? message.peerId : undefined;
    });
    guest.close(1000);
    const firstReconnect = connect(pair, guestId, resume, requestHeaders);
    expect(await left).toBe(guestId);
    const result = await firstReconnect;
    const retry = await connect(pair, guestId, resume, requestHeaders);
    expect([result.status, retry.status].sort()).toEqual([101, 403]);
    const resumed = result.webSocket ?? retry.webSocket;
    resumed?.accept();
    resumed?.close(1000);
    host.close(1000);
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

  it('preserves the final room quota charge across Durable Object eviction', async () => {
    const { pair, hostToken, guestToken } = await createPair();
    const binding = (env as unknown as Env).PRIVATE_RELAY_ROOM;
    const stub = binding.getByName(pair);
    await runInDurableObject(stub, async (_room, state) => {
      const record = await state.storage.get<Record<string, unknown>>('pair');
      await state.storage.put('pair', { ...record, totalFrames: TOTAL_FRAME_ROOM_LIMIT - 1 });
    });
    const host = (await connect(pair, hostId, hostToken)).webSocket!;
    const guest = (await connect(pair, guestId, guestToken)).webSocket!;
    host.accept();
    guest.binaryType = 'arraybuffer';
    guest.accept();

    const packet = new Uint8Array(24);
    packet[0] = 2;
    const frame = encodeRelayBinaryEnvelope(guestId, packet);
    const forwarded = nextMessage(guest, (data) => typeof data === 'string' ? undefined : data);
    host.send(frame);
    await forwarded;
    await evictDurableObject(stub);

    const closed = new Promise<number>((resolve) => {
      host.addEventListener('close', (event) => resolve(event.code));
    });
    const peerLeft = nextMessage(guest, (data) => {
      if (typeof data !== 'string') return;
      const msg = JSON.parse(data);
      return msg.type === 'peer-left' ? msg.peerId : undefined;
    });

    host.send(frame);

    expect(await closed).toBe(1008);
    expect(await peerLeft).toBe(hostId);
    await runInDurableObject(stub, async (_room, state) => {
      expect(await state.storage.get('pair')).toMatchObject({
        totalBytes: frame.byteLength, totalFrames: TOTAL_FRAME_ROOM_LIMIT,
      });
    });
    guest.close(1000);
  });

  it('persists the combined relay usage from both participants on disconnect', async () => {
    const requestHeaders = { ...headers, 'CF-Connecting-IP': '192.0.2.3' };
    const { pair, hostToken, guestToken } = await createPair(requestHeaders);
    const [hostResult, guestResult] = await Promise.all([
      connect(pair, hostId, hostToken, requestHeaders), connect(pair, guestId, guestToken, requestHeaders),
    ]);
    const host = hostResult.webSocket!;
    const guest = guestResult.webSocket!;
    for (const socket of [host, guest]) {
      socket.binaryType = 'arraybuffer';
      socket.accept();
    }

    const receivedByHost = nextMessage(host, (data) => typeof data === 'string' ? undefined : data);
    const receivedByGuest = nextMessage(guest, (data) => typeof data === 'string' ? undefined : data);
    const packet = new Uint8Array(24);
    packet[0] = 2;
    const outbound = encodeRelayBinaryEnvelope(guestId, packet);
    const inbound = encodeRelayBinaryEnvelope(hostId, packet);
    host.send(outbound);
    guest.send(inbound);
    await Promise.all([receivedByHost, receivedByGuest]);

    const left = nextMessage(host, (data) => {
      if (typeof data !== 'string') return;
      const message = JSON.parse(data);
      return message.type === 'peer-left' ? message.peerId : undefined;
    });
    guest.close(1000);
    expect(await left).toBe(guestId);
    const binding = (env as unknown as Env).PRIVATE_RELAY_ROOM;
    await runInDurableObject(binding.getByName(pair), async (_room, state) => {
      expect(await state.storage.get('pair')).toMatchObject({
        totalFrames: 2,
        totalBytes: outbound.byteLength + inbound.byteLength,
      });
    });
    host.close(1000);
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

  it('rejects resume credentials after the reconnect window expires or reconnect limit is reached', async () => {
    const requestHeaders = { ...headers, 'CF-Connecting-IP': '192.0.2.4' };
    const { pair, hostToken, guestToken } = await createPair(requestHeaders);
    const host = (await connect(pair, hostId, hostToken, requestHeaders)).webSocket!;
    const guest = (await connect(pair, guestId, guestToken, requestHeaders)).webSocket!;
    host.accept();
    const resumePromise = nextMessage(guest, (data) => {
      if (typeof data !== 'string') return;
      const msg = JSON.parse(data);
      return msg.type === 'welcome' ? String(msg.resumeToken) : undefined;
    });
    guest.accept();
    const resumeToken = await resumePromise;

    const left = nextMessage(host, (data) => {
      if (typeof data !== 'string') return;
      const msg = JSON.parse(data);
      return msg.type === 'peer-left' ? msg.peerId : undefined;
    });
    guest.close(1000);
    expect(await left).toBe(guestId);

    const binding = (env as unknown as Env).PRIVATE_RELAY_ROOM;
    const stub = binding.getByName(pair);
    await runInDurableObject(stub, async (_room, state) => {
      const record = await state.storage.get<Record<string, Record<string, unknown>>>('pair');
      await state.storage.put('pair', {
        ...record,
        guest: { ...record!.guest, disconnectedAt: Date.now() - 10 * 60_000 - 1_000 },
      });
    });
    expect((await connect(pair, 'g' + '04'.repeat(16), resumeToken, requestHeaders)).status).toBe(403);

    await runInDurableObject(stub, async (_room, state) => {
      const record = await state.storage.get<Record<string, Record<string, unknown>>>('pair');
      await state.storage.put('pair', {
        ...record,
        guest: { ...record!.guest, disconnectedAt: Date.now(), reconnectCount: 10 },
      });
    });
    expect((await connect(pair, 'g' + '05'.repeat(16), resumeToken, requestHeaders)).status).toBe(403);

    host.close(1000);
  });
});
