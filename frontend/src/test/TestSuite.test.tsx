import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { TestSuiteListSection } from '../components/suites/TestSuiteListSection';
import { TestSuiteEditorModal } from '../components/suites/TestSuiteEditorModal';
import { SuiteExecutionModal } from '../components/suites/SuiteExecutionModal';
import { api } from '../api/client';
import { TestSuite, TestCaseSummary, SuiteExecutionResult } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listTestSuites: vi.fn(),
    getTestSuite: vi.fn(),
    createTestSuite: vi.fn(),
    updateTestSuite: vi.fn(),
    deleteTestSuite: vi.fn(),
    duplicateTestSuite: vi.fn(),
    reorderTestCases: vi.fn(),
    validateTestSuite: vi.fn(),
    startSuiteExecution: vi.fn(),
    getSuiteExecution: vi.fn(),
    listSuiteExecutions: vi.fn(),
    listAllProjectSuiteExecutions: vi.fn(),
    listTestCases: vi.fn(),
    getExecution: vi.fn(),
    validateDataset: vi.fn(),
    previewDataset: vi.fn(),
    listDatasets: vi.fn().mockResolvedValue([]),
    listDatasetMappings: vi.fn().mockResolvedValue([]),
    getSuiteHtmlReportUrl: vi.fn((p, s, e) => `/api/v1/projects/${p}/suites/${s}/executions/${e}/report.html`),
    getSuiteJsonReportUrl: vi.fn((p, s, e) => `/api/v1/projects/${p}/suites/${s}/executions/${e}/report.json`),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockSuites: TestSuite[] = [
  {
    schemaVersion: '1.0',
    id: 'suite-001',
    name: 'Smoke Test Suite',
    description: 'Critical path tests',
    tags: ['smoke', 'core'],
    failurePolicy: 'CONTINUE_ON_FAILURE',
    browserMode: 'ISOLATED',
    testCasesCount: 2,
    testCases: [
      { id: 'l-1', testCaseId: 'tc-1', testCaseName: 'Login Test', order: 1, exists: true },
      { id: 'l-2', testCaseId: 'tc-2', testCaseName: 'Checkout Test', order: 2, exists: true },
    ],
    createdAt: '2026-10-20T10:00:00Z',
    updatedAt: '2026-10-20T10:00:00Z',
  },
  {
    schemaVersion: '1.0',
    id: 'suite-002',
    name: 'Strict Payment Suite',
    description: 'Payment flow that stops on first failure',
    tags: ['payment'],
    failurePolicy: 'STOP_ON_FAILURE',
    browserMode: 'SHARED_SESSION',
    testCasesCount: 1,
    testCases: [
      { id: 'l-3', testCaseId: 'tc-3', testCaseName: 'Authorize Payment', order: 1, exists: true },
    ],
    createdAt: '2026-10-20T11:00:00Z',
    updatedAt: '2026-10-20T11:00:00Z',
  },
];

const mockProjectTestCases: TestCaseSummary[] = [
  {
    id: 'tc-1',
    name: 'Login Test',
    description: 'Tests authentication',
    tags: ['auth'],
    stepCount: 3,
    createdAt: '2026-10-19T10:00:00Z',
    updatedAt: '2026-10-19T10:00:00Z',
  },
  {
    id: 'tc-2',
    name: 'Checkout Test',
    description: 'Tests shopping checkout',
    tags: ['cart'],
    stepCount: 4,
    createdAt: '2026-10-19T10:00:00Z',
    updatedAt: '2026-10-19T10:00:00Z',
  },
];

