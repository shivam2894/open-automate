import { authFetch, handleResponse } from './client';
import { LogSource, LogPageResponse, LogQueryFilter, LogEntry } from '../types/logs';

const BASE_LOGS_URL = '/api/v1/admin/logs';

export async function fetchLogSources(signal?: AbortSignal): Promise<LogSource[]> {
  const response = await authFetch(`${BASE_LOGS_URL}/sources`, { signal });
  return handleResponse<LogSource[]>(response);
}

export async function queryLogs(filter: LogQueryFilter, signal?: AbortSignal): Promise<LogPageResponse> {
  const params = new URLSearchParams();
  if (filter.source) params.set('source', filter.source);
  if (filter.levels && filter.levels.length > 0) {
    filter.levels.forEach((lvl) => params.append('levels', lvl));
  }
  if (filter.from) params.set('from', filter.from);
  if (filter.to) params.set('to', filter.to);
  if (filter.search) params.set('search', filter.search);
  if (filter.correlationId) params.set('correlationId', filter.correlationId);
  if (filter.projectId) params.set('projectId', filter.projectId);
  if (filter.testCaseId) params.set('testCaseId', filter.testCaseId);
  if (filter.suiteId) params.set('suiteId', filter.suiteId);
  if (filter.executionId) params.set('executionId', filter.executionId);
  if (filter.logger) params.set('logger', filter.logger);
  if (filter.nodeId) params.set('nodeId', filter.nodeId);
  if (filter.page !== undefined) params.set('page', String(filter.page));
  if (filter.size !== undefined) params.set('size', String(filter.size));
  if (filter.sortOrder) params.set('sortOrder', filter.sortOrder);

  const response = await authFetch(`${BASE_LOGS_URL}/query?${params.toString()}`, { signal });
  return handleResponse<LogPageResponse>(response);
}

export async function fetchNearbyEntries(source: string, timestamp: string, radius = 10, signal?: AbortSignal): Promise<LogEntry[]> {
  const params = new URLSearchParams({
    source,
    timestamp,
    radius: String(radius),
  });

  const response = await authFetch(`${BASE_LOGS_URL}/context?${params.toString()}`, { signal });
  return handleResponse<LogEntry[]>(response);
}

export function getExportUrl(filter: LogQueryFilter, format: 'csv' | 'json'): string {
  const params = new URLSearchParams();
  if (filter.source) params.set('source', filter.source);
  if (filter.levels && filter.levels.length > 0) {
    filter.levels.forEach((lvl) => params.append('levels', lvl));
  }
  if (filter.from) params.set('from', filter.from);
  if (filter.to) params.set('to', filter.to);
  if (filter.search) params.set('search', filter.search);
  if (filter.correlationId) params.set('correlationId', filter.correlationId);
  if (filter.projectId) params.set('projectId', filter.projectId);
  if (filter.testCaseId) params.set('testCaseId', filter.testCaseId);
  if (filter.suiteId) params.set('suiteId', filter.suiteId);
  if (filter.executionId) params.set('executionId', filter.executionId);
  if (filter.logger) params.set('logger', filter.logger);
  if (filter.nodeId) params.set('nodeId', filter.nodeId);
  params.set('format', format);

  return `${BASE_LOGS_URL}/export?${params.toString()}`;
}

export function createLogEventSource(filter: Partial<LogQueryFilter>): EventSource {
  const params = new URLSearchParams();
  if (filter.source) params.set('source', filter.source);
  if (filter.levels && filter.levels.length > 0) {
    filter.levels.forEach((lvl) => params.append('levels', lvl));
  }
  if (filter.search) params.set('search', filter.search);
  if (filter.correlationId) params.set('correlationId', filter.correlationId);
  if (filter.executionId) params.set('executionId', filter.executionId);

  return new EventSource(`${BASE_LOGS_URL}/stream?${params.toString()}`, {
    withCredentials: true,
  });
}
