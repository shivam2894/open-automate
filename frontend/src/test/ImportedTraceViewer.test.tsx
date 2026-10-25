import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { TraceViewerSection } from '../components/trace/TraceViewerSection';
import { api } from '../api/client';
import { ImportedTrace } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listImportedTraces: vi.fn(),
    importTrace: vi.fn(),
    renameImportedTrace: vi.fn(),
    deleteImportedTrace: vi.fn(),
    getImportedTraceContentUrl: vi.fn(
      (projectId, traceId, download = false) =>
        `/api/v1/projects/${projectId}/traces/imported/${traceId}/content${download ? '?download=true' : ''}`
    ),
    getEmbeddedImportedTraceViewerUrl: vi.fn(
      (projectId, traceId) =>
        `/trace-viewer/index.html?trace=${encodeURIComponent(
          `http://localhost:5173/api/v1/projects/${projectId}/traces/imported/${traceId}/content`
        )}`
    ),
  },
}));

describe('External Playwright Trace Import & Viewer', () => {
  const projectId = 'test-proj-123';

  const mockTraces: ImportedTrace[] = [
    {
      id: 'trace-1',
      projectId,
      name: 'SauceDemo Checkout Flow',
      originalFilename: 'saucedemo-checkout.zip',
      storagePath: 'traces/imported/trace-1/saucedemo-checkout.zip',
      sizeBytes: 1536000,
      sha256Hash: 'abc123hash',
      validationStatus: 'READY',
      browserName: 'chromium',
      browserVersion: '119.0.6045.9',
      traceDurationMs: 4200,
      createdAt: '2026-10-25T10:00:00Z',
      updatedAt: '2026-10-25T10:00:00Z',
      viewerUrl: '/trace-viewer/index.html?trace=%2Fapi%2Fv1%2Fprojects%2Ftest-proj-123%2Ftraces%2Fimported%2Ftrace-1%2Fcontent',
      downloadUrl: '/api/v1/projects/test-proj-123/traces/imported/trace-1/content?download=true',
    },
    {
      id: 'trace-2',
      projectId,
      name: 'Login Error Test',
      originalFilename: 'login-error.zip',
      storagePath: 'traces/imported/trace-2/login-error.zip',
      sizeBytes: 819200,
      sha256Hash: 'def456hash',
      validationStatus: 'READY',
      browserName: 'firefox',
      browserVersion: '120.0',
      traceDurationMs: 1800,
      createdAt: '2026-10-24T12:00:00Z',
      updatedAt: '2026-10-24T12:00:00Z',
      viewerUrl: '/trace-viewer/index.html?trace=%2Fapi%2Fv1%2Fprojects%2Ftest-proj-123%2Ftraces%2Fimported%2Ftrace-2%2Fcontent',
      downloadUrl: '/api/v1/projects/test-proj-123/traces/imported/trace-2/content?download=true',
    },
  ];

  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders loading state initially, then empty state when no traces exist', async () => {
    vi.mocked(api.listImportedTraces).mockResolvedValueOnce([]);

    render(<TraceViewerSection projectId={projectId} />);

    expect(screen.getByText('Loading trace library...')).toBeInTheDocument();

    await waitFor(() => {
      expect(screen.getByText('No Imported Traces Yet')).toBeInTheDocument();
    });

    expect(screen.getByText('Import Your First Trace')).toBeInTheDocument();
  });

  it('displays imported traces table with metadata, source badge, browser, and actions', async () => {
    vi.mocked(api.listImportedTraces).mockResolvedValueOnce(mockTraces);

    render(<TraceViewerSection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('SauceDemo Checkout Flow')).toBeInTheDocument();
      expect(screen.getByText('Login Error Test')).toBeInTheDocument();
    });

    // Check External Import badge
    const badges = screen.getAllByText('External Import');
    expect(badges.length).toBeGreaterThanOrEqual(2);

    // Check browsers
    expect(screen.getByText('chromium 119.0.6045.9')).toBeInTheDocument();
    expect(screen.getByText('firefox 120.0')).toBeInTheDocument();

    // Check durations
    expect(screen.getByText('4.2s')).toBeInTheDocument();
    expect(screen.getByText('1.8s')).toBeInTheDocument();

    // Check sizes
    expect(screen.getByText('1.5 MB')).toBeInTheDocument();
    expect(screen.getByText('800.0 KB')).toBeInTheDocument();

    // Check status
    const readyBadges = screen.getAllByText('Ready');
    expect(readyBadges.length).toBe(2);
  });

  it('filters traces using search bar', async () => {
    vi.mocked(api.listImportedTraces).mockResolvedValueOnce(mockTraces);

    render(<TraceViewerSection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('SauceDemo Checkout Flow')).toBeInTheDocument();
    });

    const searchInput = screen.getByPlaceholderText('Search traces by name or browser...');
    fireEvent.change(searchInput, { target: { value: 'Login' } });

    expect(screen.queryByText('SauceDemo Checkout Flow')).toBeNull();
    expect(screen.getByText('Login Error Test')).toBeInTheDocument();
  });

  it('opens TraceViewerModal when Open Trace is clicked', async () => {
    vi.mocked(api.listImportedTraces).mockResolvedValueOnce(mockTraces);

    render(<TraceViewerSection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('SauceDemo Checkout Flow')).toBeInTheDocument();
    });

    const openButtons = screen.getAllByRole('button', { name: /Open Trace/i });
    fireEvent.click(openButtons[0]);

    // Modal should be open
    await waitFor(() => {
      expect(screen.getByRole('dialog')).toBeInTheDocument();
      expect(screen.getByText('Trace: SauceDemo Checkout Flow')).toBeInTheDocument();
      expect(screen.getByText('Source: External Playwright Import')).toBeInTheDocument();
      expect(screen.getByText('Playwright Trace Viewer v1.48.0')).toBeInTheDocument();
    });

    // Verify iframe has correct viewer URL with absolute origin
    const iframe = screen.getByTitle('Playwright Trace Viewer');
    expect(iframe).toHaveAttribute(
      'src',
      api.getEmbeddedImportedTraceViewerUrl('test-proj-123', mockTraces[0].id)
    );

    // Close modal
    const closeBtn = screen.getByTitle('Close Trace Viewer (Esc)');
    fireEvent.click(closeBtn);

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).toBeNull();
    });
  });

  it('opens rename modal and renames trace successfully', async () => {
    vi.mocked(api.listImportedTraces).mockResolvedValueOnce(mockTraces);

    const updatedTrace: ImportedTrace = {
      ...mockTraces[0],
      name: 'Renamed Checkout Flow',
    };
    vi.mocked(api.renameImportedTrace).mockResolvedValueOnce(updatedTrace);

    render(<TraceViewerSection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('SauceDemo Checkout Flow')).toBeInTheDocument();
    });

    const renameButtons = screen.getAllByTitle('Rename trace');
    fireEvent.click(renameButtons[0]);

    expect(screen.getByText('Rename Imported Trace')).toBeInTheDocument();
    const input = screen.getByDisplayValue('SauceDemo Checkout Flow');
    fireEvent.change(input, { target: { value: 'Renamed Checkout Flow' } });

    const saveBtn = screen.getByRole('button', { name: 'Save Name' });
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(api.renameImportedTrace).toHaveBeenCalledWith(projectId, 'trace-1', 'Renamed Checkout Flow');
      expect(screen.getByText('Renamed Checkout Flow')).toBeInTheDocument();
    });
  });

  it('opens delete confirmation modal and deletes trace', async () => {
    vi.mocked(api.listImportedTraces).mockResolvedValueOnce(mockTraces);
    vi.mocked(api.deleteImportedTrace).mockResolvedValueOnce(undefined);

    render(<TraceViewerSection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('SauceDemo Checkout Flow')).toBeInTheDocument();
    });

    const deleteButtons = screen.getAllByTitle('Delete trace');
    fireEvent.click(deleteButtons[0]);

    expect(screen.getByText('Delete Imported Trace')).toBeInTheDocument();
    expect(screen.getByText(/Are you sure you want to delete/)).toBeInTheDocument();

    const confirmBtn = screen.getByRole('button', { name: 'Delete Trace' });
    fireEvent.click(confirmBtn);

    await waitFor(() => {
      expect(api.deleteImportedTrace).toHaveBeenCalledWith(projectId, 'trace-1');
      expect(screen.queryByText('SauceDemo Checkout Flow')).toBeNull();
    });
  });

  it('handles trace file upload successfully', async () => {
    vi.mocked(api.listImportedTraces)
      .mockResolvedValueOnce([])
      .mockResolvedValueOnce([mockTraces[0]]);

    vi.mocked(api.importTrace).mockResolvedValueOnce(mockTraces[0]);

    render(<TraceViewerSection projectId={projectId} />);

    await waitFor(() => {
      expect(screen.getByText('Import Trace')).toBeInTheDocument();
    });

    // Click Import Trace to toggle upload zone
    fireEvent.click(screen.getByText('Import Trace'));
    expect(screen.getByText('Import External Playwright Trace')).toBeInTheDocument();

    // Select a file
    const file = new File(['fake-zip-data'], 'saucedemo-checkout.zip', { type: 'application/zip' });
    const input = document.getElementById('trace-zip-file-input') as HTMLInputElement;
    Object.defineProperty(input, 'files', { value: [file] });
    fireEvent.change(input);

    await waitFor(() => {
      expect(screen.getByText('saucedemo-checkout.zip')).toBeInTheDocument();
    });

    // Confirm upload
    const uploadBtn = screen.getByRole('button', { name: 'Confirm & Import' });
    fireEvent.click(uploadBtn);

    await waitFor(() => {
      expect(api.importTrace).toHaveBeenCalledWith(projectId, file);
      expect(screen.getByText("Trace 'SauceDemo Checkout Flow' imported successfully.")).toBeInTheDocument();
    });
  });
});
