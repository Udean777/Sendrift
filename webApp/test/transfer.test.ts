import { describe, expect, it } from 'vitest';
import { createMemoryHistoryStore } from '../src/lib/storage/historyDb';
import {
  RELAY_CHUNK_SIZE_BYTES,
  type TransferState,
  type WebPeerDevice,
  createFileTransferItem,
  createTextTransferItem,
  detectTextTransferKind,
  formatBytes,
  formatSpeedMbps,
  generateRoomCode,
  generateVerificationCode,
  getLiveTransferMetrics,
  isTransferBusy,
  normalizeRoomCode,
} from '../src/lib/transfer/models';
import {
  type WireControlMessage,
  decodeBinaryChunkFrame,
  decodeRelayBinaryEnvelope,
  encodeBinaryChunkFrame,
  encodeRelayBinaryEnvelope,
  parseWireControlMessage,
} from '../src/lib/transfer/wireProtocol';
import { PeerTransferEngine } from '../src/lib/webrtc/peerTransferEngine';
import { ProgressReporter } from '../src/lib/webrtc/progressReporter';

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

    const ackMsg = parseWireControlMessage(
      JSON.stringify({
        type: 'PROGRESS_ACK',
        sessionId: 'sess-1',
        itemId: 'item-1',
        bytesReceived: 524_288,
      }),
    );
    expect(ackMsg).toEqual({
      type: 'PROGRESS_ACK',
      sessionId: 'sess-1',
      itemId: 'item-1',
      bytesReceived: 524_288,
    });
    expect(
      parseWireControlMessage(
        JSON.stringify({ type: 'PROGRESS_ACK', sessionId: 'sess-1', itemId: 'item-1', bytesReceived: -1 }),
      ),
    ).toBeNull();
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

  it('round-trips 64 KB relay chunks without data loss', () => {
    const payload = new Uint8Array(RELAY_CHUNK_SIZE_BYTES);
    for (let i = 0; i < payload.length; i += 1) {
      payload[i] = i & 0xff;
    }
    const innerChunk = encodeBinaryChunkFrame('item-large-64k', payload);
    const envelope = encodeRelayBinaryEnvelope('peer-android-64k', innerChunk);
    const buffer = envelope.buffer.slice(envelope.byteOffset, envelope.byteOffset + envelope.byteLength) as ArrayBuffer;
    const decoded = decodeRelayBinaryEnvelope(buffer);

    expect(decoded?.peerId).toBe('peer-android-64k');
    const decodedChunk = decodeBinaryChunkFrame(decoded!.payload);
    expect(decodedChunk.itemId).toBe('item-large-64k');
    expect(decodedChunk.data.byteLength).toBe(RELAY_CHUNK_SIZE_BYTES);
    expect(decodedChunk.data[0]).toBe(0);
    expect(decodedChunk.data[RELAY_CHUNK_SIZE_BYTES - 1]).toBe((RELAY_CHUNK_SIZE_BYTES - 1) & 0xff);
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

describe('PeerTransferEngine relay flow control', () => {
  it('paces relay sends to the 2 MB sliding window, tracks confirmed progress, and completes only on SESSION_ACK', async () => {
    const sentControls: WireControlMessage[] = [];
    const sentChunks: Uint8Array[] = [];
    const states: TransferState[] = [];
    const peer: WebPeerDevice = {
      peerId: 'android-peer-1',
      name: 'Pixel 9',
      os: 'ANDROID',
      transport: 'relay',
      joinedAtMs: 1_000,
    };

    const engine = new PeerTransferEngine({
      getLocalIdentity: () => ({ name: 'Chrome Web', os: 'WEB' }),
      sendSignal: () => undefined,
      sendRelayControl: (_target, payload) => {
        sentControls.push(payload as WireControlMessage);
        return true;
      },
      sendRelayBinary: (_target, chunkFrame) => {
        sentChunks.push(chunkFrame);
        return true;
      },
      getRelayBufferedAmount: () => 0,
      historyStore: createMemoryHistoryStore(),
      onStateChange: (next) => states.push(next),
      onToast: () => undefined,
      onHistoryUpdated: () => undefined,
    });

    const totalSize = 3 * 1024 * 1024; // 3 MB (> 2 MB sliding window)
    const file = new File([new Uint8Array(totalSize)], 'big-video.bin', {
      type: 'application/octet-stream',
    });
    const item = createFileTransferItem('item-big', file);
    engine.prepareSend(peer, [item]);

    const sendPromise = engine.confirmSend();
    await new Promise((resolve) => setTimeout(resolve, 10));

    const offer = sentControls.find((m) => m.type === 'OFFER');
    expect(offer?.type).toBe('OFFER');
    if (offer?.type === 'OFFER') {
      expect(offer.ackFlowControl).toBe(true);
      engine.handleRelayControl(
        peer.peerId,
        {
          type: 'RESPONSE',
          sessionId: offer.sessionId,
          decision: 'ACCEPTED',
          ackFlowControl: true,
        },
        () => peer,
      );
    }

    // Wait for sender to fill the 2 MB window (32 chunks of 64 KB) and pause.
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(sentChunks.length).toBe(32);
    expect(sentControls.some((m) => m.type === 'FILE_END')).toBe(false);
    expect(engine.getState().kind).toBe('Transferring');

    // Progress must remain at 0 until PROGRESS_ACK arrives from receiver.
    const stateBeforeAck = engine.getState();
    expect(stateBeforeAck.kind).toBe('Transferring');
    if (stateBeforeAck.kind === 'Transferring') {
      expect(stateBeforeAck.session.items[0].bytesTransferred).toBe(0);
    }

    // Receiver acknowledges 2 MB -> sender sends remaining 1 MB + FILE_END, but does NOT complete yet.
    const sessionId = offer!.sessionId;
    engine.handleRelayControl(
      peer.peerId,
      {
        type: 'PROGRESS_ACK',
        sessionId,
        itemId: item.id,
        bytesReceived: 2 * 1024 * 1024,
      },
      () => peer,
    );

    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(sentChunks.length).toBe(48); // 3 MB / 64 KB
    expect(sentControls.some((m) => m.type === 'FILE_END')).toBe(true);
    const stateAfterAck = engine.getState();
    expect(stateAfterAck.kind).toBe('Transferring');
    if (stateAfterAck.kind === 'Transferring') {
      expect(stateAfterAck.session.items[0].bytesTransferred).toBe(2 * 1024 * 1024);
    }

    // Only once receiver sends SESSION_ACK does the Web sender transition to Completed.
    engine.handleRelayControl(
      peer.peerId,
      {
        type: 'SESSION_ACK',
        sessionId,
      },
      () => peer,
    );

    await sendPromise;
    expect(engine.getState().kind).toBe('Completed');
    engine.destroy();
  });

  it('normalizes room codes, evaluates busy/metrics helpers, and throttles progress snapshots', () => {
    expect(normalizeRoomCode(' ab12cd ')).toBe('AB12CD');
    expect(normalizeRoomCode('short')).toBeNull();
    expect(normalizeRoomCode('BAD!99')).toBeNull();
    expect(normalizeRoomCode(null)).toBeNull();

    expect(isTransferBusy({ kind: 'Idle' })).toBe(false);
    expect(isTransferBusy({ kind: 'Error', message: 'fail', retryable: true })).toBe(false);

    const peer: WebPeerDevice = {
      peerId: 'p1',
      name: 'Phone',
      os: 'ANDROID',
      joinedAtMs: 0,
    };
    const transferring: TransferState = {
      kind: 'Transferring',
      session: {
        sessionId: 's1',
        peer,
        isIncoming: true,
        items: [
          {
            id: 'i1',
            fileName: 'a.bin',
            mimeType: 'application/octet-stream',
            sizeBytes: 200,
            bytesTransferred: 50,
            kind: 'FILE',
          },
        ],
      },
      throughputBytesPerSecond: 1000,
    };
    expect(isTransferBusy(transferring)).toBe(true);
    expect(getLiveTransferMetrics(transferring)).toEqual({ isIncoming: true, label: '25%' });
    expect(getLiveTransferMetrics({ kind: 'Idle' })).toBeNull();

    const reporter = new ProgressReporter(100);
    reporter.reset(1000);
    expect(reporter.maybeReport(1000, false, 1050)).not.toBeNull();
    expect(reporter.maybeReport(2000, false, 1100)).toBeNull();
    expect(reporter.maybeReport(3000, true, 1120)).not.toBeNull();
    expect(reporter.maybeReport(4000, false, 1250)?.throughputBytesPerSecond).toBeGreaterThan(0);
  });
});

describe('transfer cancellation lifecycle', () => {
  it('keeps the next relay session active while cancelled history is saved', async () => {
    let finishSave = () => {};
    const saved = new Promise<void>((resolve) => { finishSave = resolve; });
    const engine = new PeerTransferEngine({
      getLocalIdentity: () => ({ name: 'Sender', os: 'WEB' }),
      sendSignal: () => {},
      sendRelayControl: () => true,
      sendRelayBinary: () => true,
      getRelayBufferedAmount: () => 0,
      historyStore: { ...createMemoryHistoryStore(), addRecord: () => saved },
      onStateChange: () => {},
      onToast: () => {},
      onHistoryUpdated: () => {},
    });
    const peer: WebPeerDevice = {
      peerId: 'receiver', name: 'Receiver', os: 'WEB', transport: 'relay', joinedAtMs: 0,
    };
    try {
      engine.prepareSend(peer, [createTextTransferItem('first', 'first')]);
      const first = engine.confirmSend();
      const cancellation = engine.cancelActive();
      expect(engine.getState().kind).toBe('Idle');
      engine.prepareSend(peer, [createTextTransferItem('second', 'second')]);
      const second = engine.confirmSend();
      const nextState = engine.getState();
      finishSave();
      await Promise.all([first, cancellation]);
      expect(engine.getState()).toBe(nextState);
      expect(nextState.kind).toBe('WaitingForPeerApproval');
      engine.destroy();
      await second;
    } finally {
      finishSave();
      engine.destroy();
    }
  });
});
