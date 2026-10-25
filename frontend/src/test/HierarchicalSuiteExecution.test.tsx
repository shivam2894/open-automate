import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { SuiteExecutionModal } from '../components/suites/SuiteExecutionModal';
import { api } from '../api/client';
import { SuiteExecutionResult, TestCaseExecutionSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getSuiteExecution: vi.fn(),
    cancelSuiteExecution: vi.fn(),
    getSuiteHtmlReportUrl: vi.fn(() => 'http://localhost/report.html'),
    getSuiteJsonReportUrl: vi.fn(() => 'http://localhost/report.json'),
    getExecution: vi.fn(),
  },
}));

describe('Hierarchical Data-Driven Test Suite Execution UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('renders existing non-data-driven UI when no test case in suite has a Data Provider', async () => {
    const nonDataDrivenResult: SuiteExecutionResult = {
      suiteExecutionId: 'sexec-standard',
      projectId: 'proj-1',
      suiteId: 'suite-std',
      suiteName: 'Standard Regression Suite',
      status: 'PASSED',
      failurePolicy: 'CONTINUE_ON_FAILURE',
      browserMode: 'ISOLATED',
      durationMs: 3200,
      totalTestCases: 2,
      passedCount: 2,
      failedCount: 0,
      notRunCount: 0,
      currentTestCaseIndex: 2,
      dataDriven: false,
      testCaseResults: [
        {
          order: 1,
          testCaseId: 'tc-home',
          testCaseName: 'Home Page Load',
          executionId: 'exec-h',
          status: 'PASSED',
          durationMs: 1500,
        },
        {
          order: 2,
          testCaseId: 'tc-nav',
          testCaseName: 'Navigation Bar Check',
          executionId: 'exec-n',
          status: 'PASSED',
          durationMs: 1700,
        },
      ],
    };

    vi.mocked(api.getSuiteExecution).mockResolvedValue(nonDataDrivenResult);

    render(
      <SuiteExecutionModal
        isOpen={true}
        projectId="proj-1"
        suiteId="suite-std"
        executionId="sexec-standard"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Standard Regression Suite')).toBeInTheDocument();
      expect(screen.getByText('Home Page Load')).toBeInTheDocument();
      expect(screen.getByText('Navigation Bar Check')).toBeInTheDocument();
      // Should NOT show data-driven summary indicators
      expect(screen.queryByText(/Data-Driven \(/)).not.toBeInTheDocument();
      expect(screen.queryByText(/iterations completed/)).not.toBeInTheDocument();
    });
  });

  it('renders one summary card per configured test case instead of 50 separate cards for a 50-iteration test case', async () => {
    // Generate 50 iterations: 20 passed, 4 failed, 3 running, 23 pending
    const iterations: TestCaseExecutionSummary[] = [];
    for (let i = 1; i <= 50; i++) {
      let st: any = 'QUEUED';
      if (i <= 20) st = 'PASSED';
      else if (i <= 24) st = 'FAILED';
      else if (i <= 27) st = 'RUNNING';

      iterations.push({
        order: i,
        testCaseId: 'tc-search',
        testCaseName: `Product Search [${i}/50]`,
        executionId: i <= 24 ? `exec-${i}` : null,
        status: st,
        durationMs: i <= 24 ? 800 : 0,
        iterationIndex: i,
        totalIterations: 50,
        iterationDataSummary: `query=item_${i}, price=10`,
        datasetPath: 'datasets/products.csv',
      });
    }

    const dataDriven50: SuiteExecutionResult = {
      suiteExecutionId: 'sexec-50',
      projectId: 'proj-1',
      suiteId: 'suite-50',
      suiteName: 'Product Search Stress Suite',
      status: 'RUNNING',
      failurePolicy: 'CONTINUE_ON_FAILURE',
      browserMode: 'ISOLATED',
      durationMs: 25000,
      totalTestCases: 50,
      passedCount: 20,
      failedCount: 4,
      notRunCount: 23,
      currentTestCaseIndex: 27,
      dataDriven: true,
      datasetPath: 'datasets/products.csv',
      testCaseResults: iterations,
    };

    vi.mocked(api.getSuiteExecution).mockResolvedValue(dataDriven50);

    render(
      <SuiteExecutionModal
        isOpen={true}
        projectId="proj-1"
        suiteId="suite-50"
        executionId="sexec-50"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      // Exactly ONE top-level card for the test case
      expect(screen.getByText('Product Search')).toBeInTheDocument();
      // Does NOT render 50 separate cards on main screen
      expect(screen.queryByText('Product Search [1/50]')).not.toBeInTheDocument();
      expect(screen.queryByText('Product Search [50/50]')).not.toBeInTheDocument();

      // Progress calculation requirement:
      // Completed = 20 Passed + 4 Failed = 24 (Running iterations are NOT completed!)
      expect(screen.getByText(/24 \/ 50 iterations completed \(48%\)/)).toBeInTheDocument();
      expect(screen.getByText(/20 Passed/)).toBeInTheDocument();
      expect(screen.getByText(/4 Failed/)).toBeInTheDocument();
      expect(screen.getByText(/3 Running/)).toBeInTheDocument();
      expect(screen.getByText(/23 Pending/)).toBeInTheDocument();

      // Check header aggregate counters
      expect(screen.getByText('Total Units')).toBeInTheDocument();
      expect(screen.getByText('50')).toBeInTheDocument(); // 50 planned units
    });
  });

  it('renders mixed suites correctly: data-driven (50 iters), non-data-driven (1 unit), data-driven (10 iters) -> 3 summary cards', async () => {
    const mixedSummaries: TestCaseExecutionSummary[] = [];

    // Case 1: 50 iterations
    for (let i = 1; i <= 50; i++) {
      mixedSummaries.push({
        order: i,
        testCaseId: 'tc-case1',
        testCaseName: `Customer Onboarding [${i}/50]`,
        executionId: `exec-c1-${i}`,
        status: 'PASSED',
        durationMs: 500,
        iterationIndex: i,
        totalIterations: 50,
        datasetPath: 'datasets/customers.csv',
      });
    }

    // Case 2: Non-data-driven single unit
    mixedSummaries.push({
      order: 51,
      testCaseId: 'tc-case2',
      testCaseName: 'Admin Smoke Health Check',
      executionId: 'exec-c2-single',
      status: 'PASSED',
      durationMs: 1200,
    });

    // Case 3: 10 iterations (all queued)
    for (let j = 1; j <= 10; j++) {
      mixedSummaries.push({
        order: 51 + j,
        testCaseId: 'tc-case3',
        testCaseName: `Billing Invoice Check [${j}/10]`,
        executionId: null,
        status: 'QUEUED',
        durationMs: 0,
        iterationIndex: j,
        totalIterations: 10,
        datasetPath: 'datasets/invoices.csv',
      });
    }

    const mixedSuite: SuiteExecutionResult = {
      suiteExecutionId: 'sexec-mixed',
      projectId: 'proj-1',
      suiteId: 'suite-mix',
      suiteName: 'Enterprise Mixed Workflow Suite',
      status: 'RUNNING',
      failurePolicy: 'CONTINUE_ON_FAILURE',
      browserMode: 'ISOLATED',
      durationMs: 27000,
      totalTestCases: 61,
      passedCount: 51,
      failedCount: 0,
      notRunCount: 10,
      currentTestCaseIndex: 51,
      dataDriven: true,
      testCaseResults: mixedSummaries,
    };

    vi.mocked(api.getSuiteExecution).mockResolvedValue(mixedSuite);

    render(
      <SuiteExecutionModal
        isOpen={true}
        projectId="proj-1"
        suiteId="suite-mix"
        executionId="sexec-mixed"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      // Exactly 3 test case cards on screen
      expect(screen.getByText('Customer Onboarding')).toBeInTheDocument();
      expect(screen.getByText('Admin Smoke Health Check')).toBeInTheDocument();
      expect(screen.getByText('Billing Invoice Check')).toBeInTheDocument();

      // Case 2 is represented as single execution unit
      expect(screen.getByText('Single Execution')).toBeInTheDocument();

      // Case 1 and Case 3 have View Iterations buttons
      expect(screen.getByRole('button', { name: /View Iterations \(50\)/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /View Iterations \(10\)/i })).toBeInTheDocument();

      // Unified suite execution metrics: Total planned units = 50 + 1 + 10 = 61
      expect(screen.getByText('61')).toBeInTheDocument();
      // Completed units = 50 + 1 = 51 completed out of 61 (84%)
      expect(screen.getByText(/51 of 61 complete/)).toBeInTheDocument();
    });
  });

  it('supports pagination, status filtering, and search in the iteration detail view', async () => {
    // 30 iterations for test case
    const iters: TestCaseExecutionSummary[] = [];
    for (let i = 1; i <= 30; i++) {
      const isFailed = i === 5 || i === 12;
      iters.push({
        order: i,
        testCaseId: 'tc-flow',
        testCaseName: `Auth Flow [${i}/30]`,
        executionId: `exec-${i}`,
        status: isFailed ? 'FAILED' : 'PASSED',
        errorMessage: isFailed ? `Auth error on row ${i}` : null,
        durationMs: 700,
        iterationIndex: i,
        totalIterations: 30,
        iterationDataSummary: i === 5 ? 'username=hacker, role=blocked' : `username=user_${i}, role=member`,
        datasetPath: 'users.csv',
      });
    }

    const suiteResult: SuiteExecutionResult = {
      suiteExecutionId: 'sexec-paging',
      projectId: 'proj-1',
      suiteId: 'suite-p',
      suiteName: 'Paging Suite',
      status: 'FAILED',
      failurePolicy: 'CONTINUE_ON_FAILURE',
      browserMode: 'ISOLATED',
      durationMs: 21000,
      totalTestCases: 30,
      passedCount: 28,
      failedCount: 2,
      notRunCount: 0,
      currentTestCaseIndex: 30,
      dataDriven: true,
      testCaseResults: iters,
    };

    vi.mocked(api.getSuiteExecution).mockResolvedValue(suiteResult);

    render(
      <SuiteExecutionModal
        isOpen={true}
        projectId="proj-1"
        suiteId="suite-p"
        executionId="sexec-paging"
        onClose={vi.fn()}
      />
    );

    // Open iteration detail modal
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /View Iterations \(30\)/i })).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /View Iterations \(30\)/i }));

    // Modal dialog is open
    await waitFor(() => {
      expect(screen.getByRole('dialog', { name: /Dataset Iterations for Auth Flow/i })).toBeInTheDocument();
      // Default page size is 20, so #1 through #20 are visible
      expect(screen.getByText('#1')).toBeInTheDocument();
      expect(screen.getByText('#20')).toBeInTheDocument();
      expect(screen.queryByText('#25')).not.toBeInTheDocument(); // On page 2
    });

    // Test Pagination: click Next
    const nextBtn = screen.getByRole('button', { name: /Next/i });
    fireEvent.click(nextBtn);

    await waitFor(() => {
      expect(screen.getByText('#21')).toBeInTheDocument();
      expect(screen.getByText('#30')).toBeInTheDocument();
      expect(screen.queryByText('#1')).not.toBeInTheDocument();
    });

    // Test Status Filter: click Failed
    const failedFilterBtn = screen.getByRole('button', { name: /Failed \(2\)/i });
    fireEvent.click(failedFilterBtn);

    await waitFor(() => {
      expect(screen.getByText('#5')).toBeInTheDocument();
      expect(screen.getByText('#12')).toBeInTheDocument();
      expect(screen.queryByText('#1')).not.toBeInTheDocument();
    });

    // Test Search input: type hacker
    const searchInput = screen.getByPlaceholderText(/Search iterations/i);
    fireEvent.change(searchInput, { target: { value: 'hacker' } });

    await waitFor(() => {
      expect(screen.getByText('#5')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /View Dataset/i })).toBeInTheDocument();
      expect(screen.queryByText('#12')).not.toBeInTheDocument();
    });

    // Clicking View Dataset opens modal and displays the variables
    fireEvent.click(screen.getByRole('button', { name: /View Dataset/i }));
    await waitFor(() => {
      expect(screen.getByText(/Iteration #5/i)).toBeInTheDocument();
      expect(screen.getByText('username')).toBeInTheDocument();
      expect(screen.getByText('hacker')).toBeInTheDocument();
    });

    // Close the dataset viewer modal
    const closeDatasetModalBtn = screen.getByRole('button', { name: /Close dialog/i });
    fireEvent.click(closeDatasetModalBtn);

    // Close iteration modal using Done button
    const doneBtn = screen.getByRole('button', { name: /Done/i });
    fireEvent.click(doneBtn);

    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: /Dataset Iterations for Auth Flow/i })).not.toBeInTheDocument();
      // Main suite screen remains intact
      expect(screen.getByText('Paging Suite')).toBeInTheDocument();
    });
  });

  it('clicking Inspect Result in iteration detail modal triggers result inspection for the specific iteration', async () => {
    const suiteWithResult: SuiteExecutionResult = {
      suiteExecutionId: 'sexec-inspect',
      projectId: 'proj-1',
      suiteId: 'suite-insp',
      suiteName: 'Inspection Suite',
      status: 'PASSED',
      failurePolicy: 'CONTINUE_ON_FAILURE',
      browserMode: 'ISOLATED',
      durationMs: 3000,
      totalTestCases: 1,
      passedCount: 1,
      failedCount: 0,
      notRunCount: 0,
      currentTestCaseIndex: 1,
      dataDriven: true,
      testCaseResults: [
        {
          order: 1,
          testCaseId: 'tc-sample',
          testCaseName: 'Single Iteration Test [1/1]',
          executionId: 'exec-target-123',
          status: 'PASSED',
          durationMs: 2500,
          iterationIndex: 1,
          totalIterations: 1,
          iterationDataSummary: 'user=admin',
        },
      ],
    };

    vi.mocked(api.getSuiteExecution).mockResolvedValue(suiteWithResult);

    render(
      <SuiteExecutionModal
        isOpen={true}
        projectId="proj-1"
        suiteId="suite-insp"
        executionId="sexec-inspect"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /View Iterations \(1\)/i })).toBeInTheDocument();
    });

    fireEvent.click(screen.getByRole('button', { name: /View Iterations \(1\)/i }));

    await waitFor(() => {
      expect(screen.getByText('#1')).toBeInTheDocument();
    });

    // Find and click the Inspect button inside the table
    const inspectBtn = screen.getByRole('button', { name: /Inspect/i });
    fireEvent.click(inspectBtn);

    // Expect ExecutionResultsModal to open with exec-target-123
    await waitFor(() => {
      expect(api.getExecution).toHaveBeenCalledWith('proj-1', 'exec-target-123');
    });
  });
});
