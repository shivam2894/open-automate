import { authFetch, ApiClientError } from './client';

export interface DlqRecord {
  id: string;
  originalMessageId: string;
  exchangeName: string;
  routingKey: string;
  status: string;
  failureReason: string;
  payloadSha256: string;
  replayedAt?: string;
  replayedBy?: string;
  replayReason?: string;
  replayedAsMessageId?: string;
  discardedAt?: string;
  discardedBy?: string;
  discardReason?: string;
  createdAt: string;
  updatedAt: string;
}

export interface InspectResult {
  id: string;
  originalMessageId: string;
  payloadSha256: string;
  redactedPayload: any;
  status: string;
  failureReason: string;
}

export async function fetchDlqRecords(status?: string): Promise<DlqRecord[]> {
  const url = status ? `/api/v1/admin/dlq/records?status=${encodeURIComponent(status)}` : '/api/v1/admin/dlq/records';
  const response = await authFetch(url);
  if (!response.ok) {
    throw new ApiClientError('Failed to fetch DLQ records', response.status);
  }
  return response.json();
}

export async function inspectDlqRecord(id: string): Promise<InspectResult> {
  const response = await authFetch(`/api/v1/admin/dlq/records/${id}/inspect`, {
    method: 'POST',
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to inspect DLQ record', response.status);
  }
  return response.json();
}

export async function replayDlqRecord(id: string, reason: string): Promise<{ id: string; status: string; newOutboxId: string }> {
  const response = await authFetch(`/api/v1/admin/dlq/records/${id}/replay`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ reason }),
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to replay DLQ record', response.status);
  }
  return response.json();
}

export async function discardDlqRecord(id: string, reason: string): Promise<{ id: string; status: string }> {
  const response = await authFetch(`/api/v1/admin/dlq/records/${id}/discard`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ reason }),
  });
  if (!response.ok) {
    throw new ApiClientError('Failed to discard DLQ record', response.status);
  }
  return response.json();
}

