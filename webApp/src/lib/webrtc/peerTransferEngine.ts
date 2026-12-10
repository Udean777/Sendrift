import type { HistoryStore } from '../storage/historyDb';
import {
  CHUNK_SIZE_BYTES,
  DEFAULT_APPROVAL_TIMEOUT_MS,
  RELAY_CHUNK_SIZE_BYTES,
  type TransferHistoryRecord,
  type TransferItem,
  type TransferRecordStatus,
  type TransferSession,
  type TransferState,
  type WebPeerDevice,
  generateId,
  generateVerificationCode,
  summarizeSessionItems,
} from '../transfer/models';
import {
  type WireControlMessage,
  type WireTransferItemMeta,
  decodeBinaryChunkFrame,
  encodeBinaryChunkFrame,
  parseWireControlMessage,
} from '../transfer/wireProtocol';
import type { SignalPayload } from './signalingClient';

const RTC_CONFIG: RTCConfiguration = {
  iceServers: [
    { urls: 'stun:stun.cloudflare.com:3478' },
    { urls: 'stun:stun.l.google.com:19302' },
  ],
};

const BUFFERED_LOW_THRESHOLD = 256 * 1024;
const BUFFERED_HIGH_WATER = 512 * 1024;
const RELAY_BUFFERED_HIGH_WATER = 2 * 1024 * 1024;
const RELAY_BUFFER_POLL_MS = 5;
const FILE_READ_SLAB_BYTES = 1024 * 1024;
const PROGRESS_EMIT_INTERVAL_MS = 100;
const FLOW_WINDOW_BYTES = 2 * 1024 * 1024;
const FLOW_ACK_INTERVAL_BYTES = 512 * 1024;
const STALL_ACK_TIMEOUT_MS = 30_000;

