import fs from 'node:fs';
import path from 'node:path';

const webAppRoot = path.resolve(import.meta.dirname, '..');
const sourceDir = path.resolve(webAppRoot, '..', 'composeApp', 'build', 'dist', 'wasmJs', 'productionExecutable');
const targetDir = path.join(webAppRoot, 'public', 'app-wasm');

if (!fs.existsSync(sourceDir)) {
  console.error(`Missing Compose Wasm distribution at: ${sourceDir}`);
  console.error('Run `./gradlew :composeApp:wasmJsBrowserDistribution` from the repository root first.');
  process.exit(1);
}

fs.rmSync(targetDir, { recursive: true, force: true });
fs.cpSync(sourceDir, targetDir, { recursive: true });
console.log(`Synced Compose Wasm distribution -> ${path.relative(webAppRoot, targetDir)}`);
