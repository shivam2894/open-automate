import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import React, { useState } from 'react';
import { ExecutionSettingsModal } from '../components/execution/ExecutionSettingsModal';
import { ExecutionResultsModal } from '../components/execution/ExecutionResultsModal';
import { api } from '../api/client';
import { ExecutionResult, BrowserEngine } from '../types';
import { DEFAULT_EXECUTION_SETTINGS, ExecutionSettings } from '../utils/executionSettings';

vi.mock('../api/client', () => ({
  api: {
    getExecution: vi.fn().mockResolvedValue(null),
    listExecutions: vi.fn().mockResolvedValue([]),
    startExecution: vi.fn().mockResolvedValue({}),
    listExecutionArtifacts: vi.fn().mockResolvedValue([]),
    getExecutionConsoleLogs: vi.fn().mockResolvedValue([]),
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

describe('Phase 11 — End-to-End Multi-Browser Frontend Regression', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
  });

  const engines: BrowserEngine[] = ['CHROMIUM', 'FIREFOX', 'WEBKIT'];

  engines.forEach((engine) => {
    it(`configures execution settings for ${engine} and verifies payload mapping`, () => {
      let currentSettings: ExecutionSettings = {
        ...DEFAULT_EXECUTION_SETTINGS,
        browserEngine: 'CHROMIUM',
      };
      const onSettingsChangeSpy = vi.fn((newSettings: ExecutionSettings) => {
        currentSettings = newSettings;
      });

      const Wrapper = () => {
        const [settings, setSettings] = useState<ExecutionSettings>(currentSettings);
        return (
          <ExecutionSettingsModal
            isOpen={true}
            onClose={vi.fn()}
            settings={settings}
            onSettingsChange={(newSettings) => {
              setSettings(newSettings);
              onSettingsChangeSpy(newSettings);
            }}
          />
        );
      };

      render(<Wrapper />);

      expect(screen.getByText('Execution & Evidence Settings')).toBeInTheDocument();

      // Click the engine selection button
      const engineButton = screen.getByRole('button', {
        name: new RegExp(engine === 'CHROMIUM' ? 'Chromium' : engine === 'FIREFOX' ? 'Firefox' : 'WebKit', 'i'),
      });
      fireEvent.click(engineButton);

      expect(onSettingsChangeSpy).toHaveBeenCalled();
      expect(currentSettings.browserEngine).toBe(engine);
    });

    it(`renders complete execution results modal with ${engine} attribution and video player`, async () => {
      const mockResult: ExecutionResult = {
        executionId: `exec-p11-${engine.toLowerCase()}-001`,
        projectId: 'proj-p11',
        testCaseId: 'tc-p11-e2e',
        testCaseName: `E2E Full Regression Workflow on ${engine}`,
        status: 'PASSED',
        startTime: '2026-11-23T19:00:00Z',
        endTime: '2026-11-23T19:00:06Z',
        durationMs: 6240,
        browser: engine,
        recordVideo: true,
        captureConsoleLogs: true,
        videoArtifacts: [
          {
            id: `vid-${engine.toLowerCase()}-1`,
            executionId: `exec-p11-${engine.toLowerCase()}-001`,
            filename: 'video.webm',
            storageKey: 'videos/video.webm',
            fileSizeBytes: 314572,
            sha256Hash: 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855',
          },
        ],
        stepResults: [
          {
            stepId: 'step-1',
            stepIndex: 1,
            stepName: 'Navigate to E2E Sandbox',
            action: 'OPEN_URL',
            status: 'PASSED',
            durationMs: 250,
          },
          {
            stepId: 'step-2',
            stepIndex: 2,
            stepName: 'Enter username',
            action: 'SET_TEXT',
            status: 'PASSED',
            durationMs: 180,
          },
          {
            stepId: 'step-3',
            stepIndex: 3,
            stepName: 'Click process button',
            action: 'CLICK',
            status: 'PASSED',
            durationMs: 140,
          },
          {
            stepId: 'step-4',
            stepIndex: 4,
            stepName: 'Verify processed status',
            action: 'VERIFY_TEXT',
            status: 'PASSED',
            durationMs: 90,
          },
        ],
      };

      vi.mocked(api.getExecution).mockResolvedValue(mockResult);
      vi.mocked(api.listExecutionArtifacts).mockResolvedValue([
        {
          id: `vid-${engine.toLowerCase()}-1`,
          executionId: `exec-p11-${engine.toLowerCase()}-001`,
          artifactType: 'VIDEO',
          filename: 'video.webm',
          storageKey: 'videos/video.webm',
          fileSizeBytes: 314572,
          sha256Hash: 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855',
        },
      ]);
      vi.mocked(api.getExecutionConsoleLogs).mockResolvedValue([
        {
          timestamp: '2026-11-23T19:00:01Z',
          level: 'INFO',
          text: `E2E Execution initiated on ${engine}`,
          stepIndex: 1,
        },
        {
          timestamp: '2026-11-23T19:00:03Z',
          level: 'LOG',
          text: 'Action processed for user',
          stepIndex: 3,
        },
      ]);

      render(
        <ExecutionResultsModal
          isOpen={true}
          onClose={vi.fn()}
          projectId="proj-p11"
          executionId={mockResult.executionId}
        />
      );

      // Verify title & status
      await waitFor(() => {
        expect(screen.getByText(mockResult.testCaseName)).toBeInTheDocument();
        expect(screen.getByText('PASSED')).toBeInTheDocument();
      });

      // Verify video player container
      await waitFor(() => {
        expect(screen.getByText('Execution Video Recording')).toBeInTheDocument();
      });

      const videoElement = document.querySelector('video');
      expect(videoElement).toBeInTheDocument();
      expect(videoElement?.getAttribute('src')).toContain('/artifacts/videos/video.webm');

      // Verify console telemetry viewer drawer
      const consoleToggle = screen.getByTitle('Toggle Browser Console Telemetry Logs');
      expect(consoleToggle).toBeInTheDocument();
      fireEvent.click(consoleToggle);

      await waitFor(() => {
        expect(screen.getByText('Browser Console & Error Telemetry')).toBeInTheDocument();
        expect(screen.getByText(`E2E Execution initiated on ${engine}`)).toBeInTheDocument();
        expect(screen.getByText('Action processed for user')).toBeInTheDocument();
      });
    });
  });
});
