import React from 'react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { ExecutionTargetSelector } from '../components/execution/ExecutionTargetSelector';
import { AddLocalAgentModal } from '../components/localagent/AddLocalAgentModal';
import { LocalAgentsPage } from '../pages/LocalAgentsPage';
import { ToastProvider } from '../context/ToastContext';
import {
  DEFAULT_EXECUTION_SETTINGS,
  formatExecutionTargetLabel,
  loadExecutionSettings,
  toExecutionRequestPayload,
  toSuiteExecutionPayload,
} from '../utils/executionSettings';
import * as localAgentsApi from '../api/localAgents';
import { LocalAgentSummary } from '../types';

vi.mock('../api/localAgents', async () => {
  const actual = await vi.importActual<typeof import('../api/localAgents')>('../api/localAgents');
  return {
    ...actual,
    fetchLocalAgents: vi.fn(),
    createPairingToken: vi.fn(),
    renameLocalAgent: vi.fn(),
    revokeLocalAgent: vi.fn(),
  };
});

const onlineAgent: LocalAgentSummary = {
  workerId: 'pa-online-1',
  displayName: 'Work MacBook',
  status: 'ONLINE',
  os: 'macOS',
  arch: 'arm64',
  agentVersion: '1.0.0',
  browserCapabilities: [{ browserEngine: 'CHROMIUM', browserVersion: '131' }],
  lastHeartbeatAt: new Date().toISOString(),
  pairedAt: new Date().toISOString(),
};

const offlineAgent: LocalAgentSummary = {
  workerId: 'pa-offline-1',
  displayName: 'Home Linux',
  status: 'OFFLINE',
  os: 'Linux',
  arch: 'x64',
  agentVersion: '1.0.0',
  lastHeartbeatAt: new Date(Date.now() - 120_000).toISOString(),
  pairedAt: new Date().toISOString(),
};

