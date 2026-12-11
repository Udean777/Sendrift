export const PROGRESS_EMIT_INTERVAL_MS = 100;

export interface ProgressSnapshot {
  throughputBytesPerSecond: number;
}

export function computeProgressSnapshot(
  totalBytes: number,
  startedAtMs: number,
  nowMs: number,
): ProgressSnapshot {
  const elapsedSec = Math.max(0.1, (nowMs - startedAtMs) / 1000);
  return {
    throughputBytesPerSecond: Math.round(totalBytes / elapsedSec),
  };
}

export class ProgressReporter {
  private startedAtMs = 0;
  private lastEmitMs = 0;

  constructor(private readonly intervalMs = PROGRESS_EMIT_INTERVAL_MS) {}

  reset(nowMs = Date.now()): void {
    this.startedAtMs = nowMs;
    this.lastEmitMs = 0;
  }

  getStartedAtMs(): number {
    return this.startedAtMs;
  }

  maybeReport(
    totalBytes: number,
    forceEmit: boolean,
    nowMs = Date.now(),
  ): ProgressSnapshot | null {
    if (!forceEmit && this.lastEmitMs !== 0 && nowMs - this.lastEmitMs < this.intervalMs) {
      return null;
    }
    this.lastEmitMs = nowMs;
    return computeProgressSnapshot(totalBytes, this.startedAtMs, nowMs);
  }
}
