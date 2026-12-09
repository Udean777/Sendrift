import { describe, expect, it } from 'vitest';
import { LANDING_FAQS, PLATFORMS, SHA256_COMMANDS } from '../src/data/platforms';
import { buildFaqPageJsonLd } from '../src/lib/seo';

describe('PLATFORMS catalog', () => {
  it('defines all six expected Sendrift platforms', () => {
    expect(PLATFORMS.map((p) => p.id)).toEqual([
      'web',
      'android',
      'macos',
      'windows',
      'linux',
      'ios',
    ]);
  });

  it('uses valid https external links and root-relative internal routes', () => {
    for (const platform of PLATFORMS) {
      expect(platform.name.trim().length).toBeGreaterThan(0);
      expect(platform.summary.trim().length).toBeGreaterThan(0);
      if (platform.primaryAction.external) {
        expect(platform.primaryAction.href.startsWith('https://')).toBe(true);
      } else {
        expect(platform.primaryAction.href.startsWith('/')).toBe(true);
      }
    }
  });
});

describe('SHA256_COMMANDS and LANDING_FAQS', () => {
  it('includes verification commands for macOS, Linux, and Windows', () => {
    expect(SHA256_COMMANDS).toHaveLength(3);
    for (const entry of SHA256_COMMANDS) {
      expect(entry.command.trim().length).toBeGreaterThan(0);
    }
  });

  it('provides non-empty FAQ entries compatible with FAQPage JSON-LD', () => {
    expect(LANDING_FAQS.length).toBeGreaterThanOrEqual(4);
    const jsonLd = buildFaqPageJsonLd(LANDING_FAQS);
    expect(jsonLd['@type']).toBe('FAQPage');
    expect(jsonLd.mainEntity).toHaveLength(LANDING_FAQS.length);
  });
});
