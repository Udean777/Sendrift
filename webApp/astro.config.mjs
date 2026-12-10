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
    sitemap(),
  ],
  vite: {
    plugins: [tailwindcss()],
  },
});
