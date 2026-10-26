import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { AdminMaintenancePage } from '../pages/AdminMaintenancePage';
import { api } from '../api/client';
import {
  OrphanedDirectoryInfo,
  QuarantinedDirectoryInfo,
  QuarantinedPageResponse,
} from '../types';

vi.mock('../api/client', () => ({
  api: {
    listQuarantinedDirectories: vi.fn(),
    listOrphanedDirectories: vi.fn(),
    quarantineOrphanedDirectory: vi.fn(),
    purgeQuarantinedDirectory: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number) {
      super(message);
      this.status = status;
    }
  },
}));

const mockQuarantined: QuarantinedDirectoryInfo[] = [
  {
    quarantineId: 'valid-orphan_1793005000000_abcd1234',
    originalDirName: 'valid-orphan',
    quarantinedAt: '2026-10-26T12:00:00Z',
    quarantinedBy: 'admin@openautomate.local',
    classification: 'EMPTY_CONTAINER',
    reason: 'Manual administrative cleanup',
    directorySizeBytes: 1048576, // 1 MB
    fileCount: 5,
    metadataValid: true,
    purgeEligible: true,
    ineligibilityReason: null,
  },
  {
    quarantineId: 'corrupt-orphan_1793005000000_efgh5678',
    originalDirName: 'corrupt-orphan',
    quarantinedAt: '2026-10-26T11:00:00Z',
    quarantinedBy: 'system',
    classification: 'UNRECOGNIZED_CONTENTS',
    reason: 'Corrupted metadata test',
    directorySizeBytes: 2048,
    fileCount: 1,
    metadataValid: false,
    purgeEligible: false,
    ineligibilityReason: 'Missing or corrupt canonical metadata file (.quarantine-info.json)',
  },
];

const mockQuarantinedPage: QuarantinedPageResponse = {
  content: mockQuarantined,
  page: 0,
  size: 15,
  totalElements: 2,
  totalPages: 1,
  last: true,
};

const mockOrphans: OrphanedDirectoryInfo[] = [
  {
    dirName: 'stray-workspace-1',
    path: '/data/workspace/stray-workspace-1',
    classification: 'EMPTY_CONTAINER',
    hasLease: false,
    leaseExpired: false,
    lastModified: '2026-10-26T10:00:00Z',
  },
  {
    dirName: 'active-lease-dir',
    path: '/data/workspace/active-lease-dir',
    classification: 'LEGITIMATE_TEST_PROJECT',
    hasLease: true,
    leaseExpired: false,
    lastModified: '2026-10-26T11:30:00Z',
  },
];

