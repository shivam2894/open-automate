import fs from 'node:fs';
import http from 'node:http';
import https from 'node:https';
import os from 'node:os';
import path from 'node:path';
import { app, BrowserWindow, dialog, ipcMain, shell } from 'electron';
import { DaemonManager } from './daemonManager';
import type { AgentSettings, ErrorReportRequest, ErrorReportResponse, LocalErrorLogEntry, PairRequest } from '../src/types';

let mainWindow: BrowserWindow | null = null;
const daemonManager = new DaemonManager();

function createWindow() {
  const iconPath = fs.existsSync(path.join(__dirname, '..', '..', 'build', 'icon.png'))
    ? path.join(__dirname, '..', '..', 'build', 'icon.png')
    : path.join(__dirname, '..', '..', 'dist', 'openautomate-logo.png');

  mainWindow = new BrowserWindow({
    width: 1120,
    height: 760,
    minWidth: 920,
    minHeight: 620,
    title: 'OpenAutomate Local Agent',
    icon: fs.existsSync(iconPath) ? iconPath : undefined,
    backgroundColor: '#0f131a',
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
      webSecurity: true,
    },
  });

  const devUrl = process.env.VITE_DEV_SERVER_URL;
  if (devUrl) {
    void mainWindow.loadURL(devUrl);
  } else {
    void mainWindow.loadFile(path.join(__dirname, '..', '..', 'dist', 'index.html'));
  }

  mainWindow.on('closed', () => {
    // Deliberately do NOT stop an active Local Agent daemon when GUI closes.
    mainWindow = null;
  });
}

function registerIpcHandlers() {
  ipcMain.handle('oa:get-status', () => daemonManager.getStatus());
  ipcMain.handle('oa:start-agent', () => daemonManager.startAgent('auto'));
  ipcMain.handle('oa:stop-agent', () => daemonManager.stopAgent());
  ipcMain.handle('oa:restart-agent', () => daemonManager.restartAgent());
  ipcMain.handle('oa:pair', (_event, req: PairRequest) => daemonManager.pair(req));
  ipcMain.handle('oa:unpair', () => daemonManager.unpair());
  ipcMain.handle('oa:install-browsers', (_event, browsers: string[]) => daemonManager.installBrowsers(browsers));
  ipcMain.handle('oa:get-settings', () => daemonManager.getSettings());
  ipcMain.handle('oa:update-settings', (_event, partial: Partial<AgentSettings>) => {
    const saved = daemonManager.updateSettings(partial);
    if (typeof partial.startAtLogin === 'boolean' && (process.platform === 'darwin' || process.platform === 'win32')) {
      try {
        app.setLoginItemSettings({ openAtLogin: partial.startAtLogin });
      } catch {
        // Ignore on unsupported environments
      }
    }
    return saved;
  });
  ipcMain.handle('oa:get-diagnostics', () => daemonManager.getDiagnostics());
  ipcMain.handle('oa:export-diagnostics', async () => {
    const json = await daemonManager.exportDiagnosticsToJson();
    const { canceled, filePath } = await dialog.showSaveDialog({
      title: 'Export Redacted Local Agent Diagnostics',
      defaultPath: `openautomate-local-agent-diagnostics-${Date.now()}.json`,
      filters: [{ name: 'JSON', extensions: ['json'] }],
    });
    if (canceled || !filePath) {
      return { savedPath: null, redacted: true };
    }
    fs.writeFileSync(filePath, json, 'utf8');
    return { savedPath: filePath, redacted: true };
  });
  ipcMain.handle('oa:open-external-url', async (_event, url: string) => {
    if (typeof url === 'string' && /^https?:\/\//i.test(url.trim())) {
      await shell.openExternal(url.trim());
      return true;
    }
    return false;
  });

  ipcMain.handle('oa:log-error', (_event, entry: Omit<LocalErrorLogEntry, 'id'>) => {
    return appendErrorLogEntry(entry);
  });

  ipcMain.handle('oa:get-error-log', () => {
    return readErrorLog();
  });

  ipcMain.handle('oa:send-error-report', async (_event, req: ErrorReportRequest) => {
    const status = await daemonManager.getStatus().catch(() => null);
    const settings = await daemonManager.getSettings().catch(() => null);
    const baseUrl = (req.serverUrl || status?.serverUrl || settings?.serverUrl || 'https://egov-oam.pune.cdac.in').replace(/\/+$/, '');
    const payload = JSON.stringify({
      workerId: status?.workerId ?? null,
      platformOs: os.platform() === 'win32' ? 'Windows' : os.platform() === 'darwin' ? 'macOS' : 'Linux',
      osVersion: `${os.type()} ${os.release()}`,
      architecture: os.arch(),
      appVersion: app.getVersion(),
      agentVersion: status?.agentVersion ?? app.getVersion(),
      action: req.action || 'Unknown Action',
      serverUrl: baseUrl,
      friendlyMessage: redactSecrets(req.friendlyMessage || req.rawError),
      rawError: redactSecrets(req.rawError || 'Unknown error'),
      userNote: req.userNote ? redactSecrets(req.userNote) : null,
      occurredAt: req.occurredAt || new Date().toISOString(),
    });

    const allowInsecure = Boolean(req.allowSelfSignedTls || settings?.allowSelfSignedTls);
    const response = await postErrorReport(baseUrl + '/api/v1/local-agents/error-reports', payload, allowInsecure);
    if (req.id) {
      markErrorReported(req.id, response.id, response.reportedAt);
    }
    return response;
  });
}

