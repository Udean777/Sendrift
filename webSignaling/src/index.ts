import { DiscoveryMetrics, type ConnectionOutcome } from './DiscoveryMetrics';
import { discoveryNetwork } from './discoveryIp';
import { SignalingRoom } from './SignalingRoom';
import { PrivateRelayRoom } from './PrivateRelayRoom';
import {
  type RoomMode,
  deriveLanRoomKey,
  isOriginAllowed,
  normalizeRoomCode,
} from './protocol';

export { DiscoveryMetrics, SignalingRoom, PrivateRelayRoom };

export interface Env {
  SIGNALING_ROOM: DurableObjectNamespace<SignalingRoom>;
  PRIVATE_RELAY_ROOM: DurableObjectNamespace<PrivateRelayRoom>;
  LEGACY_RELAY_ENABLED?: string;
  PRIVATE_RELAY_ENABLED?: string;
  ALLOWED_ORIGINS?: string;
  LOCAL_LAN?: string;
  DISCOVERY_METRICS: DurableObjectNamespace<DiscoveryMetrics>;
  DISCOVERY_METRICS_TOKEN?: string;
  WS_ADMISSION: RateLimit;
  PAIR_CREATION: RateLimit;
}

export default {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === 'GET' && url.pathname === '/health') {
      return Response.json({
        status: 'ok',
        service: 'sendrift-signaling',
      });
    }

    if (request.method === 'GET' && url.pathname === '/metrics/discovery' && env.DISCOVERY_METRICS_TOKEN) {
      const encoder = new TextEncoder();
      const expected = encoder.encode(`Bearer ${env.DISCOVERY_METRICS_TOKEN}`);
      const received = encoder.encode(request.headers.get('Authorization') ?? '');
      if (received.length !== expected.length || !crypto.subtle.timingSafeEqual(received, expected)) {
        return new Response('Unauthorized', { status: 401 });
      }
      const metrics = env.DISCOVERY_METRICS.getByName('connections-v2-sampled');
      return Response.json(await metrics.counts(), { headers: { 'Cache-Control': 'no-store', 'X-Sendrift-Sample-Rate': '0.1' } });
    }

    if (url.pathname === '/v2/pairs' || url.pathname === '/v2/ws') {
      if (env.PRIVATE_RELAY_ENABLED !== 'true' && env.LOCAL_LAN !== 'true') return new Response('Private rooms are not enabled', { status: 404 });
      const response = await handlePrivateRelay(request, env, url);
      if (Math.random() < 0.1) {
        const event = url.pathname === '/v2/pairs' ? 'private_invite' : 'private_upgrade';
        console.info(JSON.stringify({ event, status: response.status }));
      }
      return response;
    }

    if (request.method === 'GET' && url.pathname === '/ws') {
      const clientIp = request.headers.get('CF-Connecting-IP');
      const network = discoveryNetwork(clientIp);
      if (env.LOCAL_LAN !== 'true') {
        if (!clientIp || !(await env.WS_ADMISSION.limit({ key: clientIp })).success) {
          return new Response('Too many connection attempts', { status: 429, headers: { 'Retry-After': '10' } });
        }
      }
      const record = (outcome: ConnectionOutcome) => {
        if (Math.random() >= 0.1) return;
        console.info(JSON.stringify({
          event: 'discovery_upgrade',
          family: network.family,
          mode: url.searchParams.has('room') ? 'code' : 'automatic',
          relayEnabled: env.LEGACY_RELAY_ENABLED !== 'false',
          outcome,
        }));
        if (!env.DISCOVERY_METRICS_TOKEN) return;
        const metrics = env.DISCOVERY_METRICS.getByName('connections-v2-sampled');
        ctx.waitUntil(metrics.record(network.family, outcome).catch(() => undefined));
      };

      if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
        record('rejected');
        return new Response('Upgrade required', { status: 426 });
      }

      const origin = request.headers.get('Origin');
      // Native clients cannot send an Origin header. This marker only restores compatibility with
      // them; it is not authentication and must never gate authorization or quota decisions.
      const isNativeClient =
        !origin && request.headers.get('X-Sendrift-Client') === 'native';
      if (!isNativeClient && !isOriginAllowed(origin, env.ALLOWED_ORIGINS ?? '', env.LOCAL_LAN === 'true')) {
        record('rejected');
        return new Response('Forbidden origin', { status: 403 });
      }

      const rawRoomParam = url.searchParams.get('room');
      if (env.LEGACY_RELAY_ENABLED === 'false' && rawRoomParam) {
        return new Response('Update Sendrift to use private room invitations', { status: 410 });
      }
      let roomKey: string;
      let roomMode: RoomMode;

      if (rawRoomParam !== null && rawRoomParam.trim().length > 0) {
        const normalized = normalizeRoomCode(rawRoomParam);
        if (!normalized) {
          record('rejected');
          return new Response('Invalid room code (must be 6 alphanumeric characters)', {
            status: 400,
          });
        }
        roomMode = 'code';
        roomKey = `code:${normalized}`;
      } else {
        roomMode = 'lan';
        const networkKey = env.LOCAL_LAN === 'true' ? 'local-dev-lan' : network.key;
        if (!networkKey) {
          record('rejected');
          return new Response('Client network unavailable', { status: 400 });
        }
        roomKey = await deriveLanRoomKey(networkKey);
      }

      try {
        const stub = env.SIGNALING_ROOM.get(env.SIGNALING_ROOM.idFromName(roomKey));
        const headers = new Headers(request.headers);
        headers.set('X-Sendrift-Room-Id', roomKey);
        headers.set('X-Sendrift-Room-Mode', roomMode);
        const response = await stub.fetch(new Request(request.url, { method: request.method, headers }));
        record(response.status === 101 ? 'connected' : 'failed');
        return response;
      } catch (err) {
        record('failed');
        console.error(JSON.stringify({
          event: 'discovery_room_error',
          error: err instanceof Error ? err.message : 'unknown',
        }));
        return new Response('Discovery unavailable', { status: 503 });
      }
    }

    return new Response('Not found', { status: 404 });
  },
} satisfies ExportedHandler<Env>;

