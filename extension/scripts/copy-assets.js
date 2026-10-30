/**
 * OpenAutomate Extension Build Helper — Copy Assets, Bundle Content Scripts & Validate Manifest
 *
 * 1. Bundles content scripts (webapp-bridge.ts) into self-contained IIFE scripts without ES module imports
 * 2. Copies manifest.json and icons/ to dist/
 * 3. Verifies all manifest-referenced entry points exist in the production build output
 */

import esbuild from 'esbuild';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const extensionRoot = path.resolve(__dirname, '..');
const distDir = path.resolve(extensionRoot, 'dist');

console.log('[copy-assets] Preparing extension distribution in dist/...');

// 1. Ensure dist and content directories exist
const destContentDir = path.resolve(distDir, 'content');
if (!fs.existsSync(destContentDir)) {
  fs.mkdirSync(destContentDir, { recursive: true });
}

// 2. Bundle content scripts as self-contained IIFE (Chrome Manifest V3 requires classic scripts without imports)
const webappBridgeSrc = path.resolve(extensionRoot, 'src/content/webapp-bridge.ts');
const webappBridgeDest = path.resolve(destContentDir, 'webapp-bridge.js');

const recorderAgentSrc = path.resolve(extensionRoot, 'src/content/recorder-agent.ts');
const recorderAgentDest = path.resolve(destContentDir, 'recorder-agent.js');

const spyAgentSrc = path.resolve(extensionRoot, 'src/content/spy-agent.ts');
const spyAgentDest = path.resolve(destContentDir, 'spy-agent.js');

try {
  await esbuild.build({
    entryPoints: [webappBridgeSrc],
    outfile: webappBridgeDest,
    bundle: true,
    format: 'iife',
    target: 'es2022',
    minify: false,
  });
  console.log('[copy-assets] Bundled content/webapp-bridge.js (IIFE, self-contained)');

  await esbuild.build({
    entryPoints: [recorderAgentSrc],
    outfile: recorderAgentDest,
    bundle: true,
    format: 'iife',
    target: 'es2022',
    minify: false,
  });
  console.log('[copy-assets] Bundled content/recorder-agent.js (IIFE, self-contained)');

  await esbuild.build({
    entryPoints: [spyAgentSrc],
    outfile: spyAgentDest,
    bundle: true,
    format: 'iife',
    target: 'es2022',
    minify: false,
  });
  console.log('[copy-assets] Bundled content/spy-agent.js (IIFE, self-contained)');
} catch (err) {
  console.error('[copy-assets] Failed to bundle content script:', err);
  process.exit(1);
}

// 3. Copy manifest.json
const srcManifest = path.resolve(extensionRoot, 'manifest.json');
const destManifest = path.resolve(distDir, 'manifest.json');
fs.copyFileSync(srcManifest, destManifest);
console.log('[copy-assets] Copied manifest.json to dist/manifest.json');

// 4. Copy icons/
const srcIconsDir = path.resolve(extensionRoot, 'icons');
const destIconsDir = path.resolve(distDir, 'icons');
if (!fs.existsSync(destIconsDir)) {
  fs.mkdirSync(destIconsDir, { recursive: true });
}

const icons = fs.readdirSync(srcIconsDir).filter((file) => file.endsWith('.png'));
for (const icon of icons) {
  fs.copyFileSync(path.resolve(srcIconsDir, icon), path.resolve(destIconsDir, icon));
  console.log(`[copy-assets] Copied icons/${icon} to dist/icons/${icon}`);
}

// 5. Validate all manifest-declared resources
const manifestRaw = fs.readFileSync(destManifest, 'utf-8');
const manifest = JSON.parse(manifestRaw);

const requiredFiles = [
  destManifest,
  path.resolve(distDir, manifest.background.service_worker),
  path.resolve(distDir, manifest.action.default_popup),
  ...manifest.content_scripts.flatMap((cs) => cs.js.map((js) => path.resolve(distDir, js))),
  path.resolve(distDir, manifest.icons['16']),
  path.resolve(distDir, manifest.icons['48']),
  path.resolve(distDir, manifest.icons['128']),
];

let allValid = true;
for (const reqFile of requiredFiles) {
  if (fs.existsSync(reqFile)) {
    const rel = path.relative(distDir, reqFile);
    console.log(`[copy-assets] Verified: dist/${rel}`);
  } else {
    console.error(`[copy-assets] ERROR: Missing required resource in dist: ${reqFile}`);
    allValid = false;
  }
}

// 6. Verify content scripts do NOT have external module imports
for (const scriptDest of [webappBridgeDest, recorderAgentDest]) {
  const contentScriptCode = fs.readFileSync(scriptDest, 'utf-8');
  if (/^\s*import\s+/m.test(contentScriptCode) || /^\s*export\s+/m.test(contentScriptCode)) {
    console.error(`[copy-assets] ERROR: Content script ${path.basename(scriptDest)} contains top-level import/export statements! Manifest V3 content scripts must be self-contained IIFE.`);
    allValid = false;
  }
}

if (!allValid) {
  console.error('[copy-assets] Asset validation failed!');
  process.exit(1);
}

console.log('[copy-assets] All Manifest V3 resources successfully verified in dist/.');

