import { MAX_INLINE_TEXT_BYTES, type TransferItemKind } from './models';

export type OfferDecision = 'ACCEPTED' | 'DECLINED' | 'BUSY';

export interface WireTransferItemMeta {
  id: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  kind: TransferItemKind;
  relativePath?: string;
  textContent?: string;
}

export type WireControlMessage =
  | {
      type: 'OFFER';
      sessionId: string;
      verificationCode: string;
      senderName: string;
      senderOs: string;
      items: WireTransferItemMeta[];
      ackFlowControl?: boolean;
      streamWindowV2?: boolean;
    }
  | {
      type: 'RESPONSE';
      sessionId: string;
      decision: OfferDecision;
      reason?: string;
      ackFlowControl?: boolean;
      streamWindowV2?: boolean;
    }
  | {
      type: 'FILE_START';
      sessionId: string;
      itemId: string;
      resumeOffset?: number;
    }
  | {
      type: 'FILE_END';
      sessionId: string;
      itemId: string;
      sha256?: string;
    }
  | {
      type: 'PROGRESS_ACK';
      sessionId: string;
      itemId: string;
      bytesReceived: number;
    }
  | {
      type: 'SESSION_ACK';
      sessionId: string;
    }
  | {
      type: 'CANCEL';
      sessionId: string;
      reason?: string;
    };

const textEncoder = new TextEncoder();
const textDecoder = new TextDecoder();

export function parseWireControlMessage(raw: string): WireControlMessage | null {
  if (typeof raw !== 'string' || raw.length > 256 * 1024) return null;
  try {
    const parsed = JSON.parse(raw) as Partial<WireControlMessage>;
    if (!parsed || typeof parsed !== 'object' || typeof parsed.type !== 'string') {
      return null;
    }
    if (typeof parsed.sessionId !== 'string' || !parsed.sessionId) {
      return null;
    }

    switch (parsed.type) {
      case 'OFFER':
        if (
          typeof parsed.verificationCode !== 'string' ||
          typeof parsed.senderName !== 'string' ||
          typeof parsed.senderOs !== 'string' ||
          !isValidOfferItems(parsed.items)
        ) {
          return null;
        }
        return parsed as WireControlMessage;

      case 'RESPONSE':
        if (
          parsed.decision !== 'ACCEPTED' &&
          parsed.decision !== 'DECLINED' &&
          parsed.decision !== 'BUSY'
        ) {
          return null;
        }
        return parsed as WireControlMessage;

      case 'FILE_START':
        if (typeof parsed.itemId !== 'string' || !parsed.itemId) {
          return null;
        }
        if (
          parsed.resumeOffset !== undefined &&
          (typeof parsed.resumeOffset !== 'number' ||
            !Number.isSafeInteger(parsed.resumeOffset) ||
            parsed.resumeOffset < 0)
        ) {
          return null;
        }
        return parsed as WireControlMessage;

      case 'FILE_END':
        if (typeof parsed.itemId !== 'string' || !parsed.itemId) {
          return null;
        }
        if (parsed.sha256 !== undefined && (typeof parsed.sha256 !== 'string' || parsed.sha256.length > 128)) {
          return null;
        }
        return parsed as WireControlMessage;

      case 'PROGRESS_ACK':
        if (
          typeof parsed.itemId !== 'string' ||
          !parsed.itemId ||
          typeof parsed.bytesReceived !== 'number' ||
          !Number.isSafeInteger(parsed.bytesReceived) ||
          parsed.bytesReceived < 0
        ) {
          return null;
        }
        return parsed as WireControlMessage;

      case 'SESSION_ACK':
      case 'CANCEL':
        return parsed as WireControlMessage;

      default:
        return null;
    }
  } catch {
    return null;
  }
}

function isValidOfferItems(value: unknown): value is WireTransferItemMeta[] {
  if (!Array.isArray(value) || !value.length || value.length > 1024) return false;
  const ids = new Set<string>();
  return value.every((item: unknown) => {
    if (!item || typeof item !== 'object') return false;
    const { id, fileName, mimeType, sizeBytes, kind } = item as Record<string, unknown>;
    if (
      typeof id !== 'string' || !id.trim() || textEncoder.encode(id).length > 1024 || ids.has(id) ||
      typeof fileName !== 'string' || !fileName.trim() || typeof mimeType !== 'string' ||
      typeof sizeBytes !== 'number' || !Number.isSafeInteger(sizeBytes) || sizeBytes < 0 ||
      (kind !== 'FILE' && kind !== 'MEDIA' && kind !== 'TEXT' && kind !== 'LINK') ||
      ((kind === 'TEXT' || kind === 'LINK') && sizeBytes > MAX_INLINE_TEXT_BYTES)
    ) return false;
    ids.add(id);
    return true;
  });
}

/**
 * Encodes a binary chunk frame with a 4-byte big-endian itemId length header
 * followed by the UTF-8 itemId and raw chunk bytes.
 */
export function encodeBinaryChunkFrame(itemId: string, chunk: Uint8Array): Uint8Array {
  const idBytes = textEncoder.encode(itemId);
  if (idBytes.byteLength === 0 || idBytes.byteLength > 1024) {
    throw new Error('itemId length must be between 1 and 1024 bytes');
  }
  const frame = new Uint8Array(4 + idBytes.byteLength + chunk.byteLength);
  const view = new DataView(frame.buffer, frame.byteOffset, frame.byteLength);
  view.setUint32(0, idBytes.byteLength, false);
  frame.set(idBytes, 4);
  frame.set(chunk, 4 + idBytes.byteLength);
  return frame;
}

export function decodeBinaryChunkFrame(buffer: ArrayBuffer): { itemId: string; data: Uint8Array } {
  if (buffer.byteLength < 5) {
    throw new Error('Malformed binary chunk frame');
  }
  const view = new DataView(buffer);
  const idLength = view.getUint32(0, false);
  if (idLength <= 0 || idLength > 1024 || idLength > buffer.byteLength - 4) {
    throw new Error(`Invalid itemId length ${idLength}`);
  }
  const bytes = new Uint8Array(buffer);
  const itemId = textDecoder.decode(bytes.subarray(4, 4 + idLength));
  const data = bytes.slice(4 + idLength);
  return { itemId, data };
}

/**
 * Wraps a binary chunk frame with the 2-byte WebSocket relay envelope:
 * [1-byte version=0x01][1-byte peerIdLen][peerId UTF-8][payload]
 */
export function encodeRelayBinaryEnvelope(peerId: string, payload: Uint8Array): Uint8Array {
  const idBytes = textEncoder.encode(peerId);
  if (idBytes.byteLength === 0 || idBytes.byteLength > 255) {
    throw new Error('peerId length must be between 1 and 255 bytes');
  }
  const frame = new Uint8Array(2 + idBytes.byteLength + payload.byteLength);
  frame[0] = 0x01;
  frame[1] = idBytes.byteLength;
  frame.set(idBytes, 2);
  frame.set(payload, 2 + idBytes.byteLength);
  return frame;
}

export function decodeRelayBinaryEnvelope(
  buffer: ArrayBuffer,
): { peerId: string; payload: ArrayBuffer } | null {
  if (buffer.byteLength < 3) return null;
  const bytes = new Uint8Array(buffer);
  if (bytes[0] !== 0x01) return null;
  const idLen = bytes[1];
  if (idLen <= 0 || 2 + idLen > bytes.byteLength) return null;
  const peerId = textDecoder.decode(bytes.subarray(2, 2 + idLen));
  const payload = buffer.slice(2 + idLen);
  return { peerId, payload };
}
