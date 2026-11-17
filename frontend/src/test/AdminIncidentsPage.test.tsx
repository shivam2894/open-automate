import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import React from 'react';
import { IncidentsPage } from '../pages/admin/IncidentsPage';
import * as adminIncidentsApi from '../api/adminIncidents';

vi.mock('../api/adminIncidents', () => ({
  fetchIncidents: vi.fn(),
  acknowledgeIncident: vi.fn(),
  investigateIncident: vi.fn(),
  resolveIncident: vi.fn(),
  closeIncident: vi.fn(),
}));

describe('IncidentsPage (Phase 08 Incident Center)', () => {
  const mockIncidents: adminIncidentsApi.IncidentRecord[] = [
    {
      id: 'inc-1',
      fingerprint: 'fp_cpu_spike_01',
      incidentType: 'ALERTMANAGER_ALERT',
      severity: 'CRITICAL',
      sourceService: 'worker-grid',
      title: 'High CPU Spike on Worker Fleet',
      description: 'CPU exceeded 95% threshold for 5m',
      status: 'OPEN',
      firstSeenAt: new Date(Date.now() - 3600000).toISOString(),
      lastSeenAt: new Date().toISOString(),
      createdAt: new Date(Date.now() - 3600000).toISOString(),
      updatedAt: new Date().toISOString(),
    },
    {
      id: 'inc-2',
      fingerprint: 'fp_disk_space_02',
      incidentType: 'ALERTMANAGER_ALERT',
      severity: 'WARNING',
      sourceService: 'storage-service',
      title: 'Disk Usage Warning',
      description: 'Disk usage at 82%',
      status: 'RESOLVED',
      firstSeenAt: new Date(Date.now() - 7200000).toISOString(),
      lastSeenAt: new Date(Date.now() - 3600000).toISOString(),
      resolvedAt: new Date(Date.now() - 1800000).toISOString(),
      resolutionNotes: 'Pruned old workspace artifacts',
      createdAt: new Date(Date.now() - 7200000).toISOString(),
      updatedAt: new Date(Date.now() - 1800000).toISOString(),
    },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(adminIncidentsApi.fetchIncidents).mockResolvedValue(mockIncidents);
  });

  it('renders page header, incident list, and status badges', async () => {
    render(<IncidentsPage />);
    expect(screen.getByText('Infrastructure Incident Center')).toBeInTheDocument();
    expect(screen.getByText('Infrastructure Incident Command & Alert Ledger')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('High CPU Spike on Worker Fleet')).toBeInTheDocument();
      expect(screen.getByText('Disk Usage Warning')).toBeInTheDocument();
    });

    expect(screen.getAllByText('CRITICAL').length).toBeGreaterThan(0);
    expect(screen.getAllByText('WARNING').length).toBeGreaterThan(0);
  });

  it('allows acknowledging an open incident', async () => {
    vi.mocked(adminIncidentsApi.acknowledgeIncident).mockResolvedValue({
      ...mockIncidents[0],
      status: 'ACKNOWLEDGED',
    });

    render(<IncidentsPage />);

    await waitFor(() => {
      expect(screen.getByText('Ack')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Ack'));
    await waitFor(() => {
      expect(adminIncidentsApi.acknowledgeIncident).toHaveBeenCalledWith('inc-1');
    });
  });

  it('opens resolve modal and submits mitigation notes', async () => {
    vi.mocked(adminIncidentsApi.resolveIncident).mockResolvedValue({
      ...mockIncidents[0],
      status: 'RESOLVED',
    });

    render(<IncidentsPage />);

    await waitFor(() => {
      expect(screen.getByText('Resolve')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Resolve'));
    expect(screen.getByText('Resolve Incident')).toBeInTheDocument();

    const textarea = screen.getByPlaceholderText(/Cleared stuck broker consumer/);
    fireEvent.change(textarea, { target: { value: 'Restarted unhealthy pods' } });

    fireEvent.click(screen.getByText('Confirm Resolve'));

    await waitFor(() => {
      expect(adminIncidentsApi.resolveIncident).toHaveBeenCalledWith('inc-1', 'Restarted unhealthy pods');
    });
  });

  it('opens close modal and records post-mortem notes', async () => {
    vi.mocked(adminIncidentsApi.closeIncident).mockResolvedValue({
      ...mockIncidents[1],
      status: 'CLOSED',
    });

    render(<IncidentsPage />);

    await waitFor(() => {
      expect(screen.getByText('Close')).toBeInTheDocument();
    });

    fireEvent.click(screen.getByText('Close'));
    expect(screen.getByText('Administrative Post-Mortem Closure')).toBeInTheDocument();

    const textarea = screen.getByPlaceholderText(/Post-mortem root cause/);
    fireEvent.change(textarea, { target: { value: 'Root cause was large temp files leak. Added auto-cleaner cron.' } });

    fireEvent.click(screen.getByText('Close & Archive'));

    await waitFor(() => {
      expect(adminIncidentsApi.closeIncident).toHaveBeenCalledWith(
        'inc-2',
        'Root cause was large temp files leak. Added auto-cleaner cron.'
      );
    });
  });
});
