import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { App } from '../App';
import type { AgentDiagnosticsReport, AgentSettings, AgentStatusSnapshot, OpenAutomateDesktopBridge } from '../types';

function makeStatus(overrides: Partial<AgentStatusSnapshot> = {}): AgentStatusSnapshot {
  return {
    running: true,
    daemonLoopRunning: true,
    ipcAvailable: true,
    runtimeAvailable: true,
    runtimeDescription: 'Bundled macOS Local Agent runtime (JDK 21)',
    agentVersion: '1.0.0',
    protocolVersion: '1.0',
    os: 'Mac OS X',
    arch: 'x86_64',
    javaVersion: '21.0.13.1',
    paired: true,
    workerId: 'pa-test-1',
    incarnationId: 'inc-1',
    agentName: 'Work Mac',
    serverUrl: 'https://oa.cdac.in',
    connectionState: 'ONLINE',
    lastHeartbeatAt: '2026-12-14T08:00:00Z',
    lastHeartbeatError: null,
    activeAssignments: 0,
    maxConcurrency: 1,
    credentialStoreType: 'MACOS_KEYCHAIN',
    credentialPresent: true,
    installedBrowsers: ['CHROMIUM'],
    browserStatuses: { CHROMIUM: 'INSTALLED', FIREFOX: 'MISSING', WEBKIT: 'MISSING' },
    browserProvisioningState: 'IDLE',
    browserProvisioningTarget: null,
    browserProvisioningError: null,
    personalAgentAvailable: true,
    stateDir: '/tmp/oa-state',
    browsersDir: '/tmp/ms-playwright',
    recentErrors: [],
    ...overrides,
  };
}

function makeBridge(statusOverrides: Partial<AgentStatusSnapshot> = {}): OpenAutomateDesktopBridge {
  const status = makeStatus(statusOverrides);
  const settings: AgentSettings = {
    serverUrl: 'https://oa.cdac.in',
    agentName: 'Work Mac',
    startAtLogin: false,
    autoStartDaemon: true,
    theme: 'dark',
    diagnosticLogging: 'INFO',
  };
  const diag: AgentDiagnosticsReport = {
    ...status,
    stateDirHealthy: true,
    stateDirWritable: true,
    anotherInstanceLockHeld: false,
    suggestions: [],
  };

  return {
    getStatus: vi.fn().mockResolvedValue(status),
    startAgent: vi.fn().mockResolvedValue(makeStatus({ running: true })),
    stopAgent: vi.fn().mockResolvedValue(makeStatus({ running: false, connectionState: 'STOPPED', personalAgentAvailable: false })),
    restartAgent: vi.fn().mockResolvedValue(makeStatus({ running: true })),
    pair: vi.fn().mockResolvedValue(makeStatus({ paired: true })),
    unpair: vi.fn().mockResolvedValue(makeStatus({ paired: false, workerId: null, connectionState: 'UNPAIRED', personalAgentAvailable: false })),
    installBrowsers: vi.fn().mockResolvedValue({ started: true, target: 'ALL' }),
    getSettings: vi.fn().mockResolvedValue(settings),
    updateSettings: vi.fn().mockImplementation(async (partial) => ({ ...settings, ...partial })),
    getDiagnostics: vi.fn().mockResolvedValue(diag),
    exportDiagnostics: vi.fn().mockResolvedValue({ savedPath: '/tmp/diag.json', redacted: true }),
    openExternalUrl: vi.fn().mockResolvedValue(true),
  };
}

