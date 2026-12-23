export const DEFAULT_APPROVAL_TIMEOUT_MS = 45_000;
export const DEFAULT_TRANSFER_IDLE_TIMEOUT_MS = 30_000;
export const CHUNK_SIZE_BYTES = 16_384;
export const RELAY_CHUNK_SIZE_BYTES = 65_536;
export const MAX_INLINE_TEXT_BYTES = 256 * 1024;
export const MAX_RELAY_TRANSFER_BYTES = 63 * 1024 * 1024;

export type TransferItemKind = 'FILE' | 'MEDIA' | 'TEXT' | 'LINK';
export type TransferDirection = 'SENT' | 'RECEIVED';
export type TransferRecordStatus = 'COMPLETED' | 'FAILED' | 'CANCELLED' | 'DECLINED';

export interface WebPeerDevice {
  peerId: string;
  name: string;
  os: string;
  transport?: 'webrtc' | 'relay';
  joinedAtMs: number;
}

export interface TransferItem {
  id: string;
  fileName: string;
  mimeType: string;
  sizeBytes: number;
  bytesTransferred: number;
  kind: TransferItemKind;
  relativePath?: string;
  textContent?: string;
  blobUrl?: string;
  file?: File;
}

export interface TransferSession {
  sessionId: string;
  peer: WebPeerDevice;
  items: TransferItem[];
  isIncoming: boolean;
}

export type TransferState =
  | { kind: 'Idle' }
  | { kind: 'ConfirmingSend'; session: TransferSession }
  | {
      kind: 'WaitingForPeerApproval';
      session: TransferSession;
      verificationCode: string;
      expiresAtMs: number;
    }
  | {
      kind: 'AwaitingApproval';
      session: TransferSession;
      verificationCode: string;
      expiresAtMs: number;
    }
  | {
      kind: 'Transferring';
      session: TransferSession;
      throughputBytesPerSecond: number;
    }
  | {
      kind: 'Completed';
      session: TransferSession;
      durationMs: number;
    }
  | {
      kind: 'Error';
      message: string;
      retryable: boolean;
    };

export interface TransferHistoryItemSnapshot {
  id: string;
  fileName: string;
  relativePath?: string;
  mimeType: string;
  sizeBytes: number;
  kind: TransferItemKind;
  textContent?: string;
  previewDataUrl?: string;
}

export interface TransferHistoryRecord {
  id: string;
  sessionId: string;
  peerName: string;
  peerOs: string;
  direction: TransferDirection;
  status: TransferRecordStatus;
  totalBytes: number;
  itemCount: number;
  summary: string;
  folderName?: string;
  items?: TransferHistoryItemSnapshot[];
  timestampMs: number;
  durationMs: number;
}

const textEncoder = new TextEncoder();

