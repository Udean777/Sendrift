import type { TransferItem, TransferSession } from '../transfer/models';
import { type WireControlMessage, decodeBinaryChunkFrame } from '../transfer/wireProtocol';
import { ProgressReporter } from './progressReporter';

const FLOW_ACK_INTERVAL_BYTES = 512 * 1024;

interface IncomingBufferAccumulator {
  item: TransferItem;
  chunks: Uint8Array[];
  receivedBytes: number;
  lastAckedBytes: number;
}

export interface IncomingChunkOutcome {
  progressAck: Extract<WireControlMessage, { type: 'PROGRESS_ACK' }> | null;
  progressUpdate: {
    session: TransferSession;
    throughputBytesPerSecond: number;
  } | null;
}

export interface IncomingFileEndOutcome {
  session: TransferSession;
  allDone: boolean;
}

export class IncomingTransferAssembler {
  private readonly buffers = new Map<string, IncomingBufferAccumulator>();
  private readonly progressReporter = new ProgressReporter();
  private totalBytesReceived = 0;

  startSession(session: TransferSession, nowMs = Date.now()): void {
    this.progressReporter.reset(nowMs);
    this.totalBytesReceived = 0;
    this.buffers.clear();
    for (const item of session.items) {
      this.buffers.set(item.id, {
        item,
        chunks: [],
        receivedBytes: 0,
        lastAckedBytes: 0,
      });
    }
  }

  getStartedAtMs(): number {
    return this.progressReporter.getStartedAtMs();
  }

  handleBinaryChunk(
    buffer: ArrayBuffer,
    session: TransferSession,
    isRelay: boolean,
  ): IncomingChunkOutcome | null {
    let decoded: { itemId: string; data: Uint8Array };
    try {
      decoded = decodeBinaryChunkFrame(buffer);
    } catch {
      return null;
    }

    const acc = this.buffers.get(decoded.itemId);
    if (!acc) return null;

    acc.chunks.push(decoded.data);
    acc.receivedBytes += decoded.data.byteLength;
    this.totalBytesReceived += decoded.data.byteLength;

    const isItemComplete = acc.receivedBytes >= acc.item.sizeBytes;
    let progressAck: Extract<WireControlMessage, { type: 'PROGRESS_ACK' }> | null = null;
    if (
      isRelay &&
      (isItemComplete || acc.receivedBytes - acc.lastAckedBytes >= FLOW_ACK_INTERVAL_BYTES)
    ) {
      acc.lastAckedBytes = acc.receivedBytes;
      progressAck = {
        type: 'PROGRESS_ACK',
        sessionId: session.sessionId,
        itemId: decoded.itemId,
        bytesReceived: acc.receivedBytes,
      };
    }

    const snapshot = this.progressReporter.maybeReport(this.totalBytesReceived, isItemComplete);
    const progressUpdate = snapshot
      ? {
          session: {
            ...session,
            items: session.items.map((item) =>
              item.id === decoded.itemId ? { ...item, bytesTransferred: acc.receivedBytes } : item,
            ),
          },
          throughputBytesPerSecond: snapshot.throughputBytesPerSecond,
        }
      : null;

    return { progressAck, progressUpdate };
  }

  finalizeItem(itemId: string, session: TransferSession): IncomingFileEndOutcome | null {
    const acc = this.buffers.get(itemId);
    if (!acc) return null;

    let updatedItem: TransferItem;
    if (acc.item.kind === 'TEXT' || acc.item.kind === 'LINK') {
      const text =
        acc.item.textContent ??
        new TextDecoder().decode(concatChunks(acc.chunks, acc.receivedBytes));
      updatedItem = {
        ...acc.item,
        textContent: text,
        bytesTransferred: acc.item.sizeBytes,
      };
    } else {
      const blob = new Blob(acc.chunks as BlobPart[], {
        type: acc.item.mimeType || 'application/octet-stream',
      });
      const blobUrl = URL.createObjectURL(blob);
      updatedItem = {
        ...acc.item,
        bytesTransferred: acc.receivedBytes,
        blobUrl,
      };
      triggerBrowserDownload(blobUrl, acc.item.fileName);
    }

    const updatedItems = session.items.map((item) => (item.id === itemId ? updatedItem : item));
    const updatedSession: TransferSession = {
      ...session,
      items: updatedItems,
    };

    const allDone =
      updatedItems.every((item) => {
        const buf = this.buffers.get(item.id);
        return (
          item.bytesTransferred >= item.sizeBytes ||
          (buf && item.blobUrl !== undefined) ||
          item.textContent !== undefined
        );
      }) &&
      updatedItems.every((item) => item.bytesTransferred >= item.sizeBytes || item.sizeBytes === 0);

    return { session: updatedSession, allDone };
  }

  clear(): void {
    this.buffers.clear();
    this.totalBytesReceived = 0;
  }
}

function concatChunks(chunks: Uint8Array[], totalBytes: number): Uint8Array {
  const result = new Uint8Array(totalBytes);
  let offset = 0;
  for (const chunk of chunks) {
    result.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return result;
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
