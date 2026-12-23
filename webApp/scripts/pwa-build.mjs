import { createHash } from 'node:crypto';
import { readFile, readdir, writeFile } from 'node:fs/promises';

const astroAssets = (await readdir('dist/_astro')).sort().map((name) => `/_astro/${name}`);
let wasmAssets = [];
try {
  wasmAssets = (await readdir('dist/app-wasm')).sort().map((name) => `/app-wasm/${name}`);
} catch {
  // dist/app-wasm is optional in isolated Astro builds
}
const assets = [...astroAssets, ...wasmAssets];
const [worker, shell, headers] = await Promise.all(
  ['dist/sw.js', 'dist/app/index.html', 'dist/_headers'].map((path) => readFile(path, 'utf8')),
);
const version = createHash('sha256')
  .update(shell)
  .update(headers)
  .update(JSON.stringify(assets))
  .digest('hex')
  .slice(0, 16);

await writeFile(
  'dist/sw.js',
  worker
    .replace("'sendrift-shell-dev'", `'sendrift-shell-${version}'`)
    .replace('const PRECACHE = [];', `const PRECACHE = ${JSON.stringify(['/app', ...assets])};`),
);
