import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { LocalAgentsPage } from '../pages/LocalAgentsPage';
import { ToastProvider } from '../context/ToastContext';
import * as localAgentsApi from '../api/localAgents';

vi.mock('../api/localAgents', async () => {
  const actual = await vi.importActual<typeof import('../api/localAgents')>('../api/localAgents');
  return {
    ...actual,
    fetchLocalAgents: vi.fn(),
    fetchLocalAgentDownloadManifest: vi.fn(),
    detectUserPlatform: vi.fn(() => ({ os: 'macos', label: 'macOS' })),
  };
});

describe('Phase 6: Local Agent Download Manifest UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(localAgentsApi.fetchLocalAgents).mockResolvedValue([]);
  });

  it('shows honest empty state without fake links when no installers are published', async () => {
    vi.mocked(localAgentsApi.fetchLocalAgentDownloadManifest).mockResolvedValue({
      available: false,
      agentVersion: '1.0.0',
      protocolVersion: '1.0',
      generatedAt: null,
      artifacts: [],
    });

    render(
      <MemoryRouter>
        <ToastProvider>
          <LocalAgentsPage />
        </ToastProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Desktop Installers (Not Published Yet)')).toBeInTheDocument();
    });
    expect(screen.queryByRole('link', { name: /Download/i })).not.toBeInTheDocument();
  });

  it('renders published installer with checksum, unsigned label, and recommended badge', async () => {
    vi.mocked(localAgentsApi.fetchLocalAgentDownloadManifest).mockResolvedValue({
      available: true,
      agentVersion: '1.0.0',
      protocolVersion: '1.0',
      releaseChannel: 'DEVELOPMENT',
      releaseNotesAvailable: true,
      releaseNotesUrl: '/api/v1/downloads/local-agent/release-notes',
      generatedAt: '2026-12-13T17:32:00Z',
      artifacts: [
        {
          filename: 'openautomate-local-agent-1.0.0-macos-x86_64.dmg',
          os: 'macos',
          arch: 'x86_64',
          packageType: 'dmg',
          sizeBytes: 249561088,
          sha256: 'deadbeef1234567890abcdef',
          signed: false,
          signatureVerified: false,
          signingStatus: 'UNSIGNED_DEV_BUILD',
          downloadUrl: '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-macos-x86_64.dmg',
        },
      ],
    });

    render(
      <MemoryRouter>
        <ToastProvider>
          <LocalAgentsPage />
        </ToastProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Desktop Installers (v1.0.0)')).toBeInTheDocument();
    });
    expect(screen.getByText('Development')).toBeInTheDocument();
    expect(screen.getByText('Recommended')).toBeInTheDocument();
    expect(screen.getByText('Unsigned Dev Build')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Release Notes/i })).toHaveAttribute(
      'href',
      '/api/v1/downloads/local-agent/release-notes'
    );
    expect(screen.getByText(/SHA-256: deadbeef12345678/)).toBeInTheDocument();
    const link = screen.getByRole('link', { name: /Download/i });
    expect(link).toHaveAttribute(
      'href',
      '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-macos-x86_64.dmg'
    );
  });
});
