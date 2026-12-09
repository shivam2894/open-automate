import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ExecutionResultsModal } from '../components/execution/ExecutionResultsModal';
import { ExecutionHistorySection } from '../components/execution/ExecutionHistorySection';
import { api } from '../api/client';
import { ExecutionResult, ExecutionSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getExecution: vi.fn(),
    listExecutions: vi.fn(),
    startExecution: vi.fn(),
    getExecutionJsonReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.json`),
    getExecutionHtmlReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.html`),
    getExecutionScreenshotUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/screenshots/${f}`),
    getExecutionTraceUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/traces/${f}`),
    listExecutionArtifacts: vi.fn().mockResolvedValue([]),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockPassedExecution: ExecutionResult = {
  executionId: 'exec-101',
  projectId: 'proj-1',
  testCaseId: 'tc-1',
  testCaseName: 'Verify User Login',
  status: 'PASSED',
  startTime: '2026-10-20T01:00:00Z',
  endTime: '2026-10-20T01:00:02Z',
  durationMs: 2340,
  stepResults: [
    {
      stepId: 'step-1',
      stepIndex: 1,
      stepName: 'Open Login Page',
      action: 'OPEN_URL',
      status: 'PASSED',
      durationMs: 850,
    },
    {
      stepId: 'step-2',
      stepIndex: 2,
      stepName: 'Click Sign In',
      action: 'CLICK',
      status: 'PASSED',
      resolvedObjectId: 'obj-1',
      resolvedObjectName: 'login_button',
      matchedLocatorStrategy: 'TEST_ID',
      matchedLocatorValue: 'btn-signin',
      durationMs: 420,
    },
  ],
};

const mockFailedExecution: ExecutionResult = {
  executionId: 'exec-102',
  projectId: 'proj-1',
  testCaseId: 'tc-2',
  testCaseName: 'Failing Text Verification',
  status: 'FAILED',
  startTime: '2026-10-20T01:05:00Z',
  endTime: '2026-10-20T01:05:01Z',
  durationMs: 1200,
  errorMessage: "Step 2 ('Verify Welcome') failed: Expected text containing 'Welcome back', but element displayed 'Please Sign In'",
  failedStepIndex: 2,
  stepResults: [
    {
      stepId: 'step-1',
      stepIndex: 1,
      stepName: 'Navigate to app',
      action: 'OPEN_URL',
      status: 'PASSED',
      durationMs: 700,
    },
    {
      stepId: 'step-2',
      stepIndex: 2,
      stepName: 'Verify Welcome',
      action: 'VERIFY_TEXT',
      status: 'FAILED',
      resolvedObjectId: 'obj-header',
      resolvedObjectName: 'welcome_header',
      durationMs: 500,
      errorMessage: "Expected text containing 'Welcome back', but element displayed 'Please Sign In'",
      diagnostic: "Assertion Failed. Expected: 'Welcome back', Actual: 'Please Sign In'",
    },
  ],
};

const mockHistory: ExecutionSummary[] = [
  {
    executionId: 'exec-101',
    projectId: 'proj-1',
    testCaseId: 'tc-1',
    testCaseName: 'Verify User Login',
    status: 'PASSED',
    startTime: '2026-10-20T01:00:00Z',
    endTime: '2026-10-20T01:00:02Z',
    durationMs: 2340,
    totalSteps: 2,
    passedSteps: 2,
    failedSteps: 0,
  },
  {
    executionId: 'exec-102',
    projectId: 'proj-1',
    testCaseId: 'tc-2',
    testCaseName: 'Failing Text Verification',
    status: 'FAILED',
    startTime: '2026-10-20T01:05:00Z',
    endTime: '2026-10-20T01:05:01Z',
    durationMs: 1200,
    totalSteps: 2,
    passedSteps: 1,
    failedSteps: 1,
    errorMessage: "Step 2 ('Verify Welcome') failed: Expected text containing 'Welcome back'",
  },
];

