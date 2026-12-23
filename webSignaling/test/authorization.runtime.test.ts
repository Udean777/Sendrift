import { env } from 'cloudflare:workers';
import { createExecutionContext } from 'cloudflare:test';
import { describe, expect, it } from 'vitest';
import worker, { type Env } from '../src/index';

const service = 'https://signaling.example';
const nativeHeaders = {
  'X-Sendrift-Client': 'native',
  'CF-Connecting-IP': '192.0.2.93',
};
const metricsToken = 'local-test-metrics-credential';
const hostId = 'h' + '01'.repeat(16);
const guestId = 'g' + '02'.repeat(16);

function request(path: string, init: RequestInit = {}, metricsEnabled = true) {
  return worker.fetch(
    new Request(service + path, init),
    { ...env, DISCOVERY_METRICS_TOKEN: metricsEnabled ? metricsToken : undefined } as unknown as Env,
    createExecutionContext(),
  );
}

describe('vertical authorization', () => {
  it('does not expose internal Durable Object operations over HTTP', async () => {
    for (const path of ['/initializePair', '/record', '/counts', '/alarm', '/webSocketMessage']) {
      for (const method of ['GET', 'POST']) {
        expect((await request(path, { method, headers: nativeHeaders })).status).toBe(404);
      }
    }
  });

  it('requires the metrics bearer even with a forged native marker', async () => {
    for (const authorization of ['', 'Bearer wrong', 'Bearer ' + metricsToken.slice(1)]) {
      const response = await request('/metrics/discovery', {
        headers: { ...nativeHeaders, Authorization: authorization },
      });
      expect(response.status).toBe(401);
    }
    const authorized = await request('/metrics/discovery', {
      headers: { Authorization: 'Bearer ' + metricsToken },
    });
    expect(authorized.status).toBe(200);
    expect(authorized.headers.get('Cache-Control')).toBe('no-store');
    expect(Array.isArray(await authorized.json())).toBe(true);
    expect((await request('/metrics/discovery', {}, false)).status).toBe(404);
  });

  it('applies the pair creation limit equally to native-marker requests', async () => {
    const headers = { ...nativeHeaders, 'CF-Connecting-IP': '198.51.100.93' };
    for (let attempt = 0; attempt < 6; attempt += 1) {
      const response = await request('/v2/pairs', { method: 'POST', headers });
      expect(response.status).toBe(attempt < 5 ? 200 : 429);
    }
  });

  it('does not grant a native marker authority to bypass origin, legacy cutover or role credentials', async () => {
    const rejectedOrigin = await request('/v2/pairs', {
      method: 'POST',
      headers: { ...nativeHeaders, Origin: 'https://unrelated.example' },
    });
    expect(rejectedOrigin.status).toBe(403);
    expect((await request('/ws?room=ABC123', {
      headers: { ...nativeHeaders, Upgrade: 'websocket' },
    })).status).toBe(410);

    const created = await request('/v2/pairs', { method: 'POST', headers: nativeHeaders });
    expect(created.status).toBe(200);
    const { pair, hostToken, guestToken } = await created.json<{
      pair: string; hostToken: string; guestToken: string;
    }>();
    const connect = (connection: string, token?: string) => request(
      '/v2/ws?pair=' + pair + '&connection=' + connection,
      {
        headers: {
          ...nativeHeaders,
          Upgrade: 'websocket',
          ...(token ? { 'Sec-WebSocket-Protocol': 'sendrift.v2, ' + token } : {}),
        },
      },
    );

    expect((await connect(hostId)).status).toBe(403);
    expect((await connect(hostId, guestToken)).status).toBe(403);
    expect((await connect(guestId, hostToken)).status).toBe(403);
    for (const [id, token] of [[hostId, hostToken], [guestId, guestToken]]) {
      const response = await connect(id, token);
      expect(response.status).toBe(101);
      response.webSocket?.accept();
      response.webSocket?.close(1000);
    }
  });
});
