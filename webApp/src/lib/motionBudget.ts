// Some browsers omit memory hints. Use actual frame timing as a fallback.
export function hasLimitedHardware(device: { hardwareConcurrency?: number; deviceMemory?: number }) {
  return (device.hardwareConcurrency ?? Infinity) <= 4 || (device.deviceMemory ?? Infinity) <= 4;
}

export function createFrameMonitor() {
  let samples = 0;
  let late = 0;
  return (intervalMs: number) => {
    // Ignore the first frame, suspended tabs and isolated long stalls.
    if (intervalMs <= 0 || intervalMs > 250) {
      samples = late = 0;
      return false;
    }
    if (intervalMs > 20) late++;
    if (++samples < 30) return false;
    const struggling = late >= 6;
    samples = late = 0;
    return struggling;
  };
}

// The workspace has no continuous animation loop. Sample only during interactions.
export function monitorWorkspaceMotion() {
  const controller = new AbortController();
  const isSlow = createFrameMonitor();
  let remaining = 0;
  let previous = 0;

  function sample(now: number) {
    if (isSlow(previous ? now - previous : 0)) {
      document.documentElement.dataset.effects = 'light';
      controller.abort();
      return;
    }
    previous = now;
    if (--remaining > 0) requestAnimationFrame(sample);
  }

  function start() {
    if (remaining) return;
    previous = 0;
    remaining = 61;
    requestAnimationFrame(sample);
  }

  const options = { passive: true, capture: true, signal: controller.signal };
  window.addEventListener('scroll', start, options);
  window.addEventListener('pointerdown', start, options);
  window.addEventListener('keydown', start, options);
}
