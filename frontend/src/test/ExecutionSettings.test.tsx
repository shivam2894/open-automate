import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import React, { useState } from 'react';
import { ExecutionSettingsModal } from '../components/execution/ExecutionSettingsModal';
import {
  DEFAULT_EXECUTION_SETTINGS,
  loadExecutionSettings,
  saveExecutionSettings,
  toExecutionRequestPayload,
  toSuiteExecutionPayload,
  ExecutionSettings,
  STORAGE_KEY,
  LEGACY_STORAGE_KEY,
} from '../utils/executionSettings';

describe('ExecutionSettings', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.clearAllMocks();
  });

  describe('executionSettings utility', () => {
    it('returns default settings when localStorage is empty', () => {
      const settings = loadExecutionSettings();
      expect(settings).toEqual(DEFAULT_EXECUTION_SETTINGS);
      expect(settings.captureScreenshotsOnFailure).toBe(true);
      expect(settings.captureScreenshotsBeforeStep).toBe(false);
      expect(settings.captureScreenshotsAfterStep).toBe(false);
      expect(settings.captureFullPageScreenshots).toBe(false);
      expect(settings.traceRecordingMode).toBe('ON_FAILURE');
      expect(settings.recordVideo).toBe(false);
      expect(settings.captureConsoleLogs).toBe(false);
    });

    it('persists and loads customized settings', () => {
      const custom: ExecutionSettings = {
        captureScreenshotsOnFailure: false,
        captureScreenshotsBeforeStep: true,
        captureScreenshotsAfterStep: true,
        captureFullPageScreenshots: true,
        traceRecordingMode: 'ALL',
        browserEngine: 'FIREFOX',
        distributed: false,
        recordVideo: true,
        captureConsoleLogs: true,
        slowMoMs: 500,
      };
      saveExecutionSettings(custom);
      const loaded = loadExecutionSettings();
      expect(loaded).toEqual({
        ...custom,
        gitRevision: undefined,
        executionTarget: 'LOCAL_ENGINE',
        targetWorkerId: undefined,
        headless: true,
      });
    });

    it('gracefully recovers from invalid localStorage JSON', () => {
      localStorage.setItem(STORAGE_KEY, 'not-valid-json{{');
      const loaded = loadExecutionSettings();
      expect(loaded).toEqual(DEFAULT_EXECUTION_SETTINGS);
    });

    it('fills in missing properties when partial settings are in localStorage', () => {
      localStorage.setItem(
        LEGACY_STORAGE_KEY,
        JSON.stringify({ captureScreenshotsBeforeStep: true, traceRecordingMode: 'OFF' })
      );
      const loaded = loadExecutionSettings();
      expect(loaded.captureScreenshotsBeforeStep).toBe(true);
      expect(loaded.traceRecordingMode).toBe('OFF');
      expect(loaded.captureScreenshotsOnFailure).toBe(true);
      expect(loaded.captureScreenshotsAfterStep).toBe(false);
      expect(loaded.captureFullPageScreenshots).toBe(false);
    });

    it('converts settings to execution and suite payloads with proper aliases', () => {
      const settings: ExecutionSettings = {
        captureScreenshotsOnFailure: true,
        captureScreenshotsBeforeStep: false,
        captureScreenshotsAfterStep: true,
        captureFullPageScreenshots: false,
        traceRecordingMode: 'ON_FAILURE',
      };

      const execPayload = toExecutionRequestPayload(settings, { headless: false });
      expect(execPayload).toMatchObject({
        headless: false,
        captureScreenshotsOnFailure: true,
        captureScreenshotsBeforeStep: false,
        captureScreenshotsAfterStep: true,
        captureFullPageScreenshots: false,
        traceRecordingMode: 'ON_FAILURE',
        screenshotOnFailure: true,
        screenshotBeforeStep: false,
        screenshotAfterStep: true,
        fullPageScreenshot: false,
        traceMode: 'ON_FAILURE',
      });

      const suitePayload = toSuiteExecutionPayload(settings, { headless: true });
      expect(suitePayload).toMatchObject({
        headless: true,
        captureScreenshotsOnFailure: true,
        captureScreenshotsBeforeStep: false,
        captureScreenshotsAfterStep: true,
        captureFullPageScreenshots: false,
        traceRecordingMode: 'ON_FAILURE',
        screenshotOnFailure: true,
        screenshotBeforeStep: false,
        screenshotAfterStep: true,
        fullPageScreenshot: false,
        traceMode: 'ON_FAILURE',
      });
    });
  });

  describe('ExecutionSettingsModal Component', () => {
    const ControlledModalWrapper: React.FC<{
      initialSettings?: ExecutionSettings;
      onClose?: () => void;
      onSettingsChangeSpy?: (settings: ExecutionSettings) => void;
    }> = ({ initialSettings = DEFAULT_EXECUTION_SETTINGS, onClose = vi.fn(), onSettingsChangeSpy }) => {
      const [currentSettings, setCurrentSettings] = useState<ExecutionSettings>(initialSettings);
      return (
        <ExecutionSettingsModal
          isOpen={true}
          settings={currentSettings}
          onSettingsChange={(newSettings) => {
            setCurrentSettings(newSettings);
            if (onSettingsChangeSpy) onSettingsChangeSpy(newSettings);
          }}
          onClose={onClose}
        />
      );
    };

    it('renders all toggles and trace options with initial settings', () => {
      render(<ControlledModalWrapper />);

      expect(screen.getByText('Execution & Evidence Settings')).toBeInTheDocument();
      expect(screen.getByText('Capture Screenshot on Failure')).toBeInTheDocument();
      expect(screen.getByText('Capture Screenshot Before Step')).toBeInTheDocument();
      expect(screen.getByText('Capture Screenshot After Step')).toBeInTheDocument();
      expect(screen.getByText('Full-Page Screenshots')).toBeInTheDocument();

      expect(screen.getAllByText('ON_FAILURE').length).toBeGreaterThanOrEqual(1);
      expect(screen.getByText('ALL')).toBeInTheDocument();
      expect(screen.getByText('OFF')).toBeInTheDocument();
    });

    it('allows toggling screenshot options and changing trace recording mode', () => {
      const onSettingsChangeSpy = vi.fn();

      render(<ControlledModalWrapper onSettingsChangeSpy={onSettingsChangeSpy} />);

      // Toggle 'Full-Page Screenshots' checkbox
      const fullPageCheckbox = screen.getByLabelText(/Full-Page Screenshots/i);
      expect(fullPageCheckbox).not.toBeChecked();
      fireEvent.click(fullPageCheckbox);
      expect(fullPageCheckbox).toBeChecked();

      expect(onSettingsChangeSpy).toHaveBeenCalledWith(
        expect.objectContaining({ captureFullPageScreenshots: true })
      );

      // Select 'ALL' for trace recording mode
      const allModeBtn = screen.getByText('ALL').closest('button');
      expect(allModeBtn).toBeTruthy();
      fireEvent.click(allModeBtn!);

      expect(onSettingsChangeSpy).toHaveBeenCalledWith(
        expect.objectContaining({ traceRecordingMode: 'ALL' })
      );
    });

    it('allows toggling video recording and console telemetry options', () => {
      const onSettingsChangeSpy = vi.fn();

      render(<ControlledModalWrapper onSettingsChangeSpy={onSettingsChangeSpy} />);

      const videoCheckbox = screen.getByLabelText(/Record Execution Video/i);
      expect(videoCheckbox).not.toBeChecked();
      fireEvent.click(videoCheckbox);
      expect(videoCheckbox).toBeChecked();

      expect(onSettingsChangeSpy).toHaveBeenCalledWith(
        expect.objectContaining({ recordVideo: true })
      );

      const consoleCheckbox = screen.getByLabelText(/Capture Browser Console/i);
      expect(consoleCheckbox).not.toBeChecked();
      fireEvent.click(consoleCheckbox);
      expect(consoleCheckbox).toBeChecked();

      expect(onSettingsChangeSpy).toHaveBeenCalledWith(
        expect.objectContaining({ captureConsoleLogs: true })
      );
    });

    it('resets settings to defaults when Reset to Defaults is clicked', () => {
      const onSettingsChangeSpy = vi.fn();
      const customSettings: ExecutionSettings = {
        captureScreenshotsOnFailure: false,
        captureScreenshotsBeforeStep: true,
        captureScreenshotsAfterStep: true,
        captureFullPageScreenshots: true,
        traceRecordingMode: 'OFF',
      };

      render(
        <ControlledModalWrapper
          initialSettings={customSettings}
          onSettingsChangeSpy={onSettingsChangeSpy}
        />
      );

      const resetBtn = screen.getByRole('button', { name: /Reset to Defaults/i });
      fireEvent.click(resetBtn);

      expect(onSettingsChangeSpy).toHaveBeenCalledWith(DEFAULT_EXECUTION_SETTINGS);
    });

    it('closes when Done or Close button is clicked', () => {
      const onClose = vi.fn();

      render(<ControlledModalWrapper onClose={onClose} />);

      const doneBtn = screen.getByRole('button', { name: /Done/i });
      fireEvent.click(doneBtn);

      expect(onClose).toHaveBeenCalled();
    });
  });
});
