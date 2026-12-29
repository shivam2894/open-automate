import { authFetch, handleResponse } from './client';
import { LocalAgentSummary, PairingTokenResponse } from '../types';

const BASE_LOCAL_AGENTS_URL = '/api/v1/local-agents';

/**
 * Lists all paired Personal Local Agents owned by the authenticated user.
 */
export async function fetchLocalAgents(signal?: AbortSignal): Promise<LocalAgentSummary[]> {
  const response = await authFetch(BASE_LOCAL_AGENTS_URL, { signal });
  return handleResponse<LocalAgentSummary[]>(response);
}

/**
 * Generates a short-lived single-use pairing token (oap_...) for the authenticated user.
 * Token is kept in memory only and never persisted to localStorage.
 */
export async function createPairingToken(ttlSeconds?: number): Promise<PairingTokenResponse> {
  const response = await authFetch(`${BASE_LOCAL_AGENTS_URL}/pairing-tokens`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
    body: JSON.stringify(ttlSeconds ? { ttlSeconds } : {}),
  });
  return handleResponse<PairingTokenResponse>(response);
}

/**
 * Renames a paired Personal Local Agent.
 */
export async function renameLocalAgent(workerId: string, displayName: string): Promise<LocalAgentSummary> {
  const response = await authFetch(`${BASE_LOCAL_AGENTS_URL}/${encodeURIComponent(workerId)}`, {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
    body: JSON.stringify({ displayName: displayName.trim() }),
  });
  return handleResponse<LocalAgentSummary>(response);
}

/**
 * Revokes a Personal Local Agent credential and cancels active assignments.
 */
export async function revokeLocalAgent(workerId: string): Promise<{ revoked: boolean; workerId: string }> {
  const response = await authFetch(`${BASE_LOCAL_AGENTS_URL}/${encodeURIComponent(workerId)}`, {
    method: 'DELETE',
    headers: {
      Accept: 'application/json',
    },
  });
  return handleResponse<{ revoked: boolean; workerId: string }>(response);
}

/**
 * Evaluates whether a Local Agent is currently online and eligible to accept executions
 * (heartbeat within 35s client tolerance of backend 30s window, ONLINE/BUSY status).
 */
export function isLocalAgentOnline(agent: LocalAgentSummary, nowMs = Date.now()): boolean {
  if (!agent) return false;
  const status = (agent.status || '').toUpperCase();
  if (status !== 'ONLINE' && status !== 'BUSY') {
    return false;
  }
  if (!agent.lastHeartbeatAt) {
    return status === 'ONLINE';
  }
  const hbMs = Date.parse(agent.lastHeartbeatAt);
  if (Number.isNaN(hbMs)) {
    return false;
  }
  const serverMs = agent.serverTime ? Date.parse(agent.serverTime) : Number.NaN;
  const referenceNowMs = !Number.isNaN(serverMs) ? serverMs : nowMs;
  return referenceNowMs - hbMs <= 45_000;
}

export function getLocalAgentFriendlyStatus(agent: LocalAgentSummary, nowMs = Date.now()): {
  label: 'Online' | 'Busy' | 'Offline' | 'Revoked';
  tone: 'online' | 'busy' | 'offline' | 'revoked';
  eligible: boolean;
} {
  const status = (agent.status || '').toUpperCase();
  if (status === 'REVOKED') {
    return { label: 'Revoked', tone: 'revoked', eligible: false };
  }
  if (!isLocalAgentOnline(agent, nowMs)) {
    return { label: 'Offline', tone: 'offline', eligible: false };
  }
  if (status === 'BUSY') {
    return { label: 'Busy', tone: 'busy', eligible: true };
  }
  return { label: 'Online', tone: 'online', eligible: true };
}

export interface LocalAgentDownloadArtifact {
  filename: string;
  os: 'macos' | 'windows' | 'linux' | string;
  arch: string;
  packageType: string;
  sizeBytes: number;
  sha256: string;
  signed: boolean;
  signatureVerified?: boolean;
  signingStatus: string;
  supportedBrowsers?: string[];
  downloadUrl: string;
}

export interface LocalAgentDownloadManifest {
  available: boolean;
  productName?: string;
  agentVersion: string;
  protocolVersion: string;
  releaseChannel?: 'DEVELOPMENT' | 'RELEASE_CANDIDATE' | 'STABLE' | string;
  minServerVersion?: string;
  supportedBrowsers?: string[];
  releaseNotesAvailable?: boolean;
  releaseNotesUrl?: string;
  generatedAt: string | null;
  artifacts: LocalAgentDownloadArtifact[];
}

export async function fetchLocalAgentDownloadManifest(): Promise<LocalAgentDownloadManifest> {
  const response = await fetch('/api/v1/downloads/local-agent/manifest', {
    credentials: 'include',
    headers: {
      Accept: 'application/json',
    },
  });
  return handleResponse<LocalAgentDownloadManifest>(response);
}

export type LocalAgentPlatformFilter =
  | 'all'
  | 'macos-arm64'
  | 'macos-x86_64'
  | 'windows-x86_64'
  | 'linux-x86_64';

export interface DetectedUserPlatform {
  os: 'macos' | 'windows' | 'linux' | 'unknown';
  label: string;
  arch?: 'x86_64' | 'arm64' | 'unknown';
  archReliable?: boolean;
}

