import { render, screen, fireEvent, act, waitFor } from '@testing-library/react';
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { WebRecorderSection } from '../components/recorder/WebRecorderSection';

vi.mock('../api/client', () => ({
  api: {
    startRecorderSession: vi.fn(),
    getRecorderSession: vi.fn(),
    pauseRecorderSession: vi.fn(),
    resumeRecorderSession: vi.fn(),
    stopRecorderSession: vi.fn(),
    discardRecorderSession: vi.fn(),
    addRecorderAssertion: vi.fn(),
    updateRecordedSteps: vi.fn(),
    saveRecordedTestCase: vi.fn(),
    importRecordedTestCase: vi.fn(),
    navigateRecorderSession: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number = 400) {
      super(message);
      this.status = status;
    }
  },
}));

describe('WebRecorderSection — Browser Extension Mode Integration', () => {
  const projectId = 'proj_rec_e5b';

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  function simulateExtensionMessage(type: string, payload: any, requestId?: string) {
    act(() => {
      window.dispatchEvent(
        new MessageEvent('message', {
          source: window,
          origin: window.location.origin,
          data: {
            source: 'OPENAUTOMATE_EXTENSION',
            type,
            version: '1.0.0',
            requestId: requestId || 'req_mock',
            timestamp: Date.now(),
            payload,
          },
        })
      );
    });
  }

  it('normalizes target URL and dispatches RECORDER_START with https scheme to extension', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebRecorderSection projectId={projectId} />);

    // 1. Extension presence & pairing handshake
    simulateExtensionMessage('PONG_EXTENSION', {
      version: '1.0.0',
      status: 'PAIRED',
      paired: true,
      pairedProjectId: projectId,
      pairedOrigin: window.location.origin,
    });

    await waitFor(() => {
      expect(screen.getByText(/Paired with OpenAutomate Extension/)).toBeDefined();
    });

    // 2. Select Browser Extension mode
    const extModeBtn = screen.queryByRole('button', { name: /Browser Extension/i });
    if (extModeBtn) {
      fireEvent.click(extModeBtn);
    }

    // 3. Enter target URL without protocol (e.g. www.saucedemo.com)
    const urlInput = screen.getByPlaceholderText('https://example.com');
    fireEvent.change(urlInput, { target: { value: 'www.saucedemo.com' } });

    // 4. Click Launch & Record with Extension
    const launchBtn = screen.getByRole('button', { name: /Launch & Record with Extension/i });
    fireEvent.click(launchBtn);

    // 5. Verify postMessage was dispatched with normalized URL: https://www.saucedemo.com
    await waitFor(() => {
      expect(postMessageSpy).toHaveBeenCalledWith(
        expect.objectContaining({
          source: 'OPENAUTOMATE_WEBAPP',
          type: 'RECORDER_START',
          payload: { targetUrl: 'https://www.saucedemo.com' },
        }),
        window.location.origin
      );
    });
  });

  it('rejects unsupported protocols (e.g. ftp:// or javascript:) with error before sending message', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebRecorderSection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      version: '1.0.0',
      status: 'PAIRED',
      paired: true,
      pairedProjectId: projectId,
      pairedOrigin: window.location.origin,
    });

    const extModeBtn = screen.queryByRole('button', { name: /Browser Extension/i });
    if (extModeBtn) {
      fireEvent.click(extModeBtn);
    }

    const urlInput = screen.getByPlaceholderText('https://example.com');
    fireEvent.change(urlInput, { target: { value: 'ftp://files.example.com' } });

    const launchBtn = screen.getByRole('button', { name: /Launch & Record with Extension/i });
    fireEvent.click(launchBtn);

    await waitFor(() => {
      expect(screen.getByText(/Only http:\/\/ and https:\/\/ URLs can be recorded/)).toBeDefined();
    });

    // Ensure RECORDER_START was NOT sent
    expect(postMessageSpy).not.toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'RECORDER_START',
      }),
      expect.anything()
    );
  });

  it('activates session and displays initial OPEN_URL step when RECORDER_START succeeds', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebRecorderSection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      version: '1.0.0',
      status: 'PAIRED',
      paired: true,
      pairedProjectId: projectId,
      pairedOrigin: window.location.origin,
    });

    const extModeBtn = screen.queryByRole('button', { name: /Browser Extension/i });
    if (extModeBtn) {
      fireEvent.click(extModeBtn);
    }

    const urlInput = screen.getByPlaceholderText('https://example.com');
    fireEvent.change(urlInput, { target: { value: 'https://www.saucedemo.com/' } });

    const launchBtn = screen.getByRole('button', { name: /Launch & Record with Extension/i });
    fireEvent.click(launchBtn);

    // Locate the start call's requestId
    const startCall = postMessageSpy.mock.calls.find(
      (c) => c[0]?.type === 'RECORDER_START'
    );
    expect(startCall).toBeDefined();
    const startReqId = startCall![0].requestId;

    // Simulate extension response indicating new target tab 555 was opened
    simulateExtensionMessage(
      'RECORDER_START_RESPONSE',
      {
        success: true,
        data: {
          sessionId: 'rec_sess_100',
          tabId: 555,
          status: 'RECORDING',
          stepCount: 1,
          steps: [
            {
              action: 'OPEN_URL',
              targetUrl: 'https://www.saucedemo.com/',
              timestamp: Date.now(),
              targetDescription: 'Open https://www.saucedemo.com/',
              sequence: 1,
            },
          ],
          targetUrl: 'https://www.saucedemo.com/',
        },
      },
      startReqId
    );

    // Verify UI displays active session with the initial OPEN_URL step
    await waitFor(() => {
      expect(screen.getByText('Browser Extension Session')).toBeDefined();
      expect(screen.getByText('Recorded Steps (1)')).toBeDefined();
      expect(screen.getByText('Open https://www.saucedemo.com/')).toBeDefined();
    });

    // Simulate subsequent live action from the target tab
    simulateExtensionMessage('RECORDER_STATE_UPDATE', {
      status: 'RECORDING',
      stepCount: 2,
      sessionId: 'rec_sess_100',
      step: {
        action: 'CLICK',
        targetUrl: 'https://www.saucedemo.com/',
        timestamp: Date.now(),
        targetDescription: 'Click Login Button',
        sequence: 2,
        suggestedObjectName: 'login_button',
      },
    });

    await waitFor(() => {
      expect(screen.getByText('Recorded Steps (2)')).toBeDefined();
      expect(screen.getByText('Click Login Button')).toBeDefined();
    });
  });

  it('supports pause, resume, stop, and discard lifecycle controls', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebRecorderSection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      version: '1.0.0',
      status: 'PAIRED',
      paired: true,
      pairedProjectId: projectId,
      pairedOrigin: window.location.origin,
    });

    const extModeBtn = screen.queryByRole('button', { name: /Browser Extension/i });
    if (extModeBtn) {
      fireEvent.click(extModeBtn);
    }

    const urlInput = screen.getByPlaceholderText('https://example.com');
    fireEvent.change(urlInput, { target: { value: 'https://www.saucedemo.com/' } });

    fireEvent.click(screen.getByRole('button', { name: /Launch & Record with Extension/i }));

    const startCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_START');
    simulateExtensionMessage(
      'RECORDER_START_RESPONSE',
      {
        success: true,
        data: {
          sessionId: 'rec_sess_100',
          tabId: 555,
          status: 'RECORDING',
          stepCount: 1,
          steps: [],
          targetUrl: 'https://www.saucedemo.com/',
        },
      },
      startCall![0].requestId
    );

    await waitFor(() => {
      expect(screen.getByText('RECORDING')).toBeDefined();
    });

    // Click Pause
    const pauseBtn = screen.getByRole('button', { name: /Pause/i });
    fireEvent.click(pauseBtn);

    const pauseCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_PAUSE');
    expect(pauseCall).toBeDefined();

    simulateExtensionMessage('RECORDER_PAUSE_RESPONSE', { success: true }, pauseCall![0].requestId);
    await waitFor(() => {
      expect(screen.getByText('PAUSED')).toBeDefined();
    });

    // Click Resume
    const resumeBtn = screen.getByRole('button', { name: /Resume/i });
    fireEvent.click(resumeBtn);

    const resumeCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_RESUME');
    expect(resumeCall).toBeDefined();

    simulateExtensionMessage('RECORDER_RESUME_RESPONSE', { success: true }, resumeCall![0].requestId);
    await waitFor(() => {
      expect(screen.getByText('RECORDING')).toBeDefined();
    });

    // Click Stop
    const stopBtn = screen.getByRole('button', { name: /Stop/i });
    fireEvent.click(stopBtn);

    const stopCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_STOP');
    expect(stopCall).toBeDefined();

    simulateExtensionMessage('RECORDER_STOP_RESPONSE', { success: true, steps: [] }, stopCall![0].requestId);
    await waitFor(() => {
      expect(screen.getByText('STOPPED')).toBeDefined();
    });

    // Click Discard
    const discardBtn = screen.getByRole('button', { name: /Discard/i });
    fireEvent.click(discardBtn);

    const discardCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_DISCARD');
    expect(discardCall).toBeDefined();

    simulateExtensionMessage('RECORDER_DISCARD_RESPONSE', { success: true }, discardCall![0].requestId);
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Launch & Record with Extension/i })).toBeDefined();
    });
  });

  it('auto-sanitizes hostname to remove dots in default test case name and validates against invalid names before import', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebRecorderSection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      version: '1.0.0',
      status: 'PAIRED',
      paired: true,
      pairedProjectId: projectId,
      pairedOrigin: window.location.origin,
    });

    const extModeBtn = screen.queryByRole('button', { name: /Browser Extension/i });
    if (extModeBtn) {
      fireEvent.click(extModeBtn);
    }

    const urlInput = screen.getByPlaceholderText('https://example.com');
    fireEvent.change(urlInput, { target: { value: 'https://www.saucedemo.com/' } });

    fireEvent.click(screen.getByRole('button', { name: /Launch & Record with Extension/i }));

    const startCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_START');
    simulateExtensionMessage(
      'RECORDER_START_RESPONSE',
      {
        success: true,
        data: {
          sessionId: 'rec_sess_dots',
          tabId: 555,
          status: 'RECORDING',
          stepCount: 1,
          targetUrl: 'https://www.saucedemo.com/',
          steps: [
            {
              action: 'OPEN_URL',
              targetUrl: 'https://www.saucedemo.com/',
              timestamp: Date.now(),
              sequence: 1,
              targetDescription: 'Open https://www.saucedemo.com/',
            },
          ],
        },
      },
      startCall![0].requestId
    );

    // Stop recording to reveal the import form
    const stopBtn = await screen.findByRole('button', { name: /Stop/i });
    fireEvent.click(stopBtn);
    const stopCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_STOP');
    simulateExtensionMessage(
      'RECORDER_STOP_RESPONSE',
      {
        success: true,
        steps: [
          {
            action: 'OPEN_URL',
            targetUrl: 'https://www.saucedemo.com/',
            timestamp: Date.now(),
            sequence: 1,
            targetDescription: 'Open https://www.saucedemo.com/',
          },
        ],
      },
      stopCall![0].requestId
    );

    // Verify sanitized default name has no dots
    const nameInput = (await screen.findByDisplayValue('Recorded - saucedemo com')) as HTMLInputElement;
    expect(nameInput).toBeDefined();
    expect(nameInput.value).not.toContain('.');

    // Verify client validation prevents submitting name with dots
    fireEvent.change(nameInput, { target: { value: 'Invalid.Name.With.Dots' } });
    const importBtn = screen.getByRole('button', { name: /Import Test Case/i });
    fireEvent.click(importBtn);

    await waitFor(() => {
      expect(screen.getByText(/no dots or special characters allowed/i)).toBeDefined();
    });
  });
});
