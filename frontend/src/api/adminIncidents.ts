import { authFetch, handleResponse } from './client';

export interface IncidentRecord {
  id: string;
  fingerprint: string;
  incidentType: string;
  severity: string;
  sourceService: string;
  title: string;
  description: string;
  status: string;
  firstSeenAt: string;
  lastSeenAt: string;
  alertmanagerResolvedAt?: string;
  acknowledgedBy?: string;
  acknowledgedAt?: string;
  resolvedBy?: string;
  resolvedAt?: string;
  resolutionNotes?: string;
  closedBy?: string;
  closedAt?: string;
  postMortemNotes?: string;
  supersededAt?: string;
  supersededByIncidentId?: string;
  createdAt: string;
  updatedAt: string;
}

export async function fetchIncidents(status?: string, severity?: string, signal?: AbortSignal): Promise<IncidentRecord[]> {
  const params = new URLSearchParams();
  if (status) params.set('status', status);
  if (severity) params.set('severity', severity);
  const url = `/api/v1/admin/incidents?${params.toString()}`;
  const response = await authFetch(url, { signal });
  const data = await handleResponse<IncidentRecord[] | { content?: IncidentRecord[] }>(response);
  return Array.isArray(data) ? data : data.content || [];
}

export async function acknowledgeIncident(id: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/acknowledge`, {
    method: 'POST',
  });
  return handleResponse<IncidentRecord>(response);
}

export async function investigateIncident(id: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/investigate`, {
    method: 'POST',
  });
  return handleResponse<IncidentRecord>(response);
}

export async function resolveIncident(id: string, resolutionNotes?: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/resolve`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ resolutionNotes }),
  });
  return handleResponse<IncidentRecord>(response);
}

export async function closeIncident(id: string, postMortemNotes?: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/close`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ postMortemNotes }),
  });
  return handleResponse<IncidentRecord>(response);
}