async function handlePrivateRelay(request: Request, env: Env, url: URL): Promise<Response> {
  const origin = request.headers.get('Origin');
  // Same compatibility marker as the discovery upgrade: not authentication.
  const native = !origin && request.headers.get('X-Sendrift-Client') === 'native';
  if (!native && !isOriginAllowed(origin, env.ALLOWED_ORIGINS ?? '', env.LOCAL_LAN === 'true')) {
    return new Response('Forbidden origin', { status: 403 });
  }
  const corsHeaders = (extra?: Record<string, string>): Headers => {
    const headers = new Headers(extra);
    if (origin && url.pathname === '/v2/pairs') {
      headers.set('Vary', 'Origin');
      headers.set('Access-Control-Allow-Origin', origin);
    }
    return headers;
  };
  if (request.method === 'OPTIONS' && url.pathname === '/v2/pairs') {
    return new Response(null, {
      status: 204,
      headers: corsHeaders({
        'Access-Control-Allow-Methods': 'POST, OPTIONS',
        'Access-Control-Max-Age': '86400',
      }),
    });
  }
  const ip = request.headers.get('CF-Connecting-IP');
  if (env.LOCAL_LAN !== 'true' && (!ip || !(await env.WS_ADMISSION.limit({ key: ip })).success)) {
    return new Response('Too many connection attempts', { status: 429, headers: corsHeaders({ 'Retry-After': '10' }) });
  }
  if (request.method === 'POST' && url.pathname === '/v2/pairs') {
    if (await hasNonEmptyBody(request)) {
      return new Response('Invalid request', { status: 400, headers: corsHeaders() });
    }
    // Pair creation churns a Durable Object per request, so it needs a tighter budget than upgrades.
    if (env.LOCAL_LAN !== 'true' && (!ip || !(await env.PAIR_CREATION.limit({ key: ip })).success)) {
      return new Response('Too many room creations', { status: 429, headers: corsHeaders({ 'Retry-After': '60' }) });
    }
    const pair = crypto.randomUUID();
    const stub = env.PRIVATE_RELAY_ROOM.getByName(pair);
    try {
      const tokens = await stub.initializePair();
      if (!tokens) {
        console.error(JSON.stringify({ event: 'private_pair_create_failed', status: 409 }));
        return new Response('Unable to create private room', { status: 503, headers: corsHeaders() });
      }
      return Response.json({ pair, ...tokens }, { headers: corsHeaders({ 'Cache-Control': 'no-store' }) });
    } catch (err) {
      console.error(JSON.stringify({
        event: 'private_pair_create_error',
        error: err instanceof Error ? err.message : 'unknown',
      }));
      return new Response('Unable to create private room', { status: 503, headers: corsHeaders() });
    }
  }
  if (request.method !== 'GET' || url.pathname !== '/v2/ws') return new Response('Not found', { status: 404 });
  const pair = url.searchParams.get('pair');
  if (!pair || !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(pair)) {
    return new Response('Invalid private room', { status: 400 });
  }
  try {
    return await env.PRIVATE_RELAY_ROOM.getByName(pair).fetch(request);
  } catch (err) {
    console.error(JSON.stringify({
      event: 'private_relay_ws_error',
      error: err instanceof Error ? err.message : 'unknown',
    }));
    return new Response('Private relay unavailable', { status: 503 });
  }
}

async function hasNonEmptyBody(request: Request): Promise<boolean> {
  const contentLength = Number(request.headers.get('Content-Length') ?? '0');
  if (Number.isFinite(contentLength) && contentLength > 0) return true;
  if (request.body === null) return false;
  const reader = request.body.getReader();
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) return false;
      if (value && value.byteLength > 0) {
        await reader.cancel();
        return true;
      }
    }
  } finally {
    reader.releaseLock();
  }
}
