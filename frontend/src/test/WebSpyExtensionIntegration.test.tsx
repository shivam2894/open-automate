import { render, screen, fireEvent, act, waitFor } from '@testing-library/react';
import { describe, expect, it, vi, beforeEach, afterEach } from 'vitest';
import { WebSpySection } from '../components/spy/WebSpySection';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    startSpySession: vi.fn(),
    getSpySession: vi.fn(),
    navigateSpySession: vi.fn(),
    toggleInspectMode: vi.fn(),
    selectSpyElement: vi.fn(),
    validateSpyLocator: vi.fn(),
    saveInspectedObject: vi.fn(),
    closeSpySession: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number = 400) {
      super(message);
      this.status = status;
    }
  },
}));

describe('WebSpySection — Extension Mode & Local Staging (Phase E4)', () => {
  const projectId = 'proj_spy_e4';

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  // Helper to simulate incoming extension message with exact window origin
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

  it('renders extension mode launcher and launches inspection session via postMessage', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebSpySection projectId={projectId} />);

    // Announce paired extension presence
    simulateExtensionMessage('PONG_EXTENSION', {
      status: 'PAIRED',
      extensionVersion: '1.0.0',
      pairedOrigin: window.location.origin,
      pairedProjectId: projectId,
    });

    // Verify mode switches to Extension mode and displays connection badge
    expect(screen.getByText(/Extension Connected/i)).toBeInTheDocument();
    expect(screen.getByText(/Launch Object Spy via Browser Extension/i)).toBeInTheDocument();

    const urlInput = screen.getByPlaceholderText('https://example.com');
    fireEvent.change(urlInput, { target: { value: 'https://saucedemo.com' } });

    const startBtn = screen.getByRole('button', { name: /Start Object Spy/i });
    fireEvent.click(startBtn);

    // Verify SPY_START was dispatched via exact-origin postMessage
    expect(postMessageSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        source: 'OPENAUTOMATE_WEBAPP',
        type: 'SPY_START',
        payload: expect.objectContaining({
          targetUrl: 'https://saucedemo.com',
          projectId,
        }),
      }),
      window.location.origin
    );
  });

  it('displays element metadata and candidate locators on SPY_ELEMENT_SELECTED', async () => {
    render(<WebSpySection projectId={projectId} />);

    // Pair extension
    simulateExtensionMessage('PONG_EXTENSION', {
      status: 'PAIRED',
      extensionVersion: '1.0.0',
      pairedOrigin: window.location.origin,
      pairedProjectId: projectId,
    });

    // Start spy session response
    simulateExtensionMessage('SPY_STATE_UPDATE', {
      status: 'INSPECTING',
      message: 'Inspection started',
    });

    // Send element selected push event
    simulateExtensionMessage('SPY_ELEMENT_SELECTED', {
      sessionId: 'spy_sess_1',
      suggestedName: 'btn_login',
      metadata: {
        tagName: 'BUTTON',
        id: 'login-button',
        name: 'login-button',
        type: 'submit',
        role: 'button',
        accessibleName: 'Login',
        textPreview: 'LOGIN',
        testId: 'login-button',
        className: 'submit-button btn_action',
        visible: true,
        enabled: true,
        isSensitive: false,
      },
      candidates: [
        {
          strategy: 'TEST_ID',
          value: '[data-testid="login-button"]',
          score: 100,
          matchCount: 1,
          unique: true,
          valid: true,
          enabled: true,
          priority: 1,
        },
        {
          strategy: 'ROLE',
          value: 'button[name="Login"]',
          score: 90,
          matchCount: 1,
          unique: true,
          valid: true,
          enabled: true,
          priority: 2,
        },
        {
          strategy: 'CSS',
          value: '#login-button',
          score: 60,
          matchCount: 1,
          unique: true,
          valid: true,
          enabled: true,
          priority: 3,
        },
      ],
    });

    // Verify metadata rendered
    expect(screen.getByText('<BUTTON>')).toBeInTheDocument();
    expect(screen.getAllByText('login-button').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('"LOGIN"')).toBeInTheDocument();
    expect(screen.getByText('Visible')).toBeInTheDocument();
    expect(screen.getByText('Enabled')).toBeInTheDocument();

    // Verify candidate locators rendered
    expect(screen.getAllByText('TEST_ID').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByDisplayValue('[data-testid="login-button"]')).toBeInTheDocument();
    expect(screen.getByDisplayValue('button[name="Login"]')).toBeInTheDocument();
    expect(screen.getByDisplayValue('#login-button')).toBeInTheDocument();

    // Verify suggested name populated in staging form
    expect(screen.getByDisplayValue('btn_login')).toBeInTheDocument();
  });

  it('stages object locally in memory without invoking backend REST persistence (Phase E4 Governance)', async () => {
    render(<WebSpySection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      status: 'PAIRED',
      extensionVersion: '1.0.0',
      pairedOrigin: window.location.origin,
      pairedProjectId: projectId,
    });

    simulateExtensionMessage('SPY_ELEMENT_SELECTED', {
      suggestedName: 'btn_login',
      metadata: {
        tagName: 'BUTTON',
        role: 'button',
        accessibleName: 'Login',
        textPreview: 'LOGIN',
        visible: true,
        enabled: true,
        isSensitive: false,
      },
      candidates: [
        {
          strategy: 'TEST_ID',
          value: '[data-testid="login-button"]',
          matchCount: 1,
          unique: true,
          valid: true,
          enabled: true,
          priority: 1,
        },
      ],
    });

    // Click Stage Object Locally
    const stageBtn = screen.getByTestId('stage-object-btn');
    expect(stageBtn).toBeInTheDocument();
    fireEvent.click(stageBtn);

    // Verify local feedback
    expect(
      screen.getByText(/staged in local session memory!/i)
    ).toBeInTheDocument();

    // Verify staged object appears in locally staged list with STAGED_LOCAL badge
    expect(screen.getByText('Locally Staged Objects')).toBeInTheDocument();
    expect(screen.getByText('STAGED_LOCAL')).toBeInTheDocument();

    // STRICT PHASE E4 GOVERNANCE: Verify zero backend API persistence calls occurred!
    expect(api.saveInspectedObject).not.toHaveBeenCalled();
  });

  it('allows live testing of custom locators against target page via extension bridge', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebSpySection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      status: 'PAIRED',
      extensionVersion: '1.0.0',
      pairedOrigin: window.location.origin,
      pairedProjectId: projectId,
    });

    simulateExtensionMessage('SPY_STATE_UPDATE', {
      status: 'INSPECTING',
    });

    const selectorInput = screen.getByPlaceholderText('Locator expression...');
    fireEvent.change(selectorInput, { target: { value: '#login-button' } });

    const testBtn = screen.getByRole('button', { name: /Test/i });
    fireEvent.click(testBtn);

    // Check request was dispatched
    const validateCall = postMessageSpy.mock.calls.find(
      (c) => (c[0] as any)?.type === 'SPY_VALIDATE_LOCATOR'
    );
    expect(validateCall).toBeDefined();
    const reqId = (validateCall?.[0] as any)?.requestId;

    // Simulate extension response
    simulateExtensionMessage(
      'SPY_VALIDATE_LOCATOR_RESPONSE',
      {
        success: true,
        data: {
          strategy: 'CSS',
          value: '#login-button',
          matchCount: 1,
          isUnique: true,
          isValid: true,
        },
      },
      reqId
    );

    // Verify match result rendered
    await waitFor(() => {
      expect(screen.getByText(/Exactly 1 Unique Element/i)).toBeInTheDocument();
    });
  });

  it('supports pause, resume, and closing extension spy session', async () => {
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    render(<WebSpySection projectId={projectId} />);

    simulateExtensionMessage('PONG_EXTENSION', {
      status: 'PAIRED',
      extensionVersion: '1.0.0',
      pairedOrigin: window.location.origin,
      pairedProjectId: projectId,
    });

    simulateExtensionMessage('SPY_STATE_UPDATE', {
      status: 'INSPECTING',
    });

    // Pause
    const pauseBtn = screen.getByRole('button', { name: /Pause Inspection/i });
    fireEvent.click(pauseBtn);

    expect(postMessageSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'SPY_PAUSE',
      }),
      window.location.origin
    );

    // Close
    const closeBtn = screen.getByRole('button', { name: /Close Spy/i });
    fireEvent.click(closeBtn);

    expect(postMessageSpy).toHaveBeenCalledWith(
      expect.objectContaining({
        type: 'SPY_STOP',
      }),
      window.location.origin
    );
  });
});
