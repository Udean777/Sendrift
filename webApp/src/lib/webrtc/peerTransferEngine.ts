import { MAX_HISTORY_BLOB_BYTES, type HistoryStore } from '../storage/historyDb';
import {
  CHUNK_SIZE_BYTES,
  DEFAULT_APPROVAL_TIMEOUT_MS,
  DEFAULT_TRANSFER_IDLE_TIMEOUT_MS,
  MAX_RELAY_TRANSFER_BYTES,
  RELAY_CHUNK_SIZE_BYTES,
  type TransferHistoryItemSnapshot,
  type TransferHistoryRecord,
  type TransferItem,
  type TransferRecordStatus,
  type TransferSession,
  type TransferState,
  type WebPeerDevice,
  extractRootFolderName,
  generateId,
  generateVerificationCode,
  isTransferBusy,
  sanitizeRelativePath,
  sanitizeReceivedFileName,
  summarizeSessionItems,
} from '../transfer/models';
import {
  type WireControlMessage,
  type WireTransferItemMeta,
  parseWireControlMessage,
} from '../transfer/wireProtocol';
import { IncomingTransferAssembler } from './incomingAssembler';
import { OutgoingTransferStreamer } from './outgoingStreamer';
import type { SignalPayload } from './signalingClient';
import { WebRtcSessionTransport } from './webRtcChannel';

export interface PeerTransferEngineOptions {
  getLocalIdentity: () => { name: string; os: string };
  sendSignal: (targetPeerId: string, payload: SignalPayload) => void;
  sendRelayControl: (targetPeerId: string, payload: unknown) => boolean;
  sendRelayBinary: (targetPeerId: string, chunkFrame: Uint8Array) => boolean;
  getRelayBufferedAmount: () => number;
  historyStore: HistoryStore;
  onStateChange: (state: TransferState) => void;
  onToast: (message: string) => void;
  onHistoryUpdated: () => void;
  idleTimeoutMs?: number;
}

const MAX_QUEUED_BINARY_BYTES = 8 * 1024 ** 2;
const RELAY_BUFFERED_HIGH_WATER = 2 * 1024 * 1024;
const RELAY_BUFFER_POLL_MS = 5;

interface TransferTransportAdapter {
  readonly chunkSizeBytes: number;
  ensureWritable: () => void;
  sendControl: (targetPeerId: string, message: WireControlMessage) => boolean;
  sendBinary: (targetPeerId: string, frame: Uint8Array) => void;
  waitForBackpressure: () => Promise<void>;
}

export class PeerTransferEngine {
  private receiveQueue = Promise.resolve();
  private queuedBinaryBytes = 0;
  private receiveGeneration = 0;
  private acceptingSessionId: string | null = null;
  private incomingFlowControl = false;
  private state: TransferState = { kind: 'Idle' };
  private activePeer: WebPeerDevice | null = null;
  private activeSessionId: string | null = null;
  private activeTransportMode: 'webrtc' | 'relay' = 'webrtc';
  private approvalTimer: ReturnType<typeof globalThis.setTimeout> | null = null;
  private receiveIdleTimer: ReturnType<typeof globalThis.setTimeout> | null = null;
  private readonly idleTimeoutMs: number;
  private isCancelled = false;
  private waitingForResponseResolve:
    | ((decision: 'ACCEPTED' | 'DECLINED' | 'BUSY', reason?: string, ackFlowControl?: boolean, streamWindowV2?: boolean) => void)
    | null = null;

  private readonly webRtc: WebRtcSessionTransport;
  private readonly incoming = new IncomingTransferAssembler();
  private readonly outgoing = new OutgoingTransferStreamer();

  constructor(private readonly options: PeerTransferEngineOptions) {
    this.idleTimeoutMs = options.idleTimeoutMs ?? DEFAULT_TRANSFER_IDLE_TIMEOUT_MS;
    this.webRtc = new WebRtcSessionTransport({
      sendSignal: options.sendSignal,
      onControlMessage: (msg) => {
        if (this.activePeer) {
          this.handleNetworkControl(msg, this.activePeer);
        }
      },
      onBinaryChunk: (buffer) => this.handleBinaryChunk(buffer),
      onConnectionLost: () => this.handleWebRtcConnectionLost(),
    });
  }

