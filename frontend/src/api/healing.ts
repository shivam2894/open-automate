import { authFetch, handleResponse } from './client';
import {
  ElementFingerprintRecord,
  HealingProposal,
  HealingProposalSummary,
  PagedHealingProposals,
  ResolveHealingProposalPayload,
} from '../types/healing';

function healingBase(projectId: string): string {
  return `/api/v1/projects/${encodeURIComponent(projectId)}/healing`;
}

export async function fetchHealingSummary(
  projectId: string,
  signal?: AbortSignal,
): Promise<HealingProposalSummary> {
  const response = await authFetch(`${healingBase(projectId)}/proposals/summary`, {
    signal,
    headers: { Accept: 'application/json' },
  });
  return handleResponse<HealingProposalSummary>(response);
}

export async function fetchHealingProposals(
  projectId: string,
  params: {
    status?: string;
    objectId?: string;
    page?: number;
    size?: number;
    signal?: AbortSignal;
  } = {},
): Promise<PagedHealingProposals> {
  const query = new URLSearchParams();
  if (params.status && params.status !== 'ALL') {
    query.set('status', params.status);
  }
  if (params.objectId && params.objectId.trim()) {
    query.set('objectId', params.objectId.trim());
  }
  query.set('page', String(params.page ?? 0));
  query.set('size', String(params.size ?? 20));

  const response = await authFetch(`${healingBase(projectId)}/proposals?${query.toString()}`, {
    signal: params.signal,
    headers: { Accept: 'application/json' },
  });
  return handleResponse<PagedHealingProposals>(response);
}

export async function fetchHealingProposalById(
  projectId: string,
  proposalId: string,
  signal?: AbortSignal,
): Promise<HealingProposal> {
  const response = await authFetch(
    `${healingBase(projectId)}/proposals/${encodeURIComponent(proposalId)}`,
    {
      signal,
      headers: { Accept: 'application/json' },
    },
  );
  return handleResponse<HealingProposal>(response);
}

export async function approveHealingProposal(
  projectId: string,
  proposalId: string,
  payload: ResolveHealingProposalPayload,
): Promise<HealingProposal> {
  const response = await authFetch(
    `${healingBase(projectId)}/proposals/${encodeURIComponent(proposalId)}/approve`,
    {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    },
  );
  return handleResponse<HealingProposal>(response);
}

export async function rejectHealingProposal(
  projectId: string,
  proposalId: string,
  payload: ResolveHealingProposalPayload,
): Promise<HealingProposal> {
  const response = await authFetch(
    `${healingBase(projectId)}/proposals/${encodeURIComponent(proposalId)}/reject`,
    {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'application/json',
      },
      body: JSON.stringify(payload),
    },
  );
  return handleResponse<HealingProposal>(response);
}

export async function fetchFingerprintById(
  projectId: string,
  fingerprintId: string,
  signal?: AbortSignal,
): Promise<ElementFingerprintRecord> {
  const response = await authFetch(
    `${healingBase(projectId)}/fingerprints/${encodeURIComponent(fingerprintId)}`,
    {
      signal,
      headers: { Accept: 'application/json' },
    },
  );
  return handleResponse<ElementFingerprintRecord>(response);
}

export async function fetchActiveFingerprintForObject(
  projectId: string,
  objectId: string,
  signal?: AbortSignal,
): Promise<ElementFingerprintRecord> {
  const response = await authFetch(
    `${healingBase(projectId)}/fingerprints/object/${encodeURIComponent(objectId)}`,
    {
      signal,
      headers: { Accept: 'application/json' },
    },
  );
  return handleResponse<ElementFingerprintRecord>(response);
}
