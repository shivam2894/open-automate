import fs from 'fs';
import path from 'path';
import { describe, expect, it } from 'vitest';

describe('Manifest V3 Compliance & Scaffolding Tests (Phase E1)', () => {
  const extensionRoot = path.resolve(__dirname, '../..');
  const manifestPath = path.resolve(extensionRoot, 'manifest.json');

  it('should have a valid, parseable manifest.json', () => {
    expect(fs.existsSync(manifestPath)).toBe(true);
    const content = fs.readFileSync(manifestPath, 'utf-8');
    expect(() => JSON.parse(content)).not.toThrow();
  });

  it('should strictly use Manifest V3', () => {
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf-8'));
    expect(manifest.manifest_version).toBe(3);
    expect(manifest.name).toBe('OpenAutomate Test Recorder & Object Spy');
    expect(manifest.version).toBe('1.0.0');
  });

  it('should declare approved permissions for Phase E3', () => {
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf-8'));
    // E3 requires storage, activeTab, scripting, tabs
    expect(manifest.permissions).toContain('storage');
    expect(manifest.permissions).toContain('activeTab');
    expect(manifest.permissions).toContain('scripting');
    expect(manifest.permissions).toContain('tabs');

    // Broad permissions must remain forbidden
    expect(manifest.permissions).not.toContain('cookies');
    expect(manifest.permissions).not.toContain('webRequest');
    expect(manifest.permissions).not.toContain('declarativeNetRequest');
    expect(manifest.permissions).not.toContain('debugger');
  });

  it('should restrict content scripts to OpenAutomate application domains', () => {
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf-8'));
    expect(manifest.content_scripts).toBeDefined();
    expect(manifest.content_scripts.length).toBeGreaterThan(0);

    const matchPatterns = manifest.content_scripts[0].matches;
    expect(matchPatterns).toContain('http://localhost/*');
    expect(matchPatterns).toContain('http://egov-oam.pune.cdac.in/*');

    // Must not inject everywhere (<all_urls>) in Phase E1
    expect(matchPatterns).not.toContain('<all_urls>');
  });

  it('should reference existing source files for all entry points', () => {
    const manifest = JSON.parse(fs.readFileSync(manifestPath, 'utf-8'));

    // Icons
    expect(fs.existsSync(path.resolve(extensionRoot, manifest.icons['16']))).toBe(true);
    expect(fs.existsSync(path.resolve(extensionRoot, manifest.icons['48']))).toBe(true);
    expect(fs.existsSync(path.resolve(extensionRoot, manifest.icons['128']))).toBe(true);

    // Source files for declared outputs
    expect(fs.existsSync(path.resolve(extensionRoot, 'src/popup/popup.html'))).toBe(true);
    expect(fs.existsSync(path.resolve(extensionRoot, 'src/popup/popup.ts'))).toBe(true);
    expect(fs.existsSync(path.resolve(extensionRoot, 'src/popup/popup.css'))).toBe(true);
    expect(fs.existsSync(path.resolve(extensionRoot, 'src/background/service-worker.ts'))).toBe(true);
    expect(fs.existsSync(path.resolve(extensionRoot, 'src/content/webapp-bridge.ts'))).toBe(true);
  });
});

