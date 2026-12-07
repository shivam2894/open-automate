import { render, screen, act, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { WebRecorderSection } from '../components/recorder/WebRecorderSection';
import { api } from '../api/client';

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

describe('WebRecorderSection Component', () => {
  const projectId = 'proj-rec-1';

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
            requestId: requestId || 'req_rec_mock',
            timestamp: Date.now(),
            payload,
          },
        })
      );
    });
  }

  function pairExtension() {
    simulateExtensionMessage('PONG_EXTENSION', {
      version: '1.0.0',
      status: 'PAIRED',
      paired: true,
      pairedProjectId: projectId,
      pairedOrigin: window.location.origin,
    });
  }

  async function startRecordingSession(user: ReturnType<typeof userEvent.setup>, postMessageSpy: any) {
    const launchBtn = await screen.findByRole('button', { name: /Launch & Record with Extension/i });
    await user.click(launchBtn);

    const startCall = postMessageSpy.mock.calls.find((c: any[]) => c[0]?.type === 'RECORDER_START');
    expect(startCall).toBeDefined();

    simulateExtensionMessage(
      'RECORDER_START_RESPONSE',
      {
        success: true,
        data: {
          sessionId: 'sess-rec-1',
          tabId: 501,
          status: 'RECORDING',
          stepCount: 1,
          steps: [
            {
              action: 'OPEN_URL',
              targetUrl: 'https://example.com',
              timestamp: Date.now(),
              targetDescription: 'Open https://example.com',
              sequence: 1,
            },
          ],
          targetUrl: 'https://example.com',
        },
      },
      startCall[0].requestId
    );
  }

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  afterEach(() => {
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('renders extension setup guide when extension is not paired', () => {
    render(<WebRecorderSection projectId={projectId} />);

    expect(screen.getByText('Web Recorder')).toBeInTheDocument();
    expect(screen.getByText('OpenAutomate Browser Extension Required')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Open Extension Setup Guide/i })).toBeInTheDocument();
  });

  it('renders launcher view initially when extension is paired and no session is active', async () => {
    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();

    await waitFor(() => {
      expect(screen.getByPlaceholderText('https://example.com')).toBeInTheDocument();
    });
    expect(screen.getByRole('button', { name: /Launch & Record with Extension/i })).toBeInTheDocument();
  });

  it('starts a recording session and renders active session timeline', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    await waitFor(() => {
      expect(screen.getByText('RECORDING')).toBeInTheDocument();
      expect(screen.getByText('Browser Extension Session')).toBeInTheDocument();
      expect(screen.getByText('Open https://example.com')).toBeInTheDocument();
    });
  });

  it('pauses and resumes recording session', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    const pauseBtn = await screen.findByRole('button', { name: /Pause/i });
    await user.click(pauseBtn);

    const pauseCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_PAUSE');
    expect(pauseCall).toBeDefined();
    simulateExtensionMessage('RECORDER_PAUSE_RESPONSE', { success: true }, pauseCall![0].requestId);
    simulateExtensionMessage('RECORDER_STATE_UPDATE', { status: 'PAUSED' });

    await waitFor(() => {
      expect(screen.getByText('PAUSED')).toBeInTheDocument();
    });

    const resumeBtn = screen.getByRole('button', { name: /Resume/i });
    await user.click(resumeBtn);

    const resumeCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_RESUME');
    expect(resumeCall).toBeDefined();
    simulateExtensionMessage('RECORDER_RESUME_RESPONSE', { success: true }, resumeCall![0].requestId);
    simulateExtensionMessage('RECORDER_STATE_UPDATE', { status: 'RECORDING' });

    await waitFor(() => {
      expect(screen.getByText('RECORDING')).toBeInTheDocument();
    });
  });

  it('stops recording session', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    const stopBtn = await screen.findByRole('button', { name: /Stop/i });
    await user.click(stopBtn);

    const stopCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_STOP');
    expect(stopCall).toBeDefined();
    simulateExtensionMessage('RECORDER_STOP_RESPONSE', { success: true }, stopCall![0].requestId);
    simulateExtensionMessage('RECORDER_STATE_UPDATE', { status: 'STOPPED' });

    await waitFor(() => {
      expect(screen.getByText('STOPPED')).toBeInTheDocument();
    });
  });

  it('saves recorded test case and triggers callback', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    const onTestCaseSaved = vi.fn();

    vi.mocked(api.importRecordedTestCase).mockResolvedValue({
      testCase: {
        schemaVersion: '2.0',
        id: 'tc-saved-1',
        name: 'Recorded Login Flow',
        description: '',
        tags: [],
        nodes: [],
        createdAt: '2026-10-20T00:00:00Z',
        updatedAt: '2026-10-20T00:00:00Z',
      },
      importedStepCount: 1,
      omittedStepCount: 0,
      warnings: [],
      receipt: {
        operationId: 'op-1',
        payloadSha256: 'abc123',
        importedAt: '2026-10-20T00:00:00Z',
        createdObjectIds: [],
        reusedObjectIds: [],
        importedStepCount: 1,
        omittedStepCount: 0,
        warnings: [],
      },
      createdObjects: [],
      reusedObjects: [],
      isReplay: false,
    });

    render(<WebRecorderSection projectId={projectId} onTestCaseSaved={onTestCaseSaved} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    const stopBtn = await screen.findByRole('button', { name: /Stop/i });
    await user.click(stopBtn);
    const stopCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_STOP');
    simulateExtensionMessage('RECORDER_STOP_RESPONSE', { success: true }, stopCall![0].requestId);
    simulateExtensionMessage('RECORDER_STATE_UPDATE', { status: 'STOPPED' });

    const nameInput = await screen.findByPlaceholderText(/e\.g\. Recorded Checkout Flow/i);
    await user.clear(nameInput);
    await user.type(nameInput, 'Recorded Login Flow');

    const saveBtn = screen.getByRole('button', { name: /Import Test Case/i });
    await user.click(saveBtn);

    await waitFor(() => {
      expect(api.importRecordedTestCase).toHaveBeenCalledWith(
        projectId,
        expect.objectContaining({
          name: 'Recorded Login Flow',
        })
      );
      expect(onTestCaseSaved).toHaveBeenCalled();
    });
  });

  it('discards recording session and returns to launcher', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    const discardBtn = await screen.findByRole('button', { name: /Discard/i });
    await user.click(discardBtn);

    const discardCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_DISCARD');
    if (discardCall) {
      simulateExtensionMessage('RECORDER_DISCARD_RESPONSE', { success: true }, discardCall[0].requestId);
    }

    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Launch & Record with Extension/i })).toBeInTheDocument();
    });
  });

  it('renders error notice when session launch fails', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();

    const launchBtn = await screen.findByRole('button', { name: /Launch & Record with Extension/i });
    await user.click(launchBtn);

    const startCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'RECORDER_START');
    simulateExtensionMessage(
      'ERROR_RESPONSE',
      { message: 'Extension tab permission denied' },
      startCall![0].requestId
    );

    await waitFor(() => {
      expect(screen.getByText(/Extension tab permission denied/i)).toBeInTheDocument();
    });
  });

  it('renders newly captured steps live while RECORDING without clicking Stop', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    simulateExtensionMessage('RECORDER_STATE_UPDATE', {
      status: 'RECORDING',
      step: {
        id: 'step-live-2',
        sequence: 2,
        action: 'CLICK',
        targetDescription: 'Click Sign In button',
        timestamp: Date.now(),
      },
    });

    await waitFor(() => {
      expect(screen.getByText('Click Sign In button')).toBeInTheDocument();
      expect(screen.getByText('RECORDING')).toBeInTheDocument();
    });
  });

  it('updates existing step in-place by sequence without duplicating step count', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebRecorderSection projectId={projectId} />);
    pairExtension();
    await startRecordingSession(user, postMessageSpy);

    simulateExtensionMessage('RECORDER_STATE_UPDATE', {
      status: 'RECORDING',
      step: {
        id: 'step-2',
        sequence: 2,
        action: 'SET_TEXT',
        value: 'alice',
        targetDescription: 'Type username alice',
        timestamp: Date.now(),
      },
    });

    await waitFor(() => {
      expect(screen.getByText('Type username alice')).toBeInTheDocument();
    });

    simulateExtensionMessage('RECORDER_STATE_UPDATE', {
      status: 'RECORDING',
      step: {
        id: 'step-2',
        sequence: 2,
        action: 'SET_TEXT',
        value: 'alice@example.com',
        targetDescription: 'Type username alice@example.com',
        timestamp: Date.now(),
      },
    });

    await waitFor(() => {
      expect(screen.getByText('Type username alice@example.com')).toBeInTheDocument();
      expect(screen.queryByText('Type username alice')).not.toBeInTheDocument();
    });
  });
});
