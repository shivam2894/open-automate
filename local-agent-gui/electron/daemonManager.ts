import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { LocalAgentIpcClient, resolveBrowsersDirectory, resolveStateDirectory } from './ipcClient';
import type {
  AgentDiagnosticsReport,
  AgentSettings,
  AgentStatusSnapshot,
  BrowserEngineName,
  BrowserStatusValue,
  PairRequest,
} from '../src/types';

export interface DaemonCommandSpec {
  command: string;
  baseArgs: string[];
  description: string;
}

const DEFAULT_SETTINGS: AgentSettings = {
  serverUrl: 'https://egov-oam.pune.cdac.in',
  agentName: '',
  startAtLogin: false,
  autoStartDaemon: true,
  theme: 'dark',
  diagnosticLogging: 'INFO',
};

export class DaemonManager {
  private readonly stateDir: string;
  private readonly browsersDir: string;
  private readonly ipc: LocalAgentIpcClient;
  private readonly resourcesPath: string;
  private readonly appRoot: string;
  private operationInFlight: string | null = null;

  constructor(options?: {
    stateDir?: string;
    browsersDir?: string;
    resourcesPath?: string;
    appRoot?: string;
  }) {
    this.stateDir = options?.stateDir || resolveStateDirectory();
    this.browsersDir = options?.browsersDir || resolveBrowsersDirectory();
    this.ipc = new LocalAgentIpcClient(this.stateDir);
    this.resourcesPath = options?.resourcesPath || (process as NodeJS.Process & { resourcesPath?: string }).resourcesPath || '';
    this.appRoot = options?.appRoot || path.resolve(__dirname, '..', '..');
  }

  locateDaemonRuntime(): DaemonCommandSpec | null {
    const envBin = process.env.OPENAUTOMATE_LOCAL_AGENT_BIN;
    if (envBin && fs.existsSync(envBin)) {
      return {
        command: envBin,
        baseArgs: [],
        description: `Configured binary (${envBin})`,
      };
    }

    const candidates: Array<{ file: string; desc: string }> = [];
    if (process.platform === 'darwin') {
      if (this.resourcesPath) {
        candidates.push({
          file: path.join(this.resourcesPath, 'daemon', 'OpenAutomate Local Agent.app', 'Contents', 'MacOS', 'OpenAutomate Local Agent'),
          desc: 'Bundled macOS Local Agent runtime (JDK 21)',
        });
      }
      candidates.push({
        file: '/Applications/OpenAutomate Local Agent.app/Contents/MacOS/OpenAutomate Local Agent',
        desc: 'Installed macOS Local Agent runtime (JDK 21)',
      });
    } else if (process.platform === 'win32') {
      if (this.resourcesPath) {
        candidates.push({
          file: path.join(this.resourcesPath, 'daemon', 'OpenAutomate Local Agent.exe'),
          desc: 'Bundled Windows Local Agent runtime (JDK 21)',
        });
      }
      const localAppData = process.env.LOCALAPPDATA || path.join(os.homedir(), 'AppData', 'Local');
      candidates.push({
        file: path.join(localAppData, 'OpenAutomate Local Agent', 'OpenAutomate Local Agent.exe'),
        desc: 'Installed Windows Local Agent runtime (JDK 21)',
      });
    } else {
      if (this.resourcesPath) {
        candidates.push({
          file: path.join(this.resourcesPath, 'daemon', 'bin', 'openautomate-local-agent'),
          desc: 'Bundled Linux Local Agent runtime (JDK 21)',
        });
      }
      candidates.push({
        file: '/opt/openautomate-local-agent/bin/openautomate-local-agent',
        desc: 'Installed Linux Local Agent runtime (JDK 21)',
      });
    }

    for (const cand of candidates) {
      if (fs.existsSync(cand.file)) {
        return { command: cand.file, baseArgs: [], description: cand.desc };
      }
    }

    // Development fallback: built JAR in ../local-agent/target/
    const devJar = path.resolve(this.appRoot, '..', 'local-agent', 'target', 'openautomate-local-agent.jar');
    if (fs.existsSync(devJar)) {
      return {
        command: process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', 'java') : 'java',
        baseArgs: ['-jar', devJar],
        description: `Development JAR (${devJar})`,
      };
    }

    return null;
  }

