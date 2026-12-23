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
const textDecoder = new TextDecoder('utf-8', { fatal: true });
const MAX_CONTROL_BYTES = 256 * 1024;
const MAX_RELAY_BYTES = 256 * 1024;

function validId(value: unknown): value is string {
  return typeof value === 'string' && value.trim().length > 0 &&
    !/[\u0000-\u001f\u007f]/.test(value) && textEncoder.encode(value).length <= 1024;
}

function optionalString(value: unknown, max: number): boolean {
  return value == null || (typeof value === 'string' && value.length <= max);
}

function optionalBoolean(value: unknown): boolean {
  return value === undefined || typeof value === 'boolean';
}

export function parseWireControlMessage(raw: string): WireControlMessage | null {
  if (typeof raw !== 'string' || raw.length > MAX_CONTROL_BYTES || textEncoder.encode(raw).length > MAX_CONTROL_BYTES) return null;
  try {
    const parsed = JSON.parse(raw) as Partial<WireControlMessage>;
    if (!parsed || typeof parsed !== 'object' || typeof parsed.type !== 'string') {
      return null;
    }
    if (!validId(parsed.sessionId)) {
      return null;
    }

    switch (parsed.type) {
      case 'OFFER': {
        if (
          typeof parsed.verificationCode !== 'string' || !/^\d{4,6}$/.test(parsed.verificationCode) ||
          typeof parsed.senderName !== 'string' || parsed.senderName.length > 256 ||
          typeof parsed.senderOs !== 'string' || parsed.senderOs.length > 24 ||
          !optionalBoolean(parsed.ackFlowControl) || !optionalBoolean(parsed.streamWindowV2) ||
          !isValidOfferItems(parsed.items)
        ) {
          return null;
        }
        return {
          type: 'OFFER',
          sessionId: parsed.sessionId,
          verificationCode: parsed.verificationCode,
          senderName: parsed.senderName,
          senderOs: parsed.senderOs,
          items: parsed.items.map((item) => ({
            id: item.id,
            fileName: item.fileName,
            mimeType: item.mimeType,
            sizeBytes: item.sizeBytes,
            kind: item.kind,
            ...(typeof item.relativePath === 'string' ? { relativePath: item.relativePath } : {}),
            ...(typeof item.textContent === 'string' ? { textContent: item.textContent } : {}),
          })),
          ...(parsed.ackFlowControl !== undefined ? { ackFlowControl: parsed.ackFlowControl } : {}),
          ...(parsed.streamWindowV2 !== undefined ? { streamWindowV2: parsed.streamWindowV2 } : {}),
        };
      }

      case 'RESPONSE':
        if (
          (parsed.decision !== 'ACCEPTED' &&
          parsed.decision !== 'DECLINED' &&
          parsed.decision !== 'BUSY') || !optionalString(parsed.reason, 1024) ||
          !optionalBoolean(parsed.ackFlowControl) || !optionalBoolean(parsed.streamWindowV2)
        ) {
          return null;
        }
        return {
          type: 'RESPONSE',
          sessionId: parsed.sessionId,
          decision: parsed.decision,
          ...(typeof parsed.reason === 'string' ? { reason: parsed.reason } : {}),
          ...(parsed.ackFlowControl !== undefined ? { ackFlowControl: parsed.ackFlowControl } : {}),
          ...(parsed.streamWindowV2 !== undefined ? { streamWindowV2: parsed.streamWindowV2 } : {}),
        };

      case 'FILE_START':
        if (!validId(parsed.itemId)) {
          return null;
        }
        if (
          parsed.resumeOffset !== undefined &&
          parsed.resumeOffset !== 0
        ) {
          return null;
        }
        return {
          type: 'FILE_START',
          sessionId: parsed.sessionId,
          itemId: parsed.itemId,
          ...(parsed.resumeOffset !== undefined ? { resumeOffset: parsed.resumeOffset } : {}),
        };

      case 'FILE_END':
        if (!validId(parsed.itemId)) {
          return null;
        }
        if (parsed.sha256 != null && (typeof parsed.sha256 !== 'string' || !/^[a-f0-9]{64}$/i.test(parsed.sha256))) {
          return null;
        }
        return {
          type: 'FILE_END',
          sessionId: parsed.sessionId,
          itemId: parsed.itemId,
          ...(typeof parsed.sha256 === 'string' ? { sha256: parsed.sha256 } : {}),
        };

      case 'PROGRESS_ACK':
        if (
          !validId(parsed.itemId) ||
          typeof parsed.bytesReceived !== 'number' ||
          !Number.isSafeInteger(parsed.bytesReceived) ||
          parsed.bytesReceived < 0
        ) {
          return null;
        }
        return {
          type: 'PROGRESS_ACK',
          sessionId: parsed.sessionId,
          itemId: parsed.itemId,
          bytesReceived: parsed.bytesReceived,
        };

      case 'SESSION_ACK':
        return {
          type: 'SESSION_ACK',
          sessionId: parsed.sessionId,
        };
      case 'CANCEL':
        return optionalString(parsed.reason, 1024)
          ? {
              type: 'CANCEL',
              sessionId: parsed.sessionId,
              ...(typeof parsed.reason === 'string' ? { reason: parsed.reason } : {}),
            }
          : null;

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
  let total = 0;
  return value.every((item: unknown) => {
    if (!item || typeof item !== 'object') return false;
    const { id, fileName, mimeType, sizeBytes, kind, relativePath, textContent } = item as Record<string, unknown>;
    if (
      !validId(id) || ids.has(id) ||
      typeof fileName !== 'string' || !fileName.trim() || fileName.length > 1024 ||
      typeof mimeType !== 'string' || mimeType.length > 256 || /[\u0000-\u001f\u007f]/.test(mimeType) ||
      !optionalString(relativePath, 4096) || !optionalString(textContent, MAX_INLINE_TEXT_BYTES) ||
      typeof sizeBytes !== 'number' || !Number.isSafeInteger(sizeBytes) || sizeBytes < 0 ||
      (kind !== 'FILE' && kind !== 'MEDIA' && kind !== 'TEXT' && kind !== 'LINK') ||
      ((kind === 'TEXT' || kind === 'LINK') && sizeBytes > MAX_INLINE_TEXT_BYTES)
    ) return false;
    total += sizeBytes;
    ids.add(id);
    return Number.isSafeInteger(total);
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
  if (buffer.byteLength < 5 || buffer.byteLength > 4 + 1024 + 65_536) {
    throw new Error('Malformed binary chunk frame');
  }
  const view = new DataView(buffer);
  const idLength = view.getUint32(0, false);
  if (idLength <= 0 || idLength > 1024 || idLength > buffer.byteLength - 4) {
    throw new Error(`Invalid itemId length ${idLength}`);
  }
  const bytes = new Uint8Array(buffer);
  const itemId = textDecoder.decode(bytes.subarray(4, 4 + idLength));
  if (!validId(itemId) || 4 + idLength === buffer.byteLength) throw new Error('Malformed binary chunk frame');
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
  if (buffer.byteLength < 3 || buffer.byteLength > MAX_RELAY_BYTES) return null;
  const bytes = new Uint8Array(buffer);
  if (bytes[0] !== 0x01) return null;
  const idLen = bytes[1];
  if (idLen <= 0 || 2 + idLen > bytes.byteLength) return null;
  try {
    const peerId = textDecoder.decode(bytes.subarray(2, 2 + idLen));
    if (!validId(peerId)) return null;
    const payload = buffer.slice(2 + idLen);
    return { peerId, payload };
  } catch {
    return null;
  }
}
