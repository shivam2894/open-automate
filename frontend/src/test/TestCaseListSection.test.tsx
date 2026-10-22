import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { TestCaseListSection } from '../components/tests/TestCaseListSection';
import { api } from '../api/client';
import { TestCaseSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listTestCases: vi.fn(),
    getTestCase: vi.fn(),
    createTestCase: vi.fn(),
    updateTestCase: vi.fn(),
    deleteTestCase: vi.fn(),
    duplicateTestCase: vi.fn(),
    validateDraft: vi.fn(),
    listObjects: vi.fn(),
    startExecution: vi.fn(),
    getExecution: vi.fn(),
    listExecutions: vi.fn(),
    getExecutionJsonReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.json`),
    getExecutionHtmlReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.html`),
    getExecutionScreenshotUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/screenshots/${f}`),
    getExecutionTraceUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/traces/${f}`),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockTestCases: TestCaseSummary[] = [
  {
    id: 'tc-001',
    name: 'Verify Login Flow',
    description: 'Verify successful user authentication',
    tags: ['smoke', 'auth'],
    stepCount: 3,
    createdAt: '2026-10-19T10:00:00Z',
    updatedAt: '2026-10-19T10:00:00Z',
  },
  {
    id: 'tc-002',
    name: 'Cart Checkout Verification',
    description: 'Verify items can be checked out',
    tags: ['e2e', 'checkout'],
    stepCount: 5,
    createdAt: '2026-10-19T11:00:00Z',
    updatedAt: '2026-10-19T11:00:00Z',
  },
];

describe('TestCaseListSection', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listTestCases).mockResolvedValue(mockTestCases);
    vi.mocked(api.listObjects).mockResolvedValue([]);
  });

  it('renders loading state and displays test case list with tags and step count', async () => {
    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
      expect(screen.getByText('Cart Checkout Verification')).toBeInTheDocument();
    });

    expect(screen.getByText('3 steps')).toBeInTheDocument();
    expect(screen.getByText('5 steps')).toBeInTheDocument();
    expect(screen.getAllByText('smoke').length).toBeGreaterThan(0);
    expect(screen.getAllByText('auth').length).toBeGreaterThan(0);
    expect(screen.getAllByText('checkout').length).toBeGreaterThan(0);
  });

  it('filters test cases by search query', async () => {
    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    });

    const searchInput = screen.getByPlaceholderText('Search by test case name, tag, description...');
    fireEvent.change(searchInput, { target: { value: 'checkout' } });

    expect(screen.queryByText('Verify Login Flow')).not.toBeInTheDocument();
    expect(screen.getByText('Cart Checkout Verification')).toBeInTheDocument();
  });

  it('filters test cases by selected tag', async () => {
    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    });

    const tagSelect = screen.getByRole('combobox');
    fireEvent.change(tagSelect, { target: { value: 'smoke' } });

    expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    expect(screen.queryByText('Cart Checkout Verification')).not.toBeInTheDocument();
  });

  it('handles duplicate test case flow', async () => {
    vi.mocked(api.duplicateTestCase).mockResolvedValue({
      schemaVersion: '1.0',
      id: 'tc-001-copy',
      name: 'Verify Login Flow (Copy)',
      description: 'Verify successful user authentication',
      tags: ['smoke', 'auth'],
      steps: [],
      createdAt: '2026-10-19T12:00:00Z',
      updatedAt: '2026-10-19T12:00:00Z',
    });

    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    });

    const duplicateButtons = screen.getAllByTitle('Duplicate test case');
    fireEvent.click(duplicateButtons[0]);

    await waitFor(() => {
      expect(api.duplicateTestCase).toHaveBeenCalledWith('proj-123', 'tc-001');
    });
  });

  it('handles delete test case confirmation modal flow', async () => {
    vi.mocked(api.deleteTestCase).mockResolvedValue(undefined);

    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    });

    const deleteButton = screen.getByLabelText('Delete Verify Login Flow');
    fireEvent.click(deleteButton);

    await waitFor(() => {
      expect(screen.getByText(/Are you sure you want to delete test case/)).toBeInTheDocument();
    });

    const confirmButton = screen.getByRole('button', { name: 'Delete Test Case' });
    fireEvent.click(confirmButton);

    await waitFor(() => {
      expect(api.deleteTestCase).toHaveBeenCalledWith('proj-123', 'tc-001');
    });
  });

  it('renders empty state when no test cases exist', async () => {
    vi.mocked(api.listTestCases).mockResolvedValue([]);

    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Test Cases repository is empty')).toBeInTheDocument();
    });

    expect(screen.getByRole('button', { name: 'Create Test Case' })).toBeInTheDocument();
  });

  it('renders error state on API failure and retries', async () => {
    vi.mocked(api.listTestCases).mockRejectedValueOnce(new Error('Network error'));

    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Network error')).toBeInTheDocument();
    });

    const retryBtn = screen.getByRole('button', { name: /Retry/i });
    vi.mocked(api.listTestCases).mockResolvedValue(mockTestCases);
    fireEvent.click(retryBtn);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    });
  });

  it('triggers execution when clicking execute button on test case card', async () => {
    vi.mocked(api.listTestCases).mockResolvedValue(mockTestCases);
    vi.mocked(api.startExecution).mockResolvedValue({
      executionId: 'exec-new',
      projectId: 'proj-123',
      testCaseId: 'tc-001',
      testCaseName: 'Verify Login Flow',
      status: 'RUNNING',
      durationMs: 0,
      stepResults: [],
    });
    vi.mocked(api.getExecution).mockResolvedValue({
      executionId: 'exec-new',
      projectId: 'proj-123',
      testCaseId: 'tc-001',
      testCaseName: 'Verify Login Flow',
      status: 'PASSED',
      durationMs: 1200,
      stepResults: [],
    });

    render(<TestCaseListSection projectId="proj-123" />);

    await waitFor(() => {
      expect(screen.getByText('Verify Login Flow')).toBeInTheDocument();
    });

    const executeBtn = screen.getByRole('button', { name: 'Execute Verify Login Flow' });
    fireEvent.click(executeBtn);

    await waitFor(() => {
      expect(api.startExecution).toHaveBeenCalledWith(
        'proj-123',
        'tc-001',
        expect.objectContaining({
          headless: true,
          captureScreenshotsOnFailure: true,
          traceRecordingMode: 'ON_FAILURE',
        })
      );
    });
  });
});
