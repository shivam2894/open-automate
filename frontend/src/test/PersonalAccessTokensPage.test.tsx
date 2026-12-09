import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { PersonalAccessTokensPage } from '../pages/PersonalAccessTokensPage';
import { api } from '../api/client';
import { ApiTokenSummary, CreateApiTokenResponse } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listPersonalTokens: vi.fn(),
    createPersonalToken: vi.fn(),
    revokePersonalToken: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number) {
      super(message);
      this.status = status;
    }
  },
}));

const mockTokens: ApiTokenSummary[] = [
  {
    id: 'tok-1111-1111-1111',
    keyId: 'a1b2c3d4e5f6',
    name: 'CI Automation Runner',
    tokenType: 'PERSONAL_ACCESS',
    userId: 'usr-1111-1111-1111',
    revoked: false,
    expired: false,
    expiresAt: '2027-01-26T12:00:00Z',
    createdAt: '2026-10-26T10:00:00Z',
    lastUsedAt: '2026-10-26T11:30:00Z',
  },
  {
    id: 'tok-2222-2222-2222',
    keyId: 'x9y8z7w6v5u4',
    name: 'Old Revoked Token',
    tokenType: 'PERSONAL_ACCESS',
    userId: 'usr-1111-1111-1111',
    revoked: true,
    revokedAt: '2026-10-25T14:00:00Z',
    expired: false,
    expiresAt: '2027-01-26T12:00:00Z',
    createdAt: '2026-10-20T08:00:00Z',
  },
  {
    id: 'tok-3333-3333-3333',
    keyId: 'm1n2o3p4q5r6',
    name: 'Expired Test Key',
    tokenType: 'PERSONAL_ACCESS',
    userId: 'usr-1111-1111-1111',
    revoked: false,
    expired: true,
    expiresAt: '2026-10-01T12:00:00Z',
    createdAt: '2026-09-01T10:00:00Z',
  },
];

