import fs from 'node:fs';
import path from 'node:path';
import { app, BrowserWindow, dialog, ipcMain, shell } from 'electron';
import { DaemonManager } from './daemonManager';
import type { AgentSettings, PairRequest } from '../src/types';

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