describe('Phase 5: Personal Agent UI & Execution Target Selector', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    window.localStorage.clear();
  });

  it('supports LOCAL_ENGINE, DISTRIBUTED_GRID, and PERSONAL_AGENT selection and payload mapping', () => {
    const onChange = vi.fn();
    render(
      <ExecutionTargetSelector
        executionTarget="DISTRIBUTED_GRID"
        browserEngine="CHROMIUM"
        agentsOverride={[onlineAgent, offlineAgent]}
        onChange={onChange}
      />
    );

    const localRadio = screen.getByRole('radio', { name: /Local Engine/i });
    const gridRadio = screen.getByRole('radio', { name: /Distributed Grid/i });
    const pcRadio = screen.getByRole('radio', { name: /My Local PC/i });

    expect(gridRadio).toHaveAttribute('aria-checked', 'true');
    fireEvent.click(localRadio);
    expect(onChange).toHaveBeenCalledWith(
      expect.objectContaining({ executionTarget: 'LOCAL_ENGINE', distributed: false })
    );

    fireEvent.click(pcRadio);
    expect(onChange).toHaveBeenCalledWith(
      expect.objectContaining({
        executionTarget: 'PERSONAL_AGENT',
        distributed: true,
        targetWorkerId: 'pa-online-1',
      })
    );

    const paReq = toExecutionRequestPayload({
      ...DEFAULT_EXECUTION_SETTINGS,
      executionTarget: 'PERSONAL_AGENT',
      targetWorkerId: 'pa-online-1',
      headless: false,
    });
    expect(paReq.executionTarget).toBe('PERSONAL_AGENT');
    expect(paReq.targetWorkerId).toBe('pa-online-1');
    expect(paReq.headless).toBe(false);

    const suiteReq = toSuiteExecutionPayload({
      ...DEFAULT_EXECUTION_SETTINGS,
      executionTarget: 'PERSONAL_AGENT',
      targetWorkerId: 'pa-online-1',
      headless: false,
    });
    expect(suiteReq.executionTarget).toBe('PERSONAL_AGENT');
    expect(suiteReq.targetWorkerId).toBe('pa-online-1');
  });

  it('disables offline agents, shows browser capability mismatch, and shows suite pinning note', () => {
    render(
      <ExecutionTargetSelector
        executionTarget="PERSONAL_AGENT"
        targetWorkerId="pa-online-1"
        browserEngine="FIREFOX"
        isSuiteMode={true}
        agentsOverride={[onlineAgent, offlineAgent]}
        onChange={vi.fn()}
      />
    );

    const offlineOption = screen.getByRole('option', { name: /Home Linux/i });
    expect(offlineOption).toBeDisabled();
    expect(screen.getByText(/does not report FIREFOX support/i)).toBeInTheDocument();
    expect(screen.getByText(/All tests in this suite will run sequentially on this pinned computer/i)).toBeInTheDocument();
    // Never exposes internal workerId in UI text
    expect(screen.queryByText('pa-online-1')).not.toBeInTheDocument();
  });

  it('preserves historical NULL executionTarget fallback and formats friendly labels', () => {
    expect(formatExecutionTargetLabel({ executionTarget: 'PERSONAL_AGENT', targetAgentName: 'Work MacBook' }))
      .toBe('My Local PC — Work MacBook');
    expect(formatExecutionTargetLabel({ executionTarget: null, distributed: true })).toBe('Distributed Grid');
    expect(formatExecutionTargetLabel({ executionTarget: null, distributed: false })).toBe('Local Engine');

    window.localStorage.setItem('openautomate_execution_settings_v1', JSON.stringify({ distributed: false }));
    const loaded = loadExecutionSettings();
    expect(loaded.executionTarget).toBe('LOCAL_ENGINE');
  });

  it('manages pairing token lifecycle in memory only without persisting to localStorage', async () => {
    vi.mocked(localAgentsApi.createPairingToken).mockResolvedValue({
      pairingCode: 'oap_secret_token_123',
      expiresAt: new Date(Date.now() + 300_000).toISOString(),
      ttlSeconds: 300,
    });
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.assign(navigator, { clipboard: { writeText } });

    const onClose = vi.fn();
    const { rerender } = render(
      <AddLocalAgentModal
        isOpen={true}
        existingWorkerIds={[]}
        onClose={onClose}
        onPaired={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByTestId('pairing-token-value')).toHaveTextContent('oap_secret_token_123');
    });

    expect(window.localStorage.length).toBe(0);
    fireEvent.click(screen.getByRole('button', { name: /Copy pairing token/i }));
    expect(writeText).toHaveBeenCalledWith('oap_secret_token_123');

    rerender(
      <AddLocalAgentModal
        isOpen={false}
        existingWorkerIds={[]}
        onClose={onClose}
        onPaired={vi.fn()}
      />
    );
    expect(screen.queryByTestId('pairing-token-value')).not.toBeInTheDocument();
  });

  it('renders LocalAgentsPage empty state, listing, rename validation, and revoke confirmation', async () => {
    vi.mocked(localAgentsApi.fetchLocalAgents).mockResolvedValueOnce([]);

    render(
      <MemoryRouter>
        <ToastProvider>
          <LocalAgentsPage />
        </ToastProvider>
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText(/No computers paired yet/i)).toBeInTheDocument();
    });

    vi.mocked(localAgentsApi.fetchLocalAgents).mockResolvedValueOnce([onlineAgent, offlineAgent]);
    fireEvent.click(screen.getByRole('button', { name: /Refresh/i }));

    await waitFor(() => {
      expect(screen.getByText('Work MacBook')).toBeInTheDocument();
      expect(screen.getByText('Home Linux')).toBeInTheDocument();
    });

    // Rename
    vi.mocked(localAgentsApi.renameLocalAgent).mockResolvedValue({
      ...onlineAgent,
      displayName: 'Renamed Mac',
    });
    fireEvent.click(screen.getAllByRole('button', { name: /Rename/i })[0]);
    const input = screen.getByLabelText(/Agent display name/i);
    fireEvent.change(input, { target: { value: 'Renamed Mac' } });
    fireEvent.click(screen.getByLabelText(/Save agent name/i));

    await waitFor(() => {
      expect(screen.getByText('Renamed Mac')).toBeInTheDocument();
    });

    // Revoke confirmation
    vi.mocked(localAgentsApi.revokeLocalAgent).mockResolvedValue({ revoked: true, workerId: 'pa-online-1' });
    fireEvent.click(screen.getAllByRole('button', { name: /Revoke Access/i })[0]);
    expect(screen.getByText(/Revoke Local Agent Access\?/i)).toBeInTheDocument();
    const revokeButtons = screen.getAllByRole('button', { name: /^Revoke Access$/i });
    fireEvent.click(revokeButtons[revokeButtons.length - 1]);

    await waitFor(() => {
      expect(screen.queryByText('Renamed Mac')).not.toBeInTheDocument();
    });
  });
});
