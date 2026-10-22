import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { TraceViewerModal } from '../components/execution/TraceViewerModal';
import { ExecutionResultsModal } from '../components/execution/ExecutionResultsModal';
import { SuiteExecutionModal } from '../components/suites/SuiteExecutionModal';
import { api } from '../api/client';
import { ExecutionResult, SuiteExecutionResult } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getExecution: vi.fn(),
    getExecutionTraceUrl: vi.fn(
      (projectId, execId, filename = 'trace.zip') =>
        `/api/v1/projects/${projectId}/executions/${execId}/artifacts/traces/${filename}`
    ),
    getEmbeddedTraceViewerUrl: vi.fn(
      (projectId, execId, filename = 'trace.zip') =>
        `/trace-viewer/index.html?trace=${encodeURIComponent(
          `http://localhost:5173/api/v1/projects/${projectId}/executions/${execId}/artifacts/traces/${filename}`
        )}`
    ),
    getSuiteExecution: vi.fn(),
    getExecutionScreenshotUrl: vi.fn(
      (projectId, execId, filename) =>
        `/api/v1/projects/${projectId}/executions/${execId}/artifacts/screenshots/${filename}`
    ),
    getExecutionHtmlReportUrl: vi.fn(
      (projectId, execId) =>
        `/api/v1/projects/${projectId}/executions/${execId}/report.html`
    ),
    getExecutionJsonReportUrl: vi.fn(
      (projectId, execId) =>
        `/api/v1/projects/${projectId}/executions/${execId}/report.json`
    ),
    getSuiteHtmlReportUrl: vi.fn(
      (projectId, suiteId, execId) =>
        `/api/v1/projects/${projectId}/suites/${suiteId}/executions/${execId}/report.html`
    ),
    getSuiteJsonReportUrl: vi.fn(
      (projectId, suiteId, execId) =>
        `/api/v1/projects/${projectId}/suites/${suiteId}/executions/${execId}/report.json`
    ),
  },
}));

describe('Stage 8.2: Embedded Playwright Trace Viewer', () => {
  const sampleProjectId = 'proj-123';
  const sampleExecutionId = 'exec-456';

  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe('TraceViewerModal Component', () => {
    it('does not render when isOpen is false', () => {
      render(
        <TraceViewerModal
          isOpen={false}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          onClose={vi.fn()}
        />
      );
      expect(screen.queryByRole('dialog')).toBeNull();
    });

    it('renders modal with title, execution ID, and iframe when trace is RECORDED', () => {
      render(
        <TraceViewerModal
          isOpen={true}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          testCaseName="Login Flow"
          traceArtifact={{
            filename: 'trace.zip',
            storageKey: 'traces/trace.zip',
            status: 'RECORDED',
            fileSizeBytes: 345678,
          }}
          onClose={vi.fn()}
        />
      );

      expect(screen.getByRole('dialog')).toBeInTheDocument();
      expect(screen.getByText('Trace: Login Flow')).toBeInTheDocument();
      expect(screen.getByText('Playwright Trace Viewer v1.48.0')).toBeInTheDocument();
      expect(screen.getByText('338 KB')).toBeInTheDocument();

      const iframe = screen.getByTitle('Playwright Trace Viewer');
      expect(iframe).toBeInTheDocument();
      expect(iframe).toHaveAttribute('src', expect.stringContaining('/trace-viewer/index.html?trace='));
    });

    it('closes on Escape key press and Close button click', () => {
      const handleClose = vi.fn();
      render(
        <TraceViewerModal
          isOpen={true}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          onClose={handleClose}
        />
      );

      fireEvent.keyDown(window, { key: 'Escape' });
      expect(handleClose).toHaveBeenCalledTimes(1);

      const closeBtn = screen.getByTitle('Close Trace Viewer (Esc)');
      fireEvent.click(closeBtn);
      expect(handleClose).toHaveBeenCalledTimes(2);
    });

    it('toggles fullscreen state on click', () => {
      render(
        <TraceViewerModal
          isOpen={true}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          onClose={vi.fn()}
        />
      );

      const fullscreenBtn = screen.getByTitle('Fullscreen');
      expect(fullscreenBtn).toBeInTheDocument();

      fireEvent.click(fullscreenBtn);
      expect(screen.getByTitle('Exit Fullscreen')).toBeInTheDocument();

      fireEvent.click(screen.getByTitle('Exit Fullscreen'));
      expect(screen.getByTitle('Fullscreen')).toBeInTheDocument();
    });

    it('displays clear explanation when trace was DISCARDED or DISABLED', () => {
      render(
        <TraceViewerModal
          isOpen={true}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          traceArtifact={{
            filename: 'trace.zip',
            storageKey: 'traces/trace.zip',
            status: 'DISCARDED',
          }}
          onClose={vi.fn()}
        />
      );

      expect(screen.getByText('Trace Archive Not Retained')).toBeInTheDocument();
      expect(
        screen.getByText(/under trace mode ON_FAILURE, traces are automatically discarded on successful runs/i)
      ).toBeInTheDocument();
      expect(screen.queryByTitle('Playwright Trace Viewer')).toBeNull();
    });
  });

  describe('ExecutionResultsModal Trace Viewer Integration', () => {
    it('shows View Trace button when traceArtifact is RECORDED', async () => {
      const recordedExecution: Partial<ExecutionResult> = {
        executionId: sampleExecutionId,
        projectId: sampleProjectId,
        testCaseId: 'test-tc-1',
        status: 'FAILED',
        traceMode: 'ON_FAILURE',
        stepResults: [],
        traceArtifact: {
          filename: 'trace.zip',
          storageKey: 'traces/trace.zip',
          status: 'RECORDED',
          fileSizeBytes: 204800,
        },
      };

      vi.mocked(api.getExecution).mockResolvedValue(recordedExecution as ExecutionResult);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getAllByText('View Trace').length).toBe(1);
      });

      // Verify Trace (.zip) download link also remains present with trace.zip download attribute
      const traceZipLink = screen.getByText('Trace (.zip)').closest('a');
      expect(traceZipLink).toBeInTheDocument();
      expect(traceZipLink).toHaveAttribute('download', 'trace.zip');

      // Verify obsolete Open Trace Instructions and npx command banner are completely removed
      expect(screen.queryByText(/Open Trace Instructions/i)).toBeNull();
      expect(screen.queryByText(/npx playwright show-trace/i)).toBeNull();

      // Click the single "View Trace" button to open embedded TraceViewerModal
      const viewTraceBtn = screen.getByRole('button', { name: /view trace/i });
      fireEvent.click(viewTraceBtn);

      // TraceViewerModal should now be in document
      expect(screen.getByText('Playwright Trace Viewer v1.48.0')).toBeInTheDocument();
      expect(screen.getByTitle('Playwright Trace Viewer')).toBeInTheDocument();

      // Verify Download ZIP link in TraceViewerModal has valid .zip download attribute
      const downloadZipLink = screen.getByText('Download ZIP').closest('a');
      expect(downloadZipLink).toBeInTheDocument();
      expect(downloadZipLink).toHaveAttribute('download', 'trace.zip');
    });

    it('does not display View Trace button when trace is DISCARDED or DISABLED', async () => {
      const discardedExecution: Partial<ExecutionResult> = {
        executionId: sampleExecutionId,
        projectId: sampleProjectId,
        testCaseId: 'test-tc-pass',
        status: 'PASSED',
        traceMode: 'ON_FAILURE',
        stepResults: [],
        traceArtifact: {
          filename: 'trace.zip',
          storageKey: 'traces/trace.zip',
          status: 'DISCARDED',
        },
      };

      vi.mocked(api.getExecution).mockResolvedValue(discardedExecution as ExecutionResult);

      render(
        <ExecutionResultsModal
          isOpen={true}
          projectId={sampleProjectId}
          executionId={sampleExecutionId}
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText(/DISCARDED/)).toBeInTheDocument();
      });

      // View Trace button should NOT be present
      expect(screen.queryByText('View Trace')).toBeNull();
    });
  });

  describe('SuiteExecutionModal Trace Viewer Integration', () => {
    it('provides View Trace on suite test case rows that recorded a trace', async () => {
      const suiteResult: Partial<SuiteExecutionResult> = {
        suiteExecutionId: 'suite-exec-999',
        projectId: sampleProjectId,
        suiteId: 'suite-1',
        suiteName: 'Regression Suite',
        status: 'FAILED',
        totalTestCases: 2,
        passedCount: 1,
        failedCount: 1,
        testCaseResults: [
          {
            order: 1,
            testCaseId: 'tc-login',
            testCaseName: 'Login Test',
            executionId: 'exec-tc-1',
            status: 'PASSED',
            durationMs: 1500,
            traceArtifact: {
              filename: 'trace.zip',
              storageKey: 'traces/trace.zip',
              status: 'DISCARDED',
            },
          },
          {
            order: 2,
            testCaseId: 'tc-checkout',
            testCaseName: 'Checkout Test',
            executionId: 'exec-tc-2',
            status: 'FAILED',
            durationMs: 2500,
            errorMessage: 'Timeout on checkout button',
            traceArtifact: {
              filename: 'trace.zip',
              storageKey: 'traces/trace.zip',
              status: 'RECORDED',
              fileSizeBytes: 512000,
            },
          },
        ],
      };

      vi.mocked(api.getSuiteExecution).mockResolvedValue(suiteResult as SuiteExecutionResult);

      render(
        <SuiteExecutionModal
          isOpen={true}
          projectId={sampleProjectId}
          suiteId="suite-1"
          executionId="suite-exec-999"
          onClose={vi.fn()}
        />
      );

      await waitFor(() => {
        expect(screen.getByText('Checkout Test')).toBeInTheDocument();
      });

      // The failed test case has a RECORDED trace -> View Trace button must appear
      const viewTraceBtn = screen.getByText('View Trace');
      expect(viewTraceBtn).toBeInTheDocument();

      // Clicking View Trace on Checkout Test opens the TraceViewerModal for exec-tc-2
      fireEvent.click(viewTraceBtn);

      expect(screen.getByText('Trace: Checkout Test')).toBeInTheDocument();
      expect(screen.getByText('Execution: exec-tc-2')).toBeInTheDocument();
      expect(screen.getByTitle('Playwright Trace Viewer')).toBeInTheDocument();
    });
  });
});
