import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { GridQueuePage } from '../pages/admin/GridQueuePage';
import * as gridAdminApi from '../api/gridAdmin';
import { GridQueueItem } from '../types/grid';

vi.mock('../api/gridAdmin', () => ({
  fetchGridQueue: vi.fn(),
  cancelQueuedExecution: vi.fn(),
}));

const mockQueueItems: GridQueueItem[] = [
  {
    queueId: 'q-11111111-2222-3333-4444-555555555555',
    executionId: 'exec-aaa-111',
    projectId: 'demo-project',
    priority: 10,
    requiredBrowserEngine: 'CHROMIUM',
    status: 'QUEUED',
    attempts: 0,
    maxAttempts: 3,
    enqueuedAt: new Date(Date.now() - 30000).toISOString(),
    nextVisibleAt: new Date(Date.now() - 30000).toISOString(),
    queuedDurationMs: 30000,
  },
  {
    queueId: 'q-66666666-7777-8888-9999-000000000000',
    executionId: 'exec-bbb-222',
    projectId: 'e2e-project',
    priority: 5,
    requiredBrowserEngine: 'FIREFOX',
    status: 'CLAIMED',
    attempts: 1,
    maxAttempts: 3,
    assignedWorkerId: 'worker-firefox-1',
    enqueuedAt: new Date(Date.now() - 120000).toISOString(),
    nextVisibleAt: new Date(Date.now() - 120000).toISOString(),
    queuedDurationMs: 120000,
  },
];

describe('GridQueuePage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders queue items and summary statistics', async () => {
    vi.mocked(gridAdminApi.fetchGridQueue).mockResolvedValueOnce(mockQueueItems);

    render(
      <MemoryRouter>
        <GridQueuePage />
      </MemoryRouter>
    );

    expect(screen.getByText(/Distributed Execution Dispatch Queue/i)).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('exec-aaa-111')).toBeInTheDocument();
      expect(screen.getByText('exec-bbb-222')).toBeInTheDocument();
    });

    // Check engines & statuses
    expect(screen.getAllByText('CHROMIUM').length).toBeGreaterThanOrEqual(1);
    expect(screen.getAllByText('FIREFOX').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('worker-firefox-1')).toBeInTheDocument();
  });

  it('filters queue items by status and search query', async () => {
    vi.mocked(gridAdminApi.fetchGridQueue).mockResolvedValue(mockQueueItems);

    render(
      <MemoryRouter>
        <GridQueuePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('exec-aaa-111')).toBeInTheDocument();
      expect(screen.getByText('exec-bbb-222')).toBeInTheDocument();
    });

    // Search for e2e-project
    const searchInput = screen.getByPlaceholderText(/search by queue id, execution id/i);
    fireEvent.change(searchInput, { target: { value: 'e2e-project' } });

    expect(screen.queryByText('exec-aaa-111')).not.toBeInTheDocument();
    expect(screen.getByText('exec-bbb-222')).toBeInTheDocument();
  });

  it('cancels and dequeues execution with confirmation modal', async () => {
    vi.mocked(gridAdminApi.fetchGridQueue).mockResolvedValue(mockQueueItems);
    vi.mocked(gridAdminApi.cancelQueuedExecution).mockResolvedValueOnce();

    render(
      <MemoryRouter>
        <GridQueuePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('exec-aaa-111')).toBeInTheDocument();
    });

    // Click Cancel button on first item
    const cancelBtns = screen.getAllByRole('button', { name: /^Cancel$/i });
    fireEvent.click(cancelBtns[0]);

    // Modal opens
    expect(screen.getByText('Cancel Queued Task')).toBeInTheDocument();
    expect(screen.getByText(/Are you sure you want to dequeue and cancel execution/i)).toBeInTheDocument();

    // Confirm cancellation
    const confirmBtn = screen.getByRole('button', { name: /Yes, Dequeue/i });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(gridAdminApi.cancelQueuedExecution).toHaveBeenCalledWith('exec-aaa-111');
    });

    // Verify item is removed from view and success message appears
    await waitFor(() => {
      expect(screen.getByText(/Execution exec-aaa-111 was cancelled and dequeued/i)).toBeInTheDocument();
      expect(screen.queryByText('exec-aaa-111')).not.toBeInTheDocument();
    });
  });

  it('does not render Cancel button for COMPLETED or DEAD_LETTER items', async () => {
    const finishedItems: GridQueueItem[] = [
      {
        queueId: 'q-completed',
        executionId: 'exec-completed-1',
        projectId: 'demo-project',
        priority: 10,
        requiredBrowserEngine: 'CHROMIUM',
        status: 'COMPLETED',
        attempts: 1,
        maxAttempts: 3,
        nextVisibleAt: new Date().toISOString(),
        enqueuedAt: new Date().toISOString(),
      },
      {
        queueId: 'q-deadletter',
        executionId: 'exec-deadletter-1',
        projectId: 'demo-project',
        priority: 10,
        requiredBrowserEngine: 'CHROMIUM',
        status: 'DEAD_LETTER',
        attempts: 3,
        maxAttempts: 3,
        nextVisibleAt: new Date().toISOString(),
        enqueuedAt: new Date().toISOString(),
      },
    ];

    vi.mocked(gridAdminApi.fetchGridQueue).mockResolvedValueOnce(finishedItems);

    render(
      <MemoryRouter>
        <GridQueuePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('exec-completed-1')).toBeInTheDocument();
      expect(screen.getByText('exec-deadletter-1')).toBeInTheDocument();
    });

    expect(screen.queryByRole('button', { name: /^Cancel$/i })).not.toBeInTheDocument();
  });

  it('displays empty state when no tasks are queued', async () => {
    vi.mocked(gridAdminApi.fetchGridQueue).mockResolvedValueOnce([]);

    render(
      <MemoryRouter>
        <GridQueuePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('Dispatch queue is empty')).toBeInTheDocument();
    });
  });

  it('renders enterprise informational tooltips for metrics and execution ledger', async () => {
    vi.mocked(gridAdminApi.fetchGridQueue).mockResolvedValueOnce(mockQueueItems);

    render(
      <MemoryRouter>
        <GridQueuePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByText('exec-aaa-111')).toBeInTheDocument();
    });

    // Check metric tooltip titles & content
    expect(screen.getByText('Persistent Queue Ledger Total')).toBeInTheDocument();
    expect(screen.getByText('Active Distributed Concurrency')).toBeInTheDocument();
    expect(screen.getByText('Pending Dispatch Backlog')).toBeInTheDocument();
    expect(screen.getByText('Fault-Tolerant Exponential Backoff')).toBeInTheDocument();
    expect(screen.getByText('Distributed Execution Ledger')).toBeInTheDocument();
  });
});
