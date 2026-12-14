import fs from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import crypto from 'node:crypto';

export function resolveStateDirectory(): string {
  const envDir = process.env.OPENAUTOMATE_LOCAL_AGENT_STATE_DIR;
  if (envDir && envDir.trim().length > 0) {
    return path.resolve(envDir.trim());
  }
  if (process.platform === 'win32') {
    const localAppData = process.env.LOCALAPPDATA;
    if (localAppData && localAppData.trim().length > 0) {
      return path.join(localAppData, 'OpenAutomate', 'LocalAgent');
    }
    return path.join(os.homedir(), 'AppData', 'Local', 'OpenAutomate', 'LocalAgent');
  }
  return path.join(os.homedir(), '.openautomate-local-agent');
}

export function resolveBrowsersDirectory(): string {
  const envPath = process.env.PLAYWRIGHT_BROWSERS_PATH;
  if (envPath && envPath.trim().length > 0 && envPath.trim() !== '0') {
    return path.resolve(envPath.trim());
  }
  if (process.platform === 'win32') {
    const localAppData = process.env.LOCALAPPDATA || path.join(os.homedir(), 'AppData', 'Local');
    return path.join(localAppData, 'ms-playwright');
  }
  if (process.platform === 'darwin') {
    return path.join(os.homedir(), 'Library', 'Caches', 'ms-playwright');
  }
  const xdg = process.env.XDG_CACHE_HOME;
  return path.join(xdg && xdg.trim() ? xdg.trim() : path.join(os.homedir(), '.cache'), 'ms-playwright');
}

export class LocalAgentIpcClient {
  private readonly stateDir: string;

  constructor(stateDir?: string) {
    this.stateDir = stateDir || resolveStateDirectory();
  }

  getSocketPath(): string {
    if (process.platform === 'win32') {
      const normalized = path.resolve(this.stateDir).toLowerCase();
      const hash = crypto.createHash('sha256').update(normalized, 'utf8').digest('hex').slice(0, 12);
      return `\\\\.\\pipe\\openautomate-local-agent-${hash}`;
    }
    return path.join(this.stateDir, 'agent.sock');
  }

  getTokenPath(): string {
    return path.join(this.stateDir, 'ipc.token');
  }

  async isReachable(): Promise<boolean> {
    try {
      await this.call('ping', {}, 1500);
      return true;
    } catch {
      return false;
    }
  }

  async call<T = unknown>(
    method: string,
    params: Record<string, unknown> = {},
    timeoutMs = 5000
  ): Promise<T> {
    const socketPath = this.getSocketPath();
    const tokenPath = this.getTokenPath();

    if (!fs.existsSync(tokenPath) || fs.lstatSync(tokenPath).isSymbolicLink()) {
      throw new Error('Local Agent daemon IPC is unavailable (daemon is stopped)');
    }
    if (process.platform !== 'win32') {
      if (!fs.existsSync(socketPath) || fs.lstatSync(socketPath).isSymbolicLink()) {
        throw new Error('Local Agent daemon IPC is unavailable (daemon is stopped)');
      }
    }

    const authToken = fs.readFileSync(tokenPath, 'utf8').trim();
    if (!authToken) {
      throw new Error('Local Agent IPC authentication token is empty');
    }

    const requestId = crypto.randomUUID();
    const payload = JSON.stringify({
      id: requestId,
      authToken,
      method,
      params,
    });

    return new Promise<T>((resolve, reject) => {
      const socket = net.createConnection({ path: socketPath });
      let buffer = '';
      let settled = false;

      const finish = (err: Error | null, value?: T) => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        socket.destroy();
        if (err) {
          reject(err);
        } else {
          resolve(value as T);
        }
      };

      const timer = setTimeout(() => {
        finish(new Error(`IPC request '${method}' timed out after ${timeoutMs}ms`));
      }, timeoutMs);

      socket.on('connect', () => {
        socket.write(`${payload}\n`, 'utf8');
      });

      socket.on('data', (chunk: Buffer) => {
        buffer += chunk.toString('utf8');
        const newlineIdx = buffer.indexOf('\n');
        if (newlineIdx === -1) return;
        const line = buffer.slice(0, newlineIdx).trim();
        try {
          const parsed = JSON.parse(line) as { ok?: boolean; data?: T; error?: string };
          if (parsed.ok) {
            finish(null, parsed.data);
          } else {
            finish(new Error(parsed.error || `IPC method '${method}' failed`));
          }
        } catch (err) {
          finish(err instanceof Error ? err : new Error('Invalid JSON response from Local Agent daemon'));
        }
      });

      socket.on('error', (err: Error) => {
        finish(new Error(`IPC connection failed: ${err.message}`));
      });
    });
  }
}