  getState(): TransferState {
    return this.state;
  }

  prepareSend(peer: WebPeerDevice, items: TransferItem[]): void {
    if (isTransferBusy(this.state)) {
      this.options.onToast('Finish or cancel the active transfer first.');
      return;
    }
    if (items.length === 0) return;

    this.cleanupConnection();
    const session: TransferSession = {
      sessionId: generateId(),
      peer,
      items,
      isIncoming: false,
    };
    this.setState({ kind: 'ConfirmingSend', session });
  }

  updateConfirmingItems(items: TransferItem[]): void {
    if (this.state.kind !== 'ConfirmingSend' || items.length === 0) return;
    this.setState({
      kind: 'ConfirmingSend',
      session: {
        ...this.state.session,
        items,
      },
    });
  }

  cancelConfirmingSend(): void {
    if (this.state.kind === 'ConfirmingSend') {
      this.setState({ kind: 'Idle' });
    }
  }

  async confirmSend(): Promise<void> {
    if (this.state.kind !== 'ConfirmingSend') return;
    const { session } = this.state;
    const verificationCode = generateVerificationCode();
    const expiresAtMs = Date.now() + DEFAULT_APPROVAL_TIMEOUT_MS;
    const transportMode: 'webrtc' | 'relay' =
      session.peer.transport === 'relay' ? 'relay' : 'webrtc';

    this.isCancelled = false;
    this.activePeer = session.peer;
    this.activeSessionId = session.sessionId;
    this.activeTransportMode = transportMode;
    this.setState({
      kind: 'WaitingForPeerApproval',
      session,
      verificationCode,
      expiresAtMs,
    });
    this.startApprovalTimer(session, expiresAtMs);

    try {
      if (transportMode === 'webrtc') {
        try {
          await this.webRtc.openOutgoing(session.peer.peerId, expiresAtMs);
        } catch {
          if (this.isCancelled || this.activeSessionId !== session.sessionId) return;
          const totalBytes = session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
          if (totalBytes <= MAX_RELAY_TRANSFER_BYTES) {
            this.webRtc.close();
            this.activeTransportMode = 'relay';
            this.options.onToast('Direct connection unavailable. Using encrypted relay instead.');
          } else {
            throw new Error('Couldn’t establish a direct connection and the files exceed the relay limit.');
          }
        }
        if (this.isCancelled || this.activeSessionId !== session.sessionId) return;
      }

      const response = this.waitForOfferResponse();
      const local = this.options.getLocalIdentity();
      const sent = this.sendSessionControl(session.peer.peerId, {
        type: 'OFFER',
        sessionId: session.sessionId,
        verificationCode,
        senderName: local.name,
        senderOs: local.os,
        items: session.items.map(toWireItemMeta),
        ackFlowControl: true,
        streamWindowV2: true,
      });

      if (!sent) throw new Error('Unable to send transfer offer.');
      const decision = await response;
      if (this.isCancelled || this.activeSessionId !== session.sessionId) return;

      this.clearApprovalTimer();
      if (decision.decision !== 'ACCEPTED') {
        const status: TransferRecordStatus = decision.decision === 'DECLINED' ? 'DECLINED' : 'FAILED';
        const message =
          decision.decision === 'BUSY'
            ? `${session.peer.name} is busy with another transfer.`
            : decision.reason || `${session.peer.name} declined the transfer.`;
        this.cleanupConnection();
        this.setState({ kind: 'Error', message, retryable: true });
        await this.recordHistory(session, status, 0);
        return;
      }

      const transport = this.transportAdapter(this.activeTransportMode);
      const isCancelled = () => this.isCancelled || this.activeSessionId !== session.sessionId;
      const ensureWritable = () => {
        if (isCancelled()) throw new Error('Transfer cancelled');
        if (this.isCancelled) throw new Error('Transfer cancelled');
        transport.ensureWritable();
      };
      const result = await this.outgoing.streamSession(session, {
        chunkSizeBytes: transport.chunkSizeBytes,
        peerSupportsFlowControl:
          decision.streamWindowV2 === true || (this.activeTransportMode === 'relay' && decision.ackFlowControl === true),
        isCancelled,
        ensureWritable,
        sendControl: (peerId, msg) => {
          ensureWritable();
          if (!transport.sendControl(peerId, msg)) throw new Error('Unable to send transfer control message.');
        },
        sendBinary: (peerId, frame) => {
          ensureWritable();
          transport.sendBinary(peerId, frame);
        },
        waitForBackpressure: () => transport.waitForBackpressure(),
        onProgress: (updatedSession, throughputBytesPerSecond) => {
          if (isCancelled()) return;
          this.setState({
            kind: 'Transferring',
            session: updatedSession,
            throughputBytesPerSecond,
          });
        },
      });
      if (!result || this.isCancelled || this.activeSessionId !== session.sessionId) return;

      this.cleanupConnection();
      this.setState({
        kind: 'Completed',
        session: result.finalSession,
        durationMs: result.durationMs,
      });
      await this.recordHistory(result.finalSession, 'COMPLETED', result.durationMs);
      this.options.onToast(
        `Sent ${result.finalSession.items.length} item(s) to ${result.finalSession.peer.name}.`,
      );
    } catch (error) {
      if (this.isCancelled || this.activeSessionId !== session.sessionId) return;
      const message = error instanceof Error ? error.message : 'Unable to complete transfer';
      this.cleanupConnection();
      this.setState({ kind: 'Error', message, retryable: true });
      await this.recordHistory(session, 'FAILED', 0);
    }
  }

