import {
  CHUNK_SIZE_BYTES,
  RELAY_CHUNK_SIZE_BYTES,
  type TransferItem,
  type TransferSession,
} from '../transfer/models';
import { type WireControlMessage, encodeBinaryChunkFrame } from '../transfer/wireProtocol';
import { ProgressReporter } from './progressReporter';

const RELAY_BUFFERED_HIGH_WATER = 2 * 1024 * 1024;
const RELAY_BUFFER_POLL_MS = 5;
const FILE_READ_SLAB_BYTES = 1024 * 1024;
const FLOW_WINDOW_BYTES = 2 * 1024 * 1024;
const STALL_ACK_TIMEOUT_MS = 30_000;

export interface OutgoingStreamTransportHooks {
  mode: 'webrtc' | 'relay';
  peerSupportsFlowControl: boolean;
  isCancelled: () => boolean;
  ensureWritable: () => void;
  sendControl: (targetPeerId: string, message: WireControlMessage) => void;
  sendBinary: (targetPeerId: string, frame: Uint8Array) => void;
  getRelayBufferedAmount: () => number;
  isWebRtcBufferedHigh: () => boolean;
  waitForWebRtcBufferLow: () => Promise<void>;
  onProgress: (session: TransferSession, throughputBytesPerSecond: number) => void;
}

export class OutgoingTransferStreamer {
  private readonly progressReporter = new ProgressReporter();
  private readonly sentBytesByItem = new Map<string, number>();
  private awaitingFinalAck = false;
  private readonly confirmedBytesByItem = new Map<string, number>();
  private totalSentBytes = 0;
  private totalConfirmedBytes = 0;
  private lastFlowAckAtMs = 0;
  private sessionAckReceived = false;
  private peerSupportsFlowControl = false;
  private outgoingSession: TransferSession | null = null;
  private waitingForFlowAckResolve: (() => void) | null = null;
  private waitingForAckResolve: (() => void) | null = null;

  getStartedAtMs(): number {
    return this.progressReporter.getStartedAtMs();
  }

  async streamSession(
    session: TransferSession,
    hooks: OutgoingStreamTransportHooks,
  ): Promise<{ finalSession: TransferSession; durationMs: number } | null> {
    const now = Date.now();
    this.progressReporter.reset(now);
    this.confirmedBytesByItem.clear();
    this.sentBytesByItem.clear();
    this.awaitingFinalAck = false;
    this.totalSentBytes = 0;
    this.totalConfirmedBytes = 0;
    this.lastFlowAckAtMs = now;
    this.sessionAckReceived = false;
    this.peerSupportsFlowControl = hooks.peerSupportsFlowControl;
    this.outgoingSession = session;

    const chunkSize = hooks.mode === 'relay' ? RELAY_CHUNK_SIZE_BYTES : CHUNK_SIZE_BYTES;
    hooks.onProgress(this.outgoingSession, 0);

    const ackPromise = new Promise<void>((resolve) => {
      this.waitingForAckResolve = resolve;
    });

    for (const item of session.items) {
      hooks.ensureWritable();
      hooks.sendControl(session.peer.peerId, {
        type: 'FILE_START',
        sessionId: session.sessionId,
        itemId: item.id,
      });

      if (item.file) {
        await this.streamFileItem(item, item.file, session, chunkSize, hooks);
      } else {
        await this.streamTextItem(item, session, chunkSize, hooks);
      }

      hooks.ensureWritable();
      this.awaitingFinalAck = item.id === session.items.at(-1)?.id;
      hooks.sendControl(session.peer.peerId, {
        type: 'FILE_END',
        sessionId: session.sessionId,
        itemId: item.id,
      });
    }

    await this.waitForSessionAckOrStall(ackPromise, hooks.isCancelled);
    if (hooks.isCancelled()) return null;

    const baseSession = this.outgoingSession ?? session;
    const finalSession: TransferSession = {
      ...baseSession,
      items: baseSession.items.map((it) => ({
        ...it,
        bytesTransferred: it.sizeBytes,
      })),
    };
    const durationMs = Math.max(1, Date.now() - this.progressReporter.getStartedAtMs());
    return { finalSession, durationMs };
  }