export const LOCAL_AGENT_PLATFORM_OPTIONS: Array<{
  id: LocalAgentPlatformFilter;
  label: string;
  os?: 'macos' | 'windows' | 'linux';
  arch?: 'arm64' | 'x86_64';
}> = [
  { id: 'all', label: 'All Platforms' },
  { id: 'macos-arm64', label: 'macOS (Apple Silicon)', os: 'macos', arch: 'arm64' },
  { id: 'macos-x86_64', label: 'macOS (Intel)', os: 'macos', arch: 'x86_64' },
  { id: 'windows-x86_64', label: 'Windows (64-bit)', os: 'windows', arch: 'x86_64' },
  { id: 'linux-x86_64', label: 'Linux (64-bit .deb)', os: 'linux', arch: 'x86_64' },
];

export function detectUserPlatform(): DetectedUserPlatform {
  if (typeof navigator === 'undefined') {
    return { os: 'unknown', label: 'Unknown OS', arch: 'unknown', archReliable: false };
  }
  const ua = `${navigator.platform || ''} ${navigator.userAgent || ''}`.toLowerCase();
  if (ua.includes('mac')) {
    return { os: 'macos', label: 'macOS', arch: 'unknown', archReliable: false };
  }
  if (ua.includes('win')) {
    const isX64 = ua.includes('win64') || ua.includes('x86_64') || ua.includes('wow64');
    return {
      os: 'windows',
      label: 'Windows',
      arch: isX64 ? 'x86_64' : 'unknown',
      archReliable: isX64,
    };
  }
  if (ua.includes('linux')) {
    const isArm = ua.includes('aarch64') || ua.includes('arm64');
    const isX64 = ua.includes('x86_64') || ua.includes('amd64');
    return {
      os: 'linux',
      label: 'Linux',
      arch: isArm ? 'arm64' : isX64 ? 'x86_64' : 'unknown',
      archReliable: isArm || isX64,
    };
  }
  return { os: 'unknown', label: 'Unknown OS', arch: 'unknown', archReliable: false };
}

export async function detectHighEntropyArchitecture(): Promise<'arm64' | 'x86_64' | 'unknown'> {
  if (typeof navigator === 'undefined') {
    return 'unknown';
  }
  const nav = navigator as Navigator & {
    userAgentData?: { getHighEntropyValues?: (hints: string[]) => Promise<{ architecture?: string }> };
  };
  try {
    const data = await nav.userAgentData?.getHighEntropyValues?.(['architecture']);
    const arch = (data?.architecture || '').toLowerCase();
    if (arch === 'arm' || arch === 'arm64') return 'arm64';
    if (arch === 'x86' || arch === 'x86_64') return 'x86_64';
  } catch {
    // High-entropy client hints unavailable
  }
  return 'unknown';
}

export function getPlatformDisplayLabel(os: string, arch?: string): string {
  const normalizedOs = os.toLowerCase();
  const normalizedArch = (arch || '').toLowerCase();
  if (normalizedOs === 'macos') {
    if (normalizedArch === 'arm64' || normalizedArch === 'aarch64') {
      return 'macOS (Apple Silicon / ARM64)';
    }
    if (normalizedArch === 'x86_64' || normalizedArch === 'amd64') {
      return 'macOS (Intel / x86_64)';
    }
    return 'macOS';
  }
  if (normalizedOs === 'windows') {
    return 'Windows (x86_64)';
  }
  if (normalizedOs === 'linux') {
    return 'Linux (x86_64 .deb)';
  }
  if (normalizedOs === 'cross-platform') {
    return 'CLI Tool (Java 21 Standalone JAR)';
  }
  return `${os}${arch ? ` (${arch})` : ''}`;
}

export function getDefaultPlatformFilter(
  platform: DetectedUserPlatform,
  arch: 'arm64' | 'x86_64' | 'unknown'
): LocalAgentPlatformFilter {
  if (platform.os === 'windows') return 'windows-x86_64';
  if (platform.os === 'linux') return 'linux-x86_64';
  if (platform.os === 'macos') {
    if (arch === 'arm64') return 'macos-arm64';
    if (arch === 'x86_64') return 'macos-x86_64';
  }
  return 'all';
}

export function matchesPlatformFilter(
  artifact: Pick<LocalAgentDownloadArtifact, 'os' | 'arch' | 'packageType'>,
  filter: LocalAgentPlatformFilter
): boolean {
  if (filter === 'all') {
    return true;
  }
  if (artifact.os.toLowerCase() === 'cross-platform' || artifact.packageType.toLowerCase() === 'cli-jar') {
    return true;
  }
  const option = LOCAL_AGENT_PLATFORM_OPTIONS.find((item) => item.id === filter);
  if (!option || !option.os) {
    return true;
  }
  if (artifact.os.toLowerCase() !== option.os) {
    return false;
  }
  if (!option.arch) {
    return true;
  }
  const artifactArch = artifact.arch.toLowerCase();
  if (option.arch === 'arm64') {
    return artifactArch === 'arm64' || artifactArch === 'aarch64';
  }
  return artifactArch === 'x86_64' || artifactArch === 'amd64';
}