  async acceptIncoming(): Promise<void> {
    if (this.state.kind !== 'AwaitingApproval') return;
    const { session, expiresAtMs } = this.state;
    if (Date.now() >= expiresAtMs) {
      this.expireApproval(session);
      return;
    }
    if (this.acceptingSessionId === session.sessionId) return;
    this.acceptingSessionId = session.sessionId;
    const generation = this.receiveGeneration;
    try {
      await this.incoming.startSession(session);
    } catch (error) {
      if (generation === this.receiveGeneration) this.failIncoming(session, error);
      return;
    }
    if (generation !== this.receiveGeneration) return;
    if (Date.now() >= expiresAtMs) {
      this.expireApproval(session);
      return;
    }
    this.acceptingSessionId = null;
    this.clearApprovalTimer();

    if (this.activeTransportMode === 'webrtc' && !this.webRtc.isOpen()) {
      this.cleanupConnection();
      this.setState({ kind: 'Error', message: 'The connection closed before you could accept. Ask the sender to try again.', retryable: true });
      return;
    }

    const sent = this.sendSessionControl(session.peer.peerId, {
      type: 'RESPONSE',
      sessionId: session.sessionId,
      decision: 'ACCEPTED',
      ackFlowControl: true,
      streamWindowV2: this.incomingFlowControl,
    });
    if (!sent) {
      this.cleanupConnection();
      this.setState({ kind: 'Error', message: 'Couldn’t accept the transfer. Ask the sender to try again.', retryable: true });
      await this.recordHistory(session, 'FAILED', 0);
      return;
    }
    this.setState({
      kind: 'Transferring',
      session,
      throughputBytesPerSecond: 0,
    });
    this.resetReceiveIdleTimer(session);
  }

  async declineIncoming(): Promise<void> {
    if (this.state.kind !== 'AwaitingApproval') return;
    const { session } = this.state;
    this.clearApprovalTimer();
    this.sendSessionControl(session.peer.peerId, {
      type: 'RESPONSE',
      sessionId: session.sessionId,
      decision: 'DECLINED',
      reason: 'Declined by receiver',
    });
    this.cleanupConnection();
    this.setState({ kind: 'Idle' });
    await this.recordHistory(session, 'DECLINED', 0);
  }

  async cancelActive(reason = 'Cancelled by user'): Promise<void> {
    this.isCancelled = true;
    this.clearApprovalTimer();

    const session = this.getActiveSession();
    if (session) {
      this.sendSessionControl(session.peer.peerId, {
        type: 'CANCEL',
        sessionId: session.sessionId,
        reason,
      });
    }

    await this.finishCancellation(session, { kind: 'Idle' });
    if (this.state.kind === 'Idle') this.options.onToast('Transfer cancelled.');
  }

