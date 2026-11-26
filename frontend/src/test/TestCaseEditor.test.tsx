import { describe, it, expect, vi, beforeEach } from 'vitest';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { TestCase, TestObjectSummary } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listTestCases: vi.fn(),
    getTestCase: vi.fn(),
    createTestCase: vi.fn(),
    updateTestCase: vi.fn(),
    deleteTestCase: vi.fn(),
    duplicateTestCase: vi.fn(),
    validateDraft: vi.fn(),
    listObjects: vi.fn(),
    startExecution: vi.fn(),
    getExecution: vi.fn(),
    listExecutions: vi.fn(),
    listDatasets: vi.fn().mockResolvedValue([]),
    listDatasetMappings: vi.fn().mockResolvedValue([]),
    autoMatchDatasetColumns: vi.fn().mockResolvedValue({}),
    getDatasetGrid: vi.fn().mockResolvedValue(null),
    getExecutionJsonReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.json`),
    getExecutionHtmlReportUrl: vi.fn((p, e) => `/api/v1/projects/${p}/executions/${e}/report.html`),
    getExecutionScreenshotUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/screenshots/${f}`),
    getExecutionTraceUrl: vi.fn((p, e, f) => `/api/v1/projects/${p}/executions/${e}/artifacts/traces/${f}`),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockObjects: TestObjectSummary[] = [
  {
    id: 'obj-username',
    name: 'username_input',
    description: 'Username input field',
    category: 'INPUT',
    locatorsCount: 2,
    primaryStrategy: 'TEST_ID',
    primaryValue: 'username-input',
    createdAt: '2026-10-19T10:00:00Z',
    updatedAt: '2026-10-19T10:00:00Z',
  },
  {
    id: 'obj-submit',
    name: 'login_button',
    description: 'Login submit button',
    category: 'BUTTON',
    locatorsCount: 1,
    primaryStrategy: 'XPATH',
    primaryValue: "//button[@type='submit']",
    createdAt: '2026-10-19T10:00:00Z',
    updatedAt: '2026-10-19T10:00:00Z',
  },
];

const mockExistingTestCase: TestCase = {
  schemaVersion: '2.0',
  id: 'tc-001',
  name: 'Login Verification Test',
  description: 'Verifies standard user login',
  tags: ['smoke', 'auth'],
  nodes: [
    {
      id: 'step-1',
      nodeType: 'ACTION',
      name: 'Navigate to login',
      action: 'OPEN_URL',
      parameters: { url: 'https://example.com/login' },
    },
    {
      id: 'step-2',
      nodeType: 'ACTION',
      name: 'Enter user credentials',
      action: 'SET_TEXT',
      objectId: 'obj-username',
      parameters: { text: 'testuser' },
    },
  ],
  createdAt: '2026-10-19T10:00:00Z',
  updatedAt: '2026-10-19T10:00:00Z',
};

