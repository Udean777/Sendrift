export const MAX_ROOM_CONNECTIONS = 16;
const CONTROL_WINDOW_MS = 10_000;
const BYTE_WINDOW_MS = 1_000;
const CONTROL_SOCKET_LIMIT = 60;
const CONTROL_ROOM_LIMIT = 480;
const BYTE_SOCKET_LIMIT = 16 * 1024 ** 2;
const BYTE_ROOM_LIMIT = 64 * 1024 ** 2;
const FRAME_SOCKET_LIMIT = 2048;
const FRAME_ROOM_LIMIT = 8192;

export interface Usage {
  controlWindow: number;
  controls: number;
  byteWindow: number;
  bytes: number;
  frames: number;
}

export function emptyUsage(): Usage {
  return { controlWindow: 0, controls: 0, byteWindow: 0, bytes: 0, frames: 0 };
}

function consume(usage: Usage, now: number, binaryBytes: number | null, controlLimit: number, byteLimit: number, frameLimit: number): boolean {
  if (binaryBytes === null) {
    const window = Math.floor(now / CONTROL_WINDOW_MS);
    if (usage.controlWindow !== window) {
      usage.controlWindow = window;
      usage.controls = 0;
    }
    if (usage.controls >= controlLimit) return false;
    usage.controls += 1;
    return true;
  }
  const window = Math.floor(now / BYTE_WINDOW_MS);
  if (usage.byteWindow !== window) {
    usage.byteWindow = window;
    usage.bytes = 0;
    usage.frames = 0;
  }
  if (usage.frames >= frameLimit || usage.bytes + binaryBytes > byteLimit) return false;
  usage.frames += 1;
  usage.bytes += binaryBytes;
  return true;
}

export function allowSocketMessage(usage: Usage, now: number, bytes: number | null): boolean {
  return consume(usage, now, bytes, CONTROL_SOCKET_LIMIT, BYTE_SOCKET_LIMIT, FRAME_SOCKET_LIMIT);
}

export function allowRoomMessage(usage: Usage, now: number, bytes: number | null): boolean {
  return consume(usage, now, bytes, CONTROL_ROOM_LIMIT, BYTE_ROOM_LIMIT, FRAME_ROOM_LIMIT);
}