export function isSafeHttpLink(raw: string): boolean {
  if (!/^https?:\/\//i.test(raw) || /[\s\u0000-\u001f\u007f\\]/.test(raw)) return false;
  try {
    const url = new URL(raw);
    return (url.protocol === 'http:' || url.protocol === 'https:') &&
      Boolean(url.hostname) && !url.username && !url.password;
  } catch {
    return false;
  }
}

export function sanitizeReceivedFileName(raw: string): string {
  const leaf = raw.split(/[/\\]/).at(-1)?.trim() ?? '';
  const cleaned = leaf.replace(/[\u0000-\u001f\u007f:*?"<>|]/g, '_').replace(/^\.+|[. ]+$/g, '').slice(0, 180);
  const name = cleaned || 'sendrift_file';
  return /^(?:CON|PRN|AUX|NUL|COM[1-9¹²³]|LPT[1-9¹²³])(?:\.|$)/i.test(name) ? '_' + name : name;
}

export function detectTextTransferKind(rawText: string): TransferItemKind {
  const trimmed = rawText.trim();
  if (!isSafeHttpLink(trimmed)) {
    return 'TEXT';
  }
  const lower = trimmed.toLowerCase();
  if (!lower.startsWith('http://') && !lower.startsWith('https://')) {
    return 'TEXT';
  }
  const hostPart = trimmed
    .slice(trimmed.indexOf('://') + 3)
    .split('/')[0]
    .split('?')[0]
    .split('#')[0];
  const hostOnly = hostPart.split(':')[0];
  if (hostOnly && (hostOnly.includes('.') || hostOnly.toLowerCase() === 'localhost')) {
    return 'LINK';
  }
  return 'TEXT';
}

export function createTextTransferItem(id: string, rawText: string): TransferItem {
  const normalized = rawText.trim();
  const kind = detectTextTransferKind(normalized);
  const byteCount = Math.max(1, textEncoder.encode(normalized).byteLength);

  let fileName: string;
  if (kind === 'LINK') {
    const host = normalized
      .slice(normalized.indexOf('://') + 3)
      .split('/')[0]
      .split('?')[0]
      .split('#')[0]
      .split(':')[0]
      .trim();
    fileName = host ? `Link (${host})` : 'Shared link';
  } else {
    const firstLine =
      normalized
        .split(/\r?\n/)
        .find((line) => line.trim().length > 0)
        ?.trim() ?? '';
    const snippet = firstLine.length > 32 ? firstLine.slice(0, 32).trimEnd() : firstLine;
    fileName = snippet ? `Note - ${snippet}` : 'Shared note';
  }

  return {
    id,
    fileName,
    mimeType: 'text/plain; charset=utf-8',
    sizeBytes: byteCount,
    bytesTransferred: 0,
    kind,
    textContent: normalized,
  };
}

export function sanitizeRelativePath(raw: string | null | undefined): string | undefined {
  if (!raw) return undefined;
  const parts = raw
    .replaceAll('\\', '/')
    .split('/')
    .map((segment) =>
      segment
        .trim()
        .replace(/[\u0000-\u001F\u007F:*?"<>|]/g, '')
        .replace(/^\.+|\.+$/g, ''),
    )
    .filter((segment) => segment.length > 0 && segment !== '.' && segment !== '..');
  if (parts.length < 2) return undefined;
  return parts.map(sanitizeReceivedFileName).join('/').slice(0, 512);
}

export function extractRootFolderName(items: Array<{ relativePath?: string }>): string | undefined {
  if (items.length === 0) return undefined;
  const roots = new Set<string>();
  for (const item of items) {
    const clean = sanitizeRelativePath(item.relativePath);
    if (!clean) return undefined;
    const root = clean.split('/')[0];
    if (!root) return undefined;
    roots.add(root);
  }
  return roots.size === 1 ? [...roots][0] : undefined;
}

export function createFileTransferItem(id: string, file: File): TransferItem {
  const mime = (file.type || 'application/octet-stream').toLowerCase();
  const kind: TransferItemKind =
    mime.startsWith('image/') || mime.startsWith('video/') || mime.startsWith('audio/')
      ? 'MEDIA'
      : 'FILE';
  const rawRelative = (file as File & { webkitRelativePath?: string }).webkitRelativePath;

  return {
    id,
    fileName: file.name || 'unnamed-file',
    mimeType: file.type || 'application/octet-stream',
    sizeBytes: file.size,
    bytesTransferred: 0,
    kind,
    relativePath: sanitizeRelativePath(rawRelative),
    file,
  };
}

export function generateId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  const bytes = new Uint8Array(16);
  crypto.getRandomValues(bytes);
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('');
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-${hex.slice(12, 16)}-${hex.slice(16, 20)}-${hex.slice(20)}`;
}

export function generateVerificationCode(): string {
  const array = new Uint32Array(1);
  crypto.getRandomValues(array);
  return String(array[0] % 10_000).padStart(4, '0');
}

export function generateRoomCode(): string {
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  const array = new Uint8Array(6);
  crypto.getRandomValues(array);
  let code = '';
  for (let i = 0; i < 6; i += 1) {
    code += alphabet[array[i] % alphabet.length];
  }
  return code;
}

export function formatBytes(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes <= 0) return '0 B';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  const exponent = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  const value = bytes / 1024 ** exponent;
  if (exponent === 0) return `${Math.round(value)} B`;
  return `${value >= 100 ? value.toFixed(0) : value >= 10 ? value.toFixed(1) : value.toFixed(2)} ${units[exponent]}`;
}

export function formatSpeedMbps(bytesPerSecond: number): string {
  if (!Number.isFinite(bytesPerSecond) || bytesPerSecond <= 0) return '0.0 Mbps';
  const mbps = (bytesPerSecond * 8) / 1_000_000;
  return `${mbps >= 100 ? mbps.toFixed(0) : mbps.toFixed(1)} Mbps`;
}

export function computeItemProgress(item: TransferItem): number {
  if (item.sizeBytes <= 0 && item.bytesTransferred > 0) return 1;
  if (item.sizeBytes <= 0) return 0;
  return Math.min(1, Math.max(0, item.bytesTransferred / item.sizeBytes));
}

export function summarizeSessionItems(items: TransferItem[]): string {
  if (items.length === 0) return 'Empty transfer';
  if (items.length === 1) return items[0].fileName;
  return `${items[0].fileName} + ${items.length - 1} more`;
}

export function detectBrowserOs(): string {
  if (typeof navigator === 'undefined') return 'WEB';
  const ua = navigator.userAgent.toLowerCase();
  if (ua.includes('android')) return 'ANDROID';
  if (ua.includes('iphone') || ua.includes('ipad') || ua.includes('ipod')) return 'IOS';
  if (ua.includes('mac os') || ua.includes('macintosh')) return 'MACOS';
  if (ua.includes('windows')) return 'WINDOWS';
  if (ua.includes('linux')) return 'LINUX';
  return 'WEB';
}

export const ROOM_CODE_PATTERN = /^[A-Z0-9]{6}$/;

export function normalizeRoomCode(raw: string | null | undefined): string | null {
  if (!raw) return null;
  const normalized = raw.trim().toUpperCase();
  return ROOM_CODE_PATTERN.test(normalized) ? normalized : null;
}

export function isTransferBusy(state: TransferState): boolean {
  return (
    state.kind === 'ConfirmingSend' ||
    state.kind === 'WaitingForPeerApproval' ||
    state.kind === 'AwaitingApproval' ||
    state.kind === 'Transferring'
  );
}

export function isTransferApprovalPending(
  state: TransferState,
): state is Extract<
  TransferState,
  { kind: 'ConfirmingSend' | 'WaitingForPeerApproval' | 'AwaitingApproval' }
> {
  return (
    state.kind === 'ConfirmingSend' ||
    state.kind === 'WaitingForPeerApproval' ||
    state.kind === 'AwaitingApproval'
  );
}

export interface LiveTransferMetrics {
  isIncoming: boolean;
  label: string;
}

export function getLiveTransferMetrics(state: TransferState): LiveTransferMetrics | null {
  if (state.kind === 'Transferring') {
    const total = state.session.items.reduce((sum, item) => sum + item.sizeBytes, 0);
    const done = state.session.items.reduce((sum, item) => sum + item.bytesTransferred, 0);
    const percent = total > 0 ? Math.round(Math.min(1, done / total) * 100) : 0;
    return { isIncoming: state.session.isIncoming, label: `${percent}%` };
  }
  if (isTransferApprovalPending(state)) {
    return { isIncoming: state.session.isIncoming, label: 'Review' };
  }
  return null;
}
