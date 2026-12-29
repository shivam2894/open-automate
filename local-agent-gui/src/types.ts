export type BrowserEngineName = 'CHROMIUM' | 'FIREFOX' | 'WEBKIT';
export type BrowserStatusValue = 'INSTALLED' | 'MISSING' | 'PROVISIONING' | 'FAILED';

export type ConnectionState =
  | 'STOPPED'
  | 'UNPAIRED'
  | 'STANDBY'
  | 'CONNECTING'
  | 'ONLINE'
  | 'OFFLINE_RETRYING'
  | 'AUTH_INVALID';

export interface RecentErrorEntry {
  timestamp: string;
  source: string;
  message: string;
}

export interface AgentStatusSnapshot {
  running: boolean;
  daemonLoopRunning: boolean;
  ipcAvailable: boolean;
  runtimeAvailable: boolean;
  runtimeDescription: string;
  agentVersion: string;
  protocolVersion: string;
  os: string;
  arch: string;
  javaVersion: string;
  paired: boolean;
  workerId: string | null;
  incarnationId: string | null;
  agentName: string;
  serverUrl: string;
  connectionState: ConnectionState;
  lastHeartbeatAt: string | null;
  lastHeartbeatError: string | null;
  activeAssignments: number;
  maxConcurrency: number;
  credentialStoreType: string;
  credentialPresent: boolean;
  installedBrowsers: BrowserEngineName[];
  browserStatuses: Record<BrowserEngineName, BrowserStatusValue>;
  browserProvisioningState: 'IDLE' | 'PROVISIONING' | 'SUCCEEDED' | 'FAILED';
  browserProvisioningTarget: string | null;
  browserProvisioningError: string | null;
  personalAgentAvailable: boolean;
  stateDir: string;
  browsersDir: string;
  recentErrors: RecentErrorEntry[];
  anotherInstanceLockHeld?: boolean;
}

export interface AgentDiagnosticsReport extends AgentStatusSnapshot {
  stateDirHealthy: boolean;
  stateDirWritable: boolean;
  anotherInstanceLockHeld: boolean;
  suggestions: string[];
  exportedAt?: string;
  redacted?: boolean;
}

export interface AgentSettings {
  serverUrl: string;
  agentName: string;
  startAtLogin: boolean;
  autoStartDaemon: boolean;
  theme: 'dark' | 'light' | 'system';
  diagnosticLogging: 'INFO' | 'DEBUG' | 'WARN';
  allowSelfSignedTls?: boolean;
  customCaCertPath?: string;
}

export interface PairRequest {
  serverUrl: string;
  pairingToken: string;
  agentName?: string;
  allowSelfSignedTls?: boolean;
}

export interface ErrorReportRequest {
  id?: string;
  serverUrl: string;
  action: string;
  friendlyMessage: string;
  rawError: string;
  userNote?: string;
  occurredAt: string;
  allowSelfSignedTls?: boolean;
}

export interface ErrorReportResponse {
  id: string;
  status: string;
  reportedAt: string;
}

export interface LocalErrorLogEntry {
  id: string;
  action: string;
  serverUrl: string;
  friendlyMessage: string;
  rawError: string;
  occurredAt: string;
  reportedAt?: string;
  reportId?: string;
}

export interface OpenAutomateDesktopBridge {
  getStatus: () => Promise<AgentStatusSnapshot>;
  startAgent: () => Promise<AgentStatusSnapshot>;
  stopAgent: () => Promise<AgentStatusSnapshot>;
  restartAgent: () => Promise<AgentStatusSnapshot>;
  pair: (req: PairRequest) => Promise<AgentStatusSnapshot>;
  unpair: () => Promise<AgentStatusSnapshot>;
  installBrowsers: (browsers: string[]) => Promise<{ started: boolean; target: string }>;
  getSettings: () => Promise<AgentSettings>;
  updateSettings: (settings: Partial<AgentSettings>) => Promise<AgentSettings>;
  getDiagnostics: () => Promise<AgentDiagnosticsReport>;
  exportDiagnostics: () => Promise<{ savedPath: string | null; redacted: boolean }>;
  openExternalUrl: (url: string) => Promise<boolean>;
  logError?: (entry: Omit<LocalErrorLogEntry, 'id'>) => Promise<LocalErrorLogEntry>;
  getErrorLog?: () => Promise<LocalErrorLogEntry[]>;
  sendErrorReport?: (req: ErrorReportRequest) => Promise<ErrorReportResponse>;
}

declare global {
  interface Window {
    openAutomateDesktop?: OpenAutomateDesktopBridge;
  }
}