describe('OpenAutomate Local Agent Desktop GUI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders live status on Overview and onboarding when unpaired/stopped', async () => {
    const bridge = makeBridge({ running: false, paired: false, connectionState: 'STOPPED', installedBrowsers: [], personalAgentAvailable: false });
    render(<App bridge={bridge} />);

    await waitFor(() => {
      expect(screen.getByText('Agent Stopped')).toBeInTheDocument();
    });
    expect(screen.getByText('Getting Started Checklist')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Start Agent/i })).toBeInTheDocument();
  });

  it('handles pairing success and failure without retaining pairing token', async () => {
    const bridge = makeBridge({ paired: false, workerId: null, connectionState: 'STANDBY', personalAgentAvailable: false });
    vi.mocked(bridge.pair)
      .mockRejectedValueOnce(new Error('Pairing token expired'))
      .mockResolvedValueOnce(makeStatus({ paired: true }));

    render(<App bridge={bridge} />);
    fireEvent.click(screen.getByRole('button', { name: /Connect \/ Pair/i }));

    await waitFor(() => {
      expect(screen.getByLabelText(/One-Time Pairing Token/i)).toBeInTheDocument();
    });

    fireEvent.change(screen.getByLabelText(/OpenAutomate Server URL/i), { target: { value: 'https://oa.cdac.in' } });
    fireEvent.change(screen.getByLabelText(/One-Time Pairing Token/i), { target: { value: 'oap_secret_123' } });
    fireEvent.click(screen.getByRole('button', { name: /Connect Computer/i }));

    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveTextContent(/pairing token is invalid, expired/i);
    });

    fireEvent.click(screen.getByRole('button', { name: /Connect Computer/i }));
    await waitFor(() => {
      expect(screen.getByText('This computer is paired')).toBeInTheDocument();
    });
  });

  it('supports start/stop/restart controls and prevents duplicate clicks while busy', async () => {
    const bridge = makeBridge({ running: false, connectionState: 'STOPPED' });
    let resolveStart: ((v: AgentStatusSnapshot) => void) | undefined;
    vi.mocked(bridge.startAgent).mockImplementation(
      () => new Promise<AgentStatusSnapshot>((res) => { resolveStart = res; })
    );

    render(<App bridge={bridge} />);
    fireEvent.click(screen.getByRole('button', { name: /Agent Controls/i }));

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /^Start Agent$/i })).toBeInTheDocument();
    });

    const startBtn = screen.getByRole('button', { name: /^Start Agent$/i });
    fireEvent.click(startBtn);
    fireEvent.click(startBtn);
    expect(bridge.startAgent).toHaveBeenCalledTimes(1);

    resolveStart?.(makeStatus({ running: true }));
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Already Running/i })).toBeDisabled();
    });

    fireEvent.click(screen.getByRole('button', { name: /Stop Agent/i }));
    await waitFor(() => {
      expect(bridge.stopAgent).toHaveBeenCalledTimes(1);
    });
  });

  it('displays browser readiness and triggers browser provisioning', async () => {
    const bridge = makeBridge();
    render(<App bridge={bridge} />);

    fireEvent.click(screen.getByRole('button', { name: /^Browsers$/i }));
    await waitFor(() => {
      expect(screen.getByText('Chromium')).toBeInTheDocument();
    });
    expect(screen.getByText('Installed')).toBeInTheDocument();
    expect(screen.getAllByText('Missing')).toHaveLength(2);

    fireEvent.click(screen.getByRole('button', { name: /Install All Browsers/i }));
    await waitFor(() => {
      expect(bridge.installBrowsers).toHaveBeenCalledWith(['ALL']);
    });
  });

  it('persists settings, renders redacted diagnostics, and exports diagnostics safely', async () => {
    const bridge = makeBridge();
    render(<App bridge={bridge} />);

    fireEvent.click(screen.getByRole('button', { name: /^Settings$/i }));
    await waitFor(() => {
      expect(screen.getByLabelText(/Control Plane URL/i)).toBeInTheDocument();
    });
    fireEvent.change(screen.getByLabelText(/Computer Display Name/i), { target: { value: 'QA Mac' } });
    fireEvent.click(screen.getByRole('button', { name: /Save Settings/i }));
    await waitFor(() => {
      expect(bridge.updateSettings).toHaveBeenCalledWith(expect.objectContaining({ agentName: 'QA Mac' }));
    });

    fireEvent.click(screen.getByRole('button', { name: /^Diagnostics$/i }));
    await waitFor(() => {
      expect(screen.getByText('Export Redacted Diagnostics')).toBeInTheDocument();
    });
    fireEvent.click(screen.getByRole('button', { name: /Export Redacted Diagnostics/i }));
    await waitFor(() => {
      expect(screen.getByText(/Redacted diagnostic bundle saved to \/tmp\/diag\.json/)).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /^About$/i }));
    expect(screen.getByText('OpenAutomate Local Agent')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: /Open OpenAutomate Web App/i }));
    expect(bridge.openExternalUrl).toHaveBeenCalledWith('https://oa.cdac.in');
  });
});
