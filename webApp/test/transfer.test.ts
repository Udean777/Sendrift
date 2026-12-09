import { describe, expect, it } from 'vitest';
import { createMemoryHistoryStore } from '../src/lib/storage/historyDb';
import {
  createFileTransferItem,
  createTextTransferItem,
  detectTextTransferKind,
  formatBytes,
  formatSpeedMbps,
  generateRoomCode,
  generateVerificationCode,
} from '../src/lib/transfer/models';
import {
  decodeBinaryChunkFrame,
  decodeRelayBinaryEnvelope,
  encodeBinaryChunkFrame,
  encodeRelayBinaryEnvelope,
  parseWireControlMessage,
} from '../src/lib/transfer/wireProtocol';

describe('transfer models & formatters', () => {
  it('detects URLs vs plain text notes accurately', () => {
    expect(detectTextTransferKind('https://sendrift.pages.dev/app')).toBe('LINK');
    expect(detectTextTransferKind('http://localhost:4321/download')).toBe('LINK');
    expect(detectTextTransferKind('Meeting notes for tomorrow morning')).toBe('TEXT');
    expect(detectTextTransferKind('not-a-url')).toBe('TEXT');
  });

  it('creates text and file transfer items with expected metadata', () => {
    const linkItem = createTextTransferItem('item-1', 'https://sendrift.pages.dev/app');
    expect(linkItem.kind).toBe('LINK');
    expect(linkItem.fileName).toBe('Link (sendrift.pages.dev)');

    const noteItem = createTextTransferItem('item-2', 'Hello Sendrift\nSecond line');
    expect(noteItem.kind).toBe('TEXT');
    expect(noteItem.fileName).toBe('Note - Hello Sendrift');

    const imgFile = new File(['abc'], 'photo.png', { type: 'image/png' });
    const imgItem = createFileTransferItem('item-3', imgFile);
    expect(imgItem.kind).toBe('MEDIA');
    expect(imgItem.sizeBytes).toBe(3);

    const pdfFile = new File(['12345'], 'spec.pdf', { type: 'application/pdf' });
    const pdfItem = createFileTransferItem('item-4', pdfFile);
    expect(pdfItem.kind).toBe('FILE');
  });

  it('formats byte sizes and speeds cleanly', () => {
    expect(formatBytes(0)).toBe('0 B');
    expect(formatBytes(512)).toBe('512 B');
    expect(formatBytes(1536)).toBe('1.50 KB');
    expect(formatBytes(5 * 1024 * 1024)).toBe('5.00 MB');

    expect(formatSpeedMbps(0)).toBe('0.0 Mbps');
    expect(formatSpeedMbps(1_250_000)).toBe('10.0 Mbps');
  });

  it('generates valid 4-digit verification codes and 6-char room codes', () => {
    for (let i = 0; i < 20; i += 1) {
      expect(generateVerificationCode()).toMatch(/^\d{4}$/);
      expect(generateRoomCode()).toMatch(/^[A-Z0-9]{6}$/);
    }
  });
});

describe('wireProtocol binary and control framing', () => {
  it('round-trips binary chunk frames without losing bytes', () => {
    const payload = new Uint8Array([10, 20, 30, 40, 255, 0, 128]);
    const frame = encodeBinaryChunkFrame('item-abc-123', payload);
    const copy = frame.buffer.slice(frame.byteOffset, frame.byteOffset + frame.byteLength) as ArrayBuffer;
    const decoded = decodeBinaryChunkFrame(copy);

    expect(decoded.itemId).toBe('item-abc-123');
    expect(Array.from(decoded.data)).toEqual(Array.from(payload));
  });

  it('parses valid control frames and rejects malformed frames', () => {
    const parsed = parseWireControlMessage(
      JSON.stringify({
        type: 'RESPONSE',
        sessionId: 'sess-1',
        decision: 'ACCEPTED',
      }),
    );
    expect(parsed).toEqual({
      type: 'RESPONSE',
      sessionId: 'sess-1',
      decision: 'ACCEPTED',
    });

    expect(parseWireControlMessage('{bad')).toBeNull();
    expect(parseWireControlMessage(JSON.stringify({ type: 'RESPONSE', sessionId: 's', decision: 'NOPE' }))).toBeNull();
  });

  it('round-trips binary relay envelopes matching signaling and shared KMP', () => {
    const innerChunk = encodeBinaryChunkFrame('item-99', new Uint8Array([9, 8, 7, 6]));
    const envelope = encodeRelayBinaryEnvelope('peer-android-1', innerChunk);
    const buffer = envelope.buffer.slice(envelope.byteOffset, envelope.byteOffset + envelope.byteLength) as ArrayBuffer;
    const decoded = decodeRelayBinaryEnvelope(buffer);

    expect(decoded?.peerId).toBe('peer-android-1');
    const decodedChunk = decodeBinaryChunkFrame(decoded!.payload);
    expect(decodedChunk.itemId).toBe('item-99');
    expect(Array.from(decodedChunk.data)).toEqual([9, 8, 7, 6]);
  });
});

describe('historyDb store', () => {
  it('supports adding, listing newest-first, deleting, and clearing records', async () => {
    const store = createMemoryHistoryStore();

    await store.addRecord({
      id: 'rec-1',
      sessionId: 's-1',
      peerName: 'Pixel 9',
      peerOs: 'ANDROID',
      direction: 'RECEIVED',
      status: 'COMPLETED',
      totalBytes: 1024,
      itemCount: 1,
      summary: 'notes.txt',
      timestampMs: 1000,
      durationMs: 250,
    });

    await store.addRecord({
      id: 'rec-2',
      sessionId: 's-2',
      peerName: 'MacBook Pro',
      peerOs: 'MACOS',
      direction: 'SENT',
      status: 'COMPLETED',
      totalBytes: 2048,
      itemCount: 2,
      summary: 'archive.zip + 1 more',
      timestampMs: 2000,
      durationMs: 400,
    });

    const listed = await store.listRecords();
    expect(listed.map((r) => r.id)).toEqual(['rec-2', 'rec-1']);

    await store.deleteRecord('rec-2');
    expect((await store.listRecords()).map((r) => r.id)).toEqual(['rec-1']);

    await store.clearAll();
    expect(await store.listRecords()).toEqual([]);
  });
});
