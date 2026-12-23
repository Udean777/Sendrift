import { MAX_INLINE_TEXT_BYTES, generateId, type TransferItem, type TransferSession } from '../transfer/models';
import { decodeBinaryChunkFrame, type WireControlMessage } from '../transfer/wireProtocol';
import { ProgressReporter } from './progressReporter';

const FLOW_ACK_INTERVAL_BYTES = 512 * 1024;
const MEMORY_LIMIT_BYTES = 64 * 1024 ** 2;
const DISK_LIMIT_BYTES = 1024 ** 3;
const TEMP_DIRECTORY = 'sendrift-incoming';
const ABANDONED_AFTER_MS = 24 * 60 * 60 * 1000;
const DOWNLOAD_GRACE_MS = 60_000;

interface IncomingItem {
  item: TransferItem;
  chunks: Uint8Array[];
  received: number;
  acknowledged: number;
  started: boolean;
  complete: boolean;
  file?: FileSystemFileHandle;
  writer?: FileSystemWritableFileStream;
}

export class IncomingTransferAssembler {
  private readonly items = new Map<string, IncomingItem>();
  private readonly progressReporter = new ProgressReporter();
  private directory?: { parent: FileSystemDirectoryHandle; entry: FileSystemDirectoryHandle; name: string };
  private readonly downloadUrls = new Set<string>();
  private activeItemId?: string;
  private totalReceived = 0;
  private generation = 0;

  constructor() {
    void this.removeAbandonedTransfers().catch(() => undefined);
  }

  async startSession(session: TransferSession, nowMs = Date.now()): Promise<void> {
    const generation = ++this.generation;
    const size = session.items.reduce((total, item) => total + item.sizeBytes, 0);
    if (!Number.isSafeInteger(size) || size > DISK_LIMIT_BYTES) throw new Error('The transfer exceeds the 1 GiB browser limit.');

    if (size > MEMORY_LIMIT_BYTES) {
      const storage = globalThis.navigator?.storage;
      if (typeof storage?.getDirectory !== 'function') throw new Error('This browser can receive up to 64 MiB per transfer.');
      const { quota, usage } = await storage.estimate();
      if (quota !== undefined && usage !== undefined && size > quota - usage) {
        throw new Error('There is not enough browser storage for this transfer.');
      }
      const parent = await this.getTempDirectory();
      const name = `${Date.now()}-${generateId()}`;
      const entry = await parent.getDirectoryHandle(name, { create: true });
      if (generation !== this.generation) {
        await parent.removeEntry(name, { recursive: true });
        throw new Error('Transfer cancelled.');
      }
      this.directory = { parent, name, entry };
    }
    this.progressReporter.reset(nowMs);
    for (const item of session.items) {
      this.items.set(item.id, { item, chunks: [], received: 0, acknowledged: 0, started: false, complete: false });
    }
  }

  getStartedAtMs(): number {
    return this.progressReporter.getStartedAtMs();
  }

  async startItem(itemId: string): Promise<void> {
    const item = this.items.get(itemId);
    if (!item || item.started || this.activeItemId) throw new Error('Unexpected start of a transfer item.');
    const generation = this.generation;
    if (this.directory && !isInline(item.item)) {
      const file = await this.directory.entry.getFileHandle(String([...this.items.keys()].indexOf(itemId)), { create: true });
      const writer = await file.createWritable();
      if (this.generation !== generation) {
        await writer.abort();
        throw new Error('Transfer cancelled.');
      }
      item.file = file;
      item.writer = writer;
    }
    item.started = true;
    this.activeItemId = itemId;
  }

  async handleBinaryChunk(buffer: ArrayBuffer, session: TransferSession, isRelay: boolean) {
    const { itemId, data } = decodeBinaryChunkFrame(buffer);
    const item = this.items.get(itemId);
    if (!item || this.activeItemId !== itemId || !data.byteLength || data.byteLength > item.item.sizeBytes - item.received) {
      throw new Error('A transfer chunk did not match the approved offer.');
    }
    if (item.writer) {
      const generation = this.generation;
      await item.writer.write(new Uint8Array(data));
      if (generation !== this.generation) throw new Error('Transfer cancelled.');
    } else {
      item.chunks.push(data);
    }
    item.received += data.byteLength;
    this.totalReceived += data.byteLength;

    const complete = item.received === item.item.sizeBytes;
    let progressAck: Extract<WireControlMessage, { type: 'PROGRESS_ACK' }> | null = null;
    if (isRelay && (complete || item.received - item.acknowledged >= FLOW_ACK_INTERVAL_BYTES)) {
      item.acknowledged = item.received;
      progressAck = { type: 'PROGRESS_ACK', sessionId: session.sessionId, itemId, bytesReceived: item.received };
    }
    const snapshot = this.progressReporter.maybeReport(this.totalReceived, complete);
    const progressUpdate = snapshot && {
      session: {
        ...session,
        items: session.items.map((candidate) =>
          candidate.id === itemId ? { ...candidate, bytesTransferred: item.received } : candidate,
        ),
      },
      throughputBytesPerSecond: snapshot.throughputBytesPerSecond,
    };
    return { progressAck, progressUpdate };
  }

