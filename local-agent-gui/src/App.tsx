import React, { useCallback, useEffect, useState } from 'react';
import {
  Activity,
  Link2,
  Sliders,
  Globe,
  Settings,
  Stethoscope,
  Info,
  Laptop,
  Sun,
  Moon,
} from 'lucide-react';
import type {
  AgentDiagnosticsReport,
  AgentSettings,
  AgentStatusSnapshot,
  ErrorReportRequest,
  ErrorReportResponse,
  LocalErrorLogEntry,
  OpenAutomateDesktopBridge,
  PairRequest,
} from './types';
import { formatUserFriendlyError } from './utils/errorReporting';
import { OverviewScreen } from './components/OverviewScreen';
import { PairScreen } from './components/PairScreen';
import { ControlsScreen } from './components/ControlsScreen';
import { BrowsersScreen } from './components/BrowsersScreen';
import { SettingsScreen } from './components/SettingsScreen';
import { DiagnosticsScreen } from './components/DiagnosticsScreen';
import { AboutScreen } from './components/AboutScreen';

export type NavTab = 'overview' | 'pair' | 'controls' | 'browsers' | 'settings' | 'diagnostics' | 'about';

const FALLBACK_STATUS: AgentStatusSnapshot = {
  running: false,
  daemonLoopRunning: false,
  ipcAvailable: false,
  runtimeAvailable: false,
  runtimeDescription: 'Desktop IPC bridge not connected',
  agentVersion: '1.0.0',
  protocolVersion: '1.0',
  os: 'Unknown',
  arch: 'unknown',
  javaVersion: 'Bundled JDK 21',
  paired: false,
  workerId: null,
  incarnationId: null,
  agentName: 'Local Computer',
  serverUrl: 'https://egov-oam.pune.cdac.in',
  connectionState: 'STOPPED',
  lastHeartbeatAt: null,
  lastHeartbeatError: null,
  activeAssignments: 0,
  maxConcurrency: 1,
  credentialStoreType: 'AUTO',
  credentialPresent: false,
  installedBrowsers: [],
  browserStatuses: { CHROMIUM: 'MISSING', FIREFOX: 'MISSING', WEBKIT: 'MISSING' },
  browserProvisioningState: 'IDLE',
  browserProvisioningTarget: null,
  browserProvisioningError: null,
  personalAgentAvailable: false,
  stateDir: '',
  browsersDir: '',
  recentErrors: [],
};

const DEFAULT_SETTINGS: AgentSettings = {
  serverUrl: 'https://egov-oam.pune.cdac.in',
  agentName: '',
  startAtLogin: false,
  autoStartDaemon: true,
  theme: 'dark',
  diagnosticLogging: 'INFO',
};

interface AppProps {
  bridge?: OpenAutomateDesktopBridge;
}

