import { cloudflareTest } from '@cloudflare/vitest-plugin';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [
    cloudflareTest({
      wrangler: { configPath: './wrangler.jsonc' },
      miniflare: {
        compatibilityFlags: ['nodejs_compat'],
        bindings: {
          ALLOWED_ORIGINS: 'https://sendrift.pages.dev',
          LEGACY_RELAY_ENABLED: 'true',
          PRIVATE_RELAY_ENABLED: 'true',
        },
      },
    }),
  ],
  test: { include: ['test/objectAuthorization.runtime.test.ts'] },
});
