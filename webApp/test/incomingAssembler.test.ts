import { afterEach, expect, it, vi } from 'vitest';
import type { TransferItem, TransferSession } from '../src/lib/transfer/models';
import { encodeBinaryChunkFrame, parseWireControlMessage } from '../src/lib/transfer/wireProtocol';
import { IncomingTransferAssembler } from '../src/lib/webrtc/incomingAssembler';

function incoming(...items: TransferItem[]): TransferSession {
  return {
    sessionId: 'incoming',
    isIncoming: true,
    peer: { peerId: 'peer', name: 'Peer', os: 'WEB', transport: 'relay', joinedAtMs: 0 },
    items,
  };
}

function item(id: string, sizeBytes: number, kind: TransferItem['kind'] = 'FILE'): TransferItem {
  return { id, fileName: id, mimeType: 'application/octet-stream', sizeBytes, kind, bytesTransferred: 0 };
}

function chunk(id: string, data: Uint8Array): ArrayBuffer {
  return new Uint8Array(encodeBinaryChunkFrame(id, data)).buffer;
}

afterEach(() => vi.unstubAllGlobals());

it('finalizes a mixed session only after each item has been verified, including an empty file', async () => {
  const assembler = new IncomingTransferAssembler();
  const text = new TextEncoder().encode('Teks 📎');
  const session = incoming({ ...item('note', text.length, 'TEXT'), textContent: 'legacy offer text' }, item('empty.bin', 0));
  await assembler.startSession(session);
  await assembler.startItem('note');
  await assembler.handleBinaryChunk(chunk('note', text), session, true);
  expect((await assembler.finalizeItem('note', session)).allDone).toBe(false);
  await assembler.startItem('empty.bin');
  const completed = await assembler.finalizeItem('empty.bin', session);
  expect(completed.allDone).toBe(true);
  expect(completed.session.items[0].textContent).toBe('Teks 📎');
  expect(completed.session.items[1].blobUrl).toBeTruthy();
  assembler.clear();
});

it('rejects an inconsistent frame or final byte count', async () => {
  const assembler = new IncomingTransferAssembler();
  const session = incoming(item('file', 1));
  await assembler.startSession(session);
  await assembler.startItem('file');
  await expect(assembler.handleBinaryChunk(chunk('file', new Uint8Array(2)), session, true)).rejects.toThrow('approved offer');
  await expect(assembler.finalizeItem('file', session)).rejects.toThrow('approved size');
  assembler.clear();
});

it('checks memory and disk limits before accepting a large transfer', async () => {
  vi.stubGlobal('navigator', {});
  const assembler = new IncomingTransferAssembler();
  await expect(assembler.startSession(incoming(item('large', 64 * 1024 ** 2 + 1)))).rejects.toThrow('64 MiB');
  await expect(assembler.startSession(incoming(item('large', 1024 ** 3 + 1)))).rejects.toThrow('1 GiB');
});

it('writes large items to disk and removes the partial directory on cancellation', async () => {
  const writer = { write: vi.fn().mockResolvedValue(undefined), abort: vi.fn().mockResolvedValue(undefined) };
  const entry = { getFileHandle: vi.fn().mockResolvedValue({ createWritable: () => writer }) };
  const parent = {
    getDirectoryHandle: vi.fn().mockResolvedValue(entry),
    removeEntry: vi.fn().mockResolvedValue(undefined),
    async *entries() { yield ['unused-123', entry]; },
  };
  const storage = {
    estimate: vi.fn().mockResolvedValue({ quota: 1024 ** 3, usage: 0 }),
    getDirectory: vi.fn().mockResolvedValue({ getDirectoryHandle: () => parent }),
  };
  vi.stubGlobal('navigator', { storage });
  const assembler = new IncomingTransferAssembler();
  const session = incoming(item('disk-file', 64 * 1024 ** 2 + 1));
  await assembler.startSession(session);
  await assembler.startItem('disk-file');
  await assembler.handleBinaryChunk(chunk('disk-file', Uint8Array.of(1)), session, true);
  expect(writer.write).toHaveBeenCalledWith(Uint8Array.of(1));
  assembler.clear();
  await vi.waitFor(() => {
    expect(writer.abort).toHaveBeenCalledOnce();
    expect(parent.removeEntry).toHaveBeenCalledExactlyOnceWith(expect.any(String), { recursive: true });
  });
});

it('rejects duplicate item IDs at the offer boundary', () => {
  const items = [item('duplicate', 1), item('duplicate', 2)];
  expect(parseWireControlMessage(JSON.stringify({
    type: 'OFFER', sessionId: 'offer', verificationCode: '1234', senderName: 'Peer', senderOs: 'WEB', items,
  }))).toBeNull();
});

it('discards progress from a pending disk write after cancellation', async () => {
  const write = Promise.withResolvers<void>();
  const writer = { write: vi.fn(() => write.promise), abort: vi.fn(async () => {}) };
  const transferDirectory = {
    getFileHandle: async () => ({ createWritable: async () => writer }),
  };
  const parent = {
    entries: () => new Map().entries(),
    getDirectoryHandle: async () => transferDirectory,
    removeEntry: vi.fn(async () => {}),
  };
  vi.stubGlobal('navigator', {
    storage: {
      estimate: async () => ({}),
      getDirectory: async () => ({ getDirectoryHandle: async () => parent }),
    },
  });
  const incoming = new IncomingTransferAssembler();
  const session: TransferSession = {
    sessionId: 'old-session', isIncoming: true,
    peer: { peerId: 'device', name: 'Device', os: 'WEB', joinedAtMs: 0 },
    items: [{
      id: 'file', fileName: 'report.bin', mimeType: 'application/octet-stream',
      sizeBytes: 65 * 1024 ** 2, bytesTransferred: 0, kind: 'FILE',
    }],
  };
  try {
    await incoming.startSession(session);
    await incoming.startItem('file');
    const chunk = new Uint8Array(encodeBinaryChunkFrame('file', new Uint8Array([1]))).buffer;
    const pending = incoming.handleBinaryChunk(chunk, session, false);
    const cancelled = expect(pending).rejects.toThrow('Transfer cancelled.');
    expect(writer.write).toHaveBeenCalledOnce();
    incoming.clear();
    await incoming.startSession({
      ...session,
      sessionId: 'replacement',
      items: [{ ...session.items[0], sizeBytes: 1 }],
    });
    write.resolve();
    await cancelled;
    await vi.waitFor(() => expect(parent.removeEntry).toHaveBeenCalledOnce());
    expect(writer.abort).toHaveBeenCalledOnce();
  } finally {
    write.resolve();
    incoming.clear();
    vi.unstubAllGlobals();
  }
});
