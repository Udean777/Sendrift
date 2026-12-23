import { describe, expect, it } from 'vitest';
import { createFrameMonitor, hasLimitedHardware } from '../src/lib/motionBudget';

describe('decorative motion budget', () => {
  it('uses either hardware hint without assuming missing values are low', () => {
    expect(hasLimitedHardware({ hardwareConcurrency: 4 })).toBe(true);
    expect(hasLimitedHardware({ hardwareConcurrency: 8, deviceMemory: 2 })).toBe(true);
    expect(hasLimitedHardware({})).toBe(false);
    expect(hasLimitedHardware({ hardwareConcurrency: 8 })).toBe(false);
  });

  it('distinguishes recurring slow frames from ordinary jitter', () => {
    const sample = createFrameMonitor();
    for (let i = 0; i < 60; i++) expect(sample(i % 10 ? 16.7 : 35)).toBe(false);
    for (let i = 0; i < 29; i++) expect(sample(i % 5 ? 16.7 : 33)).toBe(false);
    expect(sample(16.7)).toBe(true);
  });

  it('discards partial windows on visibility changes and long stalls', () => {
    for (const gap of [0, 1000]) {
      const sample = createFrameMonitor();
      for (let i = 0; i < 29; i++) sample(33);
      expect(sample(gap)).toBe(false);
      expect(sample(33)).toBe(false);
    }
  });
});
