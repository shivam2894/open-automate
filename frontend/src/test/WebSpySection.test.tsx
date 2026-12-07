import { render, screen, act, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { WebSpySection } from '../components/spy/WebSpySection';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    startSpySession: vi.fn(),
    getSpySession: vi.fn(),
    toggleSpyInspect: vi.fn(),
    testSpyLocator: vi.fn(),
    closeSpySession: vi.fn(),
    createObject: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number = 400) {
      super(message);
      this.status = status;
    }
  },
}));

describe('WebSpySection Component', () => {
  const projectId = 'proj-spy-test';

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
            requestId: requestId || 'req_spy_mock',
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

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
  });

  afterEach(() => {
    sessionStorage.clear();
    vi.restoreAllMocks();
  });

  it('renders extension setup guide when extension is not paired', () => {
    render(<WebSpySection projectId={projectId} />);

    expect(screen.getByText('Web Spy / Object Spy')).toBeInTheDocument();
    expect(screen.getByText('OpenAutomate Browser Extension Required')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Open Extension Setup Guide/i })).toBeInTheDocument();
  });

  it('renders launcher view when extension is paired and no active session exists', async () => {
    render(<WebSpySection projectId={projectId} />);
    pairExtension();

    await waitFor(() => {
      expect(screen.getByText('Launch Object Spy via Browser Extension')).toBeInTheDocument();
    });
    expect(screen.getByPlaceholderText('https://example.com')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Start Object Spy/i })).toBeInTheDocument();
  });

  it('launches a new extension spy session and renders live status', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebSpySection projectId={projectId} />);
    pairExtension();

    const startBtn = await screen.findByRole('button', { name: /Start Object Spy/i });
    await user.click(startBtn);

    const startCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'SPY_START');
    expect(startCall).toBeDefined();

    simulateExtensionMessage(
      'SPY_START_RESPONSE',
      { success: true, data: { tabId: 401, targetUrl: 'https://example.com' } },
      startCall![0].requestId
    );
    simulateExtensionMessage('SPY_STATE_UPDATE', {
      status: 'INSPECTING',
      tabId: 401,
      targetUrl: 'https://example.com',
    });

    await waitFor(() => {
      expect(screen.getByText('Live Chrome/Edge Browser')).toBeInTheDocument();
      expect(screen.getByText('https://example.com')).toBeInTheDocument();
    });
  });

  it('displays selected element properties and generated locator candidates', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');

    render(<WebSpySection projectId={projectId} />);
    pairExtension();

    const startBtn = await screen.findByRole('button', { name: /Start Object Spy/i });
    await user.click(startBtn);

    const startCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'SPY_START');
    simulateExtensionMessage(
      'SPY_START_RESPONSE',
      { success: true, data: { tabId: 402, targetUrl: 'https://example.com/checkout' } },
      startCall![0].requestId
    );
    simulateExtensionMessage('SPY_STATE_UPDATE', {
      status: 'INSPECTING',
      tabId: 402,
      targetUrl: 'https://example.com/checkout',
    });

    simulateExtensionMessage('SPY_ELEMENT_SELECTED', {
      suggestedName: 'btn_submit_order',
      metadata: {
        tagName: 'button',
        id: 'checkout-submit',
        name: 'submit',
        type: 'submit',
        testId: 'submit-order-btn',
        role: 'button',
        visible: true,
        enabled: true,
      },
      candidates: [
        {
          strategy: 'TEST_ID',
          value: '[data-testid="submit-order-btn"]',
          priority: 1,
          enabled: true,
          matchCount: 1,
          unique: true,
          valid: true,
        },
        {
          strategy: 'ID',
          value: 'checkout-submit',
          priority: 2,
          enabled: true,
          matchCount: 1,
          unique: true,
          valid: true,
        },
      ],
    });

    await waitFor(() => {
      expect(screen.getByDisplayValue('btn_submit_order')).toBeInTheDocument();
      expect(screen.getByDisplayValue('checkout-submit')).toBeInTheDocument();
    });
  });

  it('stages inspected element and saves it to Object Repository', async () => {
    const user = userEvent.setup();
    const postMessageSpy = vi.spyOn(window, 'postMessage');
    const onObjectSaved = vi.fn();

    vi.mocked(api.createObject).mockResolvedValue({
      schemaVersion: '1.0',
      id: 'obj-saved-1',
      name: 'btn_submit_order',
      description: '',
      category: 'DEFAULT',
      locators: [{ strategy: 'TEST_ID', value: 'checkout-submit', priority: 1, enabled: true }],
      createdAt: '2026-10-20T00:00:00Z',
      updatedAt: '2026-10-20T00:00:00Z',
    });

    render(<WebSpySection projectId={projectId} onObjectSaved={onObjectSaved} />);
    pairExtension();

    const startBtn = await screen.findByRole('button', { name: /Start Object Spy/i });
    await user.click(startBtn);

    const startCall = postMessageSpy.mock.calls.find((c) => c[0]?.type === 'SPY_START');
    simulateExtensionMessage(
      'SPY_START_RESPONSE',
      { success: true, data: { tabId: 403, targetUrl: 'https://example.com/checkout' } },
      startCall![0].requestId
    );
    simulateExtensionMessage('SPY_STATE_UPDATE', {
      status: 'INSPECTING',
      tabId: 403,
      targetUrl: 'https://example.com/checkout',
    });

    simulateExtensionMessage('SPY_ELEMENT_SELECTED', {
      suggestedName: 'btn_submit_order',
      metadata: { tagName: 'button', id: 'checkout-submit', visible: true, enabled: true },
      candidates: [
        {
          strategy: 'ID',
          value: 'checkout-submit',
          priority: 1,
          enabled: true,
          matchCount: 1,
          unique: true,
          valid: true,
        },
      ],
    });

    const stageBtn = await screen.findByRole('button', { name: /Stage Object Locally/i });
    await user.click(stageBtn);

    const saveBtn = await screen.findByRole('button', { name: /^Save$/i });
    await user.click(saveBtn);

    await waitFor(() => {
      expect(api.createObject).toHaveBeenCalledWith(
        projectId,
        expect.objectContaining({
          name: 'btn_submit_order',
        })
      );
      expect(onObjectSaved).toHaveBeenCalled();
    });
  });
});
