import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { GridWorkersPage } from '../pages/admin/GridWorkersPage';
import * as gridAdminApi from '../api/gridAdmin';
import { GridWorkerSummary } from '../types/grid';

vi.mock('../api/gridAdmin', () => ({
  fetchGridWorkers: vi.fn(),
  fetchGridWorker: vi.fn(),
  drainGridWorker: vi.fn(),
  resumeGridWorker: vi.fn(),
  terminateGridWorker: vi.fn(),
}));

const mockWorkers: GridWorkerSummary[] = [
  {
    workerId: 'worker-chrom-1',
    workerIncarnationId: 'inc-11111111-2222-3333-4444-555555555555',
    hostname: 'linux-worker-01.grid.internal',
    ipAddress: '10.0.0.101',
    os: 'Linux',
    osVersion: 'AlmaLinux 10',
    architecture: 'x86_64',
    cpuCores: 8,
    memoryMb: 16384,
    status: 'ONLINE',
    maxConcurrency: 4,
    activeConcurrency: 1,
    registeredAt: new Date(Date.now() - 3600000).toISOString(),
    lastHeartbeatAt: new Date(Date.now() - 5000).toISOString(),
    capabilities: [
      {
        browserEngine: 'CHROMIUM',
        browserVersion: '1.48.0',
        supportsHeadless: true,
        supportsHeaded: true,
      },
    ],
  },
  {
    workerId: 'worker-firefox-1',
    workerIncarnationId: 'inc-66666666-7777-8888-9999-000000000000',
    hostname: 'linux-worker-02.grid.internal',
    ipAddress: '10.0.0.102',
    os: 'Linux',
    osVersion: 'AlmaLinux 10',
    architecture: 'x86_64',
    cpuCores: 8,
    memoryMb: 16384,
    status: 'DRAINING',
    maxConcurrency: 2,
    activeConcurrency: 0,
    registeredAt: new Date(Date.now() - 7200000).toISOString(),
    lastHeartbeatAt: new Date(Date.now() - 8000).toISOString(),
    capabilities: [
      {
        browserEngine: 'FIREFOX',
        browserVersion: '1.48.0',
        supportsHeadless: true,
        supportsHeaded: true,
      },
    ],
  },
];

describe('GridWorkersPage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders workers list and overall capacity statistics', async () => {
    vi.mocked(gridAdminApi.fetchGridWorkers).mockResolvedValueOnce(mockWorkers);

    render(
      <MemoryRouter>
        <GridWorkersPage />
      </MemoryRouter>
    );

    expect(screen.getByText(/Distributed Execution Grid — Workers/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('worker-chrom-1')).toBeInTheDocument();
      expect(screen.getByText('worker-firefox-1')).toBeInTheDocument();
    });

    // Check hostnames and capabilities
    expect(screen.getByText(/linux-worker-01\.grid\.internal/)).toBeInTheDocument();
    expect(screen.getByText(/linux-worker-02\.grid\.internal/)).toBeInTheDocument();
    expect(screen.getAllByText('CHROMIUM').length).toBeGreaterThanOrEqual(1);
    expect(screen.getAllByText('FIREFOX').length).toBeGreaterThanOrEqual(1);
  });

  it('handles drain and resume worker lifecycle actions', async () => {
    vi.mocked(gridAdminApi.fetchGridWorkers).mockResolvedValue(mockWorkers);
    vi.mocked(gridAdminApi.drainGridWorker).mockResolvedValueOnce({
      ...mockWorkers[0],
      status: 'DRAINING',
    });
    vi.mocked(gridAdminApi.resumeGridWorker).mockResolvedValueOnce({
      ...mockWorkers[1],
      status: 'ONLINE',
    });

    render(
      <MemoryRouter>
        <GridWorkersPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('worker-chrom-1')).toBeInTheDocument();
    });

    // Find Drain button for worker-chrom-1
    const drainBtn = screen.getByRole('button', { name: /^Drain$/i });
    fireEvent.click(drainBtn);

    await waitFor(() => {
      expect(gridAdminApi.drainGridWorker).toHaveBeenCalledWith('worker-chrom-1');
    });

    // Find Resume button for draining worker
    const resumeBtns = screen.getAllByRole('button', { name: /^Resume$/i });
    fireEvent.click(resumeBtns[0]);

    await waitFor(() => {
      expect(gridAdminApi.resumeGridWorker).toHaveBeenCalled();
    });
  });

  it('handles terminate confirmation modal and termination', async () => {
    vi.mocked(gridAdminApi.fetchGridWorkers).mockResolvedValue(mockWorkers);
    vi.mocked(gridAdminApi.terminateGridWorker).mockResolvedValueOnce({
      ...mockWorkers[0],
      status: 'TERMINATED',
    });

    render(
      <MemoryRouter>
        <GridWorkersPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('worker-chrom-1')).toBeInTheDocument();
    });

    // Click terminate icon button for worker-chrom-1
    const terminateBtns = screen.getAllByTitle('Terminate worker');
    fireEvent.click(terminateBtns[0]);

    // Modal opens
    expect(screen.getByText('Administrative fencing confirmation')).toBeInTheDocument();
    expect(screen.getByText(/Are you sure you want to terminate worker/i)).toBeInTheDocument();

    // Confirm terminate
    const confirmBtn = screen.getByRole('button', { name: /Yes, Terminate/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(gridAdminApi.terminateGridWorker).toHaveBeenCalledWith('worker-chrom-1');
    });
  });

  it('toggles include terminated filter and requests updated data', async () => {
    vi.mocked(gridAdminApi.fetchGridWorkers).mockResolvedValue(mockWorkers);

    render(
      <MemoryRouter>
        <GridWorkersPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(gridAdminApi.fetchGridWorkers).toHaveBeenCalledWith(false);
    });

    // Toggle include terminated
    const includeTerminatedCheckbox = screen.getByRole('checkbox', { name: /include terminated/i });
    fireEvent.click(includeTerminatedCheckbox);

    await waitFor(() => {
      expect(gridAdminApi.fetchGridWorkers).toHaveBeenCalledWith(true);
    });
  });

  it('opens details slide-out drawer when details button is clicked', async () => {
    vi.mocked(gridAdminApi.fetchGridWorkers).mockResolvedValue(mockWorkers);

    render(
      <MemoryRouter>
        <GridWorkersPage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('worker-chrom-1')).toBeInTheDocument();
    });

    // Click details button for worker-chrom-1
    const detailsBtns = screen.getAllByRole('button', { name: /^Details$/i });
    fireEvent.click(detailsBtns[0]);

    await waitFor(() => {
      expect(screen.getByText(/Incarnation ID:/i)).toBeInTheDocument();
      expect(screen.getByText('inc-11111111-2222-3333-4444-555555555555')).toBeInTheDocument();
    });
  });
});