describe('ExecutionResultsModal', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listExecutionArtifacts).mockResolvedValue([]);
  });

  it('renders passed execution results with steps and timing', async () => {
    vi.mocked(api.getExecution).mockResolvedValue(mockPassedExecution);

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-1"
        executionId="exec-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Verify User Login')).toBeInTheDocument();
      expect(screen.getByText('PASSED')).toBeInTheDocument();
    });

    expect(screen.getByText('2.34s')).toBeInTheDocument();
    expect(screen.getByText('2 / 2 Passed')).toBeInTheDocument();
    expect(screen.getAllByText('Open Login Page').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Click Sign In').length).toBeGreaterThan(0);
    expect(screen.getByText(/login_button/)).toBeInTheDocument();
    expect(screen.getByText('TEST_ID: btn-signin')).toBeInTheDocument();
  });

  it('renders failed execution with error banner and collapsible diagnostics', async () => {
    vi.mocked(api.getExecution).mockResolvedValue(mockFailedExecution);

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-1"
        executionId="exec-102"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Failing Text Verification')).toBeInTheDocument();
      expect(screen.getByText('FAILED')).toBeInTheDocument();
    });

    expect(screen.getByText('Test Execution Failed')).toBeInTheDocument();
    expect(screen.getByText(/Step 2 \('Verify Welcome'\) failed/)).toBeInTheDocument();

    // Diagnostics toggle
    const toggleBtn = screen.getByTitle('Toggle step diagnostic');
    fireEvent.click(toggleBtn);

    expect(screen.getByText(/Assertion Failed\. Expected: 'Welcome back'/)).toBeInTheDocument();
  });

  describe('Progress Tests', () => {
    it('displays 4 / 14 Passed during in-progress execution of 14-step test case', async () => {
      const running14StepExecution: ExecutionResult = {
        executionId: 'exec-running-14',
        projectId: 'proj-1',
        testCaseId: 'tc-long',
        testCaseName: 'Recorded - Swag Labs1',
        status: 'RUNNING',
        durationMs: 0,
        totalSteps: 14,
        stepResults: [
          { stepId: 's1', stepIndex: 1, stepName: 'Open URL', action: 'OPEN_URL', status: 'PASSED', durationMs: 288 },
          { stepId: 's2', stepIndex: 2, stepName: 'Set username', action: 'SET_TEXT', status: 'PASSED', durationMs: 159 },
          { stepId: 's3', stepIndex: 3, stepName: 'Set password', action: 'SET_TEXT', status: 'PASSED', durationMs: 106 },
          { stepId: 's4', stepIndex: 4, stepName: 'Click login', action: 'CLICK', status: 'PASSED', durationMs: 79 },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(running14StepExecution);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-running-14"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Recorded - Swag Labs1')).toBeInTheDocument();
        expect(screen.getByText('Running in Chromium')).toBeInTheDocument();
      });

      // Key assertion: Progress must show 4 / 14 Passed, NOT 4 / 4 Passed!
      expect(screen.getByText('4 / 14 Passed')).toBeInTheDocument();
      expect(screen.getByText('0s')).toBeInTheDocument();
      expect(screen.getByText('4 / 14 steps recorded')).toBeInTheDocument();
    });

    it('correctly formats lowercase browser engine returned from backend as Chromium rather than fallback WebKit', async () => {
      const runningChromiumExecution: ExecutionResult = {
        executionId: 'exec-running-chromium',
        projectId: 'proj-1',
        testCaseId: 'tc-chromium',
        testCaseName: 'Recorded - SauceDemo',
        status: 'RUNNING',
        browser: 'chromium' as any,
        durationMs: 0,
        totalSteps: 10,
        stepResults: [
          { stepId: 's1', stepIndex: 1, stepName: 'Open URL', action: 'OPEN_URL', status: 'PASSED', durationMs: 288 },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(runningChromiumExecution);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-running-chromium"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Running in Chromium')).toBeInTheDocument();
        expect(screen.getByText('Playwright Chromium (Headless)')).toBeInTheDocument();
        expect(screen.queryByText('Running in WebKit')).not.toBeInTheDocument();
      });
    });

    it('retains total denominator 14 when step 5 fails and subsequent steps are skipped', async () => {
      const failed14StepExecution: ExecutionResult = {
        executionId: 'exec-failed-14',
        projectId: 'proj-1',
        testCaseId: 'tc-long',
        testCaseName: 'Recorded - Swag Labs1',
        status: 'FAILED',
        durationMs: 17030,
        totalSteps: 14,
        failedStepIndex: 5,
        errorMessage: "Step 5 ('Click link_item_4_title_link') failed: The target element could not be located on the page.",
        stepResults: [
          { stepId: 's1', stepIndex: 1, stepName: 'Open URL', action: 'OPEN_URL', status: 'PASSED', durationMs: 288 },
          { stepId: 's2', stepIndex: 2, stepName: 'Set username', action: 'SET_TEXT', status: 'PASSED', durationMs: 159 },
          { stepId: 's3', stepIndex: 3, stepName: 'Set password', action: 'SET_TEXT', status: 'PASSED', durationMs: 106 },
          { stepId: 's4', stepIndex: 4, stepName: 'Click login', action: 'CLICK', status: 'PASSED', durationMs: 79 },
          { stepId: 's5', stepIndex: 5, stepName: 'Click link_item_4_title_link', action: 'CLICK', status: 'FAILED', durationMs: 15014 },
          { stepId: 's6', stepIndex: 6, stepName: 'Add to cart', action: 'CLICK', status: 'SKIPPED', durationMs: 0 },
          { stepId: 's7', stepIndex: 7, stepName: 'Checkout', action: 'CLICK', status: 'SKIPPED', durationMs: 0 },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(failed14StepExecution);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-failed-14"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('4 / 14 Passed')).toBeInTheDocument();
      });

      expect(screen.getByText('Step 5 of 14 failed')).toBeInTheDocument();
      expect(screen.getByText('17.03s')).toBeInTheDocument();
    });

    it('displays 14 / 14 Passed on complete successful execution', async () => {
      const allPassed14: ExecutionResult = {
        executionId: 'exec-passed-14',
        projectId: 'proj-1',
        testCaseId: 'tc-long',
        testCaseName: 'All 14 Passed',
        status: 'PASSED',
        durationMs: 12500,
        totalSteps: 14,
        stepResults: Array.from({ length: 14 }, (_, i) => ({
          stepId: `step-${i + 1}`,
          stepIndex: i + 1,
          stepName: `Step ${i + 1}`,
          action: 'CLICK',
          status: 'PASSED',
          durationMs: 200,
        })),
      };

      vi.mocked(api.getExecution).mockResolvedValue(allPassed14);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-passed-14"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('14 / 14 Passed')).toBeInTheDocument();
      });
    });

    it('gracefully handles 0-step executions without division-by-zero or crashes', async () => {
      const emptyExecution: ExecutionResult = {
        executionId: 'exec-empty',
        projectId: 'proj-1',
        testCaseId: 'tc-empty',
        testCaseName: 'Empty Test Case',
        status: 'PASSED',
        durationMs: 50,
        totalSteps: 0,
        stepResults: [],
      };

      vi.mocked(api.getExecution).mockResolvedValue(emptyExecution);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-empty"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('0 / 0 Passed')).toBeInTheDocument();
      });
    });
  });

  describe('Enterprise Error Presentation Tests', () => {
    it('displays concise failure summary, locator attempt table, and expandable technical details', async () => {
      const complexFailure: ExecutionResult = {
        executionId: 'exec-complex-fail',
        projectId: 'proj-1',
        testCaseId: 'tc-sauce',
        testCaseName: 'Recorded - Swag Labs1',
        status: 'FAILED',
        durationMs: 17030,
        totalSteps: 14,
        failedStepIndex: 5,
        errorMessage:
          'Step 5 (\'Click link_item_4_title_link\') failed: The target element \'link_item_4_title_link\' could not be located on the page.',
        failureDetails: {
          errorCategory: 'LOCATOR_RESOLUTION_FAILED',
          message: 'The target element \'link_item_4_title_link\' could not be located on the page using 7 configured locator(s).',
          targetObjectId: '29adcd1b-88ad-46f0-b193-9bfd3f297f3a',
          targetObjectName: 'link_item_4_title_link',
          attemptedLocatorCount: 7,
          locatorAttempts: [
            { priority: 1, strategy: 'TEST_ID', locatorValue: 'item-4-title-link', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
            { priority: 2, strategy: 'ROLE', locatorValue: 'button[name="View details for Sauce Labs Backpack"]', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
            { priority: 3, strategy: 'LABEL', locatorValue: 'View details for Sauce Labs Backpack', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
            { priority: 4, strategy: 'TEXT', locatorValue: 'Sauce Labs Backpack', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
            { priority: 5, strategy: 'CSS', locatorValue: '#item_4_title_link', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
            { priority: 6, strategy: 'XPATH', locatorValue: '//a[@id="item_4_title_link"]', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
            { priority: 7, strategy: 'XPATH', locatorValue: '//div[@class="inventory_list"]//a[contains(@href, "id=4")]', status: 'TIMEOUT', message: 'Timed out after 2142ms (element not found in DOM)' },
          ],
          technicalDetails: 'Playwright TimeoutError: Element not found on DOM during resolution cascade.',
        },
        stepResults: [
          { stepId: 's-1', stepIndex: 1, stepName: 'Open URL', action: 'OPEN_URL', status: 'PASSED', durationMs: 288 },
          { stepId: 's-5', stepIndex: 5, stepName: 'Click link_item_4_title_link', action: 'CLICK', status: 'FAILED', resolvedObjectName: 'link_item_4_title_link', durationMs: 15014 },
          { stepId: 's-6', stepIndex: 6, stepName: 'Add to cart', action: 'CLICK', status: 'SKIPPED', durationMs: 0 },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(complexFailure);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-complex-fail"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Step 5 of 14 failed')).toBeInTheDocument();
      });

      // Concise failure message is displayed
      expect(screen.getByText(/The target element 'link_item_4_title_link' could not be located on the page/)).toBeInTheDocument();

      // Attempted locator table is rendered with candidates
      expect(screen.getByText('Evaluated Locator Candidates (7)')).toBeInTheDocument();
      expect(screen.getByText('item-4-title-link')).toBeInTheDocument();
      expect(screen.getByText('//a[@id="item_4_title_link"]')).toBeInTheDocument();

      // Technical details expandable section is available
      const techDetailsBtn = screen.getByText('Technical details');
      expect(techDetailsBtn).toBeInTheDocument();
      fireEvent.click(techDetailsBtn);

      expect(screen.getByText(/Playwright TimeoutError: Element not found on DOM/)).toBeInTheDocument();
      expect(screen.getByText('Copy Diagnostics')).toBeInTheDocument();

      // Skipped step is clearly marked
      expect(screen.getByText('Skipped')).toBeInTheDocument();
    });

    it('masks sensitive password values in error diagnostics', async () => {
      const sensitiveFailure: ExecutionResult = {
        executionId: 'exec-sensitive',
        projectId: 'proj-1',
        testCaseId: 'tc-auth',
        testCaseName: 'Auth Failure',
        status: 'FAILED',
        durationMs: 1000,
        totalSteps: 2,
        failedStepIndex: 2,
        errorMessage: 'Step 2 failed: timeout on password="super_secret_password_123"',
        failureDetails: {
          errorCategory: 'ERROR',
          message: 'Failed to fill password field',
          technicalDetails: 'TimeoutError: password="super_secret_password_123" not filled',
        },
        stepResults: [
          { stepId: 's1', stepIndex: 1, stepName: 'Open URL', action: 'OPEN_URL', status: 'PASSED', durationMs: 500 },
          { stepId: 's2', stepIndex: 2, stepName: 'Set password', action: 'SET_TEXT', status: 'FAILED', durationMs: 500 },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(sensitiveFailure);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-sensitive"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Auth Failure')).toBeInTheDocument();
      });

      // Secret value must NEVER appear in the document
      expect(screen.queryByText(/super_secret_password_123/)).not.toBeInTheDocument();
    });

    it('renders Stage 8 report download links and Playwright trace badge when recorded', async () => {
      const executionWithTrace: ExecutionResult = {
        ...mockPassedExecution,
        traceArtifact: {
          filename: 'trace.zip',
          fileSizeBytes: 24500,
          capturedAt: '2026-10-20T01:00:02Z',
          status: 'RECORDED',
          storageKey: 'reports/executions/exec-101/traces/trace.zip',
        },
      };

      vi.mocked(api.getExecution).mockResolvedValue(executionWithTrace);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-101"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Execution Evidence & Reports')).toBeInTheDocument();
      });

      expect(screen.getByRole('link', { name: /HTML Report/i })).toBeInTheDocument();
      expect(screen.getByRole('link', { name: /JSON Report/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /View Trace/i })).toBeInTheDocument();
      expect(screen.getByRole('link', { name: /Trace \(\.zip\)/i })).toBeInTheDocument();
      expect(screen.getByText(/RECORDED/)).toBeInTheDocument();
      expect(screen.queryByText(/npx playwright show-trace/i)).toBeNull();
      expect(screen.queryByText(/Open Trace Instructions/i)).toBeNull();
    });

    it('renders screenshot gallery and opens preview lightbox on click', async () => {
      const executionWithScreenshots: ExecutionResult = {
        ...mockFailedExecution,
        screenshotArtifacts: [
          {
            filename: 'failure-step-2.png',
            phase: 'FAILURE',
            stepIndex: 2,
            capturedAt: '2026-10-20T01:05:01Z',
            fileSizeBytes: 45000,
            storageKey: 'reports/executions/exec-102/screenshots/failure-step-2.png',
          },
        ],
        stepResults: [
          mockFailedExecution.stepResults[0],
          {
            ...mockFailedExecution.stepResults[1],
            screenshotFilename: 'failure-step-2.png',
          },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(executionWithScreenshots);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-102"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText(/Execution Screenshots \(1\)/i)).toBeInTheDocument();
      });

      // Step row should show a screenshot button
      const stepScreenshotBtn = screen.getByRole('button', { name: /View step screenshot/i });
      expect(stepScreenshotBtn).toBeInTheDocument();

      // Click the thumbnail to open the lightbox
      const thumbnailImg = screen.getByAltText('Step 2 screenshot');
      fireEvent.click(thumbnailImg);

      await waitFor(() => {
        expect(screen.getByAltText('Execution Screenshot')).toBeInTheDocument();
      });
    });

    it('renders STEP_BEFORE and STEP_AFTER screenshots from artifacts on step rows and gallery', async () => {
      vi.mocked(api.getExecution).mockResolvedValue({
        ...mockPassedExecution,
        screenshotBeforeStep: true,
        screenshotAfterStep: true,
        screenshots: [],
        screenshotArtifacts: [],
      });
      vi.mocked(api.listExecutionArtifacts).mockResolvedValue([
        {
          id: 'art-before-1',
          executionId: 'exec-101',
          artifactType: 'STEP_BEFORE',
          filename: 'step-1-before.png',
          storageKey: 'screenshots/iter_1_step_1_before_abc.png',
          contentType: 'image/png',
          stepIndex: 1,
          screenshotPhase: 'BEFORE',
        },
        {
          id: 'art-after-1',
          executionId: 'exec-101',
          artifactType: 'STEP_AFTER',
          filename: 'step-1-after.png',
          storageKey: 'screenshots/iter_1_step_1_after_def.png',
          contentType: 'image/png',
          stepIndex: 1,
          screenshotPhase: 'AFTER',
        },
      ]);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-101"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText(/Execution Screenshots \(2\)/i)).toBeInTheDocument();
      });

      expect(screen.getByRole('button', { name: /View step screenshot \(Before\)/i })).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /View step screenshot \(After\)/i })).toBeInTheDocument();
    });

    it('displays fallback state when screenshot image fails to load', async () => {
      const executionWithScreenshots: ExecutionResult = {
        ...mockFailedExecution,
        screenshotArtifacts: [
          {
            filename: 'broken.png',
            phase: 'FAILURE',
            stepIndex: 2,
            capturedAt: '2026-10-20T01:05:01Z',
            fileSizeBytes: 45000,
            storageKey: 'screenshots/broken.png',
          },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(executionWithScreenshots);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId="proj-1"
          executionId="exec-102"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText(/Execution Screenshots \(1\)/i)).toBeInTheDocument();
      });

      const img = screen.getByAltText('Step 2 screenshot');
      fireEvent.error(img);

      await waitFor(() => {
        expect(screen.getByText('Image unavailable')).toBeInTheDocument();
      });
    });
  });
});

