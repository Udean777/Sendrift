import fs from 'node:fs';
import path from 'node:path';

const distDir = path.resolve(import.meta.dirname, '..', 'dist');

function assert(condition, message) {
  if (!condition) {
    console.error(`SEO Verification Failed: ${message}`);
    process.exit(1);
  }
}

function readDistFile(relativePath) {
  const fullPath = path.join(distDir, relativePath);
  assert(fs.existsSync(fullPath), `Missing required build artifact: ${relativePath}`);
  return fs.readFileSync(fullPath, 'utf8');
}

const requiredStaticAssets = [
  'robots.txt',
  'llms.txt',
  'sitemap-index.xml',
  'sitemap-0.xml',
  '_headers',
  'manifest.webmanifest',
  'favicon.svg',
  'apple-touch-icon.png',
  'icon-192.png',
  'icon-512.png',
  'og-image.jpg',
  'screenshot-mobile.jpg',
];

for (const asset of requiredStaticAssets) {
  readDistFile(asset);
}

const staticSeoPages = [
  'index.html',
  'download/index.html',
  'how-it-works/index.html',
  'privacy/index.html',
  'local-file-transfer/index.html',
  'cross-platform-file-sharing/index.html',
  'compare/index.html',
  'compare/sendrift-vs-airdrop/index.html',
  'compare/sendrift-vs-localsend/index.html',
  'compare/sendrift-vs-snapdrop/index.html',
];

for (const page of staticSeoPages) {
  const html = readDistFile(page);
  const h1Count = (html.match(/<h1\b/g) || []).length;
  assert(h1Count === 1, `${page} must have exactly 1 <h1>, found ${h1Count}`);
  assert(/<link rel="canonical" href="https?:\/\/[^"]+">/.test(html), `${page} missing canonical link`);
  assert(html.includes('property="og:title"'), `${page} missing og:title`);
  assert(html.includes('property="og:image"') && html.includes('/og-image.jpg'), `${page} missing og:image pointing to /og-image.jpg`);
  assert(html.includes('property="og:image:width" content="1200"'), `${page} missing og:image:width`);
  assert(html.includes('name="twitter:card"'), `${page} missing twitter:card`);
  assert(html.includes('type="application/ld+json"'), `${page} missing JSON-LD structured data`);
  assert(!/_astro\/client\.[^"]+\.js/.test(html), `${page} unexpectedly loads React client bundle`);
  assert(!html.includes('astro-island'), `${page} unexpectedly includes <astro-island>`);
}

const appHtml = readDistFile('app/index.html');
const appH1Count = (appHtml.match(/<h1\b/g) || []).length;
assert(appH1Count === 1, `app/index.html must have exactly 1 <h1>, found ${appH1Count}`);
assert(/<link rel="canonical" href="https?:\/\/[^"]+">/.test(appHtml), 'app/index.html missing canonical link');
assert(appHtml.includes('type="application/ld+json"'), 'app/index.html missing JSON-LD structured data');
assert(appHtml.includes('id="sendrift-app-root"'), 'app/index.html missing #sendrift-app-root mount point');
assert(
  appHtml.includes('/app-wasm/composeApp.js'),
  'app/index.html missing Compose Wasm bundle (/app-wasm/composeApp.js)',
);

const sitemap = readDistFile('sitemap-0.xml');
const notFoundHtml = readDistFile('404.html');
assert(notFoundHtml.includes('Page not found'), '404.html missing its recovery page');
assert(notFoundHtml.includes('content="noindex, nofollow"'), '404.html must be marked noindex');
assert(!notFoundHtml.includes('astro-island'), '404.html must render without an island');
assert(!/\/404(?:\.html|\/)?<\/loc>/.test(sitemap), 'Sitemap must exclude the 404 page');

const expectedRoutes = [
  '/',
  '/app/',
  '/download/',
  '/how-it-works/',
  '/privacy/',
  '/local-file-transfer/',
  '/cross-platform-file-sharing/',
  '/compare/',
  '/compare/sendrift-vs-airdrop/',
  '/compare/sendrift-vs-localsend/',
  '/compare/sendrift-vs-snapdrop/',
];
for (const route of expectedRoutes) {
  assert(sitemap.includes(`${route}</loc>`), `sitemap-0.xml missing route ${route}`);
}
assert(sitemap.includes('<lastmod>'), 'sitemap-0.xml missing <lastmod> timestamps');

console.log(
  `SEO & Island Verification Passed (${staticSeoPages.length} static pages without React hydration + app/index.html + ${requiredStaticAssets.length} edge assets).`,
);
