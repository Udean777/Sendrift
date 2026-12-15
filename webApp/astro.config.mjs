import { defineConfig } from 'astro/config';
import react from '@astrojs/react';
import sitemap from '@astrojs/sitemap';
import tailwindcss from '@tailwindcss/vite';

const resolvedSiteUrl = (
  process.env.PUBLIC_SITE_URL ||
  process.env.CF_PAGES_URL ||
  'https://sendrift.pages.dev'
).replace(/\/+$/, '');

export default defineConfig({
  site: resolvedSiteUrl,
  output: 'static',
  compressHTML: true,
  build: {
    inlineStylesheets: 'auto',
  },
  integrations: [
    react(),
    sitemap({
      lastmod: new Date(),
      serialize(item) {
        const pathname = new URL(item.url).pathname;
        if (pathname === '/') {
          return { ...item, priority: 1.0 };
        }
        if (pathname === '/app/' || pathname === '/download/') {
          return { ...item, priority: 0.9 };
        }
        if (
          pathname === '/local-file-transfer/' ||
          pathname === '/cross-platform-file-sharing/' ||
          pathname === '/how-it-works/' ||
          pathname.startsWith('/compare/')
        ) {
          return { ...item, priority: 0.8 };
        }
        return { ...item, priority: 0.5 };
      },
    }),
  ],
  vite: {
    build: {
      // Keep fonts on the same origin so they work with the site's font-src policy.
      assetsInlineLimit: (path) => (/\.woff2?$/.test(path) ? false : undefined),
    },
    plugins: [tailwindcss()],
  },
});