  readSettingsOffline(): AgentSettings {
    const file = path.join(this.stateDir, 'agent-settings.json');
    if (!fs.existsSync(file)) {
      return { ...DEFAULT_SETTINGS };
    }
    try {
      const raw = JSON.parse(fs.readFileSync(file, 'utf8')) as Partial<AgentSettings>;
      return { ...DEFAULT_SETTINGS, ...raw };
    } catch {
      return { ...DEFAULT_SETTINGS };
    }
  }

  writeSettingsOffline(partial: Partial<AgentSettings>): AgentSettings {
    const current = this.readSettingsOffline();
    const next: AgentSettings = {
      ...current,
      ...partial,
      serverUrl: (partial.serverUrl ?? current.serverUrl).trim() || DEFAULT_SETTINGS.serverUrl,
      agentName: (partial.agentName ?? current.agentName).trim(),
    };
    if (!/^https?:\/\/.+/i.test(next.serverUrl)) {
      throw new Error('Control Plane URL must start with http:// or https://');
    }
    if (next.agentName.length > 80) {
      throw new Error('Computer display name must be 80 characters or fewer');
    }
    fs.mkdirSync(this.stateDir, { recursive: true });
    fs.writeFileSync(path.join(this.stateDir, 'agent-settings.json'), JSON.stringify(next, null, 2), 'utf8');
    return next;
  }

  private readIdentityOffline(): { workerId: string; serverUrl?: string; agentName?: string; credentialProviderType?: string } | null {
    const file = path.join(this.stateDir, 'agent-identity.json');
    if (!fs.existsSync(file)) {
      return null;
    }
    try {
      const parsed = JSON.parse(fs.readFileSync(file, 'utf8')) as {
        workerId?: string;
        serverUrl?: string;
        agentName?: string;
        credentialProviderType?: string;
      };
      return parsed?.workerId ? (parsed as { workerId: string; serverUrl?: string; agentName?: string; credentialProviderType?: string }) : null;
    } catch {
      return null;
    }
  }

  private detectBrowsersOffline(): BrowserEngineName[] {
    if (!fs.existsSync(this.browsersDir)) {
      return [];
    }
    const entries = fs.readdirSync(this.browsersDir, { withFileTypes: true });
    const detected: BrowserEngineName[] = [];
    const prefixes: Array<[BrowserEngineName, string]> = [
      ['CHROMIUM', 'chromium-'],
      ['FIREFOX', 'firefox-'],
      ['WEBKIT', 'webkit-'],
    ];
    for (const [engine, prefix] of prefixes) {
      if (entries.some((e) => e.isDirectory() && e.name.startsWith(prefix))) {
        detected.push(engine);
      }
    }
    return detected;
  }

  getOfflineSnapshot(): AgentStatusSnapshot {
    const runtime = this.locateDaemonRuntime();
    const identity = this.readIdentityOffline();
    const settings = this.readSettingsOffline();
    const installed = this.detectBrowsersOffline();
    const browserStatuses: Record<BrowserEngineName, BrowserStatusValue> = {
      CHROMIUM: installed.includes('CHROMIUM') ? 'INSTALLED' : 'MISSING',
      FIREFOX: installed.includes('FIREFOX') ? 'INSTALLED' : 'MISSING',
      WEBKIT: installed.includes('WEBKIT') ? 'INSTALLED' : 'MISSING',
    };

    return {
      running: false,
      daemonLoopRunning: false,
      ipcAvailable: false,
      runtimeAvailable: runtime !== null,
      runtimeDescription: runtime ? runtime.description : 'Local Agent runtime binary not found',
      agentVersion: '1.0.0',
      protocolVersion: '1.0',
      os: `${os.type()} (${os.platform()})`,
      arch: os.arch(),
      javaVersion: 'Bundled JDK 21',
      paired: identity !== null,
      workerId: identity?.workerId ?? null,
      incarnationId: null,
      agentName: identity?.agentName || settings.agentName || os.hostname(),
      serverUrl: identity?.serverUrl || settings.serverUrl,
      connectionState: 'STOPPED',
      lastHeartbeatAt: null,
      lastHeartbeatError: null,
      activeAssignments: 0,
      maxConcurrency: 1,
      credentialStoreType: identity?.credentialProviderType || 'AUTO',
      credentialPresent: false,
      installedBrowsers: installed,
      browserStatuses,
      browserProvisioningState: 'IDLE',
      browserProvisioningTarget: null,
      browserProvisioningError: null,
      personalAgentAvailable: false,
      stateDir: this.stateDir,
      browsersDir: this.browsersDir,
      recentErrors: [],
    };
  }

