import { discoveryNetwork } from '../src/discoveryIp';
import { describe, expect, it } from 'vitest';
import {
  MAX_BINARY_RELAY_BYTES,
  MAX_DISPLAY_NAME_LENGTH,
  MAX_SIGNAL_PAYLOAD_BYTES,
  decodeRelayBinaryEnvelope,
  deriveLanRoomKey,
  encodeRelayBinaryEnvelope,
  isOriginAllowed,
  normalizeRoomCode,
  parseClientMessage,
  sanitizeDisplayName,
  sanitizeTransport,
} from '../src/protocol';

describe('normalizeRoomCode', () => {
  it('normalizes valid 6-character alphanumeric codes', () => {
    expect(normalizeRoomCode(' ab12cd ')).toBe('AB12CD');
    expect(normalizeRoomCode('9XYZ01')).toBe('9XYZ01');
  });

  it('rejects invalid room codes', () => {
    expect(normalizeRoomCode(null)).toBeNull();
    expect(normalizeRoomCode('')).toBeNull();
    expect(normalizeRoomCode('ABC12')).toBeNull();
    expect(normalizeRoomCode('ABC1234')).toBeNull();
    expect(normalizeRoomCode('AB_123')).toBeNull();
  });
});

describe('sanitizeDisplayName', () => {
  it('strips control characters, collapses spaces, and caps length', () => {
    expect(sanitizeDisplayName('  My\u0007   MacBook  ')).toBe('My MacBook');
    expect(sanitizeDisplayName('   ')).toBe('Web Device');
    expect(sanitizeDisplayName('A'.repeat(80))).toHaveLength(MAX_DISPLAY_NAME_LENGTH);
  });
});

describe('deriveLanRoomKey', () => {
  it('produces deterministic daily-salted keys without exposing the raw IP', async () => {
    const key1 = await deriveLanRoomKey('203.0.113.10', '2026-12-09');
    const key2 = await deriveLanRoomKey('203.0.113.10', '2026-12-09');
    const keyNextDay = await deriveLanRoomKey('203.0.113.10', '2026-12-10');
    const keyOtherIp = await deriveLanRoomKey('203.0.113.11', '2026-12-09');

    expect(key1).toBe(key2);
    expect(key1).toMatch(/^lan:[a-f0-9]{24}$/);
    expect(key1).not.toContain('203.0.113.10');
    expect(key1).not.toBe(keyNextDay);
    expect(key1).not.toBe(keyOtherIp);
  });
});

describe('discovery networks', () => {
  it('groups equivalent IPv6 addresses and temporary addresses within a /64', async () => {
    const room = async (ip: string) => deriveLanRoomKey(discoveryNetwork(ip).key!, '2026-12-09');
    expect(await room('2001:0DB8:0012:ab00:0000:0000:0000:1'))
      .toBe(await room('2001:db8:12:ab00:88fa::24'));
    expect(await room('2001:db8:12:ab01::1'))
      .not.toBe(await room('2001:db8:12:ab00::1'));
  });

  it('preserves the existing room ID for IPv4 and mapped IPv4', async () => {
    const legacyKey = await deriveLanRoomKey('203.0.113.10', '2026-12-09');
    for (const address of ['203.0.113.10', '::ffff:203.0.113.10', '0:0:0:0:0:FFFF:cb00:710a']) {
      const network = discoveryNetwork(address);
      expect(network.family).toBe('ipv4');
      expect(await deriveLanRoomKey(network.key!, '2026-12-09')).toBe(legacyKey);
    }
  });

  it('rejects missing and malformed addresses', () => {
    for (const address of [null, '203.0.113.256', '2001:::1', 'not-an-ip', '2001:db8::1/64']) {
      expect(discoveryNetwork(address)).toEqual({ family: 'unknown', key: null });
    }
  });
});

describe('isOriginAllowed', () => {
  const allowed = 'https://sendrift.pages.dev,https://sendrift.id';

  it('allows only configured production origins', () => {
    expect(isOriginAllowed('https://sendrift.pages.dev', allowed)).toBe(true);
    expect(isOriginAllowed('https://sendrift.id', allowed)).toBe(true);
    expect(isOriginAllowed('https://abc123.sendrift.pages.dev', allowed)).toBe(false);
    expect(isOriginAllowed('https://unrelated.pages.dev', 'https://*.pages.dev')).toBe(false);
    expect(isOriginAllowed('http://localhost:4321', allowed)).toBe(false);
    expect(isOriginAllowed('http://192.168.1.163:4321', allowed)).toBe(false);
  });

  it('permits private network origins explicitly in local development', () => {
    expect(isOriginAllowed('http://localhost:4321', allowed, true)).toBe(true);
    expect(isOriginAllowed('http://192.168.1.163:4321', allowed, true)).toBe(true);
  });

  it('rejects missing or unauthorized origins', () => {
    expect(isOriginAllowed(null, allowed)).toBe(false);
    expect(isOriginAllowed('not-a-url', allowed)).toBe(false);
    expect(isOriginAllowed('https://evil.example', allowed)).toBe(false);
    expect(isOriginAllowed('http://sendrift.pages.dev', allowed)).toBe(false);
  });
});

