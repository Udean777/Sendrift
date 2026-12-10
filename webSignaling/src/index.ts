import { SignalingRoom } from './SignalingRoom';
import {
  type RoomMode,
  deriveLanRoomKey,
  isOriginAllowed,
  normalizeRoomCode,
} from './protocol';

export { SignalingRoom };

export interface Env {
  SIGNALING_ROOM: DurableObjectNamespace;
  ALLOWED_ORIGINS?: string;
}

function isLoopbackOrPrivateIp(ip: string): boolean {
  const normalized = ip.replace(/^::ffff:/i, '').trim();
  if (normalized === '127.0.0.1' || normalized === '::1' || normalized === 'localhost') {
    return true;
  }
  if (/^192\.168\.\d{1,3}\.\d{1,3}$/.test(normalized)) return true;
  if (/^10\.\d{1,3}\.\d{1,3}\.\d{1,3}$/.test(normalized)) return true;
  const match172 = /^172\.(\d{1,3})\.\d{1,3}\.\d{1,3}$/.exec(normalized);
  if (match172) {
    const second = Number(match172[1]);
    return second >= 16 && second <= 31;
  }
  return false;
}

function resolveClientIp(request: Request): string {
  const cfIp = request.headers.get('CF-Connecting-IP')?.trim();
  const forwarded = request.headers.get('X-Forwarded-For')?.split(',')[0]?.trim();
  const rawIp = cfIp || forwarded || '127.0.0.1';
  // In local `wrangler dev`, MacBook (`127.0.0.1`) and LAN phones (`192.168.x.y`)
  // have distinct private/loopback IPs; group them into one local LAN room.
  return isLoopbackOrPrivateIp(rawIp) ? 'local-dev-lan' : rawIp;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (request.method === 'GET' && url.pathname === '/health') {
      return Response.json({
        status: 'ok',
        service: 'sendrift-signaling',
      });
    }

    if (request.method === 'GET' && url.pathname === '/ws') {
      if (request.headers.get('Upgrade')?.toLowerCase() !== 'websocket') {
        return new Response('Upgrade required', { status: 426 });
      }

      const origin = request.headers.get('Origin');
      const isNativeClient =
        !origin && request.headers.get('X-Sendrift-Client') === 'native';
      if (!isNativeClient && !isOriginAllowed(origin, env.ALLOWED_ORIGINS ?? '')) {
        return new Response('Forbidden origin', { status: 403 });
      }

      const rawRoomParam = url.searchParams.get('room');
      let roomKey: string;
      let roomMode: RoomMode;

      if (rawRoomParam !== null && rawRoomParam.trim().length > 0) {
        const normalized = normalizeRoomCode(rawRoomParam);
        if (!normalized) {
          return new Response('Invalid room code (must be 6 alphanumeric characters)', {
            status: 400,
          });
        }
        roomMode = 'code';
        roomKey = `code:${normalized}`;
      } else {
        roomMode = 'lan';
        roomKey = await deriveLanRoomKey(resolveClientIp(request));
      }

      const stub = env.SIGNALING_ROOM.get(env.SIGNALING_ROOM.idFromName(roomKey));
      const headers = new Headers(request.headers);
      headers.set('X-Sendrift-Room-Id', roomKey);
      headers.set('X-Sendrift-Room-Mode', roomMode);

      return stub.fetch(new Request(request.url, { method: request.method, headers }));
    }

    return new Response('Not found', { status: 404 });
  },
} satisfies ExportedHandler<Env>;
