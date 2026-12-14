export const MAX_ROOM_CONNECTIONS = 16;
export const TOTAL_BYTE_ROOM_LIMIT = 64 * 1024 ** 2;
export const TOTAL_FRAME_ROOM_LIMIT = 2_048;

const CONTROL_WINDOW_MS = 10_000;
const BYTE_WINDOW_MS = 1_000;
const MINUTE_WINDOW_MS = 60_000;

const CONTROL_SOCKET_LIMIT = 30;
const CONTROL_ROOM_LIMIT = 120;

const BYTE_SOCKET_LIMIT = 16 * 1024 ** 2;
const BYTE_ROOM_LIMIT = 32 * 1024 ** 2;
const FRAME_SOCKET_LIMIT = 384;
const FRAME_ROOM_LIMIT = 768;

const MINUTE_BYTE_SOCKET_LIMIT = 64 * 1024 ** 2;
const MINUTE_BYTE_ROOM_LIMIT = 64 * 1024 ** 2;
const MINUTE_FRAME_SOCKET_LIMIT = 2_048;
const MINUTE_FRAME_ROOM_LIMIT = 2_048;

const TOTAL_BYTE_SOCKET_LIMIT = TOTAL_BYTE_ROOM_LIMIT;
const TOTAL_FRAME_SOCKET_LIMIT = TOTAL_FRAME_ROOM_LIMIT;

export interface Usage {
  controlWindow: number;
  controls: number;
  byteWindow: number;
  bytes: number;
  frames: number;
  minuteWindow: number;
  minuteBytes: number;
  minuteFrames: number;
  totalBytes: number;
  totalFrames: number;
}

interface QuotaLimits {
  control: number;
  byteBurst: number;
  frameBurst: number;
  byteMinute: number;
  frameMinute: number;
  byteTotal: number;
  frameTotal: number;
}

const SOCKET_LIMITS: QuotaLimits = {
  control: CONTROL_SOCKET_LIMIT,
  byteBurst: BYTE_SOCKET_LIMIT,
  frameBurst: FRAME_SOCKET_LIMIT,
  byteMinute: MINUTE_BYTE_SOCKET_LIMIT,
  frameMinute: MINUTE_FRAME_SOCKET_LIMIT,
  byteTotal: TOTAL_BYTE_SOCKET_LIMIT,
  frameTotal: TOTAL_FRAME_SOCKET_LIMIT,
};

const ROOM_LIMITS: QuotaLimits = {
  control: CONTROL_ROOM_LIMIT,
  byteBurst: BYTE_ROOM_LIMIT,
  frameBurst: FRAME_ROOM_LIMIT,
  byteMinute: MINUTE_BYTE_ROOM_LIMIT,
  frameMinute: MINUTE_FRAME_ROOM_LIMIT,
  byteTotal: TOTAL_BYTE_ROOM_LIMIT,
  frameTotal: TOTAL_FRAME_ROOM_LIMIT,
};

export function emptyUsage(totalBytes = 0, totalFrames = 0): Usage {
  return {
    controlWindow: 0,
    controls: 0,
    byteWindow: 0,
    bytes: 0,
    frames: 0,
    minuteWindow: 0,
    minuteBytes: 0,
    minuteFrames: 0,
    totalBytes,
    totalFrames,
  };
}

function consume(usage: Usage, now: number, binaryBytes: number | null, limits: QuotaLimits): boolean {
  if (binaryBytes === null) {
    const window = Math.floor(now / CONTROL_WINDOW_MS);
    if (usage.controlWindow !== window) {
      usage.controlWindow = window;
      usage.controls = 0;
    }
    if (usage.controls >= limits.control) return false;
    usage.controls += 1;
    return true;
  }

  const secWindow = Math.floor(now / BYTE_WINDOW_MS);
  if (usage.byteWindow !== secWindow) {
    usage.byteWindow = secWindow;
    usage.bytes = 0;
    usage.frames = 0;
  }

  const minWindow = Math.floor(now / MINUTE_WINDOW_MS);
  if (usage.minuteWindow !== minWindow) {
    usage.minuteWindow = minWindow;
    usage.minuteBytes = 0;
    usage.minuteFrames = 0;
  }

  if (usage.frames >= limits.frameBurst || usage.bytes + binaryBytes > limits.byteBurst) return false;
  if (usage.minuteFrames >= limits.frameMinute || usage.minuteBytes + binaryBytes > limits.byteMinute) return false;
  if (usage.totalFrames >= limits.frameTotal || usage.totalBytes + binaryBytes > limits.byteTotal) return false;

  usage.frames += 1;
  usage.bytes += binaryBytes;
  usage.minuteFrames += 1;
  usage.minuteBytes += binaryBytes;
  usage.totalFrames += 1;
  usage.totalBytes += binaryBytes;
  return true;
}

export function allowSocketMessage(usage: Usage, now: number, bytes: number | null): boolean {
  return consume(usage, now, bytes, SOCKET_LIMITS);
}

export function allowRoomMessage(usage: Usage, now: number, bytes: number | null): boolean {
  return consume(usage, now, bytes, ROOM_LIMITS);
}
