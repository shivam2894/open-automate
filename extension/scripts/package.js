/**
 * OpenAutomate Extension Packaging Script (Phase E1 - Decision 1: Option A)
 *
 * Packages the compiled dist/ directory into a clean, distributable ZIP file
 * (dist/openautomate-extension.zip) suitable for loading unpacked in Chrome/Edge.
 *
 * Strictly enforces production artifact hygiene:
 * - Excludes source maps (*.map)
 * - Excludes TypeScript source files (*.ts)
 * - Excludes environment secrets (.env*)
 * - Excludes OS metadata (.DS_Store)
 */

import { execSync } from 'child_process';
import fs from 'fs';
import path from 'path';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const extensionRoot = path.resolve(__dirname, '..');
const distDir = path.resolve(extensionRoot, 'dist');
const zipOutput = path.resolve(distDir, 'openautomate-extension.zip');

console.log('[package] Packaging OpenAutomate Browser Extension (Decision 1: Option A)...');

// 1. Verify dist exists and manifest is present
const manifestPath = path.resolve(distDir, 'manifest.json');
if (!fs.existsSync(manifestPath)) {
  console.error('[package] ERROR: dist/manifest.json not found. Run "npm run build" first.');
  process.exit(1);
}

// 2. Remove existing zip if present
if (fs.existsSync(zipOutput)) {
  fs.unlinkSync(zipOutput);
}

// 3. Scan dist for any forbidden development files
const forbiddenPatterns = [/\.map$/, /\.ts$/, /\.env/, /\.DS_Store$/];
function scanDir(dir) {
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  for (const entry of entries) {
    const fullPath = path.resolve(dir, entry.name);
    if (entry.isDirectory()) {
      scanDir(fullPath);
    } else {
      for (const pattern of forbiddenPatterns) {
        if (pattern.test(entry.name)) {
          console.warn(`[package] Removing development file before packaging: ${entry.name}`);
          fs.unlinkSync(fullPath);
        }
      }
    }
  }
}
scanDir(distDir);

// 4. Create ZIP archive using system zip utility
try {
  // Zip contents of distDir from within distDir so paths inside ZIP are relative to root
  const cmd = `cd "${distDir}" && zip -r "${zipOutput}" . -x "openautomate-extension.zip" "*.map" "*.DS_Store"`;
  execSync(cmd, { stdio: 'inherit' });
} catch (err) {
  console.error('[package] Error creating ZIP archive:', err);
  process.exit(1);
}

// 5. Verify ZIP creation and inspect contents
if (!fs.existsSync(zipOutput)) {
  console.error('[package] ERROR: ZIP file was not generated.');
  process.exit(1);
}

const stats = fs.statSync(zipOutput);
const sizeKb = (stats.size / 1024).toFixed(1);
console.log(`[package] Successfully generated: dist/openautomate-extension.zip (${sizeKb} KB)`);

// 6. Inspect ZIP contents using unzip -l
try {
  const zipListing = execSync(`unzip -l "${zipOutput}"`, { encoding: 'utf-8' });
  console.log('[package] Archive contents:');
  console.log(zipListing);

  if (zipListing.includes('.map') || zipListing.includes('.ts') || zipListing.includes('.env')) {
    console.error('[package] SECURITY ERROR: Forbidden development artifact detected in ZIP!');
    process.exit(1);
  }
} catch (err) {
  console.warn('[package] Could not inspect archive contents with unzip utility:', err);
}

console.log('[package] Extension packaging complete and verified.');