describe('TestCaseEditor', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listObjects).mockResolvedValue(mockObjects);
  });

  it('renders blank form for creating new test case with default OPEN_URL step', async () => {
    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    expect(screen.getByPlaceholderText('e.g. Verify_Successful_Login')).toHaveValue('');
    expect(screen.getByDisplayValue('Open Home Page')).toBeInTheDocument();
    expect(screen.getByDisplayValue('https://')).toBeInTheDocument();
  });

  it('loads and populates existing test case for editing', async () => {
    vi.mocked(api.getTestCase).mockResolvedValue(mockExistingTestCase);

    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId="tc-001"
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'Edit Test Case' })).toBeInTheDocument();
    });

    expect(screen.getByDisplayValue('Login Verification Test')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Verifies standard user login')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Navigate to login')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Enter user credentials')).toBeInTheDocument();
    expect(screen.getByDisplayValue('testuser')).toBeInTheDocument();
  });

  it('allows adding, reordering, and deleting steps', async () => {
    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Add a step
    const addStepBtn = screen.getByRole('button', { name: /Add Step/i });
    fireEvent.click(addStepBtn);

    expect(screen.getByDisplayValue('Step 2')).toBeInTheDocument();

    // Reorder: Move Step 2 Up (which swaps with Step 1 'Open Home Page')
    const moveUpButtons = screen.getAllByTitle('Move step up');
    expect(moveUpButtons[1]).not.toBeDisabled();
    fireEvent.click(moveUpButtons[1]);

    // Delete step at index 1 (which is now 'Open Home Page')
    const deleteButtons = screen.getAllByTitle('Delete step');
    expect(deleteButtons.length).toBe(2);
    fireEvent.click(deleteButtons[1]);

    expect(screen.queryByDisplayValue('Open Home Page')).not.toBeInTheDocument();
    expect(screen.getByDisplayValue('Step 2')).toBeInTheDocument();
  });

  it('switches action type and renders action-specific parameters', async () => {
    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Switch action from OPEN_URL to SET_TEXT
    const actionSelect = screen.getByRole('combobox');
    fireEvent.change(actionSelect, { target: { value: 'SET_TEXT' } });

    // Object selector and Text input should appear
    expect(screen.getByText('Target Web Object')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('e.g. test_user@example.com')).toBeInTheDocument();
  });

  it('performs live validation check and displays validation results', async () => {
    vi.mocked(api.validateDraft).mockResolvedValue({
      valid: false,
      issues: [
        {
          stepId: 'step-1',
          stepIndex: 1,
          field: 'url',
          message: 'OPEN_URL requires a non-empty valid URL parameter.',
          severity: 'ERROR',
        },
      ],
      errorCount: 1,
      warningCount: 0,
    });

    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    const validateBtn = screen.getByRole('button', { name: /Validate Steps/i });
    fireEvent.click(validateBtn);

    await waitFor(() => {
      expect(screen.getByText('Validation Issues Detected')).toBeInTheDocument();
      expect(screen.getAllByText('OPEN_URL requires a non-empty valid URL parameter.').length).toBeGreaterThanOrEqual(1);
    });
  });

  it('saves new test case successfully', async () => {
    vi.mocked(api.validateDraft).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });

    vi.mocked(api.createTestCase).mockResolvedValue({
      schemaVersion: '2.0',
      id: 'tc-new-1',
      name: 'New Checkout Flow',
      description: 'Test checkout',
      tags: ['e2e'],
      nodes: [
        {
          id: 'step-1',
          nodeType: 'ACTION',
          name: 'Open Home Page',
          action: 'OPEN_URL',
          parameters: { url: 'https://example.com' },
        },
      ],
      createdAt: '2026-10-19T12:00:00Z',
      updatedAt: '2026-10-19T12:00:00Z',
    });

    const mockSaved = vi.fn();

    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={mockSaved}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Enter name
    const nameInput = screen.getByPlaceholderText('e.g. Verify_Successful_Login');
    fireEvent.change(nameInput, { target: { value: 'New Checkout Flow' } });

    // Enter URL
    const urlInput = screen.getByDisplayValue('https://');
    fireEvent.change(urlInput, { target: { value: 'https://example.com' } });

    // Click Save
    const saveBtn = screen.getByRole('button', { name: /Save Test Case/i });
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(api.createTestCase).toHaveBeenCalledWith(
        'proj-123',
        expect.objectContaining({
          name: 'New Checkout Flow',
          nodes: expect.arrayContaining([
            expect.objectContaining({
              nodeType: 'ACTION',
              action: 'OPEN_URL',
              parameters: { url: 'https://example.com' },
            }),
          ]),
        })
      );
      expect(mockSaved).toHaveBeenCalled();
    });
  });

  it('prompts draft warning modal before saving test case with validation errors', async () => {
    vi.mocked(api.validateDraft).mockResolvedValue({
      valid: false,
      errorCount: 1,
      warningCount: 0,
      issues: [
        {
          stepId: 'step-1',
          stepIndex: 1,
          field: 'url',
          message: 'Invalid URL',
          severity: 'ERROR',
        },
      ],
    });

    vi.mocked(api.createTestCase).mockResolvedValue({
      schemaVersion: '2.0',
      id: 'tc-draft-1',
      name: 'Draft Test Case',
      tags: [],
      nodes: [],
      createdAt: '2026-10-19T12:00:00Z',
      updatedAt: '2026-10-19T12:00:00Z',
    });

    const mockSaved = vi.fn();

    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={mockSaved}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    const nameInput = screen.getByPlaceholderText('e.g. Verify_Successful_Login');
    fireEvent.change(nameInput, { target: { value: 'Draft Test Case' } });

    // Click Save Test Case
    const saveBtn = screen.getByRole('button', { name: /Save Test Case/i });
    fireEvent.click(saveBtn);

    // Draft warning modal should appear
    await waitFor(() => {
      expect(screen.getByText('Save Incomplete Draft?')).toBeInTheDocument();
    });
    expect(screen.getByText(/This test case has 1 validation error/i)).toBeInTheDocument();

    // Confirm saving as draft
    const confirmDraftBtn = screen.getByRole('button', { name: 'Save as Draft' });
    fireEvent.click(confirmDraftBtn);

    await waitFor(() => {
      expect(api.createTestCase).toHaveBeenCalled();
      expect(mockSaved).toHaveBeenCalled();
    });
  });

  it('prompts confirmation when canceling with unsaved changes', async () => {
    const mockBack = vi.fn();

    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={mockBack}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Modify a field to dirty the form
    const nameInput = screen.getByPlaceholderText('e.g. Verify_Successful_Login');
    fireEvent.change(nameInput, { target: { value: 'Changed Name' } });

    // Click Back
    const backBtn = screen.getByTitle('Back to test cases');
    fireEvent.click(backBtn);

    // Confirmation modal should appear
    expect(screen.getByText('Discard Unsaved Changes?')).toBeInTheDocument();
    expect(screen.getByText(/You have unsaved changes in this test case/)).toBeInTheDocument();

    // Confirm discard
    const confirmDiscardBtn = screen.getByRole('button', { name: 'Discard Changes' });
    fireEvent.click(confirmDiscardBtn);

    expect(mockBack).toHaveBeenCalled();
  });

  it('renders all Phase 1 Form Controls actions in Action dropdown and displays dedicated parameter editors', async () => {
    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    const actionSelect = screen.getByRole('combobox');
    expect(actionSelect).toBeInTheDocument();

    // Verify presence of Phase 1 options in optgroups
    const options = Array.from(actionSelect.querySelectorAll('option')).map((o) => (o as HTMLOptionElement).value);
    expect(options).toContain('SELECT_OPTION');
    expect(options).toContain('SELECT_CUSTOM_OPTION');
    expect(options).toContain('CHECK');
    expect(options).toContain('UNCHECK');
    expect(options).toContain('SET_CHECKED');
    expect(options).toContain('SELECT_RADIO');
    expect(options).toContain('SET_RANGE_VALUE');
    expect(options).toContain('SET_COLOR');
    expect(options).toContain('SET_DATE_TIME');
    expect(options).toContain('VERIFY_CHECKED');
    expect(options).toContain('VERIFY_NOT_CHECKED');
    expect(options).toContain('VERIFY_RADIO_SELECTED');
    expect(options).toContain('VERIFY_RADIO_NOT_SELECTED');
    expect(options).toContain('VERIFY_SELECTED_OPTION');

    // Test SET_TEXT append and typingDelayMs parameters
    fireEvent.change(actionSelect, { target: { value: 'SET_TEXT' } });
    expect(screen.getByText('Append')).toBeInTheDocument();
    expect(screen.getByText('Delay:')).toBeInTheDocument();

    // Test SELECT_OPTION parameter fields
    fireEvent.change(actionSelect, { target: { value: 'SELECT_OPTION' } });
    expect(screen.getByPlaceholderText('e.g. US')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('e.g. United States')).toBeInTheDocument();

    // Test SELECT_CUSTOM_OPTION trigger and target selection
    fireEvent.change(actionSelect, { target: { value: 'SELECT_CUSTOM_OPTION' } });
    expect(screen.getByText('-- Select Dropdown Trigger --')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('e.g. India')).toBeInTheDocument();

    // Test SET_CHECKED toggle
    fireEvent.change(actionSelect, { target: { value: 'SET_CHECKED' } });
    expect(screen.getByText('Checked (True)')).toBeInTheDocument();
    expect(screen.getByText('Unchecked (False)')).toBeInTheDocument();

    // Test SET_COLOR picker
    fireEvent.change(actionSelect, { target: { value: 'SET_COLOR' } });
    expect(screen.getByPlaceholderText('#3b82f6')).toBeInTheDocument();

    // Test VERIFY_SELECTED_OPTION parameters
    fireEvent.change(actionSelect, { target: { value: 'VERIFY_SELECTED_OPTION' } });
    expect(screen.getByText('Match Exact Order (for multi-select)')).toBeInTheDocument();
  });

  it('renders Synchronization & Waits category and all 13 Phase 6 wait actions in action selector', async () => {
    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    const actionSelect = screen.getByRole('combobox');
    const options = Array.from(actionSelect.querySelectorAll('option')).map((o) => (o as HTMLOptionElement).value);

    // Verify all 13 Phase 6 actions are present in the dropdown
    expect(options).toContain('WAIT_FOR_ELEMENT_VISIBLE');
    expect(options).toContain('WAIT_FOR_ELEMENT_HIDDEN');
    expect(options).toContain('WAIT_FOR_ELEMENT_PRESENT');
    expect(options).toContain('WAIT_FOR_ELEMENT_ABSENT');
    expect(options).toContain('WAIT_FOR_ELEMENT_ENABLED');
    expect(options).toContain('WAIT_FOR_ELEMENT_DISABLED');
    expect(options).toContain('WAIT_FOR_ELEMENT_STABLE');
    expect(options).toContain('WAIT_FOR_TEXT');
    expect(options).toContain('WAIT_FOR_ATTRIBUTE');
    expect(options).toContain('WAIT_FOR_URL');
    expect(options).toContain('WAIT_FOR_PAGE_READINESS');
    expect(options).toContain('WAIT_FOR_FUNCTION');
    expect(options).toContain('WAIT_FOR_NETWORK_RESPONSE');
  });

  it('renders tailored dynamic form fields for wait actions', async () => {
    render(
      <TestCaseEditor
        projectId="proj-123"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    const getActionSelect = () => screen.getAllByRole('combobox')[0];

    // 1. WAIT_FOR_ELEMENT_VISIBLE: renders timeout input and object selector
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_ELEMENT_VISIBLE' } });
    expect(screen.getByText(/Target Web Object/)).toBeInTheDocument();
    expect(screen.getByPlaceholderText('10000')).toBeInTheDocument();

    // 2. WAIT_FOR_TEXT: renders Expected Text, Match Type, Case Sensitive
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_TEXT' } });
    expect(screen.getByPlaceholderText('e.g. Completed or Order #1234')).toBeInTheDocument();
    expect(screen.getByText('Case Sensitive')).toBeInTheDocument();

    // 3. WAIT_FOR_ATTRIBUTE: renders Attribute Name, Expected Value, Match Type
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_ATTRIBUTE' } });
    expect(screen.getByPlaceholderText('e.g. class, data-status, aria-expanded')).toBeInTheDocument();

    // 4. WAIT_FOR_ELEMENT_STABLE: renders Stability Window input
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_ELEMENT_STABLE' } });
    expect(screen.getByPlaceholderText('200')).toBeInTheDocument();

    // 5. WAIT_FOR_URL: renders URL input and hides object selector
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_URL' } });
    expect(screen.getByPlaceholderText('e.g. /dashboard or https://example.com/checkout')).toBeInTheDocument();
    expect(screen.queryByText(/Target Web Object/)).not.toBeInTheDocument();

    // 6. WAIT_FOR_PAGE_READINESS: renders readiness state selector
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_PAGE_READINESS' } });
    expect(screen.getByText('DOMContentLoaded (DOM parsed)')).toBeInTheDocument();

    // 7. WAIT_FOR_FUNCTION: renders JS predicate textarea and polling interval
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_FUNCTION' } });
    expect(screen.getByPlaceholderText('() => window.__APP_READY__ === true')).toBeInTheDocument();

    // 8. WAIT_FOR_NETWORK_RESPONSE: renders URL pattern, method, status
    fireEvent.change(getActionSelect(), { target: { value: 'WAIT_FOR_NETWORK_RESPONSE' } });
    expect(screen.getByPlaceholderText('e.g. /api/orders* or **/graphql')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('e.g. 200')).toBeInTheDocument();
  });
});
