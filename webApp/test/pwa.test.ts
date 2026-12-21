import { readFileSync } from 'node:fs';
import { describe, expect, it } from 'vitest';
import { resolveInstallStrategy } from '../src/lib/pwa/installPrompt';

const readPublic = (file: string) => readFileSync(new URL(`../public/${file}`, import.meta.url));
const defaults = { standalone: false, installed: false, hasPrompt: false, maxTouchPoints: 0 };

describe('PWA installation strategy', () => {
  it.each([
    ['Android Chromium', 'Android Chrome/141', { hasPrompt: true }, 'native-prompt'],
    ['desktop Chromium', 'Windows Chrome/141', { hasPrompt: true }, 'native-prompt'],
    ['iPhone Safari', 'iPhone Version/18.0 Safari/605.1', {}, 'ios-safari'],
    ['desktop-mode iPad Safari', 'Macintosh Version/18.0 Safari/605.1', { maxTouchPoints: 5 }, 'ios-safari'],
    ['macOS Safari', 'Macintosh Version/18.0 Safari/605.1', {}, 'mac-safari'],
    ['macOS Chrome without a prompt', 'Macintosh Chrome/141 Safari/537.36', {}, 'manual'],
    ['Firefox desktop', 'Windows Firefox/141', {}, 'manual'],
    ['a standalone launch', 'iPhone', { standalone: true, hasPrompt: true }, 'installed'],
    ['a completed installation', 'Windows Chrome/141', { installed: true }, 'installed'],
  ])('selects the installation UI for %s', (_, userAgent, input, expected) => {
    expect(resolveInstallStrategy({ ...defaults, userAgent, ...input })).toBe(expected);
  });
});

describe('PWA deployment files', () => {
  it('launches the workspace and preserves the file share target', () => {
    const manifest = JSON.parse(readPublic('manifest.webmanifest').toString());
    expect(manifest).toMatchObject({
      id: '/app',
      start_url: '/app',
      scope: '/app',
      display: 'standalone',
      launch_handler: { client_mode: 'navigate-new' },
      share_target: { action: '/app?shared=1', method: 'POST' },
    });
    expect(manifest.screenshots).toEqual(expect.arrayContaining([
      expect.objectContaining({ form_factor: 'wide' }),
      expect.objectContaining({ form_factor: 'narrow' }),
    ]));
    for (const size of [192, 512]) {
      for (const purpose of ['any', 'maskable']) {
        const path = `/icon-${size}${purpose === 'maskable' ? '-maskable' : ''}.png`;
        expect(manifest.icons).toContainEqual({
          src: expect.stringMatching(new RegExp(`^${path.replace('.', '\\.')}(\\?v=\\d+)?$`)),
          purpose,
          sizes: `${size}x${size}`,
          type: 'image/png',
        });
        const png = readPublic(path.slice(1));
        expect(png.readUInt32BE(16)).toBe(size);
        expect(png.readUInt32BE(20)).toBe(size);
      }
    }
  });

  it('requires revalidation of the service worker script', () => {
    expect(readPublic('_headers').toString()).toMatch(/^\/sw\.js\n  Cache-Control: no-cache$/m);
  });
});