  async getStatus(): Promise<AgentStatusSnapshot> {
    const runtime = this.locateDaemonRuntime();
    try {
      const live = await this.ipc.call<Omit<AgentStatusSnapshot, 'ipcAvailable' | 'runtimeAvailable' | 'runtimeDescription'>>(
        'getStatus',
        {},
        3000
      );
      return {
        ...live,
        ipcAvailable: true,
        runtimeAvailable: runtime !== null,
        runtimeDescription: runtime ? runtime.description : 'External Local Agent daemon',
      };
    } catch {
      return this.getOfflineSnapshot();
    }
  }

  private assertNotBusy(operation: string) {
    if (this.operationInFlight) {
      throw new Error(`Another operation (${this.operationInFlight}) is already in progress.`);
    }
    this.operationInFlight = operation;
  }

  private clearBusy() {
    this.operationInFlight = null;
  }

  async startAgent(mode: 'auto' | 'standby' = 'auto'): Promise<AgentStatusSnapshot> {
    this.assertNotBusy('starting agent');
    try {
      if (await this.ipc.isReachable()) {
        const status = await this.getStatus();
        if (mode === 'auto' && status.paired && !status.daemonLoopRunning) {
          await this.ipc.call('startDaemon', {}, 15_000);
          return await this.getStatus();
        }
        return status;
      }
      const runtime = this.locateDaemonRuntime();
      if (!runtime) {
        throw new Error('Local Agent runtime was not found. Reinstall OpenAutomate Local Agent or check daemon path.');
      }

      const identity = this.readIdentityOffline();
      const subcommand = mode === 'standby' || !identity ? 'standby' : 'start';
      const settings = this.readSettingsOffline();

      fs.mkdirSync(this.stateDir, { recursive: true });
      const logPath = path.join(this.stateDir, 'agent-daemon.log');
      const logFd = fs.openSync(logPath, 'a');

      const args = [
        ...runtime.baseArgs,
        subcommand,
        `--openautomate.local-agent.state-directory=${this.stateDir}`,
        `--openautomate.local-agent.server-url=${settings.serverUrl}`,
      ];
      if (settings.agentName) {
        args.push(`--openautomate.local-agent.agent-name=${settings.agentName}`);
      }

      const child = spawn(runtime.command, args, {
        detached: true,
        stdio: ['ignore', logFd, logFd],
        windowsHide: true,
      });
      fs.closeSync(logFd);

      let earlyExitCode: number | null = null;
      child.once('exit', (code) => {
        earlyExitCode = code ?? 1;
      });
      child.unref();

      const deadline = Date.now() + 20_000;
      while (Date.now() < deadline) {
        if (earlyExitCode !== null) {
          throw new Error(`Local Agent daemon exited unexpectedly (exit code ${earlyExitCode}). Check Diagnostics or ${logPath}.`);
        }
        if (await this.ipc.isReachable()) {
          return await this.getStatus();
        }
        await new Promise((r) => setTimeout(r, 350));
      }

      throw new Error('Timed out waiting for Local Agent daemon IPC socket to become ready.');
    } finally {
      this.clearBusy();
    }
  }

  async stopAgent(): Promise<AgentStatusSnapshot> {
    this.assertNotBusy('stopping agent');
    try {
      if (!(await this.ipc.isReachable())) {
        return this.getOfflineSnapshot();
      }
      await this.ipc.call('stopDaemon', {}, 4000);
      const deadline = Date.now() + 10_000;
      while (Date.now() < deadline) {
        if (!(await this.ipc.isReachable())) {
          return this.getOfflineSnapshot();
        }
        await new Promise((r) => setTimeout(r, 250));
      }
      throw new Error('Daemon did not stop within timeout.');
    } finally {
      this.clearBusy();
    }
  }

  async restartAgent(): Promise<AgentStatusSnapshot> {
    await this.stopAgent();
    return this.startAgent('auto');
  }

