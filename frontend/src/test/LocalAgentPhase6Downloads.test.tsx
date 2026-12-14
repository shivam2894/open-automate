import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, waitFor, fireEvent } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { LocalAgentsPage } from '../pages/LocalAgentsPage';
import { AddLocalAgentModal } from '../components/localagent/AddLocalAgentModal';
import { ToastProvider } from '../context/ToastContext';
import * as localAgentsApi from '../api/localAgents';

vi.mock('../api/localAgents', async () => {
  const actual = await vi.importActual<typeof import('../api/localAgents')>('../api/localAgents');
  return {
    ...actual,
    fetchLocalAgents: vi.fn(),
    fetchLocalAgentDownloadManifest: vi.fn(),
    createPairingToken: vi.fn(),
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

  it('supports manual platform filtering, macOS arch notice, .sha256 download, and copy checksum', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });

    vi.mocked(localAgentsApi.fetchLocalAgentDownloadManifest).mockResolvedValue({
      available: true,
      agentVersion: '1.0.0',
      protocolVersion: '1.0',
      releaseChannel: 'STABLE',
      generatedAt: '2026-12-14T00:00:00Z',
      artifacts: [
        {
          os: 'macos',
          arch: 'arm64',
          packageType: 'dmg',
          filename: 'openautomate-local-agent-1.0.0-macos-arm64.dmg',
          sizeBytes: 249561088,
          sha256: 'aaaa1111bbbb2222cccc3333dddd4444',
          signed: true,
          signatureVerified: true,
          signingStatus: 'SIGNED_AND_VERIFIED',
          downloadUrl: '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-macos-arm64.dmg',
        },
        {
          os: 'windows',
          arch: 'x86_64',
          packageType: 'msi',
          filename: 'openautomate-local-agent-1.0.0-windows-x86_64.msi',
          sizeBytes: 210000000,
          sha256: 'eeee5555ffff66660000111122223333',
          signed: true,
          signatureVerified: true,
          signingStatus: 'SIGNED_AND_VERIFIED',
          downloadUrl: '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-windows-x86_64.msi',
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
    expect(screen.getByText('Stable')).toBeInTheDocument();
    expect(screen.getByText(/macOS CPU architecture cannot be detected reliably/i)).toBeInTheDocument();

    const copyBtn = screen.getByRole('button', {
      name: /Copy full SHA-256 checksum for openautomate-local-agent-1\.0\.0-macos-arm64\.dmg/i,
    });
    fireEvent.click(copyBtn);
    expect(writeText).toHaveBeenCalledWith('aaaa1111bbbb2222cccc3333dddd4444');

    const shaLinks = screen.getAllByRole('link', { name: '.sha256' });
    expect(shaLinks[0]).toHaveAttribute(
      'href',
      '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-macos-arm64.dmg.sha256'
    );

    fireEvent.click(screen.getByRole('button', { name: 'Windows (64-bit)' }));
    expect(screen.queryByText(/openautomate-local-agent-1\.0\.0-macos-arm64\.dmg/)).not.toBeInTheDocument();
    expect(screen.getByText(/openautomate-local-agent-1\.0\.0-windows-x86_64\.msi/)).toBeInTheDocument();
  });

  it('shows manifest error alert with retry and renders unknown OS fallback', async () => {
    vi.mocked(localAgentsApi.detectUserPlatform).mockReturnValue({
      os: 'unknown',
      label: 'Unknown OS',
      arch: 'unknown',
      archReliable: false,
    });
    vi.mocked(localAgentsApi.fetchLocalAgentDownloadManifest).mockRejectedValueOnce(new Error('Network offline'));

    render(
      <MemoryRouter>
        <ToastProvider>
          <LocalAgentsPage />
        </ToastProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent(/Could not load desktop installer list: Network offline/);
    });

    const guideToggle = screen.getByRole('button', { name: /Setup, Checksum Verification & Troubleshooting/i });
    expect(guideToggle).toHaveAttribute('aria-expanded', 'false');
    fireEvent.click(guideToggle);
    expect(guideToggle).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByText(/shasum -a 256/)).toBeInTheDocument();
  });

  it('switches pairing command between native installer and Standalone JAR in AddLocalAgentModal', async () => {
    vi.mocked(localAgentsApi.createPairingToken).mockResolvedValue({
      pairingCode: 'oap_test_token_123',
      expiresAt: new Date(Date.now() + 120_000).toISOString(),
    });

    render(
      <AddLocalAgentModal
        isOpen={true}
        existingWorkerIds={[]}
        onClose={vi.fn()}
        onPaired={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByTestId('pairing-token-value')).toHaveTextContent('oap_test_token_123');
    });

    expect(screen.getByText(/OpenAutomate Local Agent\.app\/Contents\/MacOS\/OpenAutomate Local Agent/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Windows App' }));
    expect(screen.getByText(/OpenAutomate Local Agent\.exe" pair --token=oap_test_token_123/)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Standalone JAR (Java 21+)' }));
    expect(screen.getByText(/java -jar openautomate-local-agent\.jar pair --token=oap_test_token_123/)).toBeInTheDocument();
  });

  it('uses high-entropy macOS architecture detection to recommend only the matching DMG and hides uncertainty banner', async () => {
    vi.mocked(localAgentsApi.detectUserPlatform).mockReturnValue({
      os: 'macos',
      label: 'macOS',
      arch: 'unknown',
      archReliable: false,
    });
    Object.defineProperty(navigator, 'userAgentData', {
      configurable: true,
      value: {
        getHighEntropyValues: vi.fn().mockResolvedValue({ architecture: 'arm' }),
      },
    });
    expect(await localAgentsApi.detectHighEntropyArchitecture()).toBe('arm64');

    vi.mocked(localAgentsApi.fetchLocalAgentDownloadManifest).mockResolvedValue({
      available: true,
      agentVersion: '1.0.0',
      protocolVersion: '1.0',
      releaseChannel: 'DEVELOPMENT',
      generatedAt: '2026-12-14T00:00:00Z',
      artifacts: [
        {
          os: 'macos',
          arch: 'arm64',
          packageType: 'dmg',
          filename: 'openautomate-local-agent-1.0.0-macos-arm64.dmg',
          sizeBytes: 340000000,
          sha256: '1111aaaa',
          signed: false,
          signatureVerified: false,
          signingStatus: 'UNSIGNED_DEV_BUILD',
          downloadUrl: '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-macos-arm64.dmg',
        },
        {
          os: 'macos',
          arch: 'x86_64',
          packageType: 'dmg',
          filename: 'openautomate-local-agent-1.0.0-macos-x86_64.dmg',
          sizeBytes: 343000000,
          sha256: '2222bbbb',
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
      expect(screen.getAllByText('Recommended')).toHaveLength(1);
    });
    expect(screen.queryByText(/macOS CPU architecture cannot be detected reliably/i)).not.toBeInTheDocument();
  });

  it('recommends Windows MSI on Windows and Linux DEB on Linux', async () => {
    vi.mocked(localAgentsApi.detectUserPlatform).mockReturnValue({
      os: 'windows',
      label: 'Windows',
      arch: 'x86_64',
      archReliable: true,
    });
    vi.mocked(localAgentsApi.fetchLocalAgentDownloadManifest).mockResolvedValue({
      available: true,
      agentVersion: '1.0.0',
      protocolVersion: '1.0',
      releaseChannel: 'DEVELOPMENT',
      generatedAt: '2026-12-14T00:00:00Z',
      artifacts: [
        {
          os: 'windows',
          arch: 'x86_64',
          packageType: 'msi',
          filename: 'openautomate-local-agent-1.0.0-windows-x86_64.msi',
          sizeBytes: 250000000,
          sha256: '3333cccc',
          signed: false,
          signatureVerified: false,
          signingStatus: 'UNSIGNED_DEV_BUILD',
          downloadUrl: '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-windows-x86_64.msi',
        },
        {
          os: 'linux',
          arch: 'x86_64',
          packageType: 'deb',
          filename: 'openautomate-local-agent-1.0.0-linux-x86_64.deb',
          sizeBytes: 260000000,
          sha256: '4444dddd',
          signed: false,
          signatureVerified: false,
          signingStatus: 'UNSIGNED_DEV_BUILD',
          downloadUrl: '/api/v1/downloads/local-agent/artifacts/openautomate-local-agent-1.0.0-linux-x86_64.deb',
        },
      ],
    });

    const { unmount } = render(
      <MemoryRouter>
        <ToastProvider>
          <LocalAgentsPage />
        </ToastProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getAllByText('Recommended')).toHaveLength(1);
    });
    expect(screen.getByText(/Desktop GUI & CLI installers with bundled JDK 21 runtime/i)).toBeInTheDocument();
    unmount();

    vi.mocked(localAgentsApi.detectUserPlatform).mockReturnValue({
      os: 'linux',
      label: 'Linux',
      arch: 'x86_64',
      archReliable: true,
    });
    render(
      <MemoryRouter>
        <ToastProvider>
          <LocalAgentsPage />
        </ToastProvider>
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getAllByText('Recommended')).toHaveLength(1);
    });
  });
});