  private async finishCancellation(session: TransferSession | null, next: TransferState): Promise<void> {
    const startedAt = session?.isIncoming
      ? this.incoming.getStartedAtMs()
      : this.outgoing.getStartedAtMs();
    const durationMs = Date.now() - startedAt;
    this.cleanupConnection();
    this.setState(next);
    if (session) await this.recordHistory(session, 'CANCELLED', durationMs);
  }

  resetToIdle(): void {
    if (this.state.kind === 'Completed') {
      for (const item of this.state.session.items) {
        if (item.blobUrl) {
          URL.revokeObjectURL(item.blobUrl);
        }
      }
    }
    this.cleanupConnection();
    this.setState({ kind: 'Idle' });
  }

  async handleSignal(
    fromPeerId: string,
    payload: SignalPayload,
    peerLookup: (id: string) => WebPeerDevice | undefined,
  ): Promise<void> {
    if (payload.kind === 'offer') {
      const peer = peerLookup(fromPeerId) ?? {
        peerId: fromPeerId,
        name: 'Nearby Browser',
        os: 'WEB',
        transport: 'webrtc',
        joinedAtMs: Date.now(),
      };
      if (isTransferBusy(this.state)) {
        await this.webRtc.replyBusyToOffer(fromPeerId, payload.sdp);
        return;
      }
      this.cleanupConnection();
      this.isCancelled = false;
      this.activePeer = peer;
      this.activeTransportMode = 'webrtc';
      await this.webRtc.acceptIncomingOffer(fromPeerId, payload.sdp);
      return;
    }

    if (this.activePeer?.peerId !== fromPeerId) return;
    if (payload.kind === 'answer') {
      await this.webRtc.applyAnswer(payload.sdp);
    } else if (payload.kind === 'ice' && payload.candidate) {
      await this.webRtc.addIceCandidate(payload.candidate);
    }
  }

  handleRelayControl(
    fromPeerId: string,
    rawPayload: unknown,
    peerLookup: (id: string) => WebPeerDevice | undefined,
  ): void {
    const parsed = parseWireControlMessage(JSON.stringify(rawPayload));
    if (!parsed) return;

    const peer = peerLookup(fromPeerId) ?? {
      peerId: fromPeerId,
      name: 'Nearby Device',
      os: 'WEB',
      transport: 'relay',
      joinedAtMs: Date.now(),
    };

    if (parsed.type === 'OFFER') {
      if (isTransferBusy(this.state)) {
        this.options.sendRelayControl(fromPeerId, {
          type: 'RESPONSE',
          sessionId: parsed.sessionId,
          decision: 'BUSY',
          reason: 'Receiver is busy',
        });
        return;
      }
      this.cleanupConnection();
      this.isCancelled = false;
      this.activePeer = peer;
      this.activeTransportMode = 'relay';
    }

    this.handleNetworkControl(parsed, peer);
  }

  handlePeerListChanged(peers: WebPeerDevice[]): void {
    if (this.activeTransportMode !== 'relay' || !this.activePeer ||
        peers.some((peer) => peer.peerId === this.activePeer?.peerId)) return;
    this.handleWebRtcConnectionLost();
  }

  handleRelayBinary(fromPeerId: string, payloadBuffer: ArrayBuffer): void {
    if (this.activeTransportMode !== 'relay' || this.activePeer?.peerId !== fromPeerId) {
      return;
    }
    this.handleBinaryChunk(payloadBuffer);
  }

  destroy(): void {
    this.clearApprovalTimer();
    this.cleanupConnection();
  }

  private handleNetworkControl(msg: WireControlMessage, peer: WebPeerDevice): void {
    if (msg.type === 'FILE_START' || msg.type === 'FILE_END') {
      this.queueIncoming(() => this.handleControlMessage(msg, peer));
    } else {
      void this.handleControlMessage(msg, peer);
    }
  }