  handleProgressAck(
    itemId: string,
    bytesReceived: number,
    isTransferring: boolean,
    onProgress: (session: TransferSession, throughputBytesPerSecond: number) => void,
  ): void {
    const prev = this.confirmedBytesByItem.get(itemId) ?? 0;
    if (bytesReceived < prev || bytesReceived > (this.sentBytesByItem.get(itemId) ?? -1)) return;
    const clamped = bytesReceived;
    const delta = clamped - prev;
    if (delta > 0) {
      this.confirmedBytesByItem.set(itemId, clamped);
      this.totalConfirmedBytes += delta;
    }
    this.lastFlowAckAtMs = Date.now();
    this.notifyFlowAckWaiter();

    if (!this.peerSupportsFlowControl || !this.outgoingSession || !isTransferring) {
      return;
    }

    const targetItem = this.outgoingSession.items.find((it) => it.id === itemId);
    const isItemComplete = targetItem ? clamped >= targetItem.sizeBytes : false;
    const snapshot = this.progressReporter.maybeReport(
      this.totalConfirmedBytes,
      isItemComplete,
      this.lastFlowAckAtMs,
    );
    if (!snapshot) return;

    this.outgoingSession = {
      ...this.outgoingSession,
      items: this.outgoingSession.items.map((it) =>
        it.id === itemId ? { ...it, bytesTransferred: Math.min(clamped, it.sizeBytes) } : it,
      ),
    };
    onProgress(this.outgoingSession, snapshot.throughputBytesPerSecond);
  }

  handleSessionAck(): void {
    if (!this.awaitingFinalAck) return;
    this.sessionAckReceived = true;
    this.lastFlowAckAtMs = Date.now();
    this.notifyFlowAckWaiter();
    if (this.waitingForAckResolve) {
      const resolve = this.waitingForAckResolve;
      this.waitingForAckResolve = null;
      resolve();
    }
  }

  abort(): void {
    this.notifyFlowAckWaiter();
    if (this.waitingForAckResolve) {
      const resolve = this.waitingForAckResolve;
      this.waitingForAckResolve = null;
      resolve();
    }
  }

  reset(): void {
    this.peerSupportsFlowControl = false;
    this.confirmedBytesByItem.clear();
    this.sentBytesByItem.clear();
    this.awaitingFinalAck = false;
    this.totalSentBytes = 0;
    this.totalConfirmedBytes = 0;
    this.sessionAckReceived = false;
    this.outgoingSession = null;
    this.notifyFlowAckWaiter();
    this.waitingForAckResolve = null;
  }

  private sendChunk(session: TransferSession, itemId: string, chunk: Uint8Array, hooks: OutgoingStreamTransportHooks): void {
    this.totalSentBytes += chunk.byteLength;
    this.sentBytesByItem.set(itemId, (this.sentBytesByItem.get(itemId) ?? 0) + chunk.byteLength);
    hooks.sendBinary(session.peer.peerId, encodeBinaryChunkFrame(itemId, chunk));
  }

  private async streamFileItem(
    item: TransferItem,
    file: File,
    session: TransferSession,
    chunkSize: number,
    hooks: OutgoingStreamTransportHooks,
  ): Promise<void> {
    let offset = 0;
    while (offset < file.size) {
      const slabEnd = Math.min(offset + FILE_READ_SLAB_BYTES, file.size);
      const slab = new Uint8Array(await file.slice(offset, slabEnd).arrayBuffer());
      let slabOffset = 0;

      while (slabOffset < slab.byteLength) {
        await this.awaitSendWindow(hooks);
        hooks.ensureWritable();

        const chunkEnd = Math.min(slabOffset + chunkSize, slab.byteLength);
        const chunk = slab.subarray(slabOffset, chunkEnd);
        this.sendChunk(session, item.id, chunk, hooks);

        slabOffset = chunkEnd;
        offset += chunk.byteLength;

        if (!hooks.peerSupportsFlowControl) {
          this.reportUnackedProgress(session, item.id, offset, offset >= file.size, hooks.onProgress);
        }
      }
    }
  }

  private async streamTextItem(
    item: TransferItem,
    session: TransferSession,
    chunkSize: number,
    hooks: OutgoingStreamTransportHooks,
  ): Promise<void> {
    const textBytes = new TextEncoder().encode(item.textContent ?? '');
    for (let offset = 0; offset < textBytes.byteLength; offset += chunkSize) {
      await this.awaitSendWindow(hooks);
      hooks.ensureWritable();
      const chunk = textBytes.subarray(offset, offset + chunkSize);
      this.sendChunk(session, item.id, chunk, hooks);
    }

    if (!hooks.peerSupportsFlowControl) {
      const baseSession = this.outgoingSession ?? session;
      this.outgoingSession = {
        ...baseSession,
        items: baseSession.items.map((it) =>
          it.id === item.id ? { ...it, bytesTransferred: it.sizeBytes } : it,
        ),
      };
      hooks.onProgress(this.outgoingSession, this.totalSentBytes);
    }
  }

