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

describe('isOriginAllowed', () => {
  const allowed = 'https://*.pages.dev,http://localhost:4321,https://sendrift.id';

  it('allows localhost, private LAN dev origins, wildcard pages.dev subdomains, and explicit origins', () => {
    expect(isOriginAllowed('http://localhost:4321', allowed)).toBe(true);
    expect(isOriginAllowed('http://127.0.0.1:8787', allowed)).toBe(true);
    expect(isOriginAllowed('http://192.168.1.163:4321', allowed)).toBe(true);
    expect(isOriginAllowed('http://10.0.0.5:4321', allowed)).toBe(true);
    expect(isOriginAllowed('https://sendrift.pages.dev', allowed)).toBe(true);
    expect(isOriginAllowed('https://abc123.sendrift.pages.dev', allowed)).toBe(true);
    expect(isOriginAllowed('https://sendrift.id', allowed)).toBe(true);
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

    const oversized = new Uint8Array(MAX_BINARY_RELAY_BYTES + 10);
    expect(decodeRelayBinaryEnvelope(oversized.buffer)).toBeNull();
  });
});