  private async handleControlMessage(msg: WireControlMessage, peer: WebPeerDevice): Promise<void> {
    if (msg.type !== 'OFFER' && (peer.peerId !== this.activePeer?.peerId || msg.sessionId !== this.activeSessionId)) return;
    switch (msg.type) {
      case 'OFFER': {
        if (isTransferBusy(this.state)) {
          this.sendSessionControl(peer.peerId, {
            type: 'RESPONSE',
            sessionId: msg.sessionId,
            decision: 'BUSY',
          });
          return;
        }
        const session: TransferSession = {
          sessionId: msg.sessionId,
          peer: { ...peer, name: msg.senderName.replace(/[\u0000-\u001f\u007f]/g, '').trim().slice(0, 48) || peer.name, os: msg.senderOs.replace(/[\u0000-\u001f\u007f]/g, '').trim() || peer.os },
          items: msg.items.map(({ id, fileName, mimeType, sizeBytes, kind, relativePath }) => ({
            id,
            fileName: sanitizeReceivedFileName(fileName),
            mimeType,
            sizeBytes,
            kind,
            relativePath: sanitizeRelativePath(relativePath),
            bytesTransferred: 0,
          })),
          isIncoming: true,
        };
        const expiresAtMs = Date.now() + DEFAULT_APPROVAL_TIMEOUT_MS;
        this.activeSessionId = msg.sessionId;
        this.incomingFlowControl = msg.streamWindowV2 === true;
        this.setState({
          kind: 'AwaitingApproval',
          session,
          verificationCode: msg.verificationCode,
          expiresAtMs,
        });
        this.startApprovalTimer(session, expiresAtMs);
        break;
      }
      case 'RESPONSE': {
        if (this.activeSessionId !== msg.sessionId || this.activePeer?.peerId !== peer.peerId || !this.waitingForResponseResolve) return;
        const resolve = this.waitingForResponseResolve;
        this.waitingForResponseResolve = null;
        resolve(msg.decision, msg.reason, msg.ackFlowControl, msg.streamWindowV2);
        break;
      }
      case 'PROGRESS_ACK': {
        if (this.activeSessionId !== msg.sessionId) return;
        this.outgoing.handleProgressAck(
          msg.itemId,
          msg.bytesReceived,
          this.state.kind === 'Transferring',
          (session, throughputBytesPerSecond) => {
            this.setState({ kind: 'Transferring', session, throughputBytesPerSecond });
          },
        );
        break;
      }
      case 'FILE_START':
        if (this.state.kind === 'Transferring' && this.state.session.isIncoming) {
          this.resetReceiveIdleTimer(this.state.session);
          await this.incoming.startItem(msg.itemId);
        }
        break;
      case 'FILE_END': {
        if (this.state.kind !== 'Transferring' || !this.state.session.isIncoming || this.state.session.sessionId !== msg.sessionId) {
          return;
        }
        const incomingSession = this.state.session;
        this.resetReceiveIdleTimer(incomingSession);
        const generation = this.receiveGeneration;
        const startedAtMs = this.incoming.getStartedAtMs();
        const outcome = await this.incoming.finalizeItem(msg.itemId, incomingSession);
        if (generation !== this.receiveGeneration) return;
        if (outcome.allDone) {
          const acknowledged = this.sendSessionControl(outcome.session.peer.peerId, {
            type: 'SESSION_ACK',
            sessionId: msg.sessionId,
          });
          const durationMs = Math.max(1, Date.now() - startedAtMs);
          this.cleanupConnection(true);
          this.setState({ kind: 'Completed', session: outcome.session, durationMs });
          await this.recordHistory(outcome.session, 'COMPLETED', durationMs);
          if (!acknowledged) this.options.onToast('You received the files. Sendrift couldn’t confirm delivery with the sender.');
          else this.options.onToast(
            `Received ${outcome.session.items.length} item(s) from ${outcome.session.peer.name}.`,
          );
        } else {
          this.resetReceiveIdleTimer(outcome.session);
          this.setState({ ...this.state, session: outcome.session });
        }
        break;
      }
      case 'SESSION_ACK': {
        if (this.state.kind === 'Transferring' && !this.state.session.isIncoming) {
          this.outgoing.handleSessionAck();
        }
        break;
      }
      case 'CANCEL': {
        if (this.activeSessionId !== msg.sessionId || this.activePeer?.peerId !== peer.peerId) return;
        this.isCancelled = true;
        await this.finishCancellation(this.getActiveSession(), {
          kind: 'Error',
          message: msg.reason || 'The other device cancelled the transfer.',
          retryable: true,
        });
        break;
      }
    }
  }

