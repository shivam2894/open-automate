import { authFetch, ApiClientError } from './client';
import { GridWorkerSummary, GridQueueItem } from '../types/grid';

const BASE_GRID_URL = '/api/v1/admin/grid';

/**
 * Fetches all registered distributed workers, optionally including terminated workers.
 */
export async function fetchGridWorkers(includeTerminated = false): Promise<GridWorkerSummary[]> {
  const url = `${BASE_GRID_URL}/workers?includeTerminated=${includeTerminated}`;
  const response = await authFetch(url);
  if (!response.ok) {
    throw new ApiClientError('Failed to fetch grid workers', response.status);
  }
  return response.json();
}

/**
 * Fetches detailed info for a single grid worker.
 */
export async function fetchGridWorker(workerId: string): Promise<GridWorkerSummary> {
  const url = `${BASE_GRID_URL}/workers/${encodeURIComponent(workerId)}`;
  const response = await authFetch(url);
  if (!response.ok) {
    throw new ApiClientError(`Failed to fetch grid worker ${workerId}`, response.status);
  }
  return response.json();
}

/**
 * Administratively requests a worker to enter DRAINING status.
 */
export async function drainGridWorker(workerId: string): Promise<GridWorkerSummary> {
  const url = `${BASE_GRID_URL}/workers/${encodeURIComponent(workerId)}/drain`;
  const response = await authFetch(url, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
  });
  if (!response.ok) {
    throw new ApiClientError(`Failed to drain worker ${workerId}`, response.status);
  }
  return response.json();
}

/**
 * Administratively resumes a worker from DRAINING back to ONLINE/BUSY.
 */
export async function resumeGridWorker(workerId: string): Promise<GridWorkerSummary> {
  const url = `${BASE_GRID_URL}/workers/${encodeURIComponent(workerId)}/resume`;
  const response = await authFetch(url, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
  });
  if (!response.ok) {
    throw new ApiClientError(`Failed to resume worker ${workerId}`, response.status);
  }
  return response.json();
}

/**
 * Administratively terminates a worker process incarnation.
 */
export async function terminateGridWorker(workerId: string): Promise<GridWorkerSummary> {
  const url = `${BASE_GRID_URL}/workers/${encodeURIComponent(workerId)}/terminate`;
  const response = await authFetch(url, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json',
    },
  });
  if (!response.ok) {
    throw new ApiClientError(`Failed to terminate worker ${workerId}`, response.status);
  }
  return response.json();
}

/**
 * Fetches all queued and in-flight execution dispatch queue items.
 */
export async function fetchGridQueue(): Promise<GridQueueItem[]> {
  const url = `${BASE_GRID_URL}/queue`;
  const response = await authFetch(url);
  if (!response.ok) {
    throw new ApiClientError('Failed to fetch grid dispatch queue', response.status);
  }
  return response.json();
}

/**
 * Administratively cancels and dequeues an item from the dispatch queue.
 */
export async function cancelQueuedExecution(executionId: string): Promise<void> {
  const url = `${BASE_GRID_URL}/queue/${encodeURIComponent(executionId)}`;
  const response = await authFetch(url, {
    method: 'DELETE',
    headers: {
      Accept: 'application/json',
    },
  });
  if (!response.ok && response.status !== 204) {
    throw new ApiClientError(`Failed to cancel queued execution ${executionId}`, response.status);
  }
}

