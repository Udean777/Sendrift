import { createHash } from 'node:crypto';
import { readFile, readdir, writeFile } from 'node:fs/promises';
import { join } from 'node:path';

const scriptHashes = new Set();
async function collectHashes(path) {
  for (const entry of await readdir(path, { withFileTypes: true })) {
    const file = join(path, entry.name);
    if (entry.isDirectory()) await collectHashes(file);
    if (!entry.isFile() || !entry.name.endsWith('.html')) continue;
    const html = await readFile(file, 'utf8');
    for (const [, attributes, content] of html.matchAll(/<script\b([^>]*)>([\s\S]*?)<\/script>/gi)) {
      if (/\bsrc\s*=/i.test(attributes) || !content.trim()) continue;
      // JSON-LD data blocks are never executed, so they do not need a script-src hash.
      if (/\btype\s*=\s*["']application\/ld\+json["']/i.test(attributes)) continue;
      scriptHashes.add(`'sha256-${createHash('sha256').update(content, 'utf8').digest('base64')}'`);
    }
  }
}

const signaling = process.env.PUBLIC_SIGNALING_URL;
const cfAnalyticsToken = process.env.PUBLIC_CF_ANALYTICS_TOKEN?.trim();
const scriptSources = ["'self'", "'wasm-unsafe-eval'"];
const connectSources = ["'self'"];
if (cfAnalyticsToken) {
  scriptSources.push('https://static.cloudflareinsights.com');
  connectSources.push('https://cloudflareinsights.com');
}
if (signaling) {
  const url = new URL(signaling);
  if (url.protocol !== 'wss:' || url.username || url.password) {
    throw new Error('The Pages signaling origin must be a secure WebSocket without credentials.');
  }
  connectSources.push(url.origin, `https://${url.host}`);
}
await collectHashes('dist');
const policy = [
  "default-src 'none'",
  "base-uri 'none'",
  "frame-ancestors 'none'",
  "form-action 'self'",
  "font-src 'self'",
  "img-src 'self' data: blob:",
  "media-src 'self' blob:",
  "frame-src 'self' blob:",
  "object-src 'self' blob:",
  "worker-src 'self'",
  "manifest-src 'self'",
  "style-src 'self' 'unsafe-inline'",
  `script-src ${scriptSources.join(' ')} ${[...scriptHashes].sort().join(' ')}`,
  `connect-src ${connectSources.join(' ')}`,
].join('; ');
const header = process.env.SENDRIFT_ENFORCE_CSP === 'true'
  ? 'Content-Security-Policy'
  : 'Content-Security-Policy-Report-Only';
const rule = `  ${header}: ${policy}`;
if (Buffer.byteLength(rule) > 2000) throw new Error('The generated CSP exceeds the Cloudflare Pages header-line limit.');

// Merge into the existing "/*" block so the output keeps a single rule per path.
const headersPath = 'dist/_headers';
const lines = (await readFile(headersPath, 'utf8')).split('\n');
const blockIndex = lines.findIndex((line) => line.trim() === '/*');
if (blockIndex === -1) throw new Error('dist/_headers has no "/*" rule to extend.');
let insertAt = blockIndex + 1;
while (insertAt < lines.length && lines[insertAt].startsWith('  ')) insertAt += 1;
for (let index = blockIndex + 1; index < insertAt; index += 1) {
  if (/^ {2}Content-Security-Policy(-Report-Only)?:/i.test(lines[index])) {
    lines.splice(index, 1);
    insertAt -= 1;
    index -= 1;
  }
}
lines.splice(insertAt, 0, rule);
await writeFile(headersPath, lines.join('\n'));