describe('ExecutionHistorySection', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listExecutionArtifacts).mockResolvedValue([]);
  });

  it('renders list of execution summaries with status and duration', async () => {
    vi.mocked(api.listExecutions).mockResolvedValue(mockHistory);

    render(<ExecutionHistorySection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Verify User Login')).toBeInTheDocument();
      expect(screen.getByText('Failing Text Verification')).toBeInTheDocument();
    });

    expect(screen.getByText('2 runs')).toBeInTheDocument();
    expect(screen.getByText('2.34s')).toBeInTheDocument();
    expect(screen.getByText('1.20s')).toBeInTheDocument();
  });

  it('opens results modal when clicking View Report', async () => {
    vi.mocked(api.listExecutions).mockResolvedValue(mockHistory);
    vi.mocked(api.getExecution).mockResolvedValue(mockPassedExecution);

    render(<ExecutionHistorySection projectId="proj-1" />);

    await waitFor(() => {
      expect(screen.getByText('Verify User Login')).toBeInTheDocument();
    });

    const viewButtons = screen.getAllByRole('button', { name: /View Report/i });
    fireEvent.click(viewButtons[0]);

    await waitFor(() => {
      expect(screen.getByText('PASSED')).toBeInTheDocument();
    });
  });

  it('renders Phase 2 conditional TRUE/FALSE/EVALUATION_ERROR badges, selected branchKey, and BRANCH_NOT_TAKEN skip markers', async () => {
    const conditionalExecution: ExecutionResult = {
      executionId: 'exec-cond-ui',
      projectId: 'proj-1',
      testCaseId: 'tc-cond',
      testCaseName: 'Conditional Decision Flow',
      status: 'ERROR',
      durationMs: 450,
      totalSteps: 4,
      stepResults: [
        {
          invocationId: 'inv-1',
          stepId: 'cond-1',
          stepIndex: 1,
          executionSeq: 1,
          stepName: 'Outer IF',
          nodeType: 'CONDITIONAL',
          status: 'PASSED',
          branchKey: 'if',
          conditionOutcome: true,
          conditionSummary: 'ELEMENT_VISIBLE(#btn) -> true',
          depth: 0,
          durationMs: 12,
        },
        {
          invocationId: 'inv-2',
          stepId: 'cond-else-skip',
          stepIndex: 2,
          executionSeq: 2,
          stepName: "Branch 'ELSE' not taken",
          nodeType: 'CONDITIONAL',
          status: 'SKIPPED',
          branchKey: 'else',
          skipReason: 'BRANCH_NOT_TAKEN',
          depth: 1,
          durationMs: 0,
        },
        {
          invocationId: 'inv-3',
          stepId: 'cond-nested-false',
          stepIndex: 3,
          executionSeq: 3,
          stepName: 'Nested Check',
          nodeType: 'CONDITIONAL',
          status: 'PASSED',
          branchKey: 'none',
          conditionOutcome: false,
          conditionSummary: 'ELEMENT_EXISTS(#opt) -> false',
          depth: 1,
          durationMs: 5,
        },
        {
          invocationId: 'inv-4',
          stepId: 'cond-err',
          stepIndex: 4,
          executionSeq: 4,
          stepName: 'Broken Condition',
          nodeType: 'CONDITIONAL',
          status: 'ERROR',
          branchKey: 'if',
          conditionSummary: 'Object missing',
          errorMessage: 'Target object missing',
          depth: 0,
          durationMs: 3,
        },
      ],
    };

    vi.mocked(api.getExecution).mockResolvedValue(conditionalExecution);

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-1"
        executionId="exec-cond-ui"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('TRUE')).toBeInTheDocument();
      expect(screen.getByText('FALSE')).toBeInTheDocument();
      expect(screen.getByText('Condition Evaluation Error')).toBeInTheDocument();
      expect(screen.getByText('BRANCH_NOT_TAKEN')).toBeInTheDocument();
      expect(screen.getAllByText('Branch: if').length).toBeGreaterThanOrEqual(1);
    });
  });
});