function redactSecrets(text: string): string {
  return text.replace(/(oat_pa_|oap_|oas_|owk_|Bearer\s+)[A-Za-z0-9._-]+/gi, '$1[REDACTED]');
}

function getErrorLogPath(): string {
  return path.join(app.getPath('userData'), 'error-reports.json');
}

function readErrorLog(): LocalErrorLogEntry[] {
  try {
    const p = getErrorLogPath();
    if (!fs.existsSync(p)) return [];
    const parsed = JSON.parse(fs.readFileSync(p, 'utf8'));
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function writeErrorLog(entries: LocalErrorLogEntry[]): void {
  try {
    const p = getErrorLogPath();
    fs.mkdirSync(path.dirname(p), { recursive: true });
    fs.writeFileSync(p, JSON.stringify(entries.slice(0, 100), null, 2), 'utf8');
  } catch {
    // Non-fatal
  }
}

function appendErrorLogEntry(entry: Omit<LocalErrorLogEntry, 'id'>): LocalErrorLogEntry {
  const full: LocalErrorLogEntry = {
    id: `err-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
    action: entry.action || 'Unknown Action',
    serverUrl: entry.serverUrl || 'https://egov-oam.pune.cdac.in',
    friendlyMessage: redactSecrets(entry.friendlyMessage),
    rawError: redactSecrets(entry.rawError),
    occurredAt: entry.occurredAt || new Date().toISOString(),
  };
  const existing = readErrorLog();
  existing.unshift(full);
  writeErrorLog(existing);
  return full;
}

function markErrorReported(localId: string, reportId: string, reportedAt: string): void {
  const entries = readErrorLog();
  const updated = entries.map((e) => (e.id === localId ? { ...e, reportId, reportedAt } : e));
  writeErrorLog(updated);
}

function postErrorReport(targetUrl: string, body: string, allowInsecure: boolean): Promise<ErrorReportResponse> {
  const sendOnce = (insecure: boolean): Promise<ErrorReportResponse> =>
    new Promise((resolve, reject) => {
      const parsed = new URL(targetUrl);
      const isHttps = parsed.protocol === 'https:';
      const mod = isHttps ? https : http;
      const req = mod.request(
        {
          hostname: parsed.hostname,
          port: parsed.port || (isHttps ? 443 : 80),
          path: parsed.pathname + parsed.search,
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            'Content-Length': Buffer.byteLength(body),
          },
          timeout: 15000,
          ...(isHttps ? { rejectUnauthorized: !insecure } : {}),
        },
        (res) => {
          let raw = '';
          res.on('data', (chunk) => {
            raw += chunk;
          });
          res.on('end', () => {
            if (res.statusCode && res.statusCode >= 200 && res.statusCode < 300) {
              try {
                resolve(JSON.parse(raw) as ErrorReportResponse);
              } catch {
                resolve({ id: 'submitted', status: 'OPEN', reportedAt: new Date().toISOString() });
              }
            } else {
              reject(new Error(`Server responded with HTTP ${res.statusCode}: ${raw}`));
            }
          });
        }
      );
      req.on('error', reject);
      req.on('timeout', () => {
        req.destroy(new Error('Request timed out'));
      });
      req.write(body);
      req.end();
    });

  return sendOnce(allowInsecure).catch((err) => {
    const aggMsg =
      err && typeof err === 'object' && 'errors' in err && Array.isArray((err as { errors?: unknown[] }).errors)
        ? (err as { errors: Array<{ message?: string; code?: string }> }).errors
            .map((e) => e?.message || e?.code)
            .filter(Boolean)
            .join('; ')
        : '';
    const msg = String(err?.message || aggMsg || '').toLowerCase();
    if (!allowInsecure && (msg.includes('certificate') || msg.includes('self-signed') || msg.includes('unable to verify'))) {
      return sendOnce(true);
    }
    throw new Error(aggMsg || err?.message || 'Could not reach the OpenAutomate server to send the error report.');
  });
}

const gotSingleInstanceLock = app.requestSingleInstanceLock();
if (!gotSingleInstanceLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    if (mainWindow) {
      if (mainWindow.isMinimized()) mainWindow.restore();
      mainWindow.focus();
    }
  });

  void app.whenReady().then(async () => {
    registerIpcHandlers();
    createWindow();

    try {
      const settings = await daemonManager.getSettings();
      const status = await daemonManager.getStatus();
      if (settings.autoStartDaemon && status.paired && !status.running && status.runtimeAvailable) {
        void daemonManager.startAgent('auto').catch(() => {
          // Non-fatal on launch; user can inspect status or start manually
        });
      }
    } catch {
      // Non-fatal
    }

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) {
        createWindow();
      }
    });
  });

  app.on('window-all-closed', () => {
    if (process.platform !== 'darwin') {
      app.quit();
    }
  });
}