describe('Stage 7: Test Suites Frontend', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listTestSuites).mockResolvedValue(mockSuites);
    vi.mocked(api.listAllProjectSuiteExecutions).mockResolvedValue([]);
    vi.mocked(api.listTestCases).mockResolvedValue(mockProjectTestCases);
  });

  describe('TestSuiteListSection', () => {
    it('renders test suite list with failure policies and test case counts', async () => {
      render(<TestSuiteListSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('Smoke Test Suite')).toBeInTheDocument();
        expect(screen.getByText('Strict Payment Suite')).toBeInTheDocument();
      });

      expect(screen.getByText('Continue on Failure')).toBeInTheDocument();
      expect(screen.getByText('Stop on Failure')).toBeInTheDocument();
      expect(screen.getByText('2 Test Cases')).toBeInTheDocument();
      expect(screen.getByText('1 Test Cases')).toBeInTheDocument();
    });

    it('renders empty state when no test suites exist', async () => {
      vi.mocked(api.listTestSuites).mockResolvedValue([]);

      render(<TestSuiteListSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('No Test Suites Created Yet')).toBeInTheDocument();
      });
      expect(screen.getByText('Create First Test Suite')).toBeInTheDocument();
    });

    it('handles suite duplication', async () => {
      const duplicatedSuite: TestSuite = {
        ...mockSuites[0],
        id: 'suite-dup',
        name: 'Smoke Test Suite (Copy)',
      };
      vi.mocked(api.duplicateTestSuite).mockResolvedValue(duplicatedSuite);

      render(<TestSuiteListSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('Smoke Test Suite')).toBeInTheDocument();
      });

      const duplicateButtons = screen.getAllByTitle('Duplicate Suite');
      fireEvent.click(duplicateButtons[0]);

      await waitFor(() => {
        expect(api.duplicateTestSuite).toHaveBeenCalledWith('proj-1', 'suite-001');
        expect(screen.getByText('Smoke Test Suite (Copy)')).toBeInTheDocument();
      });
    });

    it('handles suite deletion with confirmation', async () => {
      vi.mocked(api.deleteTestSuite).mockResolvedValue();

      render(<TestSuiteListSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('Smoke Test Suite')).toBeInTheDocument();
      });

      const deleteButtons = screen.getAllByTitle('Delete Suite');
      fireEvent.click(deleteButtons[0]);

      // Confirm modal opens
      expect(screen.getByText('Delete Test Suite')).toBeInTheDocument();

      const modalConfirmButtons = screen.getAllByRole('button', { name: 'Delete Suite' });
      fireEvent.click(modalConfirmButtons[modalConfirmButtons.length - 1]);

      await waitFor(() => {
        expect(api.deleteTestSuite).toHaveBeenCalledWith('proj-1', 'suite-001');
      });
    });

    it('initiates sequential execution when Run Suite is clicked', async () => {
      const execResult: SuiteExecutionResult = {
        suiteExecutionId: 'sexec-100',
        projectId: 'proj-1',
        suiteId: 'suite-001',
        suiteName: 'Smoke Test Suite',
        status: 'RUNNING',
        failurePolicy: 'CONTINUE_ON_FAILURE',
        browserMode: 'ISOLATED',
        durationMs: 0,
        totalTestCases: 2,
        passedCount: 0,
        failedCount: 0,
        notRunCount: 0,
        currentTestCaseIndex: 1,
        currentTestCaseName: 'Login Test',
        testCaseResults: [],
      };
      vi.mocked(api.startSuiteExecution).mockResolvedValue(execResult);
      vi.mocked(api.getSuiteExecution).mockResolvedValue(execResult);

      render(<TestSuiteListSection projectId="proj-1" />);

      await waitFor(() => {
        expect(screen.getByText('Smoke Test Suite')).toBeInTheDocument();
      });

      const runButtons = screen.getAllByTitle('Run all test cases in this suite sequentially');
      fireEvent.click(runButtons[0]);

      await waitFor(() => {
        expect(api.startSuiteExecution).toHaveBeenCalledWith(
          'proj-1',
          'suite-001',
          expect.objectContaining({
            headless: true,
            captureScreenshotsOnFailure: true,
            traceRecordingMode: 'ON_FAILURE',
          })
        );
        expect(screen.getByText('ID: sexec-100')).toBeInTheDocument();
      });
    });
  });

  describe('TestSuiteEditorModal', () => {
    it('creates a new test suite with test cases and failure policy', async () => {
      const onSaved = vi.fn();
      const onClose = vi.fn();

      const createdSuite: TestSuite = {
        schemaVersion: '1.0',
        id: 'suite-new',
        name: 'New Regression Suite',
        tags: ['regression'],
        failurePolicy: 'STOP_ON_FAILURE',
        browserMode: 'ISOLATED',
        testCasesCount: 2,
        testCases: [
          { id: 'link-1', testCaseId: 'tc-1', testCaseName: 'Login Test', order: 1, exists: true },
          { id: 'link-2', testCaseId: 'tc-2', testCaseName: 'Checkout Test', order: 2, exists: true },
        ],
        createdAt: '2026-10-20T12:00:00Z',
        updatedAt: '2026-10-20T12:00:00Z',
      };
      vi.mocked(api.createTestSuite).mockResolvedValue(createdSuite);

      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId={null}
          onClose={onClose}
          onSaved={onSaved}
        />
      );

      await waitFor(() => {
        expect(screen.getByPlaceholderText('e.g. Smoke_Regression_Suite')).toBeInTheDocument();
      });

      // Fill in Name
      fireEvent.change(screen.getByPlaceholderText('e.g. Smoke_Regression_Suite'), {
        target: { value: 'New Regression Suite' },
      });

      // Select Stop on Failure
      const stopRadio = screen.getByLabelText(/Stop on Failure/i);
      fireEvent.click(stopRadio);

      // Add Test Case 1
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      // Select and add Test Case 2
      const select = screen.getByRole('combobox');
      fireEvent.change(select, { target: { value: 'tc-2' } });
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      expect(screen.getByText('Sequential Test Cases (2)')).toBeInTheDocument();

      // Submit
      fireEvent.click(screen.getByRole('button', { name: 'Create Suite' }));

      await waitFor(() => {
        expect(api.createTestSuite).toHaveBeenCalledWith('proj-1', {
          name: 'New Regression Suite',
          description: undefined,
          tags: [],
          failurePolicy: 'STOP_ON_FAILURE',
          browserMode: 'ISOLATED',
          browser: 'CHROMIUM',
          parallelWorkers: 1,
          testCaseIds: ['tc-1', 'tc-2'],
        });
        expect(onSaved).toHaveBeenCalledWith(createdSuite);
        expect(onClose).toHaveBeenCalled();
      });
    });

    it('creates a test suite with SHARED_SESSION browser execution mode', async () => {
      const onSaved = vi.fn();
      const onClose = vi.fn();

      const createdSuite: TestSuite = {
        schemaVersion: '1.0',
        id: 'suite-shared',
        name: 'Shared Session Suite',
        tags: [],
        failurePolicy: 'CONTINUE_ON_FAILURE',
        browserMode: 'SHARED_SESSION',
        parallelWorkers: 1,
        testCasesCount: 1,
        testCases: [
          { id: 'link-1', testCaseId: 'tc-1', testCaseName: 'Login Test', order: 1, exists: true },
        ],
        createdAt: '2026-10-20T12:00:00Z',
        updatedAt: '2026-10-20T12:00:00Z',
      };
      vi.mocked(api.createTestSuite).mockResolvedValue(createdSuite);

      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId={null}
          onClose={onClose}
          onSaved={onSaved}
        />
      );

      await waitFor(() => {
        expect(screen.getByPlaceholderText('e.g. Smoke_Regression_Suite')).toBeInTheDocument();
      });

      fireEvent.change(screen.getByPlaceholderText('e.g. Smoke_Regression_Suite'), {
        target: { value: 'Shared Session Suite' },
      });

      // Select Shared Session browser mode
      const sharedRadio = screen.getByLabelText(/Shared Session/i);
      fireEvent.click(sharedRadio);

      // Verify Shared Session Incompatibility notice is shown
      expect(screen.getByText(/Shared Session Incompatibility/i)).toBeInTheDocument();

      // Add Test Case 1
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      // Submit
      fireEvent.click(screen.getByRole('button', { name: 'Create Suite' }));

      await waitFor(() => {
        expect(api.createTestSuite).toHaveBeenCalledWith('proj-1', {
          name: 'Shared Session Suite',
          description: undefined,
          tags: [],
          failurePolicy: 'CONTINUE_ON_FAILURE',
          browserMode: 'SHARED_SESSION',
          browser: 'CHROMIUM',
          parallelWorkers: 1,
          testCaseIds: ['tc-1'],
        });
        expect(onSaved).toHaveBeenCalledWith(createdSuite);
        expect(onClose).toHaveBeenCalled();
      });
    });

    it('creates a test suite with parallelWorkers = 4 in ISOLATED mode', async () => {
      const onSaved = vi.fn();
      const onClose = vi.fn();

      const createdSuite: TestSuite = {
        schemaVersion: '1.0',
        id: 'suite-parallel',
        name: 'Parallel Smoke Suite',
        tags: [],
        failurePolicy: 'CONTINUE_ON_FAILURE',
        browserMode: 'ISOLATED',
        parallelWorkers: 4,
        testCasesCount: 2,
        testCases: [
          { id: 'link-1', testCaseId: 'tc-1', testCaseName: 'TC 1', order: 1, exists: true },
          { id: 'link-2', testCaseId: 'tc-2', testCaseName: 'TC 2', order: 2, exists: true },
        ],
        createdAt: '2026-10-24T12:00:00Z',
        updatedAt: '2026-10-24T12:00:00Z',
      };
      vi.mocked(api.createTestSuite).mockResolvedValue(createdSuite);

      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId={null}
          onClose={onClose}
          onSaved={onSaved}
        />
      );

      await waitFor(() => {
        expect(screen.getByPlaceholderText('e.g. Smoke_Regression_Suite')).toBeInTheDocument();
      });

      fireEvent.change(screen.getByPlaceholderText('e.g. Smoke_Regression_Suite'), {
        target: { value: 'Parallel Smoke Suite' },
      });

      // Adjust slider to 4 workers
      const slider = screen.getByRole('slider');
      fireEvent.change(slider, { target: { value: '4' } });

      expect(screen.getByText('Parallel (4 workers)')).toBeInTheDocument();

      // Add Test Cases
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));
      fireEvent.change(screen.getByRole('combobox'), { target: { value: 'tc-2' } });
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      // Submit
      fireEvent.click(screen.getByRole('button', { name: 'Create Suite' }));

      await waitFor(() => {
        expect(api.createTestSuite).toHaveBeenCalledWith('proj-1', {
          name: 'Parallel Smoke Suite',
          description: undefined,
          tags: [],
          failurePolicy: 'CONTINUE_ON_FAILURE',
          browserMode: 'ISOLATED',
          browser: 'CHROMIUM',
          parallelWorkers: 4,
          testCaseIds: ['tc-1', 'tc-2'],
        });
      });
    });

    it('supports reordering test cases with Move Up and Move Down', async () => {
      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId={null}
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByRole('combobox')).toBeInTheDocument();
      });

      // Add TC 1 and TC 2
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));
      fireEvent.change(screen.getByRole('combobox'), { target: { value: 'tc-2' } });
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      const moveDownButtons = screen.getAllByTitle('Move Down');
      expect(moveDownButtons[0]).not.toBeDisabled();

      // Move TC 1 down
      fireEvent.click(moveDownButtons[0]);

      // Now TC 2 should be first in the reordered list
      const orderedLinks = screen.getAllByText(/^tc-[12]$/);
      expect(orderedLinks[0].textContent).toBe('tc-2');
      expect(orderedLinks[1].textContent).toBe('tc-1');
    });

    it('prevents adding duplicate test case references', async () => {
      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId={null}
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByRole('button', { name: /Add Test Case/i })).toBeInTheDocument();
      });

      // Add TC 1
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      // Attempt to add TC 1 again
      fireEvent.click(screen.getByRole('button', { name: /Add Test Case/i }));

      expect(screen.getByText(/This test case is already added to the suite/i)).toBeInTheDocument();
    });
  });

  describe('SuiteExecutionModal', () => {
    it('displays live progress and test case statuses with stop reason', async () => {
      const stoppedExecution: SuiteExecutionResult = {
        suiteExecutionId: 'sexec-stopped',
        projectId: 'proj-1',
        suiteId: 'suite-002',
        suiteName: 'Strict Payment Suite',
        status: 'FAILED',
        failurePolicy: 'STOP_ON_FAILURE',
        browserMode: 'SHARED_SESSION',
        durationMs: 1420,
        totalTestCases: 2,
        passedCount: 0,
        failedCount: 1,
        notRunCount: 1,
        currentTestCaseIndex: 0,
        stopReason: 'Execution stopped at test case #1 due to STOP_ON_FAILURE policy',
        testCaseResults: [
          {
            order: 1,
            testCaseId: 'tc-1',
            testCaseName: 'Authorize Payment',
            executionId: 'exec-tc-1',
            status: 'FAILED',
            durationMs: 1420,
            errorMessage: 'Gateway connection failed',
          },
          {
            order: 2,
            testCaseId: 'tc-2',
            testCaseName: 'Send Receipt',
            executionId: null,
            status: 'NOT_RUN',
            durationMs: 0,
          },
        ],
      };

      vi.mocked(api.getSuiteExecution).mockResolvedValue(stoppedExecution);

      render(
        <SuiteExecutionModal
          isOpen={true}
          projectId="proj-1"
          suiteId="suite-002"
          executionId="sexec-stopped"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Execution Aborted Early')).toBeInTheDocument();
        expect(screen.getByText('Execution stopped at test case #1 due to STOP_ON_FAILURE policy')).toBeInTheDocument();
      });

      expect(screen.getByText('Gateway connection failed')).toBeInTheDocument();
      expect(screen.getByText('NOT RUN')).toBeInTheDocument();
      expect(screen.getByText('Inspect Result')).toBeInTheDocument();
    });

    it('displays parallel workers badge and parallel execution breakdown header', async () => {
      const parallelExecution: SuiteExecutionResult = {
        suiteExecutionId: 'sexec-parallel',
        projectId: 'proj-1',
        suiteId: 'suite-003',
        suiteName: 'Fast Parallel Suite',
        status: 'RUNNING',
        failurePolicy: 'CONTINUE_ON_FAILURE',
        browserMode: 'ISOLATED',
        parallelWorkers: 4,
        durationMs: 2100,
        totalTestCases: 4,
        passedCount: 1,
        failedCount: 0,
        notRunCount: 0,
        currentTestCaseIndex: 2,
        testCaseResults: [
          {
            order: 1,
            testCaseId: 'tc-1',
            testCaseName: 'TC 1',
            executionId: 'exec-tc-1',
            status: 'PASSED',
            durationMs: 950,
          },
          {
            order: 2,
            testCaseId: 'tc-2',
            testCaseName: 'TC 2',
            executionId: 'exec-tc-2',
            status: 'RUNNING',
            durationMs: 0,
          },
          {
            order: 3,
            testCaseId: 'tc-3',
            testCaseName: 'TC 3',
            executionId: 'exec-tc-3',
            status: 'RUNNING',
            durationMs: 0,
          },
          {
            order: 4,
            testCaseId: 'tc-4',
            testCaseName: 'TC 4',
            executionId: null,
            status: 'QUEUED',
            durationMs: 0,
          },
        ],
      };

      vi.mocked(api.getSuiteExecution).mockResolvedValue(parallelExecution);

      render(
        <SuiteExecutionModal
          isOpen={true}
          projectId="proj-1"
          suiteId="suite-003"
          executionId="sexec-parallel"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Parallel (4 workers)')).toBeInTheDocument();
        expect(screen.getByText('Parallel Test Cases Execution Breakdown (4 workers)')).toBeInTheDocument();
        expect(screen.getByText(/Executing in parallel \(4 workers\) — 1 of 4 finished/i)).toBeInTheDocument();
      });
    });

    it('renders data-driven iteration badges and masked iteration summaries in suite execution', async () => {
      const dataDrivenExecution: SuiteExecutionResult = {
        suiteExecutionId: 'sexec-data-driven',
        projectId: 'proj-1',
        suiteId: 'suite-001',
        suiteName: 'Data Driven Suite',
        status: 'PASSED',
        failurePolicy: 'CONTINUE_ON_FAILURE',
        browserMode: 'ISOLATED',
        durationMs: 4500,
        totalTestCases: 2,
        passedCount: 2,
        failedCount: 0,
        notRunCount: 0,
        currentTestCaseIndex: 2,
        testCaseResults: [
          {
            order: 1,
            testCaseId: 'tc-login',
            testCaseName: 'Login Test [1/2]',
            executionId: 'exec-1',
            status: 'PASSED',
            durationMs: 2100,
            iterationIndex: 1,
            totalIterations: 2,
            iterationDataSummary: 'username=admin, password=[MASKED]',
            datasetPath: 'data/users.csv',
            datasetSha256: 'abc123456789',
          },
          {
            order: 2,
            testCaseId: 'tc-login',
            testCaseName: 'Login Test [2/2]',
            executionId: 'exec-2',
            status: 'PASSED',
            durationMs: 2400,
            iterationIndex: 2,
            totalIterations: 2,
            iterationDataSummary: 'username=guest, password=[MASKED]',
            datasetPath: 'data/users.csv',
            datasetSha256: 'abc123456789',
          },
        ],
      };

      vi.mocked(api.getSuiteExecution).mockResolvedValue(dataDrivenExecution);

      render(
        <SuiteExecutionModal
          isOpen={true}
          projectId="proj-1"
          suiteId="suite-001"
          executionId="sexec-data-driven"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        // Main screen displays exactly one summary card for the test case
        expect(screen.getByText('Login Test')).toBeInTheDocument();
        expect(screen.getByText(/2 \/ 2 iterations completed/)).toBeInTheDocument();
        expect(screen.getByText(/2 Passed/)).toBeInTheDocument();
        // Flat iteration cards are NOT rendered on the main screen
        expect(screen.queryByText('Login Test [1/2]')).not.toBeInTheDocument();
        expect(screen.queryByText('Login Test [2/2]')).not.toBeInTheDocument();
      });

      // Clicking View Iterations opens the detailed iteration view
      const viewIterBtn = screen.getByRole('button', { name: /View Iterations \(2\)/i });
      fireEvent.click(viewIterBtn);

      await waitFor(() => {
        expect(screen.getByText('#1')).toBeInTheDocument();
        expect(screen.getByText('#2')).toBeInTheDocument();
        // Replaced inline dataset summaries with View Dataset action buttons
        expect(screen.getAllByRole('button', { name: /View Dataset/i })).toHaveLength(2);
      });

      // Clicking View Dataset opens the dedicated dataset viewer modal
      fireEvent.click(screen.getAllByRole('button', { name: /View Dataset/i })[0]);
      await waitFor(() => {
        expect(screen.getByText(/Iteration #1/i)).toBeInTheDocument();
        expect(screen.getByText('username')).toBeInTheDocument();
        expect(screen.getByText('admin')).toBeInTheDocument();
        expect(screen.getByText('[MASKED]')).toBeInTheDocument();
      });
    });

    it('configures Centralized Data Provider in TestSuiteEditorModal', async () => {
      vi.mocked(api.listTestCases).mockResolvedValue([
        { id: 'tc-1', name: 'Login Test', description: '', tags: [], stepCount: 2, createdAt: '', updatedAt: '' },
      ]);
      vi.mocked(api.getTestSuite).mockResolvedValue(mockSuites[0]);
      vi.mocked(api.listDatasets).mockResolvedValue([
        {
          id: 'ds-1',
          projectId: 'proj-1',
          name: 'users.csv',
          format: 'CSV',
          sizeBytes: 1024,
          rowCount: 3,
          columns: ['username', 'password', 'role'],
          sha256: '9f86d081884c7d65',
          version: 1,
          createdAt: '2026-10-25T01:00:00Z',
          updatedAt: '2026-10-25T01:00:00Z',
        },
      ]);

      render(
        <TestSuiteEditorModal
          isOpen={true}
          projectId="proj-1"
          suiteId="suite-001"
          onClose={vi.fn()}
          onSaved={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByDisplayValue('Smoke Test Suite')).toBeInTheDocument();
      });

      // Find the first "Data Provider" button on the first link
      const dpButtons = screen.getAllByRole('button', { name: /Data Provider/i });
      expect(dpButtons.length).toBeGreaterThan(0);
      fireEvent.click(dpButtons[0]);

      // Now Data-Driven Test Configuration drawer should be expanded
      await waitFor(() => {
        expect(screen.getByText('Data-Driven Test Configuration')).toBeInTheDocument();
      });

      // Select dataset from dropdown
      const select = screen.getByDisplayValue('-- Choose a Dataset --');
      fireEvent.change(select, { target: { value: 'ds-1' } });

      await waitFor(() => {
        expect(screen.getAllByText(/users\.csv/i).length).toBeGreaterThan(0);
        expect(screen.getAllByText(/3 rows/i).length).toBeGreaterThan(0);
        expect(screen.getByText(/3 columns/i)).toBeInTheDocument();
        expect(screen.getByText(/Columns: username, password, role/i)).toBeInTheDocument();
      });
    });
  });
});