  private handleBinaryChunk(buffer: ArrayBuffer): void {
    this.queueIncoming(async () => {
      if (this.state.kind !== 'Transferring' || !this.state.session.isIncoming) return;
      const { session } = this.state;
      this.resetReceiveIdleTimer(session);
      const generation = this.receiveGeneration;
      const outcome = await this.incoming.handleBinaryChunk(buffer, session, this.incomingFlowControl || this.activeTransportMode === 'relay');
      if (generation !== this.receiveGeneration) return;
      if (outcome.progressAck && !this.sendSessionControl(session.peer.peerId, outcome.progressAck)) {
        throw new Error('Sendrift couldn’t confirm how much data arrived.');
      }
      if (outcome.progressUpdate) {
        this.setState({
          kind: 'Transferring',
          session: outcome.progressUpdate.session,
          throughputBytesPerSecond: outcome.progressUpdate.throughputBytesPerSecond,
        });
      }
    }, buffer.byteLength);
  }

  private queueIncoming(work: () => Promise<void>, bytes = 0): void {
    if (this.state.kind !== 'Transferring' || !this.state.session.isIncoming) return;
    const { session } = this.state;
    const generation = this.receiveGeneration;
    if (bytes > MAX_QUEUED_BINARY_BYTES - this.queuedBinaryBytes) {
      this.failIncoming(session, new Error('Incoming data exceeded the receive queue limit.'));
      return;
    }
    this.queuedBinaryBytes += bytes;
    this.receiveQueue = this.receiveQueue.then(async () => {
      if (generation !== this.receiveGeneration) return;
      await work();
    }).catch((error: unknown) => {
      if (generation === this.receiveGeneration) this.failIncoming(session, error);
    }).finally(() => {
      if (generation === this.receiveGeneration) this.queuedBinaryBytes -= bytes;
    });
  }

  private failIncoming(session: TransferSession, error: unknown): void {
    const message = error instanceof Error ? error.message : 'Unable to receive the transfer.';
    this.sendSessionControl(session.peer.peerId, { type: 'CANCEL', sessionId: session.sessionId, reason: message });
    this.cleanupConnection();
    this.setState({ kind: 'Error', message, retryable: true });
    void this.recordHistory(session, 'FAILED', 0);
  }

  private handleWebRtcConnectionLost(): void {
    if (
      this.state.kind === 'Transferring' ||
      this.state.kind === 'WaitingForPeerApproval' ||
      this.state.kind === 'AwaitingApproval'
    ) {
      this.clearApprovalTimer();
      this.cleanupConnection();
      this.setState({
        kind: 'Error',
        message: 'The connection to the other device dropped. Check that both devices are online before trying again.',
        retryable: true,
      });
    }
  }

  private getActiveSession(): TransferSession | null {
    return this.state.kind === 'WaitingForPeerApproval' ||
      this.state.kind === 'AwaitingApproval' ||
      this.state.kind === 'Transferring'
      ? this.state.session
      : null;
  }

  private resolvePendingWaiters(decision: 'ACCEPTED' | 'DECLINED' | 'BUSY', reason?: string): void {
    if (this.waitingForResponseResolve) {
      this.waitingForResponseResolve(decision, reason);
      this.waitingForResponseResolve = null;
    }
    this.outgoing.abort();
  }