  private async awaitSendWindow(hooks: OutgoingStreamTransportHooks): Promise<void> {
    hooks.ensureWritable();

    if (hooks.peerSupportsFlowControl) {
      while (this.totalSentBytes - this.totalConfirmedBytes >= FLOW_WINDOW_BYTES) {
        await this.waitForFlowAckOrStall(hooks.isCancelled);
        hooks.ensureWritable();
      }
    }

    if (hooks.mode === 'relay') {
      while (hooks.getRelayBufferedAmount() > RELAY_BUFFERED_HIGH_WATER) {
        await new Promise((resolve) => globalThis.setTimeout(resolve, RELAY_BUFFER_POLL_MS));
        hooks.ensureWritable();
      }
    } else if (hooks.isWebRtcBufferedHigh()) {
      await hooks.waitForWebRtcBufferLow();
    }
  }

  private reportUnackedProgress(
    session: TransferSession,
    itemId: string,
    itemBytesTransferred: number,
    isItemComplete: boolean,
    onProgress: (session: TransferSession, throughputBytesPerSecond: number) => void,
  ): void {
    const snapshot = this.progressReporter.maybeReport(this.totalSentBytes, isItemComplete);
    if (!snapshot) return;

    const baseSession = this.outgoingSession ?? session;
    this.outgoingSession = {
      ...baseSession,
      items: baseSession.items.map((it) =>
        it.id === itemId ? { ...it, bytesTransferred: itemBytesTransferred } : it,
      ),
    };
    onProgress(this.outgoingSession, snapshot.throughputBytesPerSecond);
  }

  private notifyFlowAckWaiter(): void {
    if (this.waitingForFlowAckResolve) {
      const resolve = this.waitingForFlowAckResolve;
      this.waitingForFlowAckResolve = null;
      resolve();
    }
  }

  private waitForFlowAckOrStall(isCancelled: () => boolean): Promise<void> {
    if (isCancelled() || this.sessionAckReceived) return Promise.resolve();
    const remainingMs = STALL_ACK_TIMEOUT_MS - (Date.now() - this.lastFlowAckAtMs);
    if (remainingMs <= 0) {
      return Promise.reject(new Error('Transfer stalled waiting for recipient acknowledgement.'));
    }
    return new Promise<void>((resolve, reject) => {
      const timer = globalThis.setTimeout(() => {
        if (this.waitingForFlowAckResolve === onWake) {
          this.waitingForFlowAckResolve = null;
        }
        reject(new Error('Transfer stalled waiting for recipient acknowledgement.'));
      }, remainingMs);
      const onWake = () => {
        globalThis.clearTimeout(timer);
        resolve();
      };
      this.waitingForFlowAckResolve = onWake;
    });
  }

  private async waitForSessionAckOrStall(
    ackPromise: Promise<void>,
    isCancelled: () => boolean,
  ): Promise<void> {
    while (!this.sessionAckReceived && !isCancelled()) {
      const remainingMs = STALL_ACK_TIMEOUT_MS - (Date.now() - this.lastFlowAckAtMs);
      if (remainingMs <= 0) {
        throw new Error('The recipient did not confirm delivery.');
      }

      let timer: ReturnType<typeof globalThis.setTimeout> | null = null;
      const wakePromise = new Promise<void>((resolve) => {
        this.waitingForFlowAckResolve = () => resolve();
      });
      const timeoutPromise = new Promise<'timeout'>((resolve) => {
        timer = globalThis.setTimeout(() => resolve('timeout'), remainingMs);
      });

      const winner = await Promise.race([
        ackPromise.then(() => 'ack' as const),
        wakePromise.then(() => 'progress' as const),
        timeoutPromise,
      ]);

      if (timer !== null) {
        globalThis.clearTimeout(timer);
      }

      if (winner === 'ack' || this.sessionAckReceived || isCancelled()) {
        return;
      }
      if (winner === 'timeout' && Date.now() - this.lastFlowAckAtMs >= STALL_ACK_TIMEOUT_MS) {
        throw new Error('The recipient did not confirm delivery.');
      }
    }
  }
}
