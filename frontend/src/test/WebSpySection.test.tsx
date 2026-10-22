import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { vi, describe, it, expect, beforeEach } from 'vitest';
import { WebSpySection } from '../components/spy/WebSpySection';
import { api } from '../api/client';
import { WebSpySessionResponse } from '../types';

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

describe('WebSpySection Component', () => {
  const projectId = 'proj-spy-test';

  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.closeSpySession).mockResolvedValue(undefined);
    vi.mocked(api.getSpySession).mockImplementation(async () => ({
      sessionId: 'sess-active-poll',
      projectId,
      status: 'ACTIVE',
      currentUrl: 'https://example.com',
      pageTitle: 'Test Page',
      inspectModeActive: true,
      selectedElement: null,
      locatorCandidates: [],
      createdAt: '2026-10-20T00:00:00Z',
      lastActivityAt: '2026-10-20T00:00:00Z',
    }));
  });

  it('renders launcher view when no active session exists', () => {
    render(<WebSpySection projectId={projectId} />);

    expect(screen.getByText('Web Spy / Object Spy')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('https://example.com')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Launch Web Spy/i })).toBeInTheDocument();
  });

  it('launches a new session and renders live page status', async () => {
    const user = userEvent.setup();
    const mockSession: WebSpySessionResponse = {
      sessionId: 'sess-active-1',
      projectId,
      status: 'ACTIVE',
      currentUrl: 'https://example.com/login',
      pageTitle: 'Customer Portal Login',
      inspectModeActive: true,
      selectedElement: null,
      locatorCandidates: [],
      createdAt: '2026-10-20T00:00:00Z',
      lastActivityAt: '2026-10-20T00:00:00Z',
    };

    vi.mocked(api.startSpySession).mockResolvedValue(mockSession);

    render(<WebSpySection projectId={projectId} />);

    const launchBtn = screen.getByRole('button', { name: /Launch Web Spy/i });
    await user.click(launchBtn);

    await waitFor(() => {
      expect(api.startSpySession).toHaveBeenCalledWith(projectId, {
        url: 'https://example.com',
        headless: false,
      });
      expect(screen.getByText('Customer Portal Login')).toBeInTheDocument();
      expect(screen.getByText(/Inspect Mode: ON/i)).toBeInTheDocument();
      expect(screen.getByRole('button', { name: /End Session/i })).toBeInTheDocument();
    });
  });

  it('displays selected element properties and generated locator candidates', async () => {
    const user = userEvent.setup();
    const mockSessionWithElement: WebSpySessionResponse = {
      sessionId: 'sess-active-2',
      projectId,
      status: 'ELEMENT_SELECTED',
      currentUrl: 'https://example.com/checkout',
      pageTitle: 'Checkout Page',
      inspectModeActive: true,
      selectedElement: {
        tagName: 'button',
        id: 'checkout-submit',
        name: 'submit',
        type: 'submit',
        value: '',
        placeholder: '',
        title: '',
        alt: '',
        testId: 'submit-order-btn',
        role: 'button',
        ariaLabel: '',
        ariaLabelledBy: '',
        labelText: '',
        innerText: 'Complete Purchase',
        className: 'btn btn-primary',
        visible: true,
        enabled: true,
        xpath: "//button[@id='checkout-submit']",
        cssSelector: '#checkout-submit',
      },
      locatorCandidates: [
        {
          strategy: 'TEST_ID',
          value: 'submit-order-btn',
          exact: false,
          priority: 1,
          enabled: true,
          matchCount: 1,
          unique: true,
          valid: true,
        },
        {
          strategy: 'CSS',
          value: '#checkout-submit',
          exact: false,
          priority: 2,
          enabled: true,
          matchCount: 1,
          unique: true,
          valid: true,
        },
      ],
      createdAt: '2026-10-20T00:00:00Z',
      lastActivityAt: '2026-10-20T00:00:00Z',
    };

    vi.mocked(api.startSpySession).mockResolvedValue(mockSessionWithElement);
    vi.mocked(api.getSpySession).mockResolvedValue(mockSessionWithElement);

    render(<WebSpySection projectId={projectId} />);

    await user.click(screen.getByRole('button', { name: /Launch Web Spy/i }));

    await waitFor(() => {
      expect(screen.getByText('Checkout Page')).toBeInTheDocument();
    });
    expect(screen.getByText('submit-order-btn')).toBeInTheDocument();
    expect(screen.getByText('"Complete Purchase"')).toBeInTheDocument();
    expect(screen.getAllByText(/Unique \(1 match\)/i)).toHaveLength(2);
    expect(screen.getByRole('button', { name: /Save to Object Repository/i })).toBeInTheDocument();
  });

  it('saves inspected element to Object Repository and displays feedback', async () => {
    const user = userEvent.setup();
    const onObjectSaved = vi.fn();

    const mockSessionWithElement: WebSpySessionResponse = {
      sessionId: 'sess-active-3',
      projectId,
      status: 'ELEMENT_SELECTED',
      currentUrl: 'https://example.com/checkout',
      pageTitle: 'Checkout Page',
      inspectModeActive: true,
      selectedElement: {
        tagName: 'button',
        id: 'btn-order',
        name: 'order',
        type: 'submit',
        value: '',
        placeholder: '',
        title: '',
        alt: '',
        testId: 'order-btn',
        role: 'button',
        ariaLabel: '',
        ariaLabelledBy: '',
        labelText: '',
        innerText: 'Place Order',
        className: 'btn',
        visible: true,
        enabled: true,
        xpath: "//button[@id='btn-order']",
        cssSelector: '#btn-order',
      },
      locatorCandidates: [
        {
          strategy: 'TEST_ID',
          value: 'order-btn',
          exact: false,
          priority: 1,
          enabled: true,
          matchCount: 1,
          unique: true,
          valid: true,
        },
      ],
      createdAt: '2026-10-20T00:00:00Z',
      lastActivityAt: '2026-10-20T00:00:00Z',
    };

    vi.mocked(api.startSpySession).mockResolvedValue(mockSessionWithElement);
    vi.mocked(api.getSpySession).mockResolvedValue(mockSessionWithElement);
    vi.mocked(api.saveInspectedObject).mockResolvedValue({
      schemaVersion: '1.0',
      id: 'obj-saved-1',
      name: 'btn_order_btn',
      description: 'Saved test object',
      category: 'Checkout',
      locators: [
        {
          id: 'loc-1',
          strategy: 'TEST_ID',
          value: 'order-btn',
          priority: 1,
          enabled: true,
          exact: false,
        },
      ],
      createdAt: '2026-10-20T00:00:00Z',
      updatedAt: '2026-10-20T00:00:00Z',
    });

    render(<WebSpySection projectId={projectId} onObjectSaved={onObjectSaved} />);

    await user.click(screen.getByRole('button', { name: /Launch Web Spy/i }));

    await waitFor(() => {
      expect(screen.getByDisplayValue('btn_order_btn')).toBeInTheDocument();
    });

    const saveBtn = screen.getByRole('button', { name: /Save to Object Repository/i });
    await user.click(saveBtn);

    await waitFor(() => {
      expect(api.saveInspectedObject).toHaveBeenCalledWith(projectId, 'sess-active-3', {
        name: 'btn_order_btn',
        description: expect.any(String),
        category: undefined,
        locators: [
          {
            strategy: 'TEST_ID',
            value: 'order-btn',
            exact: false,
            priority: 1,
            enabled: true,
          },
        ],
      });
      expect(screen.getByText(/successfully saved to Object Repository/i)).toBeInTheDocument();
      expect(onObjectSaved).toHaveBeenCalled();
    });
  });

  it('allows live testing of custom locator expressions', async () => {
    const user = userEvent.setup();
    const mockSession: WebSpySessionResponse = {
      sessionId: 'sess-active-4',
      projectId,
      status: 'ACTIVE',
      currentUrl: 'https://example.com',
      pageTitle: 'Test Page',
      inspectModeActive: true,
      selectedElement: null,
      locatorCandidates: [],
      createdAt: '2026-10-20T00:00:00Z',
      lastActivityAt: '2026-10-20T00:00:00Z',
    };

    vi.mocked(api.startSpySession).mockResolvedValue(mockSession);
    vi.mocked(api.validateSpyLocator).mockResolvedValue({
      strategy: 'CSS',
      value: 'h1.title',
      matchCount: 1,
      unique: true,
      valid: true,
    });

    render(<WebSpySection projectId={projectId} />);

    await user.click(screen.getByRole('button', { name: /Launch Web Spy/i }));

    await waitFor(() => {
      expect(screen.getByText('Test Custom Locator Expression')).toBeInTheDocument();
    });

    const testInput = screen.getByPlaceholderText('Locator expression...');
    await user.type(testInput, 'h1.title');

    const testBtn = screen.getByRole('button', { name: 'Test' });
    await user.click(testBtn);

    await waitFor(() => {
      expect(api.validateSpyLocator).toHaveBeenCalledWith(projectId, 'sess-active-4', {
        strategy: 'CSS',
        value: 'h1.title',
      });
      expect(screen.getByText(/Exactly 1 Unique Element/i)).toBeInTheDocument();
    });
  });
});
