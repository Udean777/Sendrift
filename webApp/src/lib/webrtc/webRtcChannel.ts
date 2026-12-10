import { type WireControlMessage, parseWireControlMessage } from '../transfer/wireProtocol';
import type { SignalPayload } from './signalingClient';

const RTC_CONFIG: RTCConfiguration = {
  iceServers: [
    { urls: 'stun:stun.cloudflare.com:3478' },
    { urls: 'stun:stun.l.google.com:19302' },
  ],
};

const BUFFERED_LOW_THRESHOLD = 256 * 1024;
const BUFFERED_HIGH_WATER = 512 * 1024;

export interface WebRtcChannelCallbacks {
  sendSignal: (targetPeerId: string, payload: SignalPayload) => void;
  onControlMessage: (message: WireControlMessage) => void;
  onBinaryChunk: (buffer: ArrayBuffer) => void;
  onConnectionLost: () => void;
}

export class WebRtcSessionTransport {
  private pc: RTCPeerConnection | null = null;
  private channelLifetime = new AbortController();
  private channel: RTCDataChannel | null = null;
  private pendingIceCandidates: RTCIceCandidateInit[] = [];

  constructor(private readonly callbacks: WebRtcChannelCallbacks) {}

  isOpen(): boolean {
    return this.channel !== null && this.channel.readyState === 'open';
  }

  isBufferedHigh(): boolean {
    return this.channel !== null && this.channel.bufferedAmount > BUFFERED_HIGH_WATER;
  }

  async openOutgoing(targetPeerId: string, expiresAtMs: number): Promise<void> {
    const pc = this.createPeerConnection(targetPeerId);
    const dc = pc.createDataChannel('sendrift-transfer', { ordered: true });
    this.attachDataChannel(dc);

    const offer = await pc.createOffer();
    if (this.pc !== pc) return;
    await pc.setLocalDescription(offer);
    if (this.pc !== pc) return;
    if (offer.sdp) {
      this.callbacks.sendSignal(targetPeerId, { kind: 'offer', sdp: offer.sdp });
    }

    await waitForChannel(dc, 'open', () => dc.readyState === 'open', this.channelLifetime.signal, Math.max(0, expiresAtMs - Date.now()));
  }

  async acceptIncomingOffer(fromPeerId: string, sdp: string): Promise<void> {
    const pc = this.createPeerConnection(fromPeerId);
    pc.ondatachannel = (event) => {
      this.attachDataChannel(event.channel);
    };

    await pc.setRemoteDescription({ type: 'offer', sdp });
    await this.flushPendingIce(pc);

    const answer = await pc.createAnswer();
    await pc.setLocalDescription(answer);
    if (answer.sdp) {
      this.callbacks.sendSignal(fromPeerId, { kind: 'answer', sdp: answer.sdp });
    }
  }

  async replyBusyToOffer(fromPeerId: string, sdp: string): Promise<void> {
    const tempPc = new RTCPeerConnection(RTC_CONFIG);
    tempPc.ondatachannel = (event) => {
      const ch = event.channel;
      ch.onmessage = (msgEvent) => {
        if (typeof msgEvent.data !== 'string') return;
        const parsed = parseWireControlMessage(msgEvent.data);
        if (parsed?.type === 'OFFER') {
          sendChannelControl(ch, {
            type: 'RESPONSE',
            sessionId: parsed.sessionId,
            decision: 'BUSY',
            reason: 'Receiver is busy',
          });
          window.setTimeout(() => tempPc.close(), 300);
        }
      };
    };
    await tempPc.setRemoteDescription({ type: 'offer', sdp });
    const answer = await tempPc.createAnswer();
    await tempPc.setLocalDescription(answer);
    if (answer.sdp) {
      this.callbacks.sendSignal(fromPeerId, { kind: 'answer', sdp: answer.sdp });
    }
  }

  async applyAnswer(sdp: string): Promise<void> {
    if (!this.pc) return;
    await this.pc.setRemoteDescription({ type: 'answer', sdp });
    await this.flushPendingIce(this.pc);
  }

  async addIceCandidate(candidate: RTCIceCandidateInit): Promise<void> {
    if (!this.pc) return;
    if (this.pc.remoteDescription) {
      try {
        await this.pc.addIceCandidate(candidate);
      } catch {
        // Late candidates arriving after negotiation completes can be ignored safely.
      }
    } else {
      this.pendingIceCandidates.push(candidate);
    }
  }

