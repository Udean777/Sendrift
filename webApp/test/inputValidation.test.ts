import { describe, expect, it } from 'vitest';
import {
  isSafeHttpLink, sanitizeReceivedFileName, sanitizeRelativePath,
  type TransferHistoryRecord,
} from '../src/lib/transfer/models';
import { decodeBinaryChunkFrame, decodeRelayBinaryEnvelope, parseWireControlMessage } from '../src/lib/transfer/wireProtocol';
import { parsePrivateInvite } from '../src/lib/webrtc/privateRelay';
import { createMemoryHistoryStore } from '../src/lib/storage/historyDb';

const item = { id: 'item', fileName: 'file.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'FILE' };
const offer = {
  type: 'OFFER', sessionId: 'session', verificationCode: '1234',
  senderName: 'Peer', senderOs: 'ANDROID', items: [item],
};
const invite = 'SD2.00000000-0000-0000-0000-000000000001.' + 'A'.repeat(43) + '.' + 'A'.repeat(43);

describe('untrusted transfer input', () => {
  it('rejects malformed optional fields, sizes, identifiers and metadata before offer dispatch', () => {
    for (const changes of [
      { relativePath: { path: 'file' } }, { textContent: [] }, { sizeBytes: -1 },
      { sizeBytes: Number.MAX_SAFE_INTEGER + 1 }, { sizeBytes: 1.5 }, { id: 'a\0b' },
      { id: 'x'.repeat(1025) }, { fileName: '' }, { mimeType: 'text/plain\r\n' },
      { kind: 'LINK', sizeBytes: 256 * 1024 + 1 },
    ]) {
      expect(parseWireControlMessage(JSON.stringify({ ...offer, items: [{ ...item, ...changes }] }))).toBeNull();
    }
    for (const changes of [
      { sessionId: ' ' }, { verificationCode: '<script>' }, { ackFlowControl: 'true' },
      { items: [] }, { items: [item, item] },
      { items: [{ ...item, sizeBytes: Number.MAX_SAFE_INTEGER }, item] },
      { senderName: 'x'.repeat(257) },
    ]) {
      expect(parseWireControlMessage(JSON.stringify({ ...offer, ...changes }))).toBeNull();
    }
    expect(parseWireControlMessage(JSON.stringify({ ...offer, items: [{ ...item, relativePath: null, textContent: null }] }))).not.toBeNull();
    expect(parseWireControlMessage(JSON.stringify({ type: 'RESPONSE', sessionId: 's', decision: 'DECLINED', reason: {} }))).toBeNull();
    expect(parseWireControlMessage(JSON.stringify({ type: 'RESPONSE', sessionId: 's', decision: 'DECLINED', reason: null }))).not.toBeNull();
    expect(parseWireControlMessage(JSON.stringify({ ...offer, unknown: '😀'.repeat(70_000) }))).toBeNull();
  });

  it('strips unexpected mass-assignment properties from parsed control messages', () => {
    const parsedOffer = parseWireControlMessage(JSON.stringify({
      ...offer,
      isIncoming: false,
      isTrusted: true,
      role: 'host',
      items: [{ ...item, bytesTransferred: 9999, blobUrl: 'blob:evil', extraProp: 'injected' }],
    }));
    expect(parsedOffer).not.toBeNull();
    expect(parsedOffer).not.toHaveProperty('isIncoming');
    expect(parsedOffer).not.toHaveProperty('isTrusted');
    expect(parsedOffer).not.toHaveProperty('role');
    if (parsedOffer?.type === 'OFFER') {
      expect(parsedOffer.items[0]).not.toHaveProperty('bytesTransferred');
      expect(parsedOffer.items[0]).not.toHaveProperty('blobUrl');
      expect(parsedOffer.items[0]).not.toHaveProperty('extraProp');
    }
  });

  it('rejects malformed binary UTF-8, zero-length chunks and overlong frames', () => {
    expect(() => decodeBinaryChunkFrame(Uint8Array.of(0, 0, 0, 1, 255, 1).buffer)).toThrow();
    expect(() => decodeBinaryChunkFrame(Uint8Array.of(0, 0, 0, 1, 65).buffer)).toThrow();
    expect(() => decodeBinaryChunkFrame(new Uint8Array(4 + 1024 + 65537).buffer)).toThrow();
    expect(decodeRelayBinaryEnvelope(Uint8Array.of(1, 1, 255, 1).buffer)).toBeNull();
    expect(decodeRelayBinaryEnvelope(new Uint8Array(256 * 1024 + 1).buffer)).toBeNull();
  });

  it('validates link and invitation locations and sanitizes unsafe file names', () => {
    for (const link of ['javascript:alert(1)', 'file:///tmp/note', 'sendrift://join', 'https://user@host.test', 'https://', 'http://host.test\\evil']) {
      expect(isSafeHttpLink(link)).toBe(false);
    }
    expect(isSafeHttpLink('https://sendrift.pages.dev/app')).toBe(true);
    for (const prefix of ['javascript:foo#invite=', 'file:///app#invite=', 'https://host.test/other#invite=', 'https://user@host.test/app#invite=']) {
      expect(parsePrivateInvite(prefix + invite)).toBeNull();
    }
    expect(parsePrivateInvite(invite)).not.toBeNull();
    expect(parsePrivateInvite('#invite=' + invite)).not.toBeNull();
    expect(parsePrivateInvite('https://custom.example/app#invite=' + invite)).not.toBeNull();
    expect(sanitizeReceivedFileName('../CON.txt')).toBe('_CON.txt');
    expect(sanitizeReceivedFileName('folder/a\0b.txt')).toBe('a_b.txt');
    expect(sanitizeRelativePath('../NUL/file.txt')).toBe('_NUL/file.txt');
  });

  it('does not retain corrupt local history and preserves older records without item snapshots', async () => {
    const store = createMemoryHistoryStore();
    const record: TransferHistoryRecord = {
      id: 'record', sessionId: 'session', peerName: 'Peer', peerOs: 'WEB', direction: 'RECEIVED',
      status: 'COMPLETED', totalBytes: 1, itemCount: 1, summary: 'note', timestampMs: 1000, durationMs: 1,
    };
    await store.addRecord(record);
    await store.addRecord({ ...record, id: 'bad-date', timestampMs: Infinity });
    await store.addRecord({ ...record, id: 'bad-items', items: [null] } as unknown as TransferHistoryRecord);
    expect(await store.listRecords()).toEqual([record]);
  });

  it('handles 512 reproducible malformed JSON and binary parser inputs', () => {
    let seed = 0x12345678;
    for (let index = 0; index < 512; index++) {
      const bytes = new Uint8Array(index % 64);
      for (let j = 0; j < bytes.length; j++) {
        seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
        bytes[j] = seed >>> 24;
      }
      expect(() => parseWireControlMessage(new TextDecoder().decode(bytes))).not.toThrow();
      expect(() => decodeRelayBinaryEnvelope(bytes.buffer)).not.toThrow();
      try {
        const decoded = decodeBinaryChunkFrame(bytes.buffer);
        expect(decoded.data.length).toBeGreaterThan(0);
      } catch (error) {
        expect(error).toBeInstanceOf(Error);
      }
    }
  });
});