export const App: React.FC<AppProps> = ({ bridge }) => {
  const api = bridge ?? window.openAutomateDesktop;
  const [activeTab, setActiveTab] = useState<NavTab>('overview');
  const [status, setStatus] = useState<AgentStatusSnapshot>(FALLBACK_STATUS);
  const [settings, setSettings] = useState<AgentSettings>(DEFAULT_SETTINGS);
  const [diagnostics, setDiagnostics] = useState<AgentDiagnosticsReport | null>(null);
  const [errorLog, setErrorLog] = useState<LocalErrorLogEntry[]>([]);
  const [busyAction, setBusyAction] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const applyTheme = useCallback((theme: AgentSettings['theme']) => {
    const resolved =
      theme === 'system'
        ? window.matchMedia?.('(prefers-color-scheme: light)').matches
          ? 'light'
          : 'dark'
        : theme;
    document.documentElement.setAttribute('data-theme', resolved);
  }, []);

  const refreshStatus = useCallback(async () => {
    if (!api) return;
    try {
      const next = await api.getStatus();
      setStatus(next);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Unable to read Local Agent status');
    }
  }, [api]);

  const refreshDiagnostics = useCallback(async () => {
    if (!api) return;
    try {
      const diag = await api.getDiagnostics();
      setDiagnostics(diag);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : 'Unable to load diagnostics');
    }
  }, [api]);

  useEffect(() => {
    if (!api) return;
    void refreshStatus();
    void api.getSettings().then((s) => {
      setSettings(s);
      applyTheme(s.theme);
    }).catch(() => {});

    const timer = window.setInterval(() => {
      void refreshStatus();
    }, 3000);
    return () => window.clearInterval(timer);
  }, [api, refreshStatus, applyTheme]);

  useEffect(() => {
    if (activeTab === 'diagnostics') {
      void refreshDiagnostics();
    }
  }, [activeTab, refreshDiagnostics]);

  const handleLogError = useCallback(
    async (entry: Omit<LocalErrorLogEntry, 'id'>): Promise<LocalErrorLogEntry> => {
      if (api?.logError) {
        const saved = await api.logError(entry);
        setErrorLog((prev) => [saved, ...prev].slice(0, 100));
        return saved;
      }
      const fallback: LocalErrorLogEntry = {
        ...entry,
        id: `err-${Date.now()}`,
      };
      setErrorLog((prev) => [fallback, ...prev].slice(0, 100));
      return fallback;
    },
    [api]
  );

  const handleSendErrorReport = useCallback(
    async (req: ErrorReportRequest): Promise<ErrorReportResponse> => {
      if (!api?.sendErrorReport) {
        throw new Error('Error reporting is not available in this environment.');
      }
      const res = await api.sendErrorReport(req);
      if (req.id) {
        setErrorLog((prev) =>
          prev.map((e) => (e.id === req.id ? { ...e, reportId: res.id, reportedAt: res.reportedAt } : e))
        );
      }
      return res;
    },
    [api]
  );

  const refreshErrorLog = useCallback(async () => {
    if (!api?.getErrorLog) return;
    try {
      const list = await api.getErrorLog();
      setErrorLog(list);
    } catch {
      // Non-fatal
    }
  }, [api]);

  const runAction = async (key: string, fn: () => Promise<void>) => {
    if (busyAction !== null) return;
    setActionError(null);
    setBusyAction(key);
    try {
      await fn();
    } catch (err) {
      const formatted = formatUserFriendlyError(err, key);
      setActionError(formatted.friendlyMessage);
      void handleLogError({
        action: key,
        serverUrl: status.serverUrl || settings.serverUrl || 'https://egov-oam.pune.cdac.in',
        friendlyMessage: formatted.friendlyMessage,
        rawError: formatted.rawError,
        occurredAt: new Date().toISOString(),
      });
    } finally {
      setBusyAction(null);
    }
  };

  const handleStart = () =>
    void runAction('start', async () => {
      if (!api) return;
      const next = await api.startAgent();
      setStatus(next);
    });

  const handleStop = () =>
    void runAction('stop', async () => {
      if (!api) return;
      const next = await api.stopAgent();
      setStatus(next);
    });

  const handleRestart = () =>
    void runAction('restart', async () => {
      if (!api) return;
      const next = await api.restartAgent();
      setStatus(next);
    });

  const handleRefresh = () =>
    void runAction('refresh', async () => {
      await refreshStatus();
    });

  const handlePair = async (req: PairRequest) => {
    if (!api) throw new Error('Desktop bridge unavailable');
    if (busyAction !== null) return;
    setActionError(null);
    setBusyAction('pair');
    try {
      const next = await api.pair(req);
      setStatus(next);
    } finally {
      setBusyAction(null);
    }
  };

  const handleUnpair = async () => {
    if (!api) throw new Error('Desktop bridge unavailable');
    if (busyAction !== null) return;
    setActionError(null);
    setBusyAction('unpair');
    try {
      const next = await api.unpair();
      setStatus(next);
    } finally {
      setBusyAction(null);
    }
  };

  const handleInstallBrowsers = (browsers: string[]) =>
    void runAction('browsers', async () => {
      if (!api) return;
      await api.installBrowsers(browsers);
      await refreshStatus();
    });

  const handleSaveSettings = async (partial: Partial<AgentSettings>) => {
    if (!api) throw new Error('Desktop bridge unavailable');
    const saved = await api.updateSettings(partial);
    setSettings(saved);
    applyTheme(saved.theme);
    await refreshStatus();
    return saved;
  };

  const toggleQuickTheme = () => {
    const nextTheme = settings.theme === 'light' ? 'dark' : 'light';
    void handleSaveSettings({ theme: nextTheme }).catch(() => {
      setSettings((prev) => ({ ...prev, theme: nextTheme }));
      applyTheme(nextTheme);
    });
  };

  const navItems: Array<{ id: NavTab; label: string; icon: React.ComponentType<{ className?: string }> }> = [
    { id: 'overview', label: 'Overview', icon: Activity },
    { id: 'pair', label: 'Connect / Pair', icon: Link2 },
    { id: 'controls', label: 'Agent Controls', icon: Sliders },
    { id: 'browsers', label: 'Browsers', icon: Globe },
    { id: 'settings', label: 'Settings', icon: Settings },
    { id: 'diagnostics', label: 'Diagnostics', icon: Stethoscope },
    { id: 'about', label: 'About', icon: Info },
  ];

  return (
    <div className="min-h-screen flex bg-background text-foreground">
      {/* Sidebar */}
      <aside className="w-60 shrink-0 bg-surface border-r border-border flex flex-col justify-between p-4">
        <div className="space-y-6">
          <div className="flex items-center gap-2.5 px-2">
            <div className="p-1.5 rounded-xl bg-primary/10 border border-primary/25 shrink-0">
              <img
                src="./openautomate-logo.png"
                alt="OpenAutomate"
                className="w-6 h-6 rounded-lg object-contain"
              />
            </div>
            <div className="min-w-0">
              <div className="text-xs font-semibold text-foreground truncate">OpenAutomate</div>
              <div className="text-[11px] text-muted-foreground truncate">Local Agent</div>
            </div>
          </div>

          <nav aria-label="Primary navigation" className="space-y-1">
            {navItems.map((item) => {
              const Icon = item.icon;
              const active = activeTab === item.id;
              return (
                <button
                  key={item.id}
                  type="button"
                  aria-current={active ? 'page' : undefined}
                  onClick={() => setActiveTab(item.id)}
                  className={`w-full flex items-center gap-2.5 px-3 py-2 rounded-xl text-xs font-medium transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-ring ${
                    active
                      ? 'bg-primary/15 text-primary border border-primary/30'
                      : 'text-muted-foreground hover:text-foreground hover:bg-surface-raised border border-transparent'
                  }`}
                >
                  <Icon className="w-4 h-4 shrink-0" />
                  <span>{item.label}</span>
                </button>
              );
            })}
          </nav>
        </div>

        <div className="pt-4 border-t border-border flex items-center justify-between px-2">
          <span className="text-[11px] font-mono text-muted-foreground">v{status.agentVersion}</span>
          <button
            type="button"
            onClick={toggleQuickTheme}
            aria-label="Toggle color theme"
            className="p-1.5 rounded-lg text-muted-foreground hover:text-foreground hover:bg-surface-raised transition-colors"
          >
            {settings.theme === 'light' ? <Moon className="w-3.5 h-3.5" /> : <Sun className="w-3.5 h-3.5" />}
          </button>
        </div>
      </aside>

      {/* Main Content */}
      <main className="flex-1 p-6 md:p-8 overflow-y-auto">
        {activeTab === 'overview' && (
          <OverviewScreen
            status={status}
            busyAction={busyAction}
            onStartAgent={handleStart}
            onNavigate={setActiveTab}
          />
        )}
        {activeTab === 'pair' && (
          <PairScreen
            status={status}
            busyAction={busyAction}
            onPair={handlePair}
            onUnpair={handleUnpair}
            onLogError={handleLogError}
            onSendErrorReport={handleSendErrorReport}
          />
        )}
        {activeTab === 'controls' && (
          <ControlsScreen
            status={status}
            busyAction={busyAction}
            actionError={actionError}
            onStart={handleStart}
            onStop={handleStop}
            onRestart={handleRestart}
            onRefresh={handleRefresh}
          />
        )}
        {activeTab === 'browsers' && (
          <BrowsersScreen
            status={status}
            busyAction={busyAction}
            actionError={actionError}
            onInstallBrowsers={handleInstallBrowsers}
          />
        )}
        {activeTab === 'settings' && (
          <SettingsScreen settings={settings} onSave={handleSaveSettings} />
        )}
        {activeTab === 'diagnostics' && (
          <DiagnosticsScreen
            diagnostics={diagnostics}
            errorLog={errorLog}
            serverUrl={status.serverUrl || settings.serverUrl || 'https://egov-oam.pune.cdac.in'}
            onRefresh={async () => {
              await refreshDiagnostics();
              await refreshErrorLog();
            }}
            onExport={() => (api ? api.exportDiagnostics() : Promise.resolve({ savedPath: null, redacted: true }))}
            onSendErrorReport={handleSendErrorReport}
          />
        )}
        {activeTab === 'about' && (
          <AboutScreen
            status={status}
            onOpenExternalUrl={(url) => {
              if (api) void api.openExternalUrl(url);
            }}
          />
        )}
      </main>
    </div>
  );
};
