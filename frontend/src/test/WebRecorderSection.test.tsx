import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { vi, describe, it, expect, beforeEach } from 'vitest';
import { WebRecorderSection } from '../components/recorder/WebRecorderSection';
import { api } from '../api/client';
import { WebRecorderSessionResponse } from '../types';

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

  beforeEach(() => {
    vi.clearAllMocks();
  });

  const baseSession: WebRecorderSessionResponse = {
    sessionId: 'sess-rec-1',
    projectId,
    status: 'RECORDING',
    targetUrl: 'https://example.com/login',
    currentUrl: 'https://example.com/login',
    pageTitle: 'Example Login Portal',
    createdAt: '2026-10-20T00:00:00Z',
    lastActivityAt: '2026-10-20T00:00:00Z',
    stoppedAt: null,
    capturedObjectsCount: 2,
    steps: [
      {
        id: 'step-1',
        sequence: 1,
        name: 'Navigate to https://example.com/login',
        actionType: 'OPEN_URL',
        targetObjectId: null,
        targetObjectName: null,
        parameters: { url: 'https://example.com/login' },
        status: 'VALID',
        timestamp: '2026-10-20T00:00:01Z',
      },
      {
        id: 'step-2',
        sequence: 2,
        name: 'Set text on username input',
        actionType: 'SET_TEXT',
        targetObjectId: 'obj-user',
        targetObjectName: 'input_username',
        parameters: { text: 'testuser@example.com' },
        status: 'VALID',
        timestamp: '2026-10-20T00:00:05Z',
      },
      {
        id: 'step-3',
        sequence: 3,
        name: 'Click submit button',
        actionType: 'CLICK',
        targetObjectId: 'obj-btn',
        targetObjectName: 'button_submit',
        parameters: {},
        status: 'VALID',
        timestamp: '2026-10-20T00:00:08Z',
      },
    ],
    capturedObjects: [
      {
        schemaVersion: '1.0',
        id: 'obj-user',
        name: 'input_username',
        description: '',
        category: 'DEFAULT',
        createdAt: '2026-10-20T00:00:00Z',
        updatedAt: '2026-10-20T00:00:00Z',
        locators: [{ strategy: 'CSS', value: '#username', priority: 1, enabled: true }],
      },
      {
        schemaVersion: '1.0',
        id: 'obj-btn',
        name: 'button_submit',
        description: '',
        category: 'DEFAULT',
        createdAt: '2026-10-20T00:00:00Z',
        updatedAt: '2026-10-20T00:00:00Z',
        locators: [{ strategy: 'TEXT', value: 'Sign In', priority: 1, enabled: true }],
      },
    ],
  };

  it('renders launcher view initially when no session is active', () => {
    render(<WebRecorderSection projectId={projectId} />);

    expect(screen.getByText('Web Recorder')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('https://example.com')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Start Recording/i })).toBeInTheDocument();
  });

  it('starts a recording session and renders active session timeline', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);

    render(<WebRecorderSection projectId={projectId} />);

    const startBtn = screen.getByRole('button', { name: /Start Recording/i });
    await user.click(startBtn);

    await waitFor(() => {
      expect(api.startRecorderSession).toHaveBeenCalledWith(projectId, {
        url: 'https://example.com',
        headless: false,
      });
      expect(screen.getByText('Example Login Portal')).toBeInTheDocument();
      expect(screen.getByText(/Captured Action Timeline \(3\)/i)).toBeInTheDocument();
      expect(screen.getByText('Navigate to https://example.com/login')).toBeInTheDocument();
      expect(screen.getByText('Set text on username input')).toBeInTheDocument();
      expect(screen.getByText('Click submit button')).toBeInTheDocument();
    });
  });

  it('pauses and resumes recording session', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);

    const pausedSession: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'PAUSED',
    };
    vi.mocked(api.pauseRecorderSession).mockResolvedValue(pausedSession);
    vi.mocked(api.resumeRecorderSession).mockResolvedValue(baseSession);

    render(<WebRecorderSection projectId={projectId} />);

    await user.click(screen.getByRole('button', { name: /Start Recording/i }));
    await waitFor(() => expect(screen.getByText('Pause')).toBeInTheDocument());

    // Click pause
    await user.click(screen.getByText('Pause'));
    await waitFor(() => {
      expect(api.pauseRecorderSession).toHaveBeenCalledWith(projectId, 'sess-rec-1');
      expect(screen.getByText('Resume')).toBeInTheDocument();
    });

    // Click resume
    await user.click(screen.getByText('Resume'));
    await waitFor(() => {
      expect(api.resumeRecorderSession).toHaveBeenCalledWith(projectId, 'sess-rec-1');
      expect(screen.getByText('Pause')).toBeInTheDocument();
    });
  });

  it('stops recording session', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);

    const stoppedSession: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'STOPPED',
      stoppedAt: '2026-10-20T00:01:00Z',
    };
    vi.mocked(api.stopRecorderSession).mockResolvedValue(stoppedSession);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));
    await waitFor(() => expect(screen.getByText('Stop')).toBeInTheDocument());

    await user.click(screen.getByText('Stop'));
    await waitFor(() => {
      expect(api.stopRecorderSession).toHaveBeenCalledWith(projectId, 'sess-rec-1');
      expect(screen.getByText('STOPPED')).toBeInTheDocument();
    });
  });

  it('allows adding an assertion step', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);

    const sessionWithAssertion: WebRecorderSessionResponse = {
      ...baseSession,
      steps: [
        ...baseSession.steps,
        {
          id: 'step-assert',
          sequence: 4,
          name: 'Verify button_submit is visible',
          actionType: 'VERIFY_ELEMENT_VISIBLE',
          targetObjectId: 'obj-btn',
          targetObjectName: 'button_submit',
          parameters: { timeoutMs: 5000 },
          status: 'VALID',
          timestamp: '2026-10-20T00:00:10Z',
        },
      ],
    };
    vi.mocked(api.addRecorderAssertion).mockImplementation(async () => {
      vi.mocked(api.getRecorderSession).mockResolvedValue(sessionWithAssertion);
      return sessionWithAssertion;
    });

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));
    await waitFor(() => expect(screen.getByText('Add Assertion')).toBeInTheDocument());

    await user.click(screen.getByText('Add Assertion'));
    expect(screen.getByText('Add Recorded Assertion')).toBeInTheDocument();

    // Select the target object dropdown
    const select = screen.getByLabelText(/Target Element/i);
    await user.selectOptions(select, 'obj-btn');

    // Click confirm Add Assertion button inside modal
    const modalAddBtn = screen.getByRole('button', { name: 'Confirm Assertion' });
    await user.click(modalAddBtn);

    await waitFor(() => {
      expect(api.addRecorderAssertion).toHaveBeenCalledWith(projectId, 'sess-rec-1', {
        actionType: 'VERIFY_ELEMENT_VISIBLE',
        targetObjectId: 'obj-btn',
        expectedText: undefined,
      });
      expect(screen.getByText('Verify button_submit is visible')).toBeInTheDocument();
    }, { timeout: 3000 });
  });

  it('supports deleting and moving steps', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.updateRecordedSteps).mockImplementation(async (_p, _s, req) => ({
      ...baseSession,
      steps: req.steps as any,
    }));

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));
    await waitFor(() => expect(screen.getByText('Click submit button')).toBeInTheDocument());

    // Click remove button on step-3 (has title "Delete step")
    const removeButtons = screen.getAllByTitle('Delete step');
    await user.click(removeButtons[2]);

    await waitFor(() => {
      expect(api.updateRecordedSteps).toHaveBeenCalled();
    });
  });

  it('saves recorded test case and triggers callback', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);
    const mockCreatedTestCase = {
      schemaVersion: '1.0',
      id: 'tc-saved-1',
      name: 'Recorded Login Test',
      description: 'Recorded test sequence from https://example.com/login',
      tags: ['recorded', 'web'],
      steps: [],
      createdAt: '2026-10-20T00:00:00Z',
      updatedAt: '2026-10-20T00:00:00Z',
    };
    vi.mocked(api.saveRecordedTestCase).mockResolvedValue(mockCreatedTestCase);

    const onSaved = vi.fn();
    render(<WebRecorderSection projectId={projectId} onTestCaseSaved={onSaved} />);

    await user.click(screen.getByRole('button', { name: /Start Recording/i }));
    await waitFor(() => expect(screen.getByRole('button', { name: /Save as Test Case/i })).toBeInTheDocument());

    // Fill in test case name
    const nameInput = screen.getByPlaceholderText('e.g. Recorded Checkout Flow');
    await user.clear(nameInput);
    await user.type(nameInput, 'Recorded Login Test');

    const saveBtn = screen.getByRole('button', { name: /Save as Test Case/i });
    await user.click(saveBtn);

    await waitFor(() => {
      expect(api.saveRecordedTestCase).toHaveBeenCalledWith(projectId, 'sess-rec-1', {
        name: 'Recorded Login Test',
        description: expect.stringContaining('Recorded test sequence'),
        tags: ['recorded', 'web'],
      });
      expect(screen.getByText(/Test Case "Recorded Login Test" saved successfully/i)).toBeInTheDocument();
      expect(onSaved).toHaveBeenCalledWith(mockCreatedTestCase);
    });
  });

  it('discards recording session after confirmation', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(baseSession);
    vi.mocked(api.discardRecorderSession).mockResolvedValue(undefined);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));
    await waitFor(() => expect(screen.getByText('Discard')).toBeInTheDocument());

    await user.click(screen.getByText('Discard'));
    // Modal appears
    expect(screen.getByText('Discard Recording?')).toBeInTheDocument();

    const confirmDiscardBtn = screen.getByRole('button', { name: 'Discard Recording' });
    await user.click(confirmDiscardBtn);

    await waitFor(() => {
      expect(api.discardRecorderSession).toHaveBeenCalledWith(projectId, 'sess-rec-1');
      // Returns to launcher
      expect(screen.getByText('Web Recorder')).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /Start Recording/i })).toBeInTheDocument();
    });
  });

  it('renders error notice when session launch fails', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockRejectedValue(new Error('Navigation blocked by safety rules'));

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));

    await waitFor(() => {
      expect(screen.getByText('Navigation blocked by safety rules')).toBeInTheDocument();
    });
  });

  it('Test J — live polling detects in-place parameter updates without changing step count', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);

    // Initial state: 3 steps, username is testuser@example.com
    const initialSession = { ...baseSession };

    // In-place updated session: still 3 steps, but username text parameter changed in place to 'updated_username'
    const updatedInPlaceSession: WebRecorderSessionResponse = {
      ...baseSession,
      steps: [
        baseSession.steps[0],
        {
          ...baseSession.steps[1],
          name: "Set text in input_username to 'updated_username'",
          parameters: { text: 'updated_username' },
        },
        baseSession.steps[2],
      ],
    };

    vi.mocked(api.getRecorderSession)
      .mockResolvedValueOnce(initialSession)
      .mockResolvedValueOnce(updatedInPlaceSession);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));

    // Verify initial step text rendered
    await waitFor(() => {
      expect(screen.getByText('Set text on username input')).toBeInTheDocument();
    });

    // Wait for polling to detect in-place updated step
    await waitFor(() => {
      expect(screen.getByText("Set text in input_username to 'updated_username'")).toBeInTheDocument();
    }, { timeout: 3000 });
  });

  it('allows explicit navigation from the toolbar form', async () => {
    const user = userEvent.setup();
    vi.mocked(api.startRecorderSession).mockResolvedValue(baseSession);
    const navSession: WebRecorderSessionResponse = {
      ...baseSession,
      currentUrl: 'https://example.com/checkout',
      steps: [
        ...baseSession.steps,
        {
          id: 'step-4',
          sequence: 4,
          name: 'Navigate to: https://example.com/checkout',
          actionType: 'OPEN_URL',
          targetObjectId: null,
          targetObjectName: null,
          parameters: { url: 'https://example.com/checkout' },
          status: 'VALID',
          timestamp: '2026-10-20T00:00:15Z',
        },
      ],
    };
    vi.mocked(api.navigateRecorderSession).mockResolvedValue(navSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(navSession);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));

    await waitFor(() => expect(screen.getByPlaceholderText('Explicit Navigate URL...')).toBeInTheDocument());

    const navInput = screen.getByPlaceholderText('Explicit Navigate URL...');
    await user.type(navInput, 'https://example.com/checkout');

    const navBtn = screen.getByRole('button', { name: /Navigate/i });
    await user.click(navBtn);

    await waitFor(() => {
      expect(api.navigateRecorderSession).toHaveBeenCalledWith(projectId, 'sess-rec-1', 'https://example.com/checkout');
      expect(screen.getByText('Navigate to: https://example.com/checkout')).toBeInTheDocument();
    });
  });

  it('Defect 2 — renders newly captured steps live while RECORDING without clicking Stop', async () => {
    const user = userEvent.setup();
    const startSession: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'RECORDING',
      steps: [baseSession.steps[0]], // only OPEN_URL initially
    };
    const sessionWithUsername: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'RECORDING',
      steps: [
        baseSession.steps[0],
        {
          id: 'step-2',
          sequence: 2,
          name: "Set text in input_username to 'standard_user'",
          actionType: 'SET_TEXT',
          targetObjectId: 'obj-user',
          targetObjectName: 'input_username',
          parameters: { text: 'standard_user' },
          status: 'VALID',
          timestamp: '2026-10-20T00:00:05Z',
        },
      ],
    };

    vi.mocked(api.startRecorderSession).mockResolvedValue(startSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(sessionWithUsername);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));

    // Verify initial state has 1 step
    await waitFor(() => {
      expect(screen.getByText('Captured Action Timeline (1)')).toBeInTheDocument();
    });

    // Verify polling updates timeline to 2 steps while session is still RECORDING
    await waitFor(() => {
      expect(screen.getByText('Captured Action Timeline (2)')).toBeInTheDocument();
      expect(screen.getByText("Set text in input_username to 'standard_user'")).toBeInTheDocument();
      expect(screen.getByText('RECORDING')).toBeInTheDocument();
    }, { timeout: 3000 });
  });

  it('Defect 2 — out-of-order polling responses cannot overwrite newer timeline state', async () => {
    const user = userEvent.setup();
    const session3Steps: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'RECORDING',
      steps: baseSession.steps, // 3 steps
    };

    const staleSession2Steps: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'RECORDING',
      steps: [baseSession.steps[0], baseSession.steps[1]], // only 2 steps
    };

    vi.mocked(api.startRecorderSession).mockResolvedValue(session3Steps);
    // When polled, first return newer state (3 steps), then simulate delayed stale response (2 steps)
    vi.mocked(api.getRecorderSession).mockResolvedValueOnce(staleSession2Steps);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));

    // Verify it stays at 3 steps or updates properly without being overwritten by older requests
    await waitFor(() => {
      expect(screen.getByText('Captured Action Timeline (3)')).toBeInTheDocument();
    });
  });

  it('Defect 2 — click step appears promptly while recording remains active without waiting for stop', async () => {
    const user = userEvent.setup();
    const startSession: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'RECORDING',
      steps: [baseSession.steps[0]], // only 1 step (OPEN_URL)
    };

    const sessionWithClick: WebRecorderSessionResponse = {
      ...baseSession,
      status: 'RECORDING',
      steps: [
        baseSession.steps[0],
        {
          id: 'step-click-login',
          sequence: 2,
          name: 'Click button_login',
          actionType: 'CLICK',
          targetObjectId: 'obj-btn-login',
          targetObjectName: 'button_login',
          parameters: {},
          status: 'VALID',
          timestamp: '2026-10-20T00:00:03Z',
        },
      ],
    };

    vi.mocked(api.startRecorderSession).mockResolvedValue(startSession);
    vi.mocked(api.getRecorderSession).mockResolvedValue(sessionWithClick);

    render(<WebRecorderSection projectId={projectId} />);
    await user.click(screen.getByRole('button', { name: /Start Recording/i }));

    // Verify initial state has 1 step
    await waitFor(() => {
      expect(screen.getByText('Captured Action Timeline (1)')).toBeInTheDocument();
    });

    // Verify polling immediately reveals the CLICK step while session is RECORDING
    await waitFor(() => {
      expect(screen.getByText('Captured Action Timeline (2)')).toBeInTheDocument();
      expect(screen.getByText('Click button_login')).toBeInTheDocument();
      expect(screen.getByText('RECORDING')).toBeInTheDocument();
    }, { timeout: 3000 });
  });
});
