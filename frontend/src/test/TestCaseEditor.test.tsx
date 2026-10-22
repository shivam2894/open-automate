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
  schemaVersion: '1.0',
  id: 'tc-001',
  name: 'Login Verification Test',
  description: 'Verifies standard user login',
  tags: ['smoke', 'auth'],
  steps: [
    {
      id: 'step-1',
      name: 'Navigate to login',
      action: 'OPEN_URL',
      parameters: { url: 'https://example.com/login' },
    },
    {
      id: 'step-2',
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
      expect(screen.getByText('OPEN_URL requires a non-empty valid URL parameter.')).toBeInTheDocument();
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
      schemaVersion: '1.0',
      id: 'tc-new-1',
      name: 'New Checkout Flow',
      description: 'Test checkout',
      tags: ['e2e'],
      steps: [
        {
          id: 'step-1',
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
          steps: expect.arrayContaining([
            expect.objectContaining({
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
      schemaVersion: '1.0',
      id: 'tc-draft-1',
      name: 'Draft Test Case',
      tags: [],
      steps: [],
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
});