describe('AdminMaintenancePage', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listQuarantinedDirectories).mockResolvedValue(mockQuarantinedPage);
    vi.mocked(api.listOrphanedDirectories).mockResolvedValue(mockOrphans);
  });

  it('renders header, tabs, and quarantine inventory correctly', async () => {
    render(<AdminMaintenancePage />);

    expect(screen.getByText('Workspace Maintenance Dashboard')).toBeInTheDocument();
    expect(screen.getByText('Quarantine Staging')).toBeInTheDocument();
    expect(screen.getByText('Detected Orphans')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('valid-orphan')).toBeInTheDocument();
      expect(screen.getByText('corrupt-orphan')).toBeInTheDocument();
    });

    expect(screen.getByText('Purge Eligible')).toBeInTheDocument();
    expect(screen.getByText('Ineligible for Purge')).toBeInTheDocument();
    expect(screen.getByText('Missing or corrupt canonical metadata file (.quarantine-info.json)')).toBeInTheDocument();
  });

  it('disables purge button for ineligible entry and enables for eligible entry', async () => {
    render(<AdminMaintenancePage />);

    await waitFor(() => {
      expect(screen.getByText('valid-orphan')).toBeInTheDocument();
    });

    const purgeButtons = screen.getAllByRole('button', { name: /purge/i });
    // First entry is eligible -> enabled
    expect(purgeButtons[0]).not.toBeDisabled();
    // Second entry is ineligible -> disabled
    expect(purgeButtons[1]).toBeDisabled();
  });

  it('opens and closes metadata details modal', async () => {
    render(<AdminMaintenancePage />);

    await waitFor(() => {
      expect(screen.getByText('valid-orphan')).toBeInTheDocument();
    });

    const detailButtons = screen.getAllByRole('button', { name: /details/i });
    fireEvent.click(detailButtons[0]);

    expect(screen.getByText('Quarantined Workspace Details')).toBeInTheDocument();
    expect(screen.getByText('Manual administrative cleanup')).toBeInTheDocument();

    const closeBtn = screen.getByRole('button', { name: /close/i });
    fireEvent.click(closeBtn);

    expect(screen.queryByText('Quarantined Workspace Details')).not.toBeInTheDocument();
  });

  it('switches to Detected Orphans tab and can quarantine an orphan', async () => {
    vi.mocked(api.quarantineOrphanedDirectory).mockResolvedValue({
      dirName: 'stray-workspace-1',
      quarantinedPath: '/data/workspace/.quarantine/stray-workspace-1_q',
      status: 'QUARANTINED',
      message: 'Directory successfully quarantined',
    });

    render(<AdminMaintenancePage />);

    const orphansTab = screen.getByRole('button', { name: /detected orphans/i });
    fireEvent.click(orphansTab);

    await waitFor(() => {
      expect(screen.getByText('stray-workspace-1')).toBeInTheDocument();
      expect(screen.getByText('active-lease-dir')).toBeInTheDocument();
      expect(screen.getByText('Active Lease')).toBeInTheDocument();
    });

    const quarantineBtn = screen.getByTestId('quarantine-btn-stray-workspace-1');
    fireEvent.click(quarantineBtn);

    await waitFor(() => {
      expect(api.quarantineOrphanedDirectory).toHaveBeenCalledWith('stray-workspace-1');
      expect(screen.getByText(/Successfully quarantined directory 'stray-workspace-1'/)).toBeInTheDocument();
    });
  });

  it('enforces two-step typed confirmation for permanent purge', async () => {
    vi.mocked(api.purgeQuarantinedDirectory).mockResolvedValue();

    render(<AdminMaintenancePage />);

    await waitFor(() => {
      expect(screen.getByText('valid-orphan')).toBeInTheDocument();
    });

    // Click Purge on first entry
    const purgeButtons = screen.getAllByRole('button', { name: /purge/i });
    fireEvent.click(purgeButtons[0]);

    // Modal opens
    expect(screen.getByText('Permanent Purge Confirmation')).toBeInTheDocument();
    const confirmBtn = screen.getByTestId('confirm-purge-btn');
    const input = screen.getByTestId('purge-confirm-input');

    // Confirm button is disabled initially
    expect(confirmBtn).toBeDisabled();

    // Type incorrect text
    fireEvent.change(input, { target: { value: 'wrong-name' } });
    expect(confirmBtn).toBeDisabled();

    // Type matching directory name
    fireEvent.change(input, { target: { value: 'valid-orphan' } });
    expect(confirmBtn).not.toBeDisabled();

    // Submit purge
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.purgeQuarantinedDirectory).toHaveBeenCalledWith(
        'valid-orphan_1793005000000_abcd1234',
        'valid-orphan'
      );
      expect(screen.queryByText('Permanent Purge Confirmation')).not.toBeInTheDocument();
      expect(screen.getByText(/Quarantined directory 'valid-orphan' permanently purged/)).toBeInTheDocument();
    });
  });

  it('displays error in purge modal if purge API fails', async () => {
    const { ApiClientError } = await import('../api/client');
    vi.mocked(api.purgeQuarantinedDirectory).mockRejectedValue(
      new ApiClientError('Quarantine entry is locked by concurrent operation', 400)
    );

    render(<AdminMaintenancePage />);

    await waitFor(() => {
      expect(screen.getByText('valid-orphan')).toBeInTheDocument();
    });

    const purgeButtons = screen.getAllByRole('button', { name: /purge/i });
    fireEvent.click(purgeButtons[0]);

    const input = screen.getByTestId('purge-confirm-input');
    fireEvent.change(input, { target: { value: 'valid-orphan' } });

    const confirmBtn = screen.getByTestId('confirm-purge-btn');
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(screen.getByText('Quarantine entry is locked by concurrent operation')).toBeInTheDocument();
      expect(screen.getByText('Permanent Purge Confirmation')).toBeInTheDocument();
    });
  });
});