  async finalizeItem(itemId: string, session: TransferSession) {
    const item = this.items.get(itemId);
    if (!item || this.activeItemId !== itemId || item.received !== item.item.sizeBytes) {
      throw new Error('A received item did not match the approved size.');
    }
    const generation = this.generation;
    await item.writer?.close();
    if (generation !== this.generation) throw new Error('Transfer cancelled.');
    item.writer = undefined;
    item.complete = true;
    this.activeItemId = undefined;

    const allDone = [...this.items.values()].every((candidate) => candidate.complete);
    if (!allDone) return { session, allDone };

    const items: TransferItem[] = [];
    for (const received of this.items.values()) {
      const complete = { ...received.item, bytesTransferred: received.received };
      if (isInline(received.item)) {
        if (received.received > MAX_INLINE_TEXT_BYTES) throw new Error('Received text exceeds the transfer limit.');
        const decoder = new TextDecoder();
        let text = '';
        for (const chunk of received.chunks) text += decoder.decode(chunk, { stream: true });
        items.push({ ...complete, textContent: text + decoder.decode() });
      } else {
        const file = await received.file?.getFile();
        if (generation !== this.generation) throw new Error('Transfer cancelled.');
        const blob = new Blob(file ? [file] : received.chunks as BlobPart[], {
          type: received.item.mimeType || 'application/octet-stream',
        });
        const blobUrl = URL.createObjectURL(blob);
        this.downloadUrls.add(blobUrl);
        items.push({ ...complete, blobUrl });
      }
    }
    for (const received of items) {
      if (received.blobUrl) triggerBrowserDownload(received.blobUrl, received.fileName);
    }
    this.items.clear();
    return { session: { ...session, items }, allDone };
  }

  clear(): void {
    this.generation += 1;
    const directory = this.directory;
    const items = [...this.items.values()];
    const finished = items.length === 0 && this.downloadUrls.size > 0;
    this.directory = undefined;
    this.activeItemId = undefined;
    this.items.clear();
    this.totalReceived = 0;
    for (const url of this.downloadUrls) URL.revokeObjectURL(url);
    this.downloadUrls.clear();
    void (async () => {
      await Promise.allSettled(items.map((item) => item.writer?.abort()));
      if (!directory) return;
      const remove = () => directory.parent.removeEntry(directory.name, { recursive: true });
      if (finished) {
        // A browser download can still be reading the OPFS-backed File.
        globalThis.setTimeout(() => void remove().catch(() => undefined), DOWNLOAD_GRACE_MS);
      } else {
        await remove();
      }
    })().catch(() => undefined);
  }

  private async getTempDirectory(): Promise<FileSystemDirectoryHandle> {
    const root = await navigator.storage.getDirectory();
    return root.getDirectoryHandle(TEMP_DIRECTORY, { create: true });
  }

  private async removeAbandonedTransfers(): Promise<void> {
    if (typeof globalThis.navigator?.storage?.getDirectory !== 'function') return;
    const directory = await this.getTempDirectory();
    for await (const [name] of directory.entries()) {
      const timestamp = Number(name.split('-', 1)[0]);
      if (Number.isSafeInteger(timestamp) && timestamp > 0 && Date.now() - timestamp > ABANDONED_AFTER_MS) {
        await directory.removeEntry(name, { recursive: true });
      }
    }
  }
}

function isInline(item: TransferItem): boolean {
  return item.kind === 'LINK' || item.kind === 'TEXT';
}

function triggerBrowserDownload(blobUrl: string, fileName: string): void {
  if (typeof document === 'undefined') return;
  const anchor = document.createElement('a');
  anchor.href = blobUrl;
  anchor.download = fileName;
  anchor.style.display = 'none';
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
}