describe('PersonalAccessTokensPage (Milestone 12 Phase 1)', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listPersonalTokens).mockResolvedValue(mockTokens);
  });

  it('renders page header, security guidance, and tokens table', async () => {
    render(<PersonalAccessTokensPage />);

    expect(screen.getByText('Personal Access Tokens')).toBeInTheDocument();
    expect(
      screen.getByText(/Tokens function like passwords and inherit your active project memberships/i)
    ).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('CI Automation Runner')).toBeInTheDocument();
      expect(screen.getByText('Old Revoked Token')).toBeInTheDocument();
      expect(screen.getByText('Expired Test Key')).toBeInTheDocument();
      expect(screen.getByText('Active')).toBeInTheDocument();
      expect(screen.getAllByText('Revoked').length).toBeGreaterThan(0);
      expect(screen.getAllByText('Expired').length).toBeGreaterThan(0);
      expect(screen.getByText(/Key ID: oat_p_a1b2c3d4e5f6/)).toBeInTheDocument();
    });
  });

  it('renders empty state when user has no personal access tokens', async () => {
    vi.mocked(api.listPersonalTokens).mockResolvedValue([]);
    render(<PersonalAccessTokensPage />);

    await waitFor(() => {
      expect(screen.getByText('No Personal Access Tokens')).toBeInTheDocument();
      expect(screen.getByText('Generate Your First Token')).toBeInTheDocument();
    });
  });

  it('allows opening generate modal, validates name, and creates token with one-time disclosure', async () => {
    const createdResponse: CreateApiTokenResponse = {
      id: 'tok-new-4444',
      keyId: 'k9j8h7g6f5e4',
      name: 'New CLI Token',
      tokenType: 'PERSONAL_ACCESS',
      rawToken: 'oat_p_k9j8h7g6f5e4_secretRandomValue1234567890abcdefghijklm',
      expiresAt: '2027-01-26T12:00:00Z',
      createdAt: '2026-10-26T12:00:00Z',
    };
    vi.mocked(api.createPersonalToken).mockResolvedValue(createdResponse);

    render(<PersonalAccessTokensPage />);

    // Click Generate New Token
    const generateBtn = screen.getByText('Generate New Token');
    fireEvent.click(generateBtn);

    // Modal is open
    expect(screen.getByRole('heading', { name: /Generate Personal Access Token/i })).toBeInTheDocument();

    const nameInput = screen.getByLabelText(/Token Name/i);
    const submitBtn = screen.getByRole('button', { name: /^Generate Token$/i });

    // Submit with empty name is prevented (button is disabled or triggers validation)
    fireEvent.change(nameInput, { target: { value: '   ' } });
    expect(submitBtn).toBeDisabled();

    // Type valid name and choose expiration
    fireEvent.change(nameInput, { target: { value: 'New CLI Token' } });
    expect(submitBtn).not.toBeDisabled();

    const expirySelect = screen.getByLabelText(/Expiration Period/i);
    fireEvent.change(expirySelect, { target: { value: '30' } });

    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(api.createPersonalToken).toHaveBeenCalledWith({
        name: 'New CLI Token',
        expiresInDays: 30,
      });
    });

    // One-time secret disclosure modal is displayed
    await waitFor(() => {
      expect(screen.getByText('Save Your Personal Access Token')).toBeInTheDocument();
      expect(
        screen.getByDisplayValue('oat_p_k9j8h7g6f5e4_secretRandomValue1234567890abcdefghijklm')
      ).toBeInTheDocument();
    });

    // Close one-time disclosure modal
    const closeSecretBtn = screen.getByText('I Have Saved My Token');
    fireEvent.click(closeSecretBtn);

    // Verify raw secret is removed from DOM/state
    await waitFor(() => {
      expect(screen.queryByText('Save Your Personal Access Token')).not.toBeInTheDocument();
      expect(
        screen.queryByDisplayValue('oat_p_k9j8h7g6f5e4_secretRandomValue1234567890abcdefghijklm')
      ).not.toBeInTheDocument();
    });
  });

  it('handles clipboard copy interaction in secret disclosure modal', async () => {
    const createdResponse: CreateApiTokenResponse = {
      id: 'tok-copy-test',
      keyId: 'copyme123456',
      name: 'Copy Token',
      tokenType: 'PERSONAL_ACCESS',
      rawToken: 'oat_p_copyme123456_mySecretTokenValue',
      expiresAt: '2027-01-26T12:00:00Z',
      createdAt: '2026-10-26T12:00:00Z',
    };
    vi.mocked(api.createPersonalToken).mockResolvedValue(createdResponse);

    // Mock clipboard API
    const writeTextMock = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, {
      clipboard: {
        writeText: writeTextMock,
      },
    });

    render(<PersonalAccessTokensPage />);

    fireEvent.click(screen.getByText('Generate New Token'));
    fireEvent.change(screen.getByLabelText(/Token Name/i), { target: { value: 'Copy Token' } });
    fireEvent.click(screen.getByRole('button', { name: /^Generate Token$/i }));

    await waitFor(() => {
      expect(screen.getByText('Save Your Personal Access Token')).toBeInTheDocument();
    });

    // Click Copy button
    const copyBtn = screen.getByRole('button', { name: /^Copy$/i });
    fireEvent.click(copyBtn);

    await waitFor(() => {
      expect(writeTextMock).toHaveBeenCalledWith('oat_p_copyme123456_mySecretTokenValue');
      expect(screen.getByText('Copied!')).toBeInTheDocument();
    });
  });

  it('allows opening revocation modal, warns user, and executes revocation', async () => {
    vi.mocked(api.revokePersonalToken).mockResolvedValue(undefined);

    render(<PersonalAccessTokensPage />);

    // Wait for tokens to load
    await waitFor(() => {
      expect(screen.getByText('CI Automation Runner')).toBeInTheDocument();
    });

    // Click Revoke on active token
    const revokeButtons = screen.getAllByRole('button', { name: /Revoke/i });
    fireEvent.click(revokeButtons[0]);

    // Revocation modal opens
    await waitFor(() => {
      expect(screen.getByRole('heading', { name: /Revoke Personal Access Token/i })).toBeInTheDocument();
      expect(screen.getByText(/Are you sure you want to revoke/i)).toBeInTheDocument();
      expect(screen.getAllByText(/oat_p_a1b2c3d4e5f6/).length).toBeGreaterThan(0);
    });

    // Confirm revocation
    const confirmRevokeBtn = screen.getByRole('button', { name: /^Revoke Token$/i });
    fireEvent.click(confirmRevokeBtn);

    await waitFor(() => {
      expect(api.revokePersonalToken).toHaveBeenCalledWith('tok-1111-1111-1111');
      expect(api.listPersonalTokens).toHaveBeenCalledTimes(2); // Initial + after revocation
    });
  });

  it('renders error banner when loading tokens fails', async () => {
    vi.mocked(api.listPersonalTokens).mockRejectedValue(new Error('Network connection timeout'));

    render(<PersonalAccessTokensPage />);

    await waitFor(() => {
      expect(screen.getByText('The request timed out. Please try again.')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Retry/i })).toBeInTheDocument();
    });
  });
});