  private transportAdapter(mode: 'webrtc' | 'relay'): TransferTransportAdapter {
    if (mode === 'relay') {
      return {
        chunkSizeBytes: RELAY_CHUNK_SIZE_BYTES,
        ensureWritable: () => {
          if (this.isCancelled) throw new Error('Transfer cancelled');
        },
        sendControl: (targetPeerId, message) => {
          try {
            return this.options.sendRelayControl(targetPeerId, message);
          } catch {
            return false;
          }
        },
        sendBinary: (targetPeerId, frame) => {
          if (!this.options.sendRelayBinary(targetPeerId, frame)) {
            throw new Error('Relay connection lost');
          }
        },
        waitForBackpressure: async () => {
          while (this.options.getRelayBufferedAmount() > RELAY_BUFFERED_HIGH_WATER) {
            await new Promise((resolve) => globalThis.setTimeout(resolve, RELAY_BUFFER_POLL_MS));
          }
        },
      };
    }
    return {
      chunkSizeBytes: CHUNK_SIZE_BYTES,
      ensureWritable: () => {
        if (this.isCancelled) throw new Error('Transfer cancelled');
        if (!this.webRtc.isOpen()) throw new Error('Peer connection closed');
      },
      sendControl: (_targetPeerId, message) => {
        try {
          return this.webRtc.sendControl(message);
        } catch {
          return false;
        }
      },
      sendBinary: (_targetPeerId, frame) => {
        this.webRtc.sendBinary(frame);
      },
      waitForBackpressure: async () => {
        if (this.webRtc.isBufferedHigh()) {
          await this.webRtc.waitForBufferLow();
        }
      },
    };
  }

  private sendSessionControl(targetPeerId: string, message: WireControlMessage): boolean {
    return this.transportAdapter(this.activeTransportMode).sendControl(targetPeerId, message);
  }

  private waitForOfferResponse(): Promise<{
    decision: 'ACCEPTED' | 'DECLINED' | 'BUSY';
    reason?: string;
    ackFlowControl?: boolean;
    streamWindowV2?: boolean;
  }> {
    return new Promise((resolve) => {
      this.waitingForResponseResolve = (decision, reason, ackFlowControl, streamWindowV2) => {
        resolve({ decision, reason, ackFlowControl, streamWindowV2 });
      };
    });
  }

  private startApprovalTimer(session: TransferSession, expiresAtMs: number): void {
    this.clearApprovalTimer();
    this.approvalTimer = globalThis.setTimeout(
      () => this.expireApproval(session),
      Math.max(0, expiresAtMs - Date.now()),
    );
  }

  private expireApproval(session: TransferSession): void {
    if (this.activeSessionId !== session.sessionId) return;
    if (session.isIncoming) {
      this.sendSessionControl(session.peer.peerId, {
        type: 'RESPONSE',
        sessionId: session.sessionId,
        decision: 'DECLINED',
        reason: 'Timed out waiting for approval',
      });
    }
    this.cleanupConnection();
    this.setState({
      kind: 'Error',
      message: session.isIncoming
        ? 'This request expired. Ask the sender to send it again.'
        : 'The recipient didn’t respond within 45 seconds. Send a new request when they’re ready.',
      retryable: true,
    });
    void this.recordHistory(session, session.isIncoming ? 'DECLINED' : 'FAILED', 0);
  }

  private clearApprovalTimer(): void {
    if (this.approvalTimer !== null) {
      globalThis.clearTimeout(this.approvalTimer);
      this.approvalTimer = null;
    }
  }

  private resetReceiveIdleTimer(session: TransferSession): void {
    this.clearReceiveIdleTimer();
    if (this.idleTimeoutMs <= 0) return;
    const generation = this.receiveGeneration;
    this.receiveIdleTimer = globalThis.setTimeout(() => {
      if (
        generation !== this.receiveGeneration ||
        this.activeSessionId !== session.sessionId ||
        this.state.kind !== 'Transferring' ||
        !this.state.session.isIncoming
      ) {
        return;
      }
      this.failIncoming(session, new Error('File transfer timed out'));
    }, this.idleTimeoutMs);
  }

  private clearReceiveIdleTimer(): void {
    if (this.receiveIdleTimer !== null) {
      globalThis.clearTimeout(this.receiveIdleTimer);
      this.receiveIdleTimer = null;
    }
  }

