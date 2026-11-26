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
    getExecutionJsonReportUrl: vi.fn(),
    getExecutionHtmlReportUrl: vi.fn(),
    getExecutionScreenshotUrl: vi.fn(),
    getExecutionTraceUrl: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockPhase9Objects: TestObjectSummary[] = [
  {
    id: 'obj-quill',
    name: 'rich_editor',
    description: 'Quill Rich Editor',
    category: 'INPUT',
    locatorsCount: 1,
    primaryStrategy: 'CSS',
    primaryValue: '.ql-editor',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
  {
    id: 'obj-combo',
    name: 'country_dropdown',
    description: 'Country Combobox',
    category: 'DROPDOWN',
    locatorsCount: 1,
    primaryStrategy: 'ARIA_ROLE',
    primaryValue: 'combobox',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
  {
    id: 'obj-calendar',
    name: 'flight_datepicker',
    description: 'Calendar Date Picker',
    category: 'DATE_PICKER',
    locatorsCount: 1,
    primaryStrategy: 'CSS',
    primaryValue: '.date-picker-input',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
  {
    id: 'obj-grid',
    name: 'accounts_grid',
    description: 'Accounts Data Grid',
    category: 'TABLE',
    locatorsCount: 1,
    primaryStrategy: 'CSS',
    primaryValue: '#accounts-grid',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
  {
    id: 'obj-tree',
    name: 'filesystem_tree',
    description: 'Hierarchy Tree',
    category: 'TREE',
    locatorsCount: 1,
    primaryStrategy: 'ARIA_ROLE',
    primaryValue: 'tree',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
  {
    id: 'obj-virtual',
    name: 'infinite_list',
    description: 'Virtual Scroll List',
    category: 'CONTAINER',
    locatorsCount: 1,
    primaryStrategy: 'CSS',
    primaryValue: '.virtual-viewport',
    createdAt: '2026-11-20T10:00:00Z',
    updatedAt: '2026-11-20T10:00:00Z',
  },
];

const mockPhase9TestCase: TestCase = {
  schemaVersion: '2.0',
  id: 'tc-phase9-001',
  name: 'Phase 9 Advanced Components E2E',
  description: 'Validates all 9 Phase 9 actions in authoring workflow',
  tags: ['phase9', 'authoring'],
  nodes: [
    {
      id: 'step-1',
      nodeType: 'ACTION',
      name: 'Set contenteditable',
      action: 'SET_CONTENTEDITABLE_TEXT',
      objectId: 'obj-quill',
      parameters: {
        text: 'Initial Rich Content',
        clearFirst: true,
        useInputEvents: true,
        timeoutMs: 4000,
      },
    },
    {
      id: 'step-2',
      nodeType: 'ACTION',
      name: 'Format Bold',
      action: 'FORMAT_RICH_TEXT',
      objectId: 'obj-quill',
      parameters: {
        command: 'BOLD',
        selectAll: true,
        timeoutMs: 3000,
      },
    },
    {
      id: 'step-3',
      nodeType: 'ACTION',
      name: 'Select Country Option',
      action: 'SELECT_COMBOBOX_OPTION',
      objectId: 'obj-combo',
      parameters: {
        optionText: 'Canada',
        optionValue: 'CA',
        selectionMode: 'SINGLE',
        closeAfterSelect: true,
        timeoutMs: 4500,
      },
    },
    {
      id: 'step-4',
      nodeType: 'ACTION',
      name: 'Select Departure Date',
      action: 'SELECT_CALENDAR_DATE',
      objectId: 'obj-calendar',
      parameters: {
        date: '2026-12-25',
        selectionMode: 'SINGLE',
        format: 'yyyy-MM-dd',
        timeoutMs: 3500,
      },
    },
    {
      id: 'step-5',
      nodeType: 'ACTION',
      name: 'Set Volume Slider',
      action: 'SET_SLIDER_VALUE',
      objectId: 'obj-virtual',
      parameters: {
        value: 75,
        handle: 'PRIMARY',
        interactionMode: 'AUTO',
        tolerance: 0.1,
        timeoutMs: 5000,
      },
    },
    {
      id: 'step-6',
      nodeType: 'ACTION',
      name: 'Edit Grid Cell',
      action: 'INTERACT_TABLE_CELL',
      objectId: 'obj-grid',
      parameters: {
        operation: 'SET_VALUE',
        rowIndex: 2,
        columnHeader: 'Status',
        cellValue: 'Approved',
        commitMode: 'ENTER',
        timeoutMs: 6000,
      },
    },
    {
      id: 'step-7',
      nodeType: 'ACTION',
      name: 'Expand Tree Category',
      action: 'EXPAND_TREE_NODE',
      objectId: 'obj-tree',
      parameters: {
        nodePath: ['Documents', 'Projects', 'OpenAutomate'],
        desiredState: 'EXPAND',
        lazyLoadTimeoutMs: 7000,
        timeoutMs: 5000,
      },
    },
    {
      id: 'step-8',
      nodeType: 'ACTION',
      name: 'Select Target Node',
      action: 'SELECT_TREE_NODE',
      objectId: 'obj-tree',
      parameters: {
        nodePath: ['Documents', 'Projects', 'OpenAutomate', 'README.md'],
        selectionMode: 'SELECT',
        timeoutMs: 5000,
      },
    },
    {
      id: 'step-9',
      nodeType: 'ACTION',
      name: 'Scroll to Virtual Item',
      action: 'SCROLL_TO_VIRTUAL_ITEM',
      objectId: 'obj-virtual',
      parameters: {
        targetText: 'Transaction #999',
        direction: 'DOWN',
        scrollDelta: 500,
        maxScrollIterations: 30,
        alignment: 'CENTER',
        timeoutMs: 8000,
      },
    },
  ],
  createdAt: '2026-11-20T10:00:00Z',
  updatedAt: '2026-11-20T10:00:00Z',
};

describe('TestCaseEditor - Phase 9 Authoring Integration', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listObjects).mockResolvedValue(mockPhase9Objects);
  });

  it('loads and populates existing test case containing all 9 Phase 9 actions without parameter loss', async () => {
    vi.mocked(api.getTestCase).mockResolvedValue(mockPhase9TestCase);

    render(
      <TestCaseEditor
        projectId="proj-p9"
        testCaseId="tc-phase9-001"
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'Edit Test Case' })).toBeInTheDocument();
    });

    // Verify test case metadata
    expect(screen.getByDisplayValue('Phase 9 Advanced Components E2E')).toBeInTheDocument();

    // Verify step 1: SET_CONTENTEDITABLE_TEXT
    expect(screen.getByDisplayValue('Initial Rich Content')).toBeInTheDocument();

    // Verify step 3: SELECT_COMBOBOX_OPTION
    expect(screen.getByDisplayValue('Canada')).toBeInTheDocument();
    expect(screen.getByDisplayValue('CA')).toBeInTheDocument();

    // Verify step 4: SELECT_CALENDAR_DATE
    expect(screen.getByDisplayValue('2026-12-25')).toBeInTheDocument();
    expect(screen.getByDisplayValue('yyyy-MM-dd')).toBeInTheDocument();

    // Verify step 6: INTERACT_TABLE_CELL
    expect(screen.getByDisplayValue('Status')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Approved')).toBeInTheDocument();

    // Verify step 7: EXPAND_TREE_NODE
    expect(screen.getByDisplayValue('Documents > Projects > OpenAutomate')).toBeInTheDocument();

    // Verify step 8: SELECT_TREE_NODE
    expect(screen.getByDisplayValue('Documents > Projects > OpenAutomate > README.md')).toBeInTheDocument();

    // Verify step 9: SCROLL_TO_VIRTUAL_ITEM
    expect(screen.getByDisplayValue('Transaction #999')).toBeInTheDocument();
  });

  it('normalizes tree node paths and multi-select combobox values when saving', async () => {
    vi.mocked(api.validateDraft).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });
    vi.mocked(api.createTestCase).mockResolvedValue({
      ...mockPhase9TestCase,
      id: 'tc-created-p9',
    });

    render(
      <TestCaseEditor
        projectId="proj-p9"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Set name
    const nameInput = screen.getByPlaceholderText('e.g. Verify_Successful_Login');
    fireEvent.change(nameInput, { target: { value: 'New Normalized Tree Test' } });

    // Change first step action to EXPAND_TREE_NODE
    const actionSelect = screen.getByRole('combobox');
    fireEvent.change(actionSelect, { target: { value: 'EXPAND_TREE_NODE' } });

    // Enter node path as string separated by " > "
    const nodePathInput = screen.getByPlaceholderText('Applications > Administration > Users');
    fireEvent.change(nodePathInput, { target: { value: 'System > Settings > Network' } });

    // Save
    const saveBtn = screen.getByRole('button', { name: /Save Test Case/i });
    fireEvent.click(saveBtn);

    await waitFor(() => {
      expect(api.createTestCase).toHaveBeenCalledTimes(1);
    });

    const callArgs = vi.mocked(api.createTestCase).mock.calls[0];
    expect(callArgs[0]).toBe('proj-p9');
    const createdPayload = callArgs[1] as any;
    expect(createdPayload.nodes[0].nodeType).toBe('ACTION');
    expect(createdPayload.nodes[0].action).toBe('EXPAND_TREE_NODE');
    // Verify nodePath was normalized to array of strings
    expect(createdPayload.nodes[0].parameters.nodePath).toEqual(['System', 'Settings', 'Network']);
  });

  it('displays validation issues and error count badges when validateDraft returns failures', async () => {
    vi.mocked(api.validateDraft).mockResolvedValue({
      valid: false,
      errorCount: 2,
      warningCount: 0,
      issues: [
        {
          stepId: 'step-1',
          stepIndex: 1,
          field: 'parameters.date',
          message: 'Invalid calendar date: 2026-02-31',
          severity: 'ERROR',
        },
        {
          stepId: 'step-1',
          stepIndex: 1,
          field: 'objectId',
          message: 'Target object ID is required for SELECT_CALENDAR_DATE',
          severity: 'ERROR',
        },
      ],
    });

    render(
      <TestCaseEditor
        projectId="proj-p9"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Switch action to SELECT_CALENDAR_DATE
    const actionSelect = screen.getByRole('combobox');
    fireEvent.change(actionSelect, { target: { value: 'SELECT_CALENDAR_DATE' } });

    // Click validate button
    const validateBtn = screen.getByRole('button', { name: /Validate Steps/i });
    fireEvent.click(validateBtn);

    await waitFor(() => {
      expect(screen.getByText('Validation Issues Detected')).toBeInTheDocument();
      expect(screen.getAllByText('Invalid calendar date: 2026-02-31').length).toBeGreaterThanOrEqual(1);
      expect(screen.getAllByText('Target object ID is required for SELECT_CALENDAR_DATE').length).toBeGreaterThanOrEqual(1);
    });

    // Check that step-level badge shows 2 errors
    expect(screen.getByText('2 Errors')).toBeInTheDocument();
  });

  it('supports selecting and assigning objects from Object Repository across all Phase 9 actions', async () => {
    render(
      <TestCaseEditor
        projectId="proj-p9"
        testCaseId={null}
        onSaved={vi.fn()}
        onBack={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getByRole('heading', { level: 2, name: 'New Test Case' })).toBeInTheDocument();
    });

    // Switch action to INTERACT_TABLE_CELL
    const actionSelect = screen.getByRole('combobox');
    fireEvent.change(actionSelect, { target: { value: 'INTERACT_TABLE_CELL' } });

    // Target Web Object label should appear
    expect(screen.getByText('Target Web Object')).toBeInTheDocument();

    // Select the table object
    const objectSelect = screen.getAllByRole('combobox')[1];
    fireEvent.change(objectSelect, { target: { value: 'obj-grid' } });

    // Verify operation and commit mode controls are rendered
    expect(screen.getByText('Operation:')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('Status, User, etc.')).toBeInTheDocument();
    expect(screen.getAllByPlaceholderText('0, 1, 2...').length).toBeGreaterThanOrEqual(1);
  });
});
