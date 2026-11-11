import { authFetch, ApiClientError } from './client';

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

export async function fetchIncidents(status?: string, severity?: string): Promise<IncidentRecord[]> {
  const params = new URLSearchParams();
  if (status) params.set('status', status);
  if (severity) params.set('severity', severity);
  const url = `/api/v1/admin/incidents?${params.toString()}`;
  const response = await authFetch(url);
  if (!response.ok) {
    throw new ApiClientError('Failed to fetch incidents', response.status);
  }
  const data = await response.json();
  return data.content || data;
}

export async function acknowledgeIncident(id: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/acknowledge`, {
    method: 'POST',
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to acknowledge incident', response.status);
  }
  return response.json();
}

export async function investigateIncident(id: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/investigate`, {
    method: 'POST',
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to mark incident under investigation', response.status);
  }
  return response.json();
}

export async function resolveIncident(id: string, resolutionNotes?: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/resolve`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ resolutionNotes }),
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to resolve incident', response.status);
  }
  return response.json();
}

export async function closeIncident(id: string, postMortemNotes?: string): Promise<IncidentRecord> {
  const response = await authFetch(`/api/v1/admin/incidents/${id}/close`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ postMortemNotes }),
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to close incident', response.status);
  }
  return response.json();
}