interface IncomingBufferAccumulator {
  item: TransferItem;
  chunks: Uint8Array[];
  receivedBytes: number;
  lastAckedBytes: number;
}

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
  private pc: RTCPeerConnection | null = null;
  private channel: RTCDataChannel | null = null;
  private activePeerId: string | null = null;
  private activeSessionId: string | null = null;
  private activeTransportMode: 'webrtc' | 'relay' = 'webrtc';
  private pendingIceCandidates: RTCIceCandidateInit[] = [];
  private approvalTimer: ReturnType<typeof globalThis.setTimeout> | null = null;
  private transferStartMs = 0;
  private lastProgressEmitMs = 0;
  private bytesSentOrReceived = 0;
  private isCancelled = false;
  private incomingBuffers = new Map<string, IncomingBufferAccumulator>();
  private peerSupportsFlowControl = false;
  private confirmedBytesByItem = new Map<string, number>();
  private totalConfirmedBytes = 0;
  private lastFlowAckAtMs = 0;
  private sessionAckReceived = false;
  private outgoingSession: TransferSession | null = null;
  private waitingForFlowAckResolve: (() => void) | null = null;
  private waitingForAckResolve: (() => void) | null = null;
  private waitingForResponseResolve:
    | ((decision: 'ACCEPTED' | 'DECLINED' | 'BUSY', reason?: string, ackFlowControl?: boolean) => void)
    | null = null;

  constructor(private readonly options: PeerTransferEngineOptions) {}

  getState(): TransferState {
    return this.state;
  }

  prepareSend(peer: WebPeerDevice, items: TransferItem[]): void {
    if (this.state.kind !== 'Idle' && this.state.kind !== 'Completed' && this.state.kind !== 'Error') {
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
    this.activePeerId = session.peer.peerId;
    this.activeSessionId = session.sessionId;
    this.activeTransportMode = transportMode;
    this.setState({
      kind: 'WaitingForPeerApproval',
      session,
      verificationCode,
      expiresAtMs,
    });

    this.startApprovalTimer(session, 'COMPLETED', false);

    try {
      let dc: RTCDataChannel | null = null;
      if (transportMode === 'webrtc') {
        const pc = this.createPeerConnection(session.peer.peerId);
        dc = pc.createDataChannel('sendrift-transfer', { ordered: true });
        this.attachDataChannel(dc, session.peer);

        const offer = await pc.createOffer();
        await pc.setLocalDescription(offer);
        if (offer.sdp) {
          this.options.sendSignal(session.peer.peerId, { kind: 'offer', sdp: offer.sdp });
        }

        await this.waitForChannelOpen(dc, DEFAULT_APPROVAL_TIMEOUT_MS);
        if (this.isCancelled || this.activeSessionId !== session.sessionId) return;
      }

      const local = this.options.getLocalIdentity();
      const offerMsg: WireControlMessage = {
        type: 'OFFER',
        sessionId: session.sessionId,
        verificationCode,
        senderName: local.name,
        senderOs: local.os,
        items: session.items.map(toWireItemMeta),
        ackFlowControl: true,
      };
      this.sendSessionControl(session.peer.peerId, offerMsg);

      const decision = await this.waitForOfferResponse(DEFAULT_APPROVAL_TIMEOUT_MS);
      this.clearApprovalTimer();

      if (this.isCancelled || this.activeSessionId !== session.sessionId) return;

      if (decision.decision !== 'ACCEPTED') {
        const status: TransferRecordStatus = decision.decision === 'DECLINED' ? 'DECLINED' : 'FAILED';
        const message =
          decision.decision === 'BUSY'
            ? `${session.peer.name} is busy with another transfer.`
            : decision.reason || `${session.peer.name} declined the transfer.`;
        await this.recordHistory(session, status, 0);
        this.cleanupConnection();
        this.setState({ kind: 'Error', message, retryable: true });
        return;
      }

      this.peerSupportsFlowControl =
        this.activeTransportMode === 'relay' && decision.ackFlowControl === true;
      await this.streamOutgoingSession(dc, session);
    } catch (error) {
      this.clearApprovalTimer();
      if (this.isCancelled) return;
      const message = error instanceof Error ? error.message : 'Unable to complete transfer';
      await this.recordHistory(session, 'FAILED', 0);
      this.cleanupConnection();
      this.setState({ kind: 'Error', message, retryable: true });
    }
  }

  async acceptIncoming(): Promise<void> {
    if (this.state.kind !== 'AwaitingApproval') return;
    const { session } = this.state;
    this.clearApprovalTimer();

    if (
      this.activeTransportMode === 'webrtc' &&
      (!this.channel || this.channel.readyState !== 'open')
    ) {
      this.cleanupConnection();
      this.setState({ kind: 'Error', message: 'Peer connection closed before accept.', retryable: true });
      return;
    }

    this.transferStartMs = Date.now();
    this.lastProgressEmitMs = 0;
    this.bytesSentOrReceived = 0;
    this.incomingBuffers.clear();

    for (const item of session.items) {
      this.incomingBuffers.set(item.id, {
        item,
        chunks: [],
        receivedBytes: 0,
        lastAckedBytes: 0,
      });
    }

    this.setState({
      kind: 'Transferring',
      session,
      throughputBytesPerSecond: 0,
    });

    this.sendSessionControl(session.peer.peerId, {
      type: 'RESPONSE',
      sessionId: session.sessionId,
      decision: 'ACCEPTED',
      ackFlowControl: true,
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
    await this.recordHistory(session, 'DECLINED', 0);
    this.cleanupConnection();
    this.setState({ kind: 'Idle' });
  }

  async cancelActive(reason = 'Cancelled by user'): Promise<void> {
    this.isCancelled = true;
    this.clearApprovalTimer();

    const current = this.state;
    const session =
      current.kind === 'WaitingForPeerApproval' ||
      current.kind === 'AwaitingApproval' ||
      current.kind === 'Transferring'
        ? current.session
        : null;

    if (session) {
      this.sendSessionControl(session.peer.peerId, {
        type: 'CANCEL',
        sessionId: session.sessionId,
        reason,
      });
    }

    if (this.waitingForResponseResolve) {
      this.waitingForResponseResolve('DECLINED', reason);
      this.waitingForResponseResolve = null;
    }
    this.notifyFlowAckWaiter();
    if (this.waitingForAckResolve) {
      this.waitingForAckResolve();
      this.waitingForAckResolve = null;
    }

    if (session) {
      await this.recordHistory(session, 'CANCELLED', Date.now() - this.transferStartMs);
    }
    this.cleanupConnection();
    this.setState({ kind: 'Idle' });
    this.options.onToast('Transfer cancelled.');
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

      const busy =
        this.state.kind !== 'Idle' &&
        this.state.kind !== 'Completed' &&
        this.state.kind !== 'Error';

      if (busy) {
        const tempPc = new RTCPeerConnection(RTC_CONFIG);
        tempPc.ondatachannel = (event) => {
          const ch = event.channel;
          ch.onmessage = (msgEvent) => {
            if (typeof msgEvent.data !== 'string') return;
            const parsed = parseWireControlMessage(msgEvent.data);
            if (parsed?.type === 'OFFER') {
              this.sendControl(ch, {
                type: 'RESPONSE',
                sessionId: parsed.sessionId,
                decision: 'BUSY',
                reason: 'Receiver is busy',
              });
              window.setTimeout(() => tempPc.close(), 300);
            }
          };
        };
        await tempPc.setRemoteDescription({ type: 'offer', sdp: payload.sdp });
        const answer = await tempPc.createAnswer();
        await tempPc.setLocalDescription(answer);
        if (answer.sdp) {
          this.options.sendSignal(fromPeerId, { kind: 'answer', sdp: answer.sdp });
        }
        return;
      }

      this.cleanupConnection();
      this.isCancelled = false;
      this.activePeerId = fromPeerId;
      this.activeTransportMode = 'webrtc';

      const pc = this.createPeerConnection(fromPeerId);
      pc.ondatachannel = (event) => {
        this.attachDataChannel(event.channel, peer);
      };

      await pc.setRemoteDescription({ type: 'offer', sdp: payload.sdp });
      await this.flushPendingIce(pc);

      const answer = await pc.createAnswer();
      await pc.setLocalDescription(answer);
      if (answer.sdp) {
        this.options.sendSignal(fromPeerId, { kind: 'answer', sdp: answer.sdp });
      }
      return;
    }

    if (payload.kind === 'answer' && this.pc && this.activePeerId === fromPeerId) {
      await this.pc.setRemoteDescription({ type: 'answer', sdp: payload.sdp });
      await this.flushPendingIce(this.pc);
      return;
    }

    if (payload.kind === 'ice' && this.pc && this.activePeerId === fromPeerId && payload.candidate) {
      if (this.pc.remoteDescription) {
        try {
          await this.pc.addIceCandidate(payload.candidate);
        } catch {
          // Ignore late ICE candidates
        }
      } else {
        this.pendingIceCandidates.push(payload.candidate);
      }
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
      const busy =
        this.state.kind !== 'Idle' &&
        this.state.kind !== 'Completed' &&
        this.state.kind !== 'Error';
      if (busy) {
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
      this.activePeerId = fromPeerId;
      this.activeTransportMode = 'relay';
    }

    void this.handleControlMessage(parsed, peer);
  }

  handleRelayBinary(fromPeerId: string, payloadBuffer: ArrayBuffer): void {
    if (this.activeTransportMode !== 'relay' || this.activePeerId !== fromPeerId) {
      return;
    }
    this.handleBinaryChunk(payloadBuffer);
  }

  destroy(): void {
    this.clearApprovalTimer();
    this.cleanupConnection();
  }

  private createPeerConnection(targetPeerId: string): RTCPeerConnection {
    const pc = new RTCPeerConnection(RTC_CONFIG);
    this.pc = pc;
    this.pendingIceCandidates = [];

    pc.onicecandidate = (event) => {
      if (event.candidate) {
        this.options.sendSignal(targetPeerId, {
          kind: 'ice',
          candidate: event.candidate.toJSON(),
        });
      }
    };

    pc.onconnectionstatechange = () => {
      if (pc !== this.pc) return;
      if (pc.connectionState === 'failed' || pc.connectionState === 'disconnected') {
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
    };

    return pc;
  }

  private attachDataChannel(dc: RTCDataChannel, peer: WebPeerDevice): void {
    this.channel = dc;
    dc.binaryType = 'arraybuffer';
    dc.bufferedAmountLowThreshold = BUFFERED_LOW_THRESHOLD;

    dc.onmessage = (event) => {
      if (dc !== this.channel) return;
      if (typeof event.data === 'string') {
        const msg = parseWireControlMessage(event.data);
        if (msg) {
          void this.handleControlMessage(msg, peer);
        }
      } else if (event.data instanceof ArrayBuffer) {
        this.handleBinaryChunk(event.data);
      }
    };
  }

  private async handleControlMessage(msg: WireControlMessage, peer: WebPeerDevice): Promise<void> {
    switch (msg.type) {
      case 'OFFER': {
        const busy =
          this.state.kind !== 'Idle' &&
          this.state.kind !== 'Completed' &&
          this.state.kind !== 'Error';
        if (busy) {
          this.sendSessionControl(peer.peerId, {
            type: 'RESPONSE',
            sessionId: msg.sessionId,
            decision: 'BUSY',
          });
          return;
        }

        const resolvedPeer: WebPeerDevice = {
          ...peer,
          name: msg.senderName || peer.name,
          os: msg.senderOs || peer.os,
        };
        const items: TransferItem[] = msg.items.map((item) => ({
          id: item.id,
          fileName: item.fileName,
          mimeType: item.mimeType,
          sizeBytes: item.sizeBytes,
          bytesTransferred: 0,
          kind: item.kind,
          textContent: item.textContent,
        }));
        const session: TransferSession = {
          sessionId: msg.sessionId,
          peer: resolvedPeer,
          items,
          isIncoming: true,
        };
        this.activeSessionId = msg.sessionId;
        const expiresAtMs = Date.now() + DEFAULT_APPROVAL_TIMEOUT_MS;
        this.setState({
          kind: 'AwaitingApproval',
          session,
          verificationCode: msg.verificationCode,
          expiresAtMs,
        });
        this.startApprovalTimer(session, 'DECLINED', true);
        break;
      }

      case 'RESPONSE': {
        if (this.activeSessionId !== msg.sessionId) return;
        if (this.waitingForResponseResolve) {
          const resolve = this.waitingForResponseResolve;
          this.waitingForResponseResolve = null;
          resolve(msg.decision, msg.reason, msg.ackFlowControl);
        }
        break;
      }

      case 'PROGRESS_ACK': {
        if (this.activeSessionId !== msg.sessionId) return;
        const prev = this.confirmedBytesByItem.get(msg.itemId) ?? 0;
        const clamped = Math.max(prev, msg.bytesReceived);
        const delta = clamped - prev;
        if (delta > 0) {
          this.confirmedBytesByItem.set(msg.itemId, clamped);
          this.totalConfirmedBytes += delta;
        }
        this.lastFlowAckAtMs = Date.now();
        this.notifyFlowAckWaiter();

        if (
          this.peerSupportsFlowControl &&
          this.outgoingSession &&
          this.state.kind === 'Transferring'
        ) {
          const targetItem = this.outgoingSession.items.find((it) => it.id === msg.itemId);
          const isItemComplete = targetItem ? clamped >= targetItem.sizeBytes : false;
          const now = this.lastFlowAckAtMs;
          if (
            isItemComplete ||
            this.lastProgressEmitMs === 0 ||
            now - this.lastProgressEmitMs >= PROGRESS_EMIT_INTERVAL_MS
          ) {
            this.lastProgressEmitMs = now;
            const elapsedSec = Math.max(0.1, (now - this.transferStartMs) / 1000);
            const throughput = Math.round(this.totalConfirmedBytes / elapsedSec);
            this.outgoingSession = {
              ...this.outgoingSession,
              items: this.outgoingSession.items.map((it) =>
                it.id === msg.itemId
                  ? { ...it, bytesTransferred: Math.min(clamped, it.sizeBytes) }
                  : it,
              ),
            };
            this.setState({
              kind: 'Transferring',
              session: this.outgoingSession,
              throughputBytesPerSecond: throughput,
            });
          }
        }
        break;
      }

      case 'FILE_START': {
        break;
      }

      case 'FILE_END': {
        if (this.state.kind !== 'Transferring' || this.state.session.sessionId !== msg.sessionId) {
          return;
        }
        const acc = this.incomingBuffers.get(msg.itemId);
        if (!acc) return;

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

        const updatedItems = this.state.session.items.map((item) =>
          item.id === msg.itemId ? updatedItem : item,
        );
        const updatedSession: TransferSession = {
          ...this.state.session,
          items: updatedItems,
        };

        const allDone = updatedItems.every((item) => {
          const buf = this.incomingBuffers.get(item.id);
          return (
            item.bytesTransferred >= item.sizeBytes ||
            (buf && item.blobUrl !== undefined) ||
            item.textContent !== undefined
          );
        });

        if (
          allDone &&
          updatedItems.every((item) => item.bytesTransferred >= item.sizeBytes || item.sizeBytes === 0)
        ) {
          this.sendSessionControl(updatedSession.peer.peerId, {
            type: 'SESSION_ACK',
            sessionId: msg.sessionId,
          });
          const durationMs = Math.max(1, Date.now() - this.transferStartMs);
          await this.recordHistory(updatedSession, 'COMPLETED', durationMs);
          this.cleanupConnection();
          this.setState({
            kind: 'Completed',
            session: updatedSession,
            durationMs,
          });
          this.options.onToast(
            `Received ${updatedItems.length} item(s) from ${updatedSession.peer.name}.`,
          );
        } else {
          this.setState({
            ...this.state,
            session: updatedSession,
          });
        }
        break;
      }

      case 'SESSION_ACK': {
        if (this.activeSessionId === msg.sessionId) {
          this.sessionAckReceived = true;
          this.lastFlowAckAtMs = Date.now();
          this.notifyFlowAckWaiter();
          if (this.waitingForAckResolve) {
            const resolve = this.waitingForAckResolve;
            this.waitingForAckResolve = null;
            resolve();
          }
        }
        break;
      }

      case 'CANCEL': {
        if (this.activeSessionId !== msg.sessionId) return;
        this.isCancelled = true;
        this.clearApprovalTimer();
        const session =
          this.state.kind === 'WaitingForPeerApproval' ||
          this.state.kind === 'AwaitingApproval' ||
          this.state.kind === 'Transferring'
            ? this.state.session
            : null;
        if (session) {
          await this.recordHistory(session, 'CANCELLED', Date.now() - this.transferStartMs);
        }
        if (this.waitingForResponseResolve) {
          this.waitingForResponseResolve('DECLINED', msg.reason ?? 'Cancelled by peer');
          this.waitingForResponseResolve = null;
        }
        this.notifyFlowAckWaiter();
        if (this.waitingForAckResolve) {
          this.waitingForAckResolve();
          this.waitingForAckResolve = null;
        }
        this.cleanupConnection();
        this.setState({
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
    let decoded: { itemId: string; data: Uint8Array };
    try {
      decoded = decodeBinaryChunkFrame(buffer);
    } catch {
      return;
    }

    const acc = this.incomingBuffers.get(decoded.itemId);
    if (!acc) return;

    acc.chunks.push(decoded.data);
    acc.receivedBytes += decoded.data.byteLength;
    this.bytesSentOrReceived += decoded.data.byteLength;

    const isItemComplete = acc.receivedBytes >= acc.item.sizeBytes;
    if (
      this.activeTransportMode === 'relay' &&
      (isItemComplete || acc.receivedBytes - acc.lastAckedBytes >= FLOW_ACK_INTERVAL_BYTES)
    ) {
      acc.lastAckedBytes = acc.receivedBytes;
      this.sendSessionControl(this.state.session.peer.peerId, {
        type: 'PROGRESS_ACK',
        sessionId: this.state.session.sessionId,
        itemId: decoded.itemId,
        bytesReceived: acc.receivedBytes,
      });
    }

    const now = Date.now();
    if (!isItemComplete && now - this.lastProgressEmitMs < PROGRESS_EMIT_INTERVAL_MS) {
      return;
    }
    this.lastProgressEmitMs = now;

    const elapsedSec = Math.max(0.1, (now - this.transferStartMs) / 1000);
    const throughputBytesPerSecond = Math.round(this.bytesSentOrReceived / elapsedSec);

    const updatedItems = this.state.session.items.map((item) =>
      item.id === decoded.itemId ? { ...item, bytesTransferred: acc.receivedBytes } : item,
    );
    this.setState({
      kind: 'Transferring',
      session: { ...this.state.session, items: updatedItems },
      throughputBytesPerSecond,
    });
  }

  private async streamOutgoingSession(
    dc: RTCDataChannel | null,
    session: TransferSession,
  ): Promise<void> {
    this.transferStartMs = Date.now();
    this.lastProgressEmitMs = 0;
    this.bytesSentOrReceived = 0;
    this.confirmedBytesByItem.clear();
    this.totalConfirmedBytes = 0;
    this.lastFlowAckAtMs = Date.now();
    this.sessionAckReceived = false;
    this.outgoingSession = session;
    const chunkSize =
      this.activeTransportMode === 'relay' ? RELAY_CHUNK_SIZE_BYTES : CHUNK_SIZE_BYTES;

    this.setState({
      kind: 'Transferring',
      session: this.outgoingSession,
      throughputBytesPerSecond: 0,
    });

    const ackPromise = new Promise<void>((resolve) => {
      this.waitingForAckResolve = resolve;
    });

    for (const item of session.items) {
      this.ensureTransportWritable(dc);

      this.sendSessionControl(session.peer.peerId, {
        type: 'FILE_START',
        sessionId: session.sessionId,
        itemId: item.id,
      });

      if (item.file) {
        let offset = 0;
        while (offset < item.file.size) {
          const slabEnd = Math.min(offset + FILE_READ_SLAB_BYTES, item.file.size);
          const slab = new Uint8Array(await item.file.slice(offset, slabEnd).arrayBuffer());
          let slabOffset = 0;

          while (slabOffset < slab.byteLength) {
            this.ensureTransportWritable(dc);

            if (this.peerSupportsFlowControl) {
              while (this.bytesSentOrReceived - this.totalConfirmedBytes >= FLOW_WINDOW_BYTES) {
                await this.waitForFlowAckOrStall();
                this.ensureTransportWritable(dc);
              }
            }

            if (this.activeTransportMode === 'relay') {
              while (this.options.getRelayBufferedAmount() > RELAY_BUFFERED_HIGH_WATER) {
                await new Promise((resolve) => globalThis.setTimeout(resolve, RELAY_BUFFER_POLL_MS));
                this.ensureTransportWritable(dc);
              }
            } else if (dc && dc.bufferedAmount > BUFFERED_HIGH_WATER) {
              await waitForBufferLow(dc);
            }

            const chunkEnd = Math.min(slabOffset + chunkSize, slab.byteLength);
            const chunk = slab.subarray(slabOffset, chunkEnd);
            const frame = encodeBinaryChunkFrame(item.id, chunk);
            this.sendBinaryFrame(dc, session.peer.peerId, frame);

            slabOffset = chunkEnd;
            offset += chunk.byteLength;
            this.bytesSentOrReceived += chunk.byteLength;

            if (!this.peerSupportsFlowControl) {
              const now = Date.now();
              const isItemComplete = offset >= item.file.size;
              if (isItemComplete || now - this.lastProgressEmitMs >= PROGRESS_EMIT_INTERVAL_MS) {
                this.lastProgressEmitMs = now;
                const elapsedSec = Math.max(0.1, (now - this.transferStartMs) / 1000);
                const throughput = Math.round(this.bytesSentOrReceived / elapsedSec);

                this.outgoingSession = {
                  ...(this.outgoingSession ?? session),
                  items: (this.outgoingSession ?? session).items.map((it) =>
                    it.id === item.id ? { ...it, bytesTransferred: offset } : it,
                  ),
                };
                this.setState({
                  kind: 'Transferring',
                  session: this.outgoingSession,
                  throughputBytesPerSecond: throughput,
                });
              }
            }
          }
        }
      } else {
        const textBytes = new TextEncoder().encode(item.textContent ?? '');
        for (let offset = 0; offset < textBytes.byteLength; offset += chunkSize) {
          this.ensureTransportWritable(dc);
          const chunk = textBytes.subarray(offset, offset + chunkSize);
          this.sendBinaryFrame(dc, session.peer.peerId, encodeBinaryChunkFrame(item.id, chunk));
          this.bytesSentOrReceived += chunk.byteLength;
        }
        if (!this.peerSupportsFlowControl) {
          this.outgoingSession = {
            ...(this.outgoingSession ?? session),
            items: (this.outgoingSession ?? session).items.map((it) =>
              it.id === item.id ? { ...it, bytesTransferred: it.sizeBytes } : it,
            ),
          };
          this.setState({
            kind: 'Transferring',
            session: this.outgoingSession,
            throughputBytesPerSecond: this.bytesSentOrReceived,
          });
        }
      }

      this.sendSessionControl(session.peer.peerId, {
        type: 'FILE_END',
        sessionId: session.sessionId,
        itemId: item.id,
      });
    }

    await this.waitForSessionAckOrStall(ackPromise);

    if (this.isCancelled) return;

    const finalSession: TransferSession = {
      ...(this.outgoingSession ?? session),
      items: (this.outgoingSession ?? session).items.map((it) => ({
        ...it,
        bytesTransferred: it.sizeBytes,
      })),
    };
    const durationMs = Math.max(1, Date.now() - this.transferStartMs);
    await this.recordHistory(finalSession, 'COMPLETED', durationMs);
    this.cleanupConnection();
    this.setState({
      kind: 'Completed',
      session: finalSession,
      durationMs,
    });
    this.options.onToast(
      `Sent ${finalSession.items.length} item(s) to ${finalSession.peer.name}.`,
    );
  }

  private notifyFlowAckWaiter(): void {
    if (this.waitingForFlowAckResolve) {
      const resolve = this.waitingForFlowAckResolve;
      this.waitingForFlowAckResolve = null;
      resolve();
    }
  }

  private waitForFlowAckOrStall(): Promise<void> {
    if (this.isCancelled || this.sessionAckReceived) return Promise.resolve();
    const idleMs = Date.now() - this.lastFlowAckAtMs;
    const remainingMs = STALL_ACK_TIMEOUT_MS - idleMs;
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

  private async waitForSessionAckOrStall(ackPromise: Promise<void>): Promise<void> {
    while (!this.sessionAckReceived && !this.isCancelled) {
      const idleMs = Date.now() - this.lastFlowAckAtMs;
      const remainingMs = STALL_ACK_TIMEOUT_MS - idleMs;
      if (remainingMs <= 0) {
        throw new Error('The recipient did not confirm delivery.');
      }

      let timer: ReturnType<typeof globalThis.setTimeout> | null = null;
      const wakePromise = new Promise<void>((resolve) => {
        const onWake = () => resolve();
        this.waitingForFlowAckResolve = onWake;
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

      if (winner === 'ack' || this.sessionAckReceived || this.isCancelled) {
        return;
      }
      if (winner === 'timeout' && Date.now() - this.lastFlowAckAtMs >= STALL_ACK_TIMEOUT_MS) {
        throw new Error('The recipient did not confirm delivery.');
      }
    }
  }

  private ensureTransportWritable(dc: RTCDataChannel | null): void {
    if (this.isCancelled) {
      throw new Error('Transfer cancelled');
    }
    if (this.activeTransportMode === 'webrtc' && (!dc || dc.readyState !== 'open')) {
      throw new Error('Peer connection closed');
    }
  }

  private sendBinaryFrame(
    dc: RTCDataChannel | null,
    targetPeerId: string,
    frame: Uint8Array,
  ): void {
    if (this.activeTransportMode === 'relay') {
      const sent = this.options.sendRelayBinary(targetPeerId, frame);
      if (!sent) throw new Error('Relay connection lost');
      return;
    }
    if (!dc || dc.readyState !== 'open') {
      throw new Error('DataChannel closed');
    }
    dc.send(frame as unknown as ArrayBuffer);
  }

  private sendSessionControl(targetPeerId: string, message: WireControlMessage): void {
    if (this.activeTransportMode === 'relay') {
      this.options.sendRelayControl(targetPeerId, message);
      return;
    }
    if (this.channel) {
      this.sendControl(this.channel, message);
    }
  }

  private waitForChannelOpen(dc: RTCDataChannel, timeoutMs: number): Promise<void> {
    if (dc.readyState === 'open') return Promise.resolve();
    return new Promise((resolve, reject) => {
      const timer = window.setTimeout(() => {
        reject(new Error('Timed out establishing peer-to-peer DataChannel.'));
      }, timeoutMs);
      dc.onopen = () => {
        window.clearTimeout(timer);
        resolve();
      };
      dc.onerror = () => {
        window.clearTimeout(timer);
        reject(new Error('WebRTC DataChannel failed to open.'));
      };
    });
  }

  private waitForOfferResponse(
    timeoutMs: number,
  ): Promise<{ decision: 'ACCEPTED' | 'DECLINED' | 'BUSY'; reason?: string; ackFlowControl?: boolean }> {
    return new Promise((resolve) => {
      const timer = globalThis.setTimeout(() => {
        this.waitingForResponseResolve = null;
        resolve({ decision: 'DECLINED', reason: 'Approval request timed out (45s).' });
      }, timeoutMs);

      this.waitingForResponseResolve = (decision, reason, ackFlowControl) => {
        globalThis.clearTimeout(timer);
        resolve({ decision, reason, ackFlowControl });
      };
    });
  }

  private startApprovalTimer(
    session: TransferSession,
    timeoutStatus: TransferRecordStatus,
    isIncoming: boolean,
  ): void {
    this.clearApprovalTimer();
    this.approvalTimer = globalThis.setTimeout(() => {
      if (this.activeSessionId !== session.sessionId) return;
      if (isIncoming) {
        this.sendSessionControl(session.peer.peerId, {
          type: 'RESPONSE',
          sessionId: session.sessionId,
          decision: 'DECLINED',
          reason: 'Timed out waiting for approval',
        });
      }
      void this.recordHistory(session, timeoutStatus === 'COMPLETED' ? 'FAILED' : timeoutStatus, 0);
      this.cleanupConnection();
      this.setState({
        kind: 'Error',
        message: 'Transfer approval timed out after 45 seconds.',
        retryable: true,
      });
    }, DEFAULT_APPROVAL_TIMEOUT_MS);
  }

  private clearApprovalTimer(): void {
    if (this.approvalTimer !== null) {
      globalThis.clearTimeout(this.approvalTimer);
      this.approvalTimer = null;
    }
  }

  private async flushPendingIce(pc: RTCPeerConnection): Promise<void> {
    const queued = [...this.pendingIceCandidates];
    this.pendingIceCandidates = [];
    for (const candidate of queued) {
      try {
        await pc.addIceCandidate(candidate);
      } catch {
        // Ignore stale candidate
      }
    }
  }

  private sendControl(dc: RTCDataChannel, message: WireControlMessage): void {
    if (dc.readyState === 'open') {
      dc.send(JSON.stringify(message));
    }
  }

  private cleanupConnection(): void {
    this.activePeerId = null;
    this.activeSessionId = null;
    this.activeTransportMode = 'webrtc';
    this.peerSupportsFlowControl = false;
    this.confirmedBytesByItem.clear();
    this.totalConfirmedBytes = 0;
    this.sessionAckReceived = false;
    this.outgoingSession = null;
    this.pendingIceCandidates = [];
    this.incomingBuffers.clear();
    this.notifyFlowAckWaiter();
    this.waitingForAckResolve = null;
    this.waitingForResponseResolve = null;

    if (this.channel) {
      this.channel.onmessage = null;
      this.channel.onopen = null;
      this.channel.onerror = null;
      try {
        this.channel.close();
      } catch {
        // Ignore
      }
      this.channel = null;
    }

    if (this.pc) {
      this.pc.onicecandidate = null;
      this.pc.ondatachannel = null;
      this.pc.onconnectionstatechange = null;
      try {
        this.pc.close();
      } catch {
        // Ignore
      }
      this.pc = null;
    }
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
    await this.options.historyStore.addRecord(record);
    this.options.onHistoryUpdated();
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

function waitForBufferLow(dc: RTCDataChannel): Promise<void> {
  return new Promise((resolve) => {
    const onLow = () => {
      dc.removeEventListener('bufferedamountlow', onLow);
      resolve();
    };
    dc.addEventListener('bufferedamountlow', onLow);
  });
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