  sendControl(message: WireControlMessage): boolean {
    if (!this.channel || this.channel.readyState !== 'open') return false;
    this.channel.send(JSON.stringify(message));
    return true;
  }

  sendBinary(frame: Uint8Array): void {
    if (!this.channel || this.channel.readyState !== 'open') {
      throw new Error('DataChannel closed');
    }
    this.channel.send(frame as unknown as ArrayBuffer);
  }

  waitForBufferLow(): Promise<void> {
    const dc = this.channel;
    if (!dc) return Promise.reject(new Error('DataChannel closed'));
    return waitForChannel(dc, 'bufferedamountlow', () => dc.bufferedAmount <= BUFFERED_HIGH_WATER,
      this.channelLifetime.signal);
  }

  close(): void {
    this.channelLifetime.abort();
    this.pendingIceCandidates = [];
    if (this.channel) {
      this.channel.onmessage = null;
      this.channel.onopen = null;
      this.channel.onerror = null;
      try {
        this.channel.close();
      } catch {
        // Closing an already-closed channel is a no-op.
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
        // Closing an already-closed peer connection is a no-op.
      }
      this.pc = null;
    }
  }

  private createPeerConnection(targetPeerId: string): RTCPeerConnection {
    const pc = new RTCPeerConnection(RTC_CONFIG);
    this.pc = pc;
    this.pendingIceCandidates = [];

    pc.onicecandidate = (event) => {
      if (event.candidate) {
        this.callbacks.sendSignal(targetPeerId, {
          kind: 'ice',
          candidate: event.candidate.toJSON(),
        });
      }
    };

    pc.onconnectionstatechange = () => {
      if (pc !== this.pc) return;
      if (pc.connectionState === 'failed' || pc.connectionState === 'disconnected') {
        this.callbacks.onConnectionLost();
      }
    };

    return pc;
  }

  private attachDataChannel(dc: RTCDataChannel): void {
    this.channelLifetime.abort();
    this.channelLifetime = new AbortController();
    this.channel = dc;
    dc.binaryType = 'arraybuffer';
    dc.bufferedAmountLowThreshold = BUFFERED_LOW_THRESHOLD;

    dc.onmessage = (event) => {
      if (dc !== this.channel) return;
      if (typeof event.data === 'string') {
        const msg = parseWireControlMessage(event.data);
        if (msg) {
          this.callbacks.onControlMessage(msg);
        }
      } else if (event.data instanceof ArrayBuffer) {
        this.callbacks.onBinaryChunk(event.data);
      }
    };
  }

  private async flushPendingIce(pc: RTCPeerConnection): Promise<void> {
    const queued = [...this.pendingIceCandidates];
    this.pendingIceCandidates = [];
    for (const candidate of queued) {
      try {
        await pc.addIceCandidate(candidate);
      } catch {
        // Stale candidates from earlier negotiation rounds can be ignored safely.
      }
    }
  }
}

function sendChannelControl(dc: RTCDataChannel, message: WireControlMessage): void {
  if (dc.readyState === 'open') {
    dc.send(JSON.stringify(message));
  }
}

function waitForChannel(
  dc: RTCDataChannel,
  event: 'open' | 'bufferedamountlow',
  ready: () => boolean,
  signal: AbortSignal,
  timeoutMs?: number,
): Promise<void> {
  return new Promise((resolve, reject) => {
    const finish = (error?: Error) => {
      clearTimeout(timer);
      dc.removeEventListener(event, check);
      dc.removeEventListener('close', fail);
      dc.removeEventListener('error', fail);
      signal.removeEventListener('abort', fail);
      if (error) reject(error);
      else resolve();
    };
    const fail = () => finish(new Error('WebRTC DataChannel closed or failed.'));
    const check = () => {
      if (signal.aborted || dc.readyState === 'closed' || dc.readyState === 'closing') fail();
      else if (ready()) finish();
    };
    const timer = timeoutMs === undefined ? undefined : setTimeout(
      () => finish(new Error('Timed out establishing peer-to-peer DataChannel.')),
      timeoutMs,
    );
    dc.addEventListener(event, check);
    dc.addEventListener('close', fail);
    dc.addEventListener('error', fail);
    signal.addEventListener('abort', fail);
    check();
  });
}
