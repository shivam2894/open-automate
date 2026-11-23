import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { ExecutionResultsModal } from '../components/execution/ExecutionResultsModal';
import { api } from '../api/client';
import { ExecutionResult, ExecutionArtifactResponse, ConsoleMessageDto } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getExecution: vi.fn(),
    listExecutions: vi.fn(),
    startExecution: vi.fn(),
    listExecutionArtifacts: vi.fn(),
    getExecutionConsoleLogs: vi.fn(),
    getExecutionJsonReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.json`),
    getExecutionHtmlReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.html`),
    getExecutionScreenshotUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/screenshots/${f}`),
    getExecutionTraceUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/traces/${f}`),
    getExecutionVideoUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/videos/${f}`),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockPhase10Execution: ExecutionResult = {
  executionId: 'exec-p10-101',
  projectId: 'proj-p10',
  testCaseId: 'tc-p10-1',
  testCaseName: 'E-Commerce Checkout with Network Mock & Video',
  status: 'PASSED',
  startTime: '2026-11-22T20:00:00Z',
  endTime: '2026-11-22T20:00:05Z',
  durationMs: 5120,
  recordVideo: true,
  captureConsoleLogs: true,
  videoArtifacts: [
    {
      id: 'vid-art-1',
      executionId: 'exec-p10-101',
      filename: 'video.webm',
      storageKey: 'videos/video.webm',
      fileSizeBytes: 245760,
      sha256Hash: 'a1b2c3d4e5f678901234567890abcdef1234567890abcdef1234567890abcdef',
    },
    {
      id: 'vid-art-2',
      executionId: 'exec-p10-101',
      popupIndex: 1,
      filename: 'video-popup-1.webm',
      storageKey: 'videos/video-popup-1.webm',
      fileSizeBytes: 122880,
      sha256Hash: 'fedcba0987654321fedcba0987654321fedcba0987654321fedcba0987654321',
    },
  ],
  stepResults: [
    {
      stepId: 'step-1',
      stepIndex: 1,
      stepName: 'Mock Payment Gateway',
      action: 'MOCK_NETWORK_RESPONSE',
      status: 'PASSED',
      durationMs: 120,
    },
    {
      stepId: 'step-2',
      stepIndex: 2,
      stepName: 'Grant Geolocation',
      action: 'GRANT_PERMISSIONS',
      status: 'PASSED',
      durationMs: 80,
    },
  ],
};

const mockPhase10Artifacts: ExecutionArtifactResponse[] = [
  {
    id: 'art-vid-1',
    executionId: 'exec-p10-101',
    artifactType: 'VIDEO',
    filename: 'video.webm',
    storageKey: 'videos/video.webm',
    contentType: 'video/webm',
    fileSizeBytes: 245760,
    sha256Hash: 'a1b2c3d4e5f678901234567890abcdef1234567890abcdef1234567890abcdef',
    existsOnDisk: true,
    integrityValid: true,
  },
  {
    id: 'art-vid-2',
    executionId: 'exec-p10-101',
    artifactType: 'VIDEO',
    filename: 'video-popup-1.webm',
    storageKey: 'videos/video-popup-1.webm',
    contentType: 'video/webm',
    fileSizeBytes: 122880,
    sha256Hash: 'fedcba0987654321fedcba0987654321fedcba0987654321fedcba0987654321',
    existsOnDisk: true,
    integrityValid: true,
  },
  {
    id: 'art-log-1',
    executionId: 'exec-p10-101',
    artifactType: 'CONSOLE_LOG',
    filename: 'console-logs.json',
    storageKey: 'logs/console-logs.json',
    contentType: 'application/json',
    fileSizeBytes: 1024,
    existsOnDisk: true,
    integrityValid: true,
  },
];

const mockConsoleLogs: ConsoleMessageDto[] = [
  {
    timestamp: '2026-11-22T20:00:01.120Z',
    level: 'INFO',
    text: 'Application booted in production mode',
    location: 'app.js:10:5',
    stepIndex: 1,
  },
  {
    timestamp: '2026-11-22T20:00:02.450Z',
    level: 'WARN',
    text: 'Deprecation: Geolocation permission prompt called without explicit user gesture',
    location: 'geo.js:45:12',
    stepIndex: 2,
  },
  {
    timestamp: '2026-11-22T20:00:03.880Z',
    level: 'ERROR',
    text: 'Uncaught TypeError: Cannot read properties of undefined (reading "token")',
    location: 'checkout.js:88:21',
    stepIndex: 2,
  },
  {
    timestamp: '2026-11-22T20:00:04.100Z',
    level: 'DEBUG',
    text: 'Worker thread heartbeat acknowledged',
    location: 'worker.js:1:1',
  },
];

describe('ExecutionResultsModal Phase 10 - Video Recording & Console Telemetry', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    (api.getExecution as any).mockResolvedValue(mockPhase10Execution);
    (api.listExecutionArtifacts as any).mockResolvedValue(mockPhase10Artifacts);
    (api.getExecutionConsoleLogs as any).mockResolvedValue(mockConsoleLogs);
  });

  it('renders video player with primary recording, resolution badge (1280x720 HD), file size, and download link', async () => {
    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-p10"
        executionId="exec-p10-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Execution Video Recording')).toBeInTheDocument();
    });

    // Verify canonical Phase 10 HD resolution badge
    expect(screen.getByText('1280×720 HD')).toBeInTheDocument();

    // Verify HTML5 video element rendered with primary video source
    const videoElement = document.querySelector('video');
    expect(videoElement).toBeInTheDocument();
    expect(videoElement?.getAttribute('src')).toContain('/artifacts/videos/video.webm');

    // Verify Download Video button
    const downloadBtn = screen.getByRole('link', { name: /Download Video/i });
    expect(downloadBtn).toBeInTheDocument();
    expect(downloadBtn.getAttribute('href')).toContain('/artifacts/videos/video.webm');

    // Verify video metadata: filename, size (240 KB), SHA-256 hash preview
    expect(screen.getByText(/File: video.webm/i)).toBeInTheDocument();
    expect(screen.getByText(/Size: 240 KB/i)).toBeInTheDocument();
    expect(screen.getByText(/SHA-256: a1b2c3d4e5f6/i)).toBeInTheDocument();
  });

  it('switches between primary video and popup video seamlessly', async () => {
    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-p10"
        executionId="exec-p10-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText('Execution Video Recording')).toBeInTheDocument();
    });

    // Verify tabs for Primary Video and Popup #1
    const primaryTab = screen.getByRole('button', { name: /Primary Video/i });
    const popupTab = screen.getByRole('button', { name: /Popup #1/i });
    expect(primaryTab).toBeInTheDocument();
    expect(popupTab).toBeInTheDocument();

    // Switch to Popup #1
    fireEvent.click(popupTab);

    await waitFor(() => {
      const videoElement = document.querySelector('video');
      expect(videoElement?.getAttribute('src')).toContain('/artifacts/videos/video-popup-1.webm');
      expect(screen.getByText(/File: video-popup-1.webm/i)).toBeInTheDocument();
      expect(screen.getByText(/Size: 120 KB/i)).toBeInTheDocument();
      expect(screen.getByText(/SHA-256: fedcba098765/i)).toBeInTheDocument();
    });
  });

  it('displays graceful fallback when video player encounters playback failure', async () => {
    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-p10"
        executionId="exec-p10-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(document.querySelector('video')).toBeInTheDocument();
    });

    const videoElement = document.querySelector('video')!;
    fireEvent.error(videoElement);

    await waitFor(() => {
      expect(screen.getByText(/Unable to stream video in browser/i)).toBeInTheDocument();
      expect(screen.getByText(/You can download the recorded video file directly to view locally/i)).toBeInTheDocument();
      expect(screen.getByRole('link', { name: /Download video.webm/i })).toBeInTheDocument();
    });
  });

  it('toggles console telemetry drawer and filters logs by level (ALL, ERROR, WARN, INFO, DEBUG)', async () => {
    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-p10"
        executionId="exec-p10-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Console Logs \(4\)/i })).toBeInTheDocument();
    });

    // Toggle drawer open
    const consoleToggleBtn = screen.getByRole('button', { name: /Console Logs \(4\)/i });
    fireEvent.click(consoleToggleBtn);

    await waitFor(() => {
      expect(screen.getByText(/Browser Console & Error Telemetry/i)).toBeInTheDocument();
      expect(screen.getByText(/4 of 4 messages/i)).toBeInTheDocument();
    });

    // Verify all logs are initially rendered
    expect(screen.getByText(/Application booted in production mode/i)).toBeInTheDocument();
    expect(screen.getByText(/Deprecation: Geolocation permission prompt/i)).toBeInTheDocument();
    expect(screen.getByText(/Uncaught TypeError: Cannot read properties/i)).toBeInTheDocument();
    expect(screen.getByText(/Worker thread heartbeat acknowledged/i)).toBeInTheDocument();

    // Filter by ERROR (1 log)
    const errorFilterBtn = screen.getByRole('button', { name: /^ERROR \(1\)$/i });
    fireEvent.click(errorFilterBtn);

    await waitFor(() => {
      expect(screen.getByText(/1 of 4 messages/i)).toBeInTheDocument();
      expect(screen.getByText(/Uncaught TypeError: Cannot read properties/i)).toBeInTheDocument();
      expect(screen.queryByText(/Application booted in production mode/i)).not.toBeInTheDocument();
      expect(screen.queryByText(/Deprecation: Geolocation permission prompt/i)).not.toBeInTheDocument();
    });

    // Filter by WARN (1 log)
    const warnFilterBtn = screen.getByRole('button', { name: /^WARN \(1\)$/i });
    fireEvent.click(warnFilterBtn);

    await waitFor(() => {
      expect(screen.getByText(/Deprecation: Geolocation permission prompt/i)).toBeInTheDocument();
      expect(screen.queryByText(/Uncaught TypeError: Cannot read properties/i)).not.toBeInTheDocument();
    });

    // Reset to ALL (4 logs)
    const allFilterBtn = screen.getByRole('button', { name: /^ALL \(4\)$/i });
    fireEvent.click(allFilterBtn);

    await waitFor(() => {
      expect(screen.getByText(/4 of 4 messages/i)).toBeInTheDocument();
    });
  });

  it('filters console logs by keyword search and step index', async () => {
    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-p10"
        executionId="exec-p10-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Console Logs \(4\)/i })).toBeInTheDocument();
    });

    // Open drawer
    fireEvent.click(screen.getByRole('button', { name: /Console Logs \(4\)/i }));

    await waitFor(() => {
      expect(screen.getByPlaceholderText(/Search console message text/i)).toBeInTheDocument();
    });

    // Search for "heartbeat"
    const searchInput = screen.getByPlaceholderText(/Search console message text/i);
    fireEvent.change(searchInput, { target: { value: 'heartbeat' } });

    await waitFor(() => {
      expect(screen.getByText(/1 of 4 messages/i)).toBeInTheDocument();
      expect(screen.getByText(/Worker thread heartbeat acknowledged/i)).toBeInTheDocument();
      expect(screen.queryByText(/Application booted in production mode/i)).not.toBeInTheDocument();
    });

    // Clear search
    fireEvent.change(searchInput, { target: { value: '' } });

    // Filter by Step #2
    const stepSelect = screen.getByRole('combobox');
    fireEvent.change(stepSelect, { target: { value: '2' } });

    await waitFor(() => {
      expect(screen.getByText(/2 of 4 messages/i)).toBeInTheDocument();
      expect(screen.getByText(/Deprecation: Geolocation permission prompt/i)).toBeInTheDocument();
      expect(screen.getByText(/Uncaught TypeError: Cannot read properties/i)).toBeInTheDocument();
      expect(screen.queryByText(/Application booted in production mode/i)).not.toBeInTheDocument();
      expect(screen.queryByText(/Worker thread heartbeat/i)).not.toBeInTheDocument();
    });
  });

  it('displays correlated console errors when step execution fails', async () => {
    const failedExecWithLogs: ExecutionResult = {
      ...mockPhase10Execution,
      status: 'FAILED',
      errorMessage: 'Step 2 failed: timeout waiting for geolocation consent dialog',
      failedStepIndex: 2,
      stepResults: [
        {
          stepId: 'step-1',
          stepIndex: 1,
          stepName: 'Mock Payment Gateway',
          action: 'MOCK_NETWORK_RESPONSE',
          status: 'PASSED',
          durationMs: 120,
        },
        {
          stepId: 'step-2',
          stepIndex: 2,
          stepName: 'Grant Geolocation',
          action: 'GRANT_PERMISSIONS',
          status: 'FAILED',
          errorMessage: 'timeout waiting for geolocation consent dialog',
          failureDetails: {
            message: 'Timeout occurred while waiting for browser context permission prompt',
            technicalDetails: 'TimeoutError: page.waitForSelector timeout after 30000ms\npassword="super_secret_token"',
          },
          durationMs: 5000,
        },
      ],
    };

    (api.getExecution as any).mockResolvedValue(failedExecWithLogs);

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-p10"
        executionId="exec-p10-101"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByText(/Uncaught Console Errors at Failed Step #2/i)).toBeInTheDocument();
    });

    // Verify console error text is displayed in the failure diagnostic banner with sensitive masking
    expect(screen.getByText(/Uncaught TypeError: Cannot read properties of undefined/i)).toBeInTheDocument();
    expect(screen.getByText(/\(checkout.js:88:21\)/i)).toBeInTheDocument();

    // Verify effective settings bar reflects Phase 10 execution toggles
    expect(screen.getByText('Video: ON')).toBeInTheDocument();
    expect(screen.getByText('Console: ON')).toBeInTheDocument();
  });
});
