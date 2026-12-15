import { contextBridge, ipcRenderer } from 'electron';
import type {
  OpenAutomateDesktopBridge,
  PairRequest,
  AgentSettings,
  ErrorReportRequest,
  LocalErrorLogEntry,
} from '../src/types';

const bridge: OpenAutomateDesktopBridge = {
  getStatus: () => ipcRenderer.invoke('oa:get-status'),
  startAgent: () => ipcRenderer.invoke('oa:start-agent'),
  stopAgent: () => ipcRenderer.invoke('oa:stop-agent'),
  restartAgent: () => ipcRenderer.invoke('oa:restart-agent'),
  pair: (req: PairRequest) => ipcRenderer.invoke('oa:pair', req),
  unpair: () => ipcRenderer.invoke('oa:unpair'),
  installBrowsers: (browsers: string[]) => ipcRenderer.invoke('oa:install-browsers', browsers),
  getSettings: () => ipcRenderer.invoke('oa:get-settings'),
  updateSettings: (settings: Partial<AgentSettings>) => ipcRenderer.invoke('oa:update-settings', settings),
  getDiagnostics: () => ipcRenderer.invoke('oa:get-diagnostics'),
  exportDiagnostics: () => ipcRenderer.invoke('oa:export-diagnostics'),
  openExternalUrl: (url: string) => ipcRenderer.invoke('oa:open-external-url', url),
  logError: (entry: Omit<LocalErrorLogEntry, 'id'>) => ipcRenderer.invoke('oa:log-error', entry),
  getErrorLog: () => ipcRenderer.invoke('oa:get-error-log'),
  sendErrorReport: (req: ErrorReportRequest) => ipcRenderer.invoke('oa:send-error-report', req),
};

contextBridge.exposeInMainWorld('openAutomateDesktop', bridge);
