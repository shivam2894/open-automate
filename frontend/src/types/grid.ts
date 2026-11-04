/**
 * Types for Distributed Execution Grid Workers and Dispatch Queue administration.
 */

export type GridWorkerStatus = 'REGISTERED' | 'ONLINE' | 'BUSY' | 'DRAINING' | 'OFFLINE' | 'TERMINATED';

export interface WorkerCapability {
  browserEngine: string;
  browserChannel?: string;
  browserVersion: string;
  playwrightRevision?: string;
  supportsHeadless: boolean;
  supportsHeaded: boolean;
  executablePath?: string;
}

export interface GridWorkerSummary {
  workerId: string;
  workerIncarnationId: string;
  hostname: string;
  ipAddress?: string;
  os: string;
  osVersion?: string;
  architecture: string;
  cpuCores: number;
  memoryMb: number;
  maxConcurrency: number;
  activeConcurrency: number;
  status: GridWorkerStatus;
  registeredAt: string;
  lastHeartbeatAt?: string;
  labels?: string[];
  capabilities: WorkerCapability[];
}

export type GridQueueStatus = 'QUEUED' | 'CLAIMED' | 'ASSIGNED' | 'RETRY_PENDING' | 'CANCELLED';

export interface GridQueueItem {
  queueId: string;
  executionId: string;
  suiteExecutionId?: string;
  projectId: string;
  priority: number;
  requiredBrowserEngine: string;
  requiredBrowserChannel?: string;
  requiredBrowserVersion?: string;
  status: GridQueueStatus | string;
  attempts: number;
  maxAttempts: number;
  enqueuedAt: string;
  nextVisibleAt: string;
  assignedAt?: string;
  assignedWorkerId?: string;
  assignedWorkerIncarnationId?: string;
  queuedDurationMs?: number;
}

