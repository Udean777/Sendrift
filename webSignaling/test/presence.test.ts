import { afterEach, describe, expect, it, vi } from 'vitest';
import { SignalingRoom } from '../src/SignalingRoom';

vi.mock('cloudflare:workers', () => ({
  DurableObject: class {
    constructor(protected ctx: DurableObjectState, protected env: unknown) {}
  },
}));

function socket(peerId: string, lastSeenAtMs?: number) {
  let attachment: unknown = {
    peerId,
    name: 'Test peer',
    os: 'WEB',
    transport: 'webrtc',
    joinedAtMs: 0,
    roomId: 'lan:test',
    roomMode: 'lan',
    lastSeenAtMs,
  };
  return {
    readyState: WebSocket.OPEN,
    deserializeAttachment: () => attachment,
    serializeAttachment: (value: unknown) => { attachment = value; },
    close: vi.fn(),
    send: vi.fn(),
  };
}

function roomWith(...sockets: ReturnType<typeof socket>[]) {
  const setAlarm = vi.fn();
  const ctx = {
    getWebSockets: () => sockets,
    storage: { getAlarm: vi.fn().mockResolvedValue(null), setAlarm, kv: new Map() },
  };
  return {
    room: new SignalingRoom(ctx as unknown as DurableObjectState, {} as import('../src/index').Env),
    setAlarm,
  };
}

afterEach(() => vi.useRealTimers());

describe('peer presence', () => {
  it('removes a silent connection while retaining peers that still send heartbeats', async () => {
    vi.useFakeTimers();
    const quiet = socket('quiet', 1_000);
    const active = socket('active', 1_000);
    const { room, setAlarm } = roomWith(quiet, active);

    vi.setSystemTime(51_000);
    await room.webSocketMessage(active as unknown as WebSocket, '{"type":"ping"}');
    expect(active.send).toHaveBeenCalledWith('{"type":"pong"}');
    active.send.mockClear();

    vi.setSystemTime(76_000);
    await room.alarm();
    expect(quiet.close).toHaveBeenCalledWith(1000, 'Peer timed out');
    expect(active.send).toHaveBeenCalledWith('{"type":"peer-left","peerId":"quiet"}');
    expect(active.close).not.toHaveBeenCalled();
    expect(setAlarm).toHaveBeenLastCalledWith(126_000);
  });

  it('announces an explicit disconnect immediately and only once', async () => {
    const leaving = socket('leaving');
    const observer = socket('observer');
    const { room } = roomWith(leaving, observer);

    await room.webSocketClose(leaving as unknown as WebSocket);
    await room.webSocketError(leaving as unknown as WebSocket);

    expect(observer.send).toHaveBeenCalledExactlyOnceWith('{"type":"peer-left","peerId":"leaving"}');
  });

  it('schedules expiration for a pre-update socket on its next heartbeat', async () => {
    vi.useFakeTimers();
    vi.setSystemTime(20_000);
    const existing = socket('existing');
    const { room, setAlarm } = roomWith(existing);

    await room.webSocketMessage(existing as unknown as WebSocket, '{"type":"ping"}');

    expect(setAlarm).toHaveBeenCalledWith(95_000);
    expect(existing.close).not.toHaveBeenCalled();
  });
});
