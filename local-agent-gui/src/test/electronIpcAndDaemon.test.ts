// @vitest-environment node
import { describe, it, expect, afterEach } from 'vitest';
import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { LocalAgentIpcClient } from '../../electron/ipcClient';
import { DaemonManager } from '../../electron/daemonManager';

describe('Electron Main IPC & DaemonManager', () => {
  const tempDirs: string[] = [];

  afterEach(() => {
    while (tempDirs.length > 0) {
      const dir = tempDirs.pop()!;
      fs.rmSync(dir, { recursive: true, force: true });
    }
  });

  function makeTempDir(): string {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'oa-gui-ipc-test-'));
    tempDirs.push(dir);
    return dir;
  }

  it('connects to local IPC endpoint with ipc.token and rejects unauthorized clients', async () => {
    const stateDir = makeTempDir();
    const client = new LocalAgentIpcClient(stateDir);
    const sockPath = client.getSocketPath();
    const tokenPath = client.getTokenPath();
    const expectedToken = 'test_ipc_token_256bit';
    fs.writeFileSync(tokenPath, expectedToken, 'utf8');

    const server = net.createServer((conn) => {
      let buf = '';
      conn.on('data', (chunk) => {
        buf += chunk.toString('utf8');
        const idx = buf.indexOf('\n');
        if (idx === -1) return;
        const req = JSON.parse(buf.slice(0, idx));
        if (req.authToken !== expectedToken) {
          conn.write(JSON.stringify({ id: req.id, ok: false, error: 'Unauthorized IPC request' }) + '\n');
          return;
        }
        conn.write(JSON.stringify({ id: req.id, ok: true, data: { pong: true, method: req.method } }) + '\n');
      });
    });

    await new Promise<void>((resolve) => server.listen(sockPath, resolve));
    try {
      expect(await client.isReachable()).toBe(true);
      const res = await client.call<{ pong: boolean }>('ping');
      expect(res.pong).toBe(true);

      // Tamper token -> rejected
      fs.writeFileSync(tokenPath, 'wrong_token', 'utf8');
      await expect(client.call('ping')).rejects.toThrow(/Unauthorized/);
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });

  it('returns offline snapshot without exposing credentials when daemon is unavailable, and persists settings', async () => {
    const stateDir = makeTempDir();
    const browsersDir = makeTempDir();
    fs.mkdirSync(path.join(browsersDir, 'chromium-1148'));
    fs.writeFileSync(
      path.join(stateDir, 'agent-identity.json'),
      JSON.stringify({ workerId: 'pa-offline-1', serverUrl: 'https://oa.test', agentName: 'Offline Mac' }),
      'utf8'
    );

    const manager = new DaemonManager({ stateDir, browsersDir });
    const status = await manager.getStatus();
    expect(status.running).toBe(false);
    expect(status.ipcAvailable).toBe(false);
    expect(status.paired).toBe(true);
    expect(status.installedBrowsers).toEqual(['CHROMIUM']);

    const saved = await manager.updateSettings({ serverUrl: 'https://oa.cdac.in', agentName: 'Updated Name', theme: 'light' });
    expect(saved.agentName).toBe('Updated Name');
    expect(manager.readSettingsOffline().theme).toBe('light');

    const exportedJson = await manager.exportDiagnosticsToJson();
    const parsed = JSON.parse(exportedJson);
    expect(parsed.redacted).toBe(true);
    expect(exportedJson).not.toContain('oat_pa_');
    expect(exportedJson).not.toContain('oap_');
  });

  it('does not spawn duplicate daemon when IPC socket is already reachable', async () => {
    const stateDir = makeTempDir();
    const client = new LocalAgentIpcClient(stateDir);
    const sockPath = client.getSocketPath();
    const tokenPath = client.getTokenPath();
    fs.writeFileSync(tokenPath, 'tok1', 'utf8');

    const server = net.createServer((conn) => {
      conn.on('data', (chunk) => {
        const req = JSON.parse(chunk.toString('utf8').trim());
        const data = req.method === 'ping'
          ? { pong: true }
          : {
              running: true,
              daemonLoopRunning: true,
              agentVersion: '1.0.0',
              protocolVersion: '1.0',
              os: 'macOS',
              arch: 'x86_64',
              javaVersion: '21',
              paired: true,
              workerId: 'pa-1',
              incarnationId: 'inc-1',
              agentName: 'Already Running',
              serverUrl: 'https://oa.cdac.in',
              connectionState: 'ONLINE',
              lastHeartbeatAt: null,
              lastHeartbeatError: null,
              activeAssignments: 0,
              maxConcurrency: 1,
              credentialStoreType: 'MACOS_KEYCHAIN',
              credentialPresent: true,
              installedBrowsers: ['CHROMIUM'],
              browserStatuses: { CHROMIUM: 'INSTALLED', FIREFOX: 'MISSING', WEBKIT: 'MISSING' },
              browserProvisioningState: 'IDLE',
              browserProvisioningTarget: null,
              browserProvisioningError: null,
              personalAgentAvailable: true,
              stateDir,
              browsersDir: '/tmp',
              recentErrors: [],
            };
        conn.write(JSON.stringify({ id: req.id, ok: true, data }) + '\n');
      });
    });

    await new Promise<void>((resolve) => server.listen(sockPath, resolve));
    try {
      const manager = new DaemonManager({ stateDir });
      const status = await manager.startAgent('auto');
      expect(status.running).toBe(true);
      expect(status.agentName).toBe('Already Running');
    } finally {
      await new Promise<void>((resolve) => server.close(() => resolve()));
    }
  });
});
