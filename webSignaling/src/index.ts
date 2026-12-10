import { DiscoveryMetrics, type ConnectionOutcome } from './DiscoveryMetrics';
import { discoveryNetwork } from './discoveryIp';
import { SignalingRoom } from './SignalingRoom';
import {
  type RoomMode,
  deriveLanRoomKey,
  isOriginAllowed,
  normalizeRoomCode,
} from './protocol';

export { DiscoveryMetrics, SignalingRoom };

export interface Env {
  SIGNALING_ROOM: DurableObjectNamespace;
  ALLOWED_ORIGINS?: string;
  LOCAL_LAN?: string;
  DISCOVERY_METRICS: DurableObjectNamespace<DiscoveryMetrics>;
  DISCOVERY_METRICS_TOKEN?: string;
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
      const metrics = env.DISCOVERY_METRICS.getByName('connections');
      return Response.json(await metrics.counts(), { headers: { 'Cache-Control': 'no-store' } });
    }

    if (request.method === 'GET' && url.pathname === '/ws') {
      const network = discoveryNetwork(request.headers.get('CF-Connecting-IP'));
      const record = (outcome: ConnectionOutcome) => {
        const metrics = env.DISCOVERY_METRICS.getByName('connections');
        ctx.waitUntil(metrics.record(network.family, outcome).catch(() => undefined));
      };

      if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
        record('rejected');
        return new Response('Upgrade required', { status: 426 });
      }

      const origin = request.headers.get('Origin');
      const isNativeClient =
        !origin && request.headers.get('X-Sendrift-Client') === 'native';
      if (!isNativeClient && !isOriginAllowed(origin, env.ALLOWED_ORIGINS ?? '')) {
        record('rejected');
        return new Response('Forbidden origin', { status: 403 });
      }

      const rawRoomParam = url.searchParams.get('room');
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
      } catch {
        record('failed');
        return new Response('Discovery unavailable', { status: 503 });
      }
    }

    return new Response('Not found', { status: 404 });
  },
} satisfies ExportedHandler<Env>;
