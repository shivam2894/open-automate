import fs from 'fs';
import path from 'path';
import { describe, expect, it } from 'vitest';

describe('Build Output & Distribution Verification (Phase E1)', () => {
  const extensionRoot = path.resolve(__dirname, '../..');
  const distDir = path.resolve(extensionRoot, 'dist');
  const manifestPath = path.resolve(distDir, 'manifest.json');
  const zipPath = path.resolve(distDir, 'openautomate-extension.zip');

  it('should generate dist/manifest.json matching Manifest V3 specifications', () => {
    expect(fs.existsSync(manifestPath)).toBe(true);
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf-8'));
    expect(manifest.manifest_version).toBe(3);
    expect(manifest.name).toBe('OpenAutomate Test Recorder & Object Spy');
    expect(manifest.version).toBe('1.0.0');
  });

  it('should compile background/service-worker.js in dist/', () => {
    const swPath = path.resolve(distDir, 'background/service-worker.js');
    expect(fs.existsSync(swPath)).toBe(true);
    const content = fs.readFileSync(swPath, 'utf-8');
    expect(content.length).toBeGreaterThan(100);
  });

  it('should bundle content/webapp-bridge.js as a self-contained IIFE without module imports', () => {
    const csPath = path.resolve(distDir, 'content/webapp-bridge.js');
    expect(fs.existsSync(csPath)).toBe(true);
    const content = fs.readFileSync(csPath, 'utf-8');

    // Must be executable in classic content script context without syntax errors
    expect(/^\s*import\s+/m.test(content)).toBe(false);
    expect(/^\s*export\s+/m.test(content)).toBe(false);
  });

  it('should bundle content/recorder-agent.js as a self-contained IIFE without module imports (Phase E3)', () => {
    const agentPath = path.resolve(distDir, 'content/recorder-agent.js');
    expect(fs.existsSync(agentPath)).toBe(true);
    const content = fs.readFileSync(agentPath, 'utf-8');

    // Must be executable in classic content script context without syntax errors
    expect(/^\s*import\s+/m.test(content)).toBe(false);
    expect(/^\s*export\s+/m.test(content)).toBe(false);
  });

  it('should bundle content/spy-agent.js as a self-contained IIFE without module imports (Phase E4)', () => {
    const spyPath = path.resolve(distDir, 'content/spy-agent.js');
    expect(fs.existsSync(spyPath)).toBe(true);
    const content = fs.readFileSync(spyPath, 'utf-8');

    // Must be executable in classic content script context without syntax errors
    expect(/^\s*import\s+/m.test(content)).toBe(false);
    expect(/^\s*export\s+/m.test(content)).toBe(false);
  });

  it('should generate popup/popup.html, popup.js, and popup.css in dist/', () => {
    expect(fs.existsSync(path.resolve(distDir, 'popup/popup.html'))).toBe(true);
    expect(fs.existsSync(path.resolve(distDir, 'popup/popup.js'))).toBe(true);
    expect(fs.existsSync(path.resolve(distDir, 'popup/popup.css'))).toBe(true);
  });

  it('should copy all 3 required icons to dist/icons/', () => {
    expect(fs.existsSync(path.resolve(distDir, 'icons/icon16.png'))).toBe(true);
    expect(fs.existsSync(path.resolve(distDir, 'icons/icon48.png'))).toBe(true);
    expect(fs.existsSync(path.resolve(distDir, 'icons/icon128.png'))).toBe(true);
  });

  it('should package a non-empty openautomate-extension.zip adhering to Decision 1: Option A', () => {
    expect(fs.existsSync(zipPath)).toBe(true);
    const stats = fs.statSync(zipPath);
    expect(stats.size).toBeGreaterThan(1024); // Greater than 1 KB
  });
});

