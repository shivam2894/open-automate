import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { ServiceAccountsSection } from '../components/projects/ServiceAccountsSection';
import { api } from '../api/client';
import { ServiceAccount, ApiTokenSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listServiceAccounts: vi.fn(),
    createServiceAccount: vi.fn(),
    updateServiceAccount: vi.fn(),
    deleteServiceAccount: vi.fn(),
    listServiceAccountTokens: vi.fn(),
    createServiceAccountToken: vi.fn(),
    rotateServiceAccountToken: vi.fn(),
    revokeServiceAccountToken: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number) {
      super(message);
      this.status = status;
    }
  },
}));

const mockServiceAccounts: ServiceAccount[] = [
  {
    id: 'sa-1111-1111-1111',
    name: 'jenkins-ci-bot',
    description: 'Jenkins CI runner identity',
    projectId: 'proj-alpha',
    role: 'MAINTAINER',
    status: 'ACTIVE',
    createdAt: '2026-10-23T12:00:00Z',
    updatedAt: '2026-10-23T12:00:00Z',
  },
];

const mockTokens: ApiTokenSummary[] = [
  {
    id: 'tok-2222-2222-2222',
    keyId: 'K7vX9mQ2Lp8A',
    name: 'production-runner-key',
    tokenType: 'SERVICE_ACCOUNT',
    serviceAccountId: 'sa-1111-1111-1111',
    scopes: 'TEST_EXECUTE,EXECUTION_READ',
    revoked: false,
    expired: false,
    expiresAt: '2027-01-23T12:00:00Z',
    createdAt: '2026-10-23T12:00:00Z',
  },
];

describe('ServiceAccountsSection (Stage 8E12 Frontend)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listServiceAccounts).mockResolvedValue(mockServiceAccounts);
    vi.mocked(api.listServiceAccountTokens).mockResolvedValue(mockTokens);
  });

  it('renders service accounts and tokens table', async () => {
    render(<ServiceAccountsSection projectId="proj-alpha" />);

    expect(screen.getByText('Service Accounts & Machine Identities')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getAllByText('jenkins-ci-bot').length).toBeGreaterThan(0);
      expect(screen.getByText('production-runner-key')).toBeInTheDocument();
      expect(screen.getByText('Key: K7vX9mQ2Lp8A')).toBeInTheDocument();
    });
  });

  it('allows opening create service account modal and submitting', async () => {
    vi.mocked(api.createServiceAccount).mockResolvedValue({
      id: 'sa-3333-3333-3333',
      name: 'github-actions-bot',
      projectId: 'proj-alpha',
      role: 'MAINTAINER',
      status: 'ACTIVE',
      createdAt: '2026-10-23T13:00:00Z',
      updatedAt: '2026-10-23T13:00:00Z',
    });

    render(<ServiceAccountsSection projectId="proj-alpha" />);

    const createBtn = screen.getByRole('button', { name: /create service account/i });
    fireEvent.click(createBtn);

    expect(screen.getByRole('heading', { name: 'Create Service Account' })).toBeInTheDocument();

    const nameInput = screen.getByPlaceholderText(/e\.g\. jenkins-ci-runner/i);
    fireEvent.change(nameInput, { target: { value: 'github-actions-bot' } });

    const submitBtn = screen.getByRole('button', { name: /^create$/i });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(api.createServiceAccount).toHaveBeenCalledWith('proj-alpha', {
        name: 'github-actions-bot',
        description: undefined,
        role: 'MAINTAINER',
      });
    });
  });

  it('displays one-time raw secret modal when token is issued', async () => {
    vi.mocked(api.createServiceAccountToken).mockResolvedValue({
      id: 'tok-3333-3333-3333',
      keyId: 'M9bZ2wR5Tt1Y',
      name: 'newly-minted-token',
      tokenType: 'SERVICE_ACCOUNT',
      rawToken: 'oat_s_M9bZ2wR5Tt1Y_xYz1234567890abcdefghijklmnopqrstuvwx',
      scopes: 'TEST_EXECUTE,EXECUTION_READ',
      expiresAt: '2027-01-23T12:00:00Z',
      createdAt: '2026-10-23T12:00:00Z',
    });

    render(<ServiceAccountsSection projectId="proj-alpha" />);

    await waitFor(() => {
      expect(screen.getAllByText('jenkins-ci-bot').length).toBeGreaterThan(0);
    });

    const issueBtn = screen.getByRole('button', { name: /issue token/i });
    fireEvent.click(issueBtn);

    const tokenNameInput = screen.getByPlaceholderText(/e\.g\. production-jenkins-token/i);
    fireEvent.change(tokenNameInput, { target: { value: 'newly-minted-token' } });

    const generateBtn = screen.getByRole('button', { name: /generate secret/i });
    fireEvent.click(generateBtn);

    await waitFor(() => {
      expect(screen.getByText('Save Your API Token Secret')).toBeInTheDocument();
      expect(screen.getByDisplayValue('oat_s_M9bZ2wR5Tt1Y_xYz1234567890abcdefghijklmnopqrstuvwx')).toBeInTheDocument();
    });
  });
});