  private cleanupConnection(preserveDownloads = false): void {
    this.receiveGeneration += 1;
    this.incomingFlowControl = false;
    this.queuedBinaryBytes = 0;
    this.acceptingSessionId = null;
    this.clearApprovalTimer();
    this.clearReceiveIdleTimer();
    this.resolvePendingWaiters('DECLINED');
    this.activePeer = null;
    this.activeSessionId = null;
    this.activeTransportMode = 'webrtc';
    this.waitingForResponseResolve = null;
    if (!preserveDownloads) this.incoming.clear();
    this.outgoing.reset();
    this.webRtc.close();
  }

  private async recordHistory(
    session: TransferSession,
    status: TransferRecordStatus,
    durationMs: number,
  ): Promise<void> {
    const totalBytes = session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
    const folderName = extractRootFolderName(session.items);
    const itemSnapshots: TransferHistoryItemSnapshot[] = await Promise.all(
      session.items.slice(0, 200).map(async (item) => ({
        id: item.id,
        fileName: item.fileName,
        relativePath: item.relativePath,
        mimeType: item.mimeType,
        sizeBytes: item.sizeBytes,
        kind: item.kind,
        textContent: item.textContent?.slice(0, 16_384),
        previewDataUrl:
          status === 'COMPLETED' && item.mimeType.startsWith('image/')
            ? await buildImageThumbnailDataUrl(item)
            : undefined,
      })),
    );
    const record: TransferHistoryRecord = {
      id: generateId(),
      sessionId: session.sessionId,
      peerName: session.peer.name,
      peerOs: session.peer.os,
      direction: session.isIncoming ? 'RECEIVED' : 'SENT',
      status,
      totalBytes,
      itemCount: session.items.length,
      summary: folderName ?? summarizeSessionItems(session.items),
      folderName,
      items: itemSnapshots,
      timestampMs: Date.now(),
      durationMs: Math.max(0, durationMs),
    };
    try {
      await this.options.historyStore.addRecord(record);
      if (status === 'COMPLETED' && this.options.historyStore.saveItemBlob) {
        for (const item of session.items) {
          if (item.sizeBytes <= 0 || item.sizeBytes > MAX_HISTORY_BLOB_BYTES) continue;
          try {
            const blob =
              item.file ??
              (item.blobUrl ? await fetch(item.blobUrl).then((res) => res.blob()) : null);
            if (blob) {
              await this.options.historyStore.saveItemBlob(record.id, item.id, blob, record.timestampMs);
            }
          } catch {
            // Ignore per-item blob caching failures
          }
        }
      }
      this.options.onHistoryUpdated();
    } catch {
      this.options.onToast('Couldn’t save this transfer in history.');
    }
  }

  private setState(next: TransferState): void {
    this.state = next;
    this.options.onStateChange(next);
  }
}

async function buildImageThumbnailDataUrl(item: TransferItem): Promise<string | undefined> {
  if (typeof document === 'undefined') return undefined;
  const sourceUrl = item.blobUrl ?? (item.file ? URL.createObjectURL(item.file) : null);
  if (!sourceUrl) return undefined;
  const shouldRevoke = !item.blobUrl;
  try {
    const img = await new Promise<HTMLImageElement>((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new Error('Image load failed'));
      el.src = sourceUrl;
    });
    const maxDim = 320;
    const scale = Math.min(1, maxDim / Math.max(img.naturalWidth || 1, img.naturalHeight || 1));
    const width = Math.max(1, Math.round((img.naturalWidth || maxDim) * scale));
    const height = Math.max(1, Math.round((img.naturalHeight || maxDim) * scale));
    const canvas = document.createElement('canvas');
    canvas.width = width;
    canvas.height = height;
    const ctx = canvas.getContext('2d');
    if (!ctx) return undefined;
    ctx.drawImage(img, 0, 0, width, height);
    const dataUrl = canvas.toDataURL('image/jpeg', 0.72);
    return dataUrl.length <= 220_000 ? dataUrl : undefined;
  } catch {
    return undefined;
  } finally {
    if (shouldRevoke) URL.revokeObjectURL(sourceUrl);
  }
}

function toWireItemMeta(item: TransferItem): WireTransferItemMeta {
  return {
    id: item.id,
    fileName: item.fileName,
    mimeType: item.mimeType,
    sizeBytes: item.sizeBytes,
    kind: item.kind,
    relativePath: item.relativePath,
    textContent: item.textContent,
  };
}
