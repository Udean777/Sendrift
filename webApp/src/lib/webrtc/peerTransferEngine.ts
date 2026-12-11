import type { HistoryStore } from '../storage/historyDb';
import {
  DEFAULT_APPROVAL_TIMEOUT_MS,
  type TransferHistoryRecord,
  type TransferItem,
  type TransferRecordStatus,
  type TransferSession,
  type TransferState,
  type WebPeerDevice,
  generateId,
  generateVerificationCode,
  isTransferBusy,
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
}

export class PeerTransferEngine {
  private state: TransferState = { kind: 'Idle' };
  private activePeer: WebPeerDevice | null = null;
  private activeSessionId: string | null = null;
  private activeTransportMode: 'webrtc' | 'relay' = 'webrtc';
  private approvalTimer: ReturnType<typeof globalThis.setTimeout> | null = null;
  private isCancelled = false;
  private waitingForResponseResolve:
    | ((decision: 'ACCEPTED' | 'DECLINED' | 'BUSY', reason?: string, ackFlowControl?: boolean) => void)
    | null = null;

  private readonly webRtc: WebRtcSessionTransport;
  private readonly incoming = new IncomingTransferAssembler();
  private readonly outgoing = new OutgoingTransferStreamer();

  constructor(private readonly options: PeerTransferEngineOptions) {
    this.webRtc = new WebRtcSessionTransport({
      sendSignal: options.sendSignal,
      onControlMessage: (msg) => {
        if (this.activePeer) {
          void this.handleControlMessage(msg, this.activePeer);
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
        await this.webRtc.openOutgoing(session.peer.peerId, expiresAtMs);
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

      const isCancelled = () => this.isCancelled || this.activeSessionId !== session.sessionId;
      const ensureWritable = () => {
        if (isCancelled()) throw new Error('Transfer cancelled');
        this.ensureTransportWritable();
      };
      const result = await this.outgoing.streamSession(session, {
        mode: this.activeTransportMode,
        peerSupportsFlowControl:
          this.activeTransportMode === 'relay' && decision.ackFlowControl === true,
        isCancelled,
        ensureWritable,
        sendControl: (peerId, msg) => {
          ensureWritable();
          if (!this.sendSessionControl(peerId, msg)) throw new Error('Unable to send transfer control message.');
        },
        sendBinary: (peerId, frame) => {
          ensureWritable();
          this.sendBinaryFrame(peerId, frame);
        },
        getRelayBufferedAmount: () => this.options.getRelayBufferedAmount(),
        isWebRtcBufferedHigh: () => this.webRtc.isBufferedHigh(),
        waitForWebRtcBufferLow: () => this.webRtc.waitForBufferLow(),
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
    const { session } = this.state;
    this.clearApprovalTimer();

    if (this.activeTransportMode === 'webrtc' && !this.webRtc.isOpen()) {
      this.cleanupConnection();
      this.setState({ kind: 'Error', message: 'Peer connection closed before accept.', retryable: true });
      return;
    }

    const sent = this.sendSessionControl(session.peer.peerId, {
      type: 'RESPONSE',
      sessionId: session.sessionId,
      decision: 'ACCEPTED',
      ackFlowControl: true,
    });
    if (!sent) {
      this.cleanupConnection();
      this.setState({ kind: 'Error', message: 'Unable to accept transfer.', retryable: true });
      await this.recordHistory(session, 'FAILED', 0);
      return;
    }
    this.incoming.startSession(session);
    this.setState({
      kind: 'Transferring',
      session,
      throughputBytesPerSecond: 0,
    });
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

    void this.handleControlMessage(parsed, peer);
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

  private async handleControlMessage(msg: WireControlMessage, peer: WebPeerDevice): Promise<void> {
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
          peer: { ...peer, name: msg.senderName || peer.name, os: msg.senderOs || peer.os },
          items: msg.items.map((item) => ({ ...item, bytesTransferred: 0 })),
          isIncoming: true,
        };
        const expiresAtMs = Date.now() + DEFAULT_APPROVAL_TIMEOUT_MS;
        this.activeSessionId = msg.sessionId;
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
        resolve(msg.decision, msg.reason, msg.ackFlowControl);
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
        break;
      case 'FILE_END': {
        if (this.state.kind !== 'Transferring' || this.state.session.sessionId !== msg.sessionId) {
          return;
        }
        const outcome = this.incoming.finalizeItem(msg.itemId, this.state.session);
        if (!outcome) return;
        if (outcome.allDone) {
          const acknowledged = this.sendSessionControl(outcome.session.peer.peerId, {
            type: 'SESSION_ACK',
            sessionId: msg.sessionId,
          });
          const durationMs = Math.max(1, Date.now() - this.incoming.getStartedAtMs());
          this.cleanupConnection();
          this.setState({ kind: 'Completed', session: outcome.session, durationMs });
          await this.recordHistory(outcome.session, 'COMPLETED', durationMs);
          if (!acknowledged) this.options.onToast('Files received, but confirmation could not be sent.');
          else this.options.onToast(
            `Received ${outcome.session.items.length} item(s) from ${outcome.session.peer.name}.`,
          );
        } else {
          this.setState({ ...this.state, session: outcome.session });
        }
        break;
      }
      case 'SESSION_ACK': {
        if (this.activeSessionId === msg.sessionId) {
          this.outgoing.handleSessionAck();
        }
        break;
      }
      case 'CANCEL': {
        if (this.activeSessionId !== msg.sessionId || this.activePeer?.peerId !== peer.peerId) return;
        this.isCancelled = true;
        await this.finishCancellation(this.getActiveSession(), {
          kind: 'Error',
          message: msg.reason || 'Transfer was cancelled by peer.',
          retryable: true,
        });
        break;
      }
    }
  }

  private handleBinaryChunk(buffer: ArrayBuffer): void {
    if (this.state.kind !== 'Transferring') return;
    const outcome = this.incoming.handleBinaryChunk(
      buffer,
      this.state.session,
      this.activeTransportMode === 'relay',
    );
    if (!outcome) return;
    if (outcome.progressAck && !this.sendSessionControl(this.state.session.peer.peerId, outcome.progressAck)) {
      const { session } = this.state;
      this.cleanupConnection();
      this.setState({ kind: 'Error', message: 'Unable to confirm transfer progress.', retryable: true });
      void this.recordHistory(session, 'FAILED', 0);
      return;
    }
    if (outcome.progressUpdate) {
      this.setState({
        kind: 'Transferring',
        session: outcome.progressUpdate.session,
        throughputBytesPerSecond: outcome.progressUpdate.throughputBytesPerSecond,
      });
    }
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
        message: 'Peer-to-peer connection lost during transfer.',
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

  private ensureTransportWritable(): void {
    if (this.isCancelled) throw new Error('Transfer cancelled');
    if (this.activeTransportMode === 'webrtc' && !this.webRtc.isOpen()) {
      throw new Error('Peer connection closed');
    }
  }

  private sendBinaryFrame(targetPeerId: string, frame: Uint8Array): void {
    if (this.activeTransportMode === 'relay') {
      if (!this.options.sendRelayBinary(targetPeerId, frame)) {
        throw new Error('Relay connection lost');
      }
      return;
    }
    this.webRtc.sendBinary(frame);
  }

  private sendSessionControl(targetPeerId: string, message: WireControlMessage): boolean {
    try {
      return this.activeTransportMode === 'relay'
        ? this.options.sendRelayControl(targetPeerId, message)
        : this.webRtc.sendControl(message);
    } catch {
      return false;
    }
  }

  private waitForOfferResponse(): Promise<{
    decision: 'ACCEPTED' | 'DECLINED' | 'BUSY';
    reason?: string;
    ackFlowControl?: boolean;
  }> {
    return new Promise((resolve) => {
      this.waitingForResponseResolve = (decision, reason, ackFlowControl) => {
        resolve({ decision, reason, ackFlowControl });
      };
    });
  }

  private startApprovalTimer(session: TransferSession, expiresAtMs: number): void {
    this.clearApprovalTimer();
    this.approvalTimer = globalThis.setTimeout(() => {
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
        message: 'Transfer approval timed out after 45 seconds.',
        retryable: true,
      });
      void this.recordHistory(session, session.isIncoming ? 'DECLINED' : 'FAILED', 0);
    }, Math.max(0, expiresAtMs - Date.now()));
  }

  private clearApprovalTimer(): void {
    if (this.approvalTimer !== null) {
      globalThis.clearTimeout(this.approvalTimer);
      this.approvalTimer = null;
    }
  }

  private cleanupConnection(): void {
    this.clearApprovalTimer();
    this.resolvePendingWaiters('DECLINED');
    this.activePeer = null;
    this.activeSessionId = null;
    this.activeTransportMode = 'webrtc';
    this.waitingForResponseResolve = null;
    this.incoming.clear();
    this.outgoing.reset();
    this.webRtc.close();
  }

  private async recordHistory(
    session: TransferSession,
    status: TransferRecordStatus,
    durationMs: number,
  ): Promise<void> {
    const totalBytes = session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
    const record: TransferHistoryRecord = {
      id: `${session.sessionId}-${Date.now()}`,
      sessionId: session.sessionId,
      peerName: session.peer.name,
      peerOs: session.peer.os,
      direction: session.isIncoming ? 'RECEIVED' : 'SENT',
      status,
      totalBytes,
      itemCount: session.items.length,
      summary: summarizeSessionItems(session.items),
      timestampMs: Date.now(),
      durationMs: Math.max(0, durationMs),
    };
    try {
      await this.options.historyStore.addRecord(record);
      this.options.onHistoryUpdated();
    } catch {
      this.options.onToast('Unable to save transfer history.');
    }
  }

  private setState(next: TransferState): void {
    this.state = next;
    this.options.onStateChange(next);
  }
}

function toWireItemMeta(item: TransferItem): WireTransferItemMeta {
  return {
    id: item.id,
    fileName: item.fileName,
    mimeType: item.mimeType,
    sizeBytes: item.sizeBytes,
    kind: item.kind,
    textContent: item.textContent,
  };
}
