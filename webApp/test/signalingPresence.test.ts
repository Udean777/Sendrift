import { afterEach, expect, it, vi } from 'vitest';
import { SignalingClient } from '../src/lib/webrtc/signalingClient';

class TestSocket extends EventTarget {
  static current: TestSocket;
  onclose?: (event: CloseEvent) => void;
  onmessage?: (event: MessageEvent<string>) => void;
  close() {}

  constructor(readonly url: string) {
    super();
    TestSocket.current = this;
  }

  receive(message: object) {
    this.onmessage?.(new MessageEvent('message', { data: JSON.stringify(message) }));
  }
}

afterEach(() => vi.unstubAllGlobals());

it('filters its own peer and duplicate IDs while preserving peers with identical names', () => {
  vi.stubGlobal('WebSocket', TestSocket);
  vi.stubGlobal('window', {
    location: new URL('http://localhost:4321/app'),
    clearTimeout,
    clearInterval,
    setTimeout,
    setInterval,
  });
  vi.stubGlobal('navigator', { userAgent: 'iPhone Safari' });
  vi.stubGlobal('document', { cookie: 'sendrift-nearby-instance=' + 'cd'.repeat(16) });
  vi.stubGlobal('localStorage', {
    getItem: () => null,
    setItem: vi.fn(),
  });
  const onPeersChange = vi.fn();
  const onStatusChange = vi.fn();
  const options = {
    signalingUrl: 'ws://localhost:8787/ws',
    deviceName: 'Sendrift',
    deviceOs: 'WEB',
    onPeersChange,
    onWelcome: vi.fn(),
    onStatusChange,
    onSignal: vi.fn(),
    onError: vi.fn(),
  };
  const client = new SignalingClient(options);
  client.connect();
  try {
    const socket = TestSocket.current;
    expect(new URL(socket.url).searchParams.get('clientInstance')).toBe('cd'.repeat(16));
    socket.receive({ type: 'welcome', peerId: 'self', roomId: 'lan:test', roomMode: 'lan' });
    const peer = { name: 'Sendrift', os: 'WEB', transport: 'webrtc', joinedAtMs: 0 };
    const first = { ...peer, peerId: 'first' };
    const second = { ...peer, peerId: 'second' };
    const self = { ...peer, peerId: 'self' };
    socket.receive({ type: 'peers', peers: null });
    socket.receive({ type: 'peer-joined', peer: null });
    socket.receive({ type: 'signal', fromPeerId: 'first', payload: { kind: 'ice', candidate: 123 } });
    expect(onPeersChange).not.toHaveBeenCalled();
    expect(options.onSignal).not.toHaveBeenCalled();
    socket.receive({ type: 'peers', peers: [self, first, first, second] });
    expect(onPeersChange).toHaveBeenLastCalledWith([first, second]);
    socket.receive({ type: 'peer-joined', peer: self });
    expect(onPeersChange).toHaveBeenCalledTimes(1);
    socket.onclose?.(new CloseEvent('close', { code: 4001 }));
    expect(onStatusChange).toHaveBeenLastCalledWith('disconnected');
    expect(options.onError).toHaveBeenCalledWith(expect.stringContaining('another Sendrift window'));
  } finally {
    client.disconnect();
  }
});
