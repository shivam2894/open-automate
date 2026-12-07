import { authFetch, handleResponse } from './client';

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

export async function fetchDlqRecords(status?: string, signal?: AbortSignal): Promise<DlqRecord[]> {
  const url = status ? `/api/v1/admin/dlq/records?status=${encodeURIComponent(status)}` : '/api/v1/admin/dlq/records';
  const response = await authFetch(url, { signal });
  return handleResponse<DlqRecord[]>(response);
}

export async function inspectDlqRecord(id: string, signal?: AbortSignal): Promise<InspectResult> {
  const response = await authFetch(`/api/v1/admin/dlq/records/${id}/inspect`, {
    method: 'POST',
    signal,
  });
  return handleResponse<InspectResult>(response);
}

export async function replayDlqRecord(id: string, reason: string): Promise<{ id: string; status: string; newOutboxId: string }> {
  const response = await authFetch(`/api/v1/admin/dlq/records/${id}/replay`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ reason }),
  });
  return handleResponse<{ id: string; status: string; newOutboxId: string }>(response);
}

export async function discardDlqRecord(id: string, reason: string): Promise<{ id: string; status: string }> {
  const response = await authFetch(`/api/v1/admin/dlq/records/${id}/discard`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ reason }),
  });
  return handleResponse<{ id: string; status: string }>(response);
}