describe('parseClientMessage', () => {
  it('accepts valid join, rename, signal, and ping messages', () => {
    expect(parseClientMessage(JSON.stringify({ type: 'ping' }))).toEqual({
      ok: true,
      message: { type: 'ping' },
    });

    expect(
      parseClientMessage(JSON.stringify({ type: 'join', name: 'Pixel 9', os: 'android' })),
    ).toEqual({
      ok: true,
      message: { type: 'join', name: 'Pixel 9', os: 'ANDROID' },
    });

    expect(parseClientMessage(JSON.stringify({ type: 'rename', name: '  Work Laptop  ' }))).toEqual({
      ok: true,
      message: { type: 'rename', name: 'Work Laptop' },
    });

    expect(
      parseClientMessage(
        JSON.stringify({
          type: 'signal',
          targetPeerId: 'peer-2',
          payload: { kind: 'offer', sdp: 'v=0...' },
        }),
      ),
    ).toEqual({
      ok: true,
      message: {
        type: 'signal',
        targetPeerId: 'peer-2',
        payload: { kind: 'offer', sdp: 'v=0...' },
      },
    });
  });

  it('rejects oversized, malformed, or invalid messages', () => {
    const oversized = JSON.stringify({
      type: 'signal',
      targetPeerId: 'peer-2',
      payload: { kind: 'offer', sdp: 'x'.repeat(MAX_SIGNAL_PAYLOAD_BYTES + 100) },
    });
    expect(parseClientMessage(oversized).ok).toBe(false);
    expect(parseClientMessage('{bad json').ok).toBe(false);
    expect(parseClientMessage(JSON.stringify({ type: 'unknown' })).ok).toBe(false);
    expect(parseClientMessage(JSON.stringify({ type: 'rename', name: '   ' })).ok).toBe(false);
    expect(
      parseClientMessage(
        JSON.stringify({
          type: 'signal',
          targetPeerId: '',
          payload: { kind: 'offer', sdp: 'v=0' },
        }),
      ).ok,
    ).toBe(false);
  });

  it('parses relay-control messages and binary relay envelopes cleanly', () => {
    expect(sanitizeTransport('relay')).toBe('relay');
    expect(sanitizeTransport('unknown')).toBe('webrtc');

    const relayMsg = parseClientMessage(
      JSON.stringify({
        type: 'relay-control',
        targetPeerId: 'peer-native-1',
        payload: { type: 'OFFER', sessionId: 's-1' },
      }),
    );
    expect(relayMsg).toEqual({
      ok: true,
      message: {
        type: 'relay-control',
        targetPeerId: 'peer-native-1',
        payload: { type: 'OFFER', sessionId: 's-1' },
      },
    });

    const chunk = new Uint8Array([1, 2, 3, 4, 255]);
    const encoded = encodeRelayBinaryEnvelope('peer-web-9', chunk);
    const buffer = encoded.buffer.slice(encoded.byteOffset, encoded.byteOffset + encoded.byteLength) as ArrayBuffer;
    const decoded = decodeRelayBinaryEnvelope(buffer);
    expect(decoded?.peerId).toBe('peer-web-9');
    expect(Array.from(decoded?.payload ?? [])).toEqual(Array.from(chunk));

    const chunk64k = new Uint8Array(65_536);
    chunk64k[0] = 7;
    chunk64k[chunk64k.length - 1] = 99;
    const encoded64k = encodeRelayBinaryEnvelope('peer-android-64k', chunk64k);
    const buffer64k = encoded64k.buffer.slice(
      encoded64k.byteOffset,
      encoded64k.byteOffset + encoded64k.byteLength,
    ) as ArrayBuffer;
    const decoded64k = decodeRelayBinaryEnvelope(buffer64k);
    expect(decoded64k?.peerId).toBe('peer-android-64k');
    expect(decoded64k?.payload.byteLength).toBe(65_536);
    expect(decoded64k?.payload[0]).toBe(7);
    expect(decoded64k?.payload[65_535]).toBe(99);

    const oversized = new Uint8Array(MAX_BINARY_RELAY_BYTES + 10);
    expect(decodeRelayBinaryEnvelope(oversized.buffer)).toBeNull();
  });
});

describe('malformed signaling input', () => {
  it('rejects invalid ICE candidates, control arrays and malformed peer identifiers', () => {
    for (const candidate of [1, [], { candidate: 1 }, { candidate: 'ice', sdpMLineIndex: -1 }, { candidate: 'ice', sdpMid: {} }]) {
      expect(parseClientMessage(JSON.stringify({ type: 'signal', targetPeerId: 'peer', payload: { kind: 'ice', candidate } })).ok).toBe(false);
    }
    expect(parseClientMessage(JSON.stringify({ type: 'signal', targetPeerId: 'peer', payload: { kind: 'ice', candidate: null } })).ok).toBe(true);
    expect(parseClientMessage(JSON.stringify({ type: 'relay-control', targetPeerId: 'peer', payload: [] })).ok).toBe(false);
    expect(parseClientMessage(JSON.stringify({ type: 'relay-control', targetPeerId: 'a\0b', payload: {} })).ok).toBe(false);
    expect(decodeRelayBinaryEnvelope(Uint8Array.of(1, 1, 255, 1).buffer)).toBeNull();
  });

  it('handles 512 deterministic malformed parser inputs without crashing', () => {
    let seed = 0x12345678;
    for (let index = 0; index < 512; index++) {
      const bytes = new Uint8Array(index % 64);
      for (let j = 0; j < bytes.length; j++) {
        seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
        bytes[j] = seed >>> 24;
      }
      expect(() => parseClientMessage(new TextDecoder().decode(bytes))).not.toThrow();
      expect(() => decodeRelayBinaryEnvelope(bytes.buffer)).not.toThrow();
    }
  });
});
