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
  return nowMs - hbMs <= 35_000;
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

export function detectUserPlatform(): { os: 'macos' | 'windows' | 'linux' | 'unknown'; label: string } {
  if (typeof navigator === 'undefined') {
    return { os: 'unknown', label: 'Unknown OS' };
  }
  const ua = `${navigator.platform || ''} ${navigator.userAgent || ''}`.toLowerCase();
  if (ua.includes('mac')) {
    return { os: 'macos', label: 'macOS' };
  }
  if (ua.includes('win')) {
    return { os: 'windows', label: 'Windows' };
  }
  if (ua.includes('linux')) {
    return { os: 'linux', label: 'Linux' };
  }
  return { os: 'unknown', label: 'Unknown OS' };
}
