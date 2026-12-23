import { describe, expect, it, vi } from 'vitest';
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

describe('incoming approval concurrency', () => {
  it.each(['decline', 'deadline'] as const)('publishes one decision when acceptance overlaps %s', async (competingEvent) => {
    const sent: unknown[] = [];
    const history = createMemoryHistoryStore();
    const sender: WebPeerDevice = {
      peerId: 'sender', name: 'Sender', os: 'WEB', transport: 'relay', joinedAtMs: 0,
    };
    const engine = new PeerTransferEngine({
      getLocalIdentity: () => ({ name: 'Receiver', os: 'WEB' }),
      sendSignal: () => {},
      sendRelayControl: (_target, payload) => {
        sent.push(payload);
        return true;
      },
      sendRelayBinary: () => true,
      getRelayBufferedAmount: () => 0,
      historyStore: history,
      onStateChange: () => {},
      onToast: () => {},
      onHistoryUpdated: () => {},
    });
    const now = vi.spyOn(Date, 'now').mockReturnValue(1000);
    try {
      engine.handleRelayControl(sender.peerId, {
        type: 'OFFER', sessionId: 'approval-race', verificationCode: '1234',
        senderName: sender.name, senderOs: sender.os,
        items: [{ id: 'item', fileName: 'note.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
      }, () => sender);
      const awaiting = engine.getState();
      if (awaiting.kind !== 'AwaitingApproval') throw new Error('Expected an incoming offer');
      const accept = engine.acceptIncoming();
      if (competingEvent === 'decline') {
        await engine.declineIncoming();
      } else {
        now.mockReturnValue(awaiting.expiresAtMs);
      }
      await accept;

      expect(sent).toEqual([expect.objectContaining({ type: 'RESPONSE', decision: 'DECLINED' })]);
      await vi.waitFor(async () => {
        const records = await history.listRecords();
        expect(records.map((record) => record.status)).toEqual(['DECLINED']);
      });
    } finally {
      engine.destroy();
      now.mockRestore();
    }
  });
});

describe('transfer role authorization', () => {
  it('keeps an incoming offer pending when its sender transmits receiver-only controls', () => {
    const sentControls: unknown[] = [];
    const engine = new PeerTransferEngine({
      getLocalIdentity: () => ({ name: 'Receiver', os: 'WEB' }),
      sendSignal: () => {},
      sendRelayControl: (_target, payload) => {
        sentControls.push(payload);
        return true;
      },
      sendRelayBinary: () => true,
      getRelayBufferedAmount: () => 0,
      historyStore: createMemoryHistoryStore(),
      onStateChange: () => {},
      onToast: () => {},
      onHistoryUpdated: () => {},
    });
    const sender: WebPeerDevice = {
      peerId: 'sender', name: 'Sender', os: 'WEB', transport: 'relay', joinedAtMs: 0,
    };
    const sessionId = 'incoming-role-test';
    const deliver = (message: WireControlMessage) =>
      engine.handleRelayControl(sender.peerId, message, () => sender);
    try {
      deliver({
        type: 'OFFER', sessionId, verificationCode: '1234',
        senderName: sender.name, senderOs: sender.os,
        items: [{ id: 'item', fileName: 'note.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
      });
      expect(engine.getState().kind).toBe('AwaitingApproval');
      deliver({ type: 'RESPONSE', sessionId, decision: 'ACCEPTED' });
      deliver({ type: 'SESSION_ACK', sessionId });
      deliver({ type: 'PROGRESS_ACK', sessionId, itemId: 'item', bytesReceived: 4 });
      expect(engine.getState().kind).toBe('AwaitingApproval');
      expect(sentControls).toEqual([]);
    } finally {
      engine.destroy();
    }
  });
});

describe('transfer object authorization', () => {
  it('rejects forged responses, cancellations and acknowledgements from another peer or session', async () => {
    const sent: WireControlMessage[] = [];
    const peer: WebPeerDevice = {
      peerId: 'recipient', name: 'Recipient', os: 'WEB', transport: 'relay', joinedAtMs: 0,
    };
    const outsider = { ...peer, peerId: 'outsider' };
    const engine = new PeerTransferEngine({
      getLocalIdentity: () => ({ name: 'Sender', os: 'WEB' }),
      sendSignal: () => {},
      sendRelayControl: (_target, payload) => { sent.push(payload as WireControlMessage); return true; },
      sendRelayBinary: () => true,
      getRelayBufferedAmount: () => 0,
      historyStore: createMemoryHistoryStore(),
      onStateChange: () => {},
      onToast: () => {},
      onHistoryUpdated: () => {},
    });
    const deliver = (source: WebPeerDevice, message: WireControlMessage) =>
      engine.handleRelayControl(source.peerId, message, () => source);
    try {
      engine.prepareSend(peer, [createTextTransferItem('item', 'test')]);
      const sending = engine.confirmSend();
      const offer = sent.find((message) => message.type === 'OFFER')!;
      const sessionId = offer.sessionId;
      deliver(outsider, { type: 'RESPONSE', sessionId, decision: 'ACCEPTED' });
      deliver(peer, { type: 'RESPONSE', sessionId: 'wrong-session', decision: 'ACCEPTED' });
      deliver(outsider, { type: 'CANCEL', sessionId });
      expect(engine.getState().kind).toBe('WaitingForPeerApproval');
      deliver(peer, { type: 'RESPONSE', sessionId, decision: 'ACCEPTED' });
      await vi.waitFor(() => expect(sent.some((message) => message.type === 'FILE_END')).toBe(true));
      deliver(outsider, { type: 'SESSION_ACK', sessionId });
      deliver(peer, { type: 'SESSION_ACK', sessionId: 'wrong-session' });
      deliver(peer, { type: 'CANCEL', sessionId: 'wrong-session' });
      expect(engine.getState().kind).toBe('Transferring');
      deliver(peer, { type: 'SESSION_ACK', sessionId });
      await sending;
      expect(engine.getState().kind).toBe('Completed');
    } finally {
      engine.destroy();
    }
  });

  it('keeps history records separate when peers reuse session and item IDs', async () => {
    const history = createMemoryHistoryStore();
    const engine = new PeerTransferEngine({
      getLocalIdentity: () => ({ name: 'Receiver', os: 'WEB' }),
      sendSignal: () => {},
      sendRelayControl: () => true,
      sendRelayBinary: () => true,
      getRelayBufferedAmount: () => 0,
      historyStore: history,
      onStateChange: () => {},
      onToast: () => {},
      onHistoryUpdated: () => {},
    });
    const now = vi.spyOn(Date, 'now').mockReturnValue(1000);
    try {
      for (const peerId of ['first', 'second']) {
        const peer: WebPeerDevice = { peerId, name: peerId, os: 'WEB', transport: 'relay', joinedAtMs: 0 };
        engine.handleRelayControl(peerId, {
          type: 'OFFER', sessionId: 'reused', verificationCode: '1234',
          senderName: peerId, senderOs: 'WEB',
          items: [{ id: 'same-item', fileName: 'note.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
        }, () => peer);
        await engine.declineIncoming();
      }
      const records = await history.listRecords();
      expect(records).toHaveLength(2);
      expect(new Set(records.map((record) => record.id)).size).toBe(2);
    } finally {
      now.mockRestore();
      engine.destroy();
    }
  });
});

it('gates writes on approval, isolates incoming controls, and records completion once', async () => {
  const history = createMemoryHistoryStore();
  const sent: unknown[] = [];
  const host: WebPeerDevice = {
    peerId: 'sender', name: 'Sender', os: 'WEB', transport: 'relay', joinedAtMs: 0,
  };
  const outsider = { ...host, peerId: 'outsider' };
  const engine = new PeerTransferEngine({
    getLocalIdentity: () => ({ name: 'Receiver', os: 'WEB' }),
    sendSignal: () => {},
    sendRelayControl: (_target, payload) => {
      sent.push(payload);
      return true;
    },
    sendRelayBinary: () => true,
    getRelayBufferedAmount: () => 0,
    historyStore: history,
    onStateChange: () => {},
    onToast: () => {},
    onHistoryUpdated: () => {},
  });
  const sessionId = 'approved-session';
  const deliver = (source: WebPeerDevice, message: WireControlMessage) =>
    engine.handleRelayControl(source.peerId, message, () => source);
  const chunk = (source: WebPeerDevice, text: string) => {
    const data = encodeBinaryChunkFrame('item', new TextEncoder().encode(text));
    engine.handleRelayBinary(source.peerId, new Uint8Array(data).buffer);
  };
  try {
    deliver(host, {
      type: 'OFFER', sessionId, verificationCode: '1234',
      senderName: host.name, senderOs: host.os,
      items: [{ id: 'item', fileName: 'note.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
    });
    deliver(host, { type: 'FILE_START', sessionId, itemId: 'item' });
    chunk(host, 'held');
    deliver(host, { type: 'FILE_END', sessionId, itemId: 'item' });
    expect(engine.getState().kind).toBe('AwaitingApproval');
    expect(sent).toEqual([]);
    expect(await history.listRecords()).toHaveLength(0);

    await engine.acceptIncoming();
    deliver(outsider, { type: 'FILE_START', sessionId, itemId: 'item' });
    deliver(host, { type: 'FILE_START', sessionId: 'other-session', itemId: 'item' });
    deliver(host, { type: 'FILE_START', sessionId, itemId: 'item' });
    chunk(outsider, 'evil');
    deliver(outsider, { type: 'FILE_END', sessionId, itemId: 'item' });
    chunk(host, 'safe');
    deliver(host, { type: 'FILE_END', sessionId: 'other-session', itemId: 'item' });
    deliver(host, { type: 'FILE_END', sessionId, itemId: 'item' });
    deliver(host, { type: 'FILE_END', sessionId, itemId: 'item' });
    await vi.waitFor(() => expect(engine.getState().kind).toBe('Completed'));
    await vi.waitFor(async () => expect(await history.listRecords()).toHaveLength(1));
    expect(sent.filter((message) => (message as { type?: string }).type === 'SESSION_ACK')).toHaveLength(1);
    const state = engine.getState();
    if (state.kind !== 'Completed') throw new Error('Expected completed transfer');
    expect(state.session.items[0].textContent).toBe('safe');
  } finally {
    engine.destroy();
  }
});

it('times out stalled incoming transfers after approval and records failure', async () => {
  vi.useFakeTimers();
  const history = createMemoryHistoryStore();
  const sent: Array<{ type?: string; reason?: string }> = [];
  const host: WebPeerDevice = {
    peerId: 'sender', name: 'Sender', os: 'WEB', transport: 'relay', joinedAtMs: 0,
  };
  const engine = new PeerTransferEngine({
    getLocalIdentity: () => ({ name: 'Receiver', os: 'WEB' }),
    sendSignal: () => {},
    sendRelayControl: (_target, payload) => {
      sent.push(payload as { type?: string; reason?: string });
      return true;
    },
    sendRelayBinary: () => true,
    getRelayBufferedAmount: () => 0,
    historyStore: history,
    onStateChange: () => {},
    onToast: () => {},
    onHistoryUpdated: () => {},
    idleTimeoutMs: 50,
  });
  try {
    engine.handleRelayControl(host.peerId, {
      type: 'OFFER', sessionId: 'stalled-incoming', verificationCode: '1234',
      senderName: host.name, senderOs: host.os,
      items: [{ id: 'item', fileName: 'note.txt', mimeType: 'text/plain', sizeBytes: 10, kind: 'TEXT' }],
    }, () => host);
    await engine.acceptIncoming();
    engine.handleRelayControl(host.peerId, {
      type: 'FILE_START', sessionId: 'stalled-incoming', itemId: 'item',
    }, () => host);
    const partial = encodeBinaryChunkFrame('item', new TextEncoder().encode('ab'));
    engine.handleRelayBinary(host.peerId, new Uint8Array(partial).buffer);

    await vi.advanceTimersByTimeAsync(60);

    const state = engine.getState();
    expect(state.kind).toBe('Error');
    if (state.kind === 'Error') {
      expect(state.message).toMatch(/timed out/i);
    }
    expect(sent.some((msg) => msg.type === 'CANCEL' && /timed out/i.test(msg.reason ?? ''))).toBe(true);
    const records = await history.listRecords();
    expect(records).toHaveLength(1);
    expect(records[0].status).toBe('FAILED');
  } finally {
    engine.destroy();
    vi.useRealTimers();
  }
});

it('ignores stale binary chunks from the same peer reusing itemId across consecutive sessions', async () => {
  const history = createMemoryHistoryStore();
  const host: WebPeerDevice = {
    peerId: 'sender', name: 'Sender', os: 'WEB', transport: 'relay', joinedAtMs: 0,
  };
  const engine = new PeerTransferEngine({
    getLocalIdentity: () => ({ name: 'Receiver', os: 'WEB' }),
    sendSignal: () => {},
    sendRelayControl: () => true,
    sendRelayBinary: () => true,
    getRelayBufferedAmount: () => 0,
    historyStore: history,
    onStateChange: () => {},
    onToast: () => {},
    onHistoryUpdated: () => {},
  });
  const deliver = (message: WireControlMessage) =>
    engine.handleRelayControl(host.peerId, message, () => host);
  const chunk = (text: string) => {
    const data = encodeBinaryChunkFrame('shared-item', new TextEncoder().encode(text));
    engine.handleRelayBinary(host.peerId, new Uint8Array(data).buffer);
  };
  try {
    deliver({
      type: 'OFFER', sessionId: 'sess-1', verificationCode: '1234',
      senderName: host.name, senderOs: host.os,
      items: [{ id: 'shared-item', fileName: 'note1.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
    });
    await engine.acceptIncoming();
    deliver({ type: 'FILE_START', sessionId: 'sess-1', itemId: 'shared-item' });
    deliver({ type: 'CANCEL', sessionId: 'sess-1', reason: 'cancelled' });

    // Stale chunks before approval (Idle and AwaitingApproval) are ignored and do not corrupt session 2
    chunk('STAL');
    deliver({
      type: 'OFFER', sessionId: 'sess-2', verificationCode: '5678',
      senderName: host.name, senderOs: host.os,
      items: [{ id: 'shared-item', fileName: 'note2.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
    });
    chunk('NOPE');
    await engine.acceptIncoming();
    deliver({ type: 'FILE_START', sessionId: 'sess-2', itemId: 'shared-item' });
    chunk('GOOD');
    deliver({ type: 'FILE_END', sessionId: 'sess-2', itemId: 'shared-item' });

    await vi.waitFor(() => expect(engine.getState().kind).toBe('Completed'));
    const state = engine.getState();
    if (state.kind !== 'Completed') throw new Error('Expected completed transfer');
    expect(state.session.items[0].textContent).toBe('GOOD');

    // A stale chunk arriving after approval but before FILE_START fails closed rather than writing into the item
    deliver({
      type: 'OFFER', sessionId: 'sess-3', verificationCode: '9012',
      senderName: host.name, senderOs: host.os,
      items: [{ id: 'shared-item', fileName: 'note3.txt', mimeType: 'text/plain', sizeBytes: 4, kind: 'TEXT' }],
    });
    await engine.acceptIncoming();
    chunk('PRE!');
    await vi.waitFor(() => expect(engine.getState().kind).toBe('Error'));
  } finally {
    engine.destroy();
  }
});