  async pair(req: PairRequest): Promise<AgentStatusSnapshot> {
    if (!req.pairingToken || !req.pairingToken.trim()) {
      throw new Error('Pairing token is required.');
    }
    if (!req.serverUrl || !/^https?:\/\/.+/i.test(req.serverUrl.trim())) {
      throw new Error('Server URL must start with http:// or https://');
    }

    if (!(await this.ipc.isReachable())) {
      this.writeSettingsOffline({
        serverUrl: req.serverUrl.trim(),
        ...(req.agentName ? { agentName: req.agentName.trim() } : {}),
        ...(typeof req.allowSelfSignedTls === 'boolean' ? { allowSelfSignedTls: req.allowSelfSignedTls } : {}),
      });
      await this.startAgent('standby');
    }

    this.assertNotBusy('pairing');
    try {
      const live = await this.ipc.call<Omit<AgentStatusSnapshot, 'ipcAvailable' | 'runtimeAvailable' | 'runtimeDescription'>>(
        'pair',
        {
          serverUrl: req.serverUrl.trim(),
          pairingToken: req.pairingToken.trim(),
          ...(req.agentName ? { agentName: req.agentName.trim() } : {}),
          ...(typeof req.allowSelfSignedTls === 'boolean' ? { allowSelfSignedTls: req.allowSelfSignedTls } : {}),
        },
        20_000
      );
      const runtime = this.locateDaemonRuntime();
      return {
        ...live,
        ipcAvailable: true,
        runtimeAvailable: runtime !== null,
        runtimeDescription: runtime ? runtime.description : 'External Local Agent daemon',
      };
    } finally {
      this.clearBusy();
    }
  }

  async unpair(): Promise<AgentStatusSnapshot> {
    if (await this.ipc.isReachable()) {
      await this.ipc.call('unpair', {}, 8000);
      return this.getStatus();
    }
    const idFile = path.join(this.stateDir, 'agent-identity.json');
    if (fs.existsSync(idFile)) {
      fs.unlinkSync(idFile);
    }
    return this.getOfflineSnapshot();
  }

  async installBrowsers(browsers: string[]): Promise<{ started: boolean; target: string }> {
    if (!(await this.ipc.isReachable())) {
      await this.startAgent('standby');
    }
    return this.ipc.call<{ started: boolean; target: string }>('installBrowsers', { browsers }, 5000);
  }

  async getSettings(): Promise<AgentSettings> {
    if (await this.ipc.isReachable()) {
      return this.ipc.call<AgentSettings>('getSettings', {}, 3000);
    }
    return this.readSettingsOffline();
  }

  async updateSettings(settings: Partial<AgentSettings>): Promise<AgentSettings> {
    if (await this.ipc.isReachable()) {
      return this.ipc.call<AgentSettings>('updateSettings', settings as Record<string, unknown>, 4000);
    }
    return this.writeSettingsOffline(settings);
  }

  async getDiagnostics(): Promise<AgentDiagnosticsReport> {
    if (await this.ipc.isReachable()) {
      const live = await this.ipc.call<AgentDiagnosticsReport>('getDiagnostics', {}, 4000);
      const runtime = this.locateDaemonRuntime();
      return {
        ...live,
        ipcAvailable: true,
        runtimeAvailable: runtime !== null,
        runtimeDescription: runtime ? runtime.description : 'External Local Agent daemon',
      };
    }
    const offline = this.getOfflineSnapshot();
    const stateExists = fs.existsSync(this.stateDir);
    const suggestions: string[] = ['Local Agent daemon is currently stopped. Click Start Agent to bring it online.'];
    if (!offline.paired) {
      suggestions.push('Connect this computer in Connect / Pair Computer using a one-time pairing token.');
    }
    if (offline.installedBrowsers.length === 0) {
      suggestions.push('Install at least Chromium in Browser Management.');
    }
    return {
      ...offline,
      stateDirHealthy: stateExists,
      stateDirWritable: stateExists,
      anotherInstanceLockHeld: false,
      suggestions,
    };
  }

  async exportDiagnosticsToJson(): Promise<string> {
    const diag = (await this.ipc.isReachable())
      ? await this.ipc.call<AgentDiagnosticsReport>('exportDiagnostics', {}, 4000)
      : { ...(await this.getDiagnostics()), exportedAt: new Date().toISOString(), redacted: true };
    return JSON.stringify(diag, null, 2);
  }
}
