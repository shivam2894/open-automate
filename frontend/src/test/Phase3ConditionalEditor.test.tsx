import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { ConditionalNode, TestCase, TestNode } from '../types';

vi.mock('../api/client', () => ({
  api: {
    listObjects: vi.fn(),
    listDatasets: vi.fn().mockResolvedValue([]),
    listProjectResources: vi.fn().mockResolvedValue([]),
    getTestCase: vi.fn(),
    createTestCase: vi.fn(),
    updateTestCase: vi.fn(),
    validateDraft: vi.fn(),
    startExecution: vi.fn(),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

const mockObjects = [
  { id: 'obj-login', name: 'Login Button', targetScope: 'DEFAULT' },
  { id: 'obj-banner', name: 'Promo Banner', targetScope: 'DEFAULT' },
];

describe('Phase 3 — Recursive Hierarchical TestCaseEditor', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    (api.listObjects as any).mockResolvedValue(mockObjects);
    (api.validateDraft as any).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });
  });

  it('adds conditional block, ELSE IF, ELSE, child steps, nested conditional, collapses/expands, reorders, moves, and atomically deletes', async () => {
    (api.createTestCase as any).mockImplementation(async (_projId: string, payload: any) => ({
      id: 'tc-p3-1',
      name: payload.name,
      schemaVersion: '2.0',
      nodes: payload.nodes,
    }));

    render(
      <TestCaseEditor
        projectId="proj-1"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => expect(api.listObjects).toHaveBeenCalled());

    fireEvent.change(screen.getByPlaceholderText('e.g. Verify_Successful_Login'), {
      target: { value: 'Conditional_Flow_Test' },
    });

    // Add a top-level IF block
    fireEvent.click(screen.getAllByRole('button', { name: /Add IF Block/i })[0]);
    const condHeaderInput = screen.getByLabelText('Conditional Block Name');
    fireEvent.change(condHeaderInput, { target: { value: 'Outer Check' } });

    // Add ELSE IF and ELSE
    fireEvent.click(screen.getByRole('button', { name: /Add ELSE IF/i }));
    fireEvent.click(screen.getByRole('button', { name: /Add ELSE$/i }));

    // Edit condition predicate in IF branch
    const predicates = screen.getAllByLabelText('Condition Predicate');
    fireEvent.change(predicates[0], { target: { value: 'URL_CONTAINS' } });
    fireEvent.change(screen.getByLabelText('Condition Expected Value'), {
      target: { value: '/dashboard' },
    });

    // Add child step inside IF branch
    const addStepButtons = screen.getAllByRole('button', { name: /^Add Step$/i });
    // Index 0 is top-level header, Index 1 is inside IF branch
    fireEvent.click(addStepButtons[1]);

    // Add nested IF block inside IF branch
    const addIfButtons = screen.getAllByRole('button', { name: /Add IF Block/i });
    fireEvent.click(addIfButtons[1]);
    expect(screen.getByText('Depth 2/5')).toBeInTheDocument();

    // Collapse & expand outer block
    fireEvent.click(screen.getByLabelText('Collapse Outer Check'));
    expect(screen.queryAllByRole('button', { name: /Add ELSE IF/i })).toHaveLength(0);
    fireEvent.click(screen.getByLabelText('Expand Outer Check'));
    expect(screen.getAllByRole('button', { name: /Add ELSE IF/i }).length).toBeGreaterThanOrEqual(2);

    // Reorder root nodes: move Outer Check up above default step-1
    fireEvent.click(screen.getByLabelText('Move block Outer Check up'));

    // Save and verify canonical AST
    fireEvent.click(screen.getByRole('button', { name: /Save Test Case/i }));
    await waitFor(() => expect(api.createTestCase).toHaveBeenCalledTimes(1));

    const savedPayload = (api.createTestCase as any).mock.calls[0][1];
    expect(savedPayload.nodes[0].nodeType).toBe('CONDITIONAL');
    const savedCond = savedPayload.nodes[0] as ConditionalNode;
    expect(savedCond.name).toBe('Outer Check');
    expect(savedCond.branches).toHaveLength(2); // IF + ELSE IF
    expect(savedCond.branches[0].condition?.clauses?.[0]?.conditionType).toBe('URL_CONTAINS');
    expect(savedCond.branches[0].condition?.clauses?.[0]?.expectedValue).toBe('/dashboard');
    expect(savedCond.branches[0].nodes).toHaveLength(2); // Child Action + Nested Conditional
    expect(savedCond.branches[0].nodes[1].nodeType).toBe('CONDITIONAL');
    expect(savedCond.elseNodes).toEqual([]);

    // Atomic delete of Outer Check removes block and all nested descendants
    fireEvent.click(screen.getByLabelText('Delete conditional block Outer Check'));
    expect(screen.queryByText('Outer Check')).not.toBeInTheDocument();
    expect(screen.queryByText('Depth 2/5')).not.toBeInTheDocument();
  });

  it('prevents nesting or moving beyond maximum depth 5 and supports valid container moves', async () => {
    const deepTree: TestNode[] = [
      {
        id: 'c1',
        nodeType: 'CONDITIONAL',
        name: 'C1',
        branches: [
          {
            branchKey: 'if',
            nodes: [
              {
                id: 'c2',
                nodeType: 'CONDITIONAL',
                name: 'C2',
                branches: [
                  {
                    branchKey: 'if',
                    nodes: [
                      {
                        id: 'c3',
                        nodeType: 'CONDITIONAL',
                        name: 'C3',
                        branches: [
                          {
                            branchKey: 'if',
                            nodes: [
                              {
                                id: 'c4',
                                nodeType: 'CONDITIONAL',
                                name: 'C4',
                                branches: [
                                  {
                                    branchKey: 'if',
                                    nodes: [
                                      {
                                        id: 'c5',
                                        nodeType: 'CONDITIONAL',
                                        name: 'C5',
                                        branches: [
                                          {
                                            branchKey: 'if',
                                            nodes: [
                                              {
                                                id: 'a-leaf',
                                                nodeType: 'ACTION',
                                                name: 'Leaf Action',
                                                action: 'CLICK',
                                                objectId: 'obj-login',
                                                parameters: {},
                                              },
                                            ],
                                          },
                                        ],
                                      },
                                    ],
                                  },
                                ],
                              },
                            ],
                          },
                        ],
                      },
                    ],
                  },
                ],
              },
            ],
          },
        ],
      },
      {
        id: 'c-top',
        nodeType: 'CONDITIONAL',
        name: 'Top Block',
        branches: [{ branchKey: 'if', nodes: [] }],
      },
    ];

    (api.getTestCase as any).mockResolvedValue({
      id: 'tc-deep',
      name: 'Deep Test',
      schemaVersion: '2.0',
      nodes: deepTree,
    });

    render(
      <TestCaseEditor
        projectId="proj-1"
        testCaseId="tc-deep"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => expect(screen.getByDisplayValue('C5')).toBeInTheDocument());

    // Inside C5 (depth 5), Add IF Block button must be disabled
    const c5Branch = screen.getByTestId('branch-c5-if');
    const c5AddIf = within(c5Branch).getByRole('button', { name: /Add IF Block/i });
    expect(c5AddIf).toBeDisabled();

    // Moving Top Block (depth 1) into C5's branch (depth 5) would make depth 6 -> disabled option
    const moveSelect = screen.getByLabelText('Move conditional Top Block to container') as HTMLSelectElement;
    const c5Option = Array.from(moveSelect.options).find((o) => o.text.includes('C5 > IF'));
    expect(c5Option).toBeDefined();
    expect(c5Option?.disabled).toBe(true);

    // Moving Leaf Action to Root Flow is valid
    const leafMoveSelect = screen.getByLabelText('Move step Leaf Action to container');
    fireEvent.change(leafMoveSelect, { target: { value: '__ROOT__::__ROOT__' } });
    // Leaf Action should still exist in the editor
    expect(screen.getByDisplayValue('Leaf Action')).toBeInTheDocument();
  });

  it('expands collapsed ancestor blocks and focuses exact invalid nested card on validation issue click', async () => {
    const tc: TestCase = {
      id: 'tc-val',
      name: 'Nested Validation Test',
      tags: [],
      schemaVersion: '2.0',
      createdAt: '2026-11-23T00:00:00Z',
      updatedAt: '2026-11-23T00:00:00Z',
      nodes: [
        {
          id: 'cond-1',
          nodeType: 'CONDITIONAL',
          name: 'Outer Auth Check',
          branches: [
            {
              branchKey: 'if',
              nodes: [
                {
                  id: 'nested-url',
                  nodeType: 'ACTION',
                  name: 'Broken Nested Open URL',
                  action: 'OPEN_URL',
                  parameters: { url: '' },
                },
              ],
            },
          ],
        },
      ],
    };

    (api.getTestCase as any).mockResolvedValue(tc);
    (api.validateDraft as any).mockResolvedValue({
      valid: false,
      errorCount: 1,
      warningCount: 0,
      issues: [
        {
          authoredNodeId: 'nested-url',
          nodePath: 'nodes[0].branches[0].nodes[0]',
          stepIndex: 2,
          field: 'parameters.url',
          message: 'URL is required for OPEN_URL',
          severity: 'ERROR',
        },
      ],
    });

    render(
      <TestCaseEditor
        projectId="proj-1"
        testCaseId="tc-val"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => expect(screen.getByDisplayValue('Outer Auth Check')).toBeInTheDocument());

    // Collapse the conditional block first
    fireEvent.click(screen.getByLabelText('Collapse Outer Auth Check'));
    expect(screen.queryByDisplayValue('Broken Nested Open URL')).not.toBeInTheDocument();

    // Run validation
    fireEvent.click(screen.getByRole('button', { name: /Validate/i }));
    await waitFor(() => expect(screen.getByText('Validation Issues Detected')).toBeInTheDocument());

    // Click the nested validation issue in ValidationResultsPanel
    fireEvent.click(screen.getByText('nodes[0].branches[0].nodes[0]'));

    // Ancestor block auto-expands and nested card is visible & highlighted
    await waitFor(() => {
      expect(screen.getByDisplayValue('Broken Nested Open URL')).toBeInTheDocument();
    });
    const targetCard = screen.getByTestId('action-node-nested-url');
    expect(targetCard.className).toContain('ring-2');
    expect(within(targetCard).getByText('URL is required for OPEN_URL')).toBeInTheDocument();
  });

  it('reloads saved canonical AST without structural loss', async () => {
    const canonicalNodes: TestNode[] = [
      {
        id: 'act-1',
        nodeType: 'ACTION',
        name: 'Open Home',
        action: 'OPEN_URL',
        parameters: { url: 'https://example.com' },
      },
      {
        id: 'cond-1',
        nodeType: 'CONDITIONAL',
        name: 'Banner Check',
        branches: [
          {
            branchKey: 'if',
            label: 'IF Banner Visible',
            condition: {
              operator: 'AND',
              clauses: [{ conditionType: 'ELEMENT_VISIBLE', objectId: 'obj-banner' }],
            },
            nodes: [
              {
                id: 'act-2',
                nodeType: 'ACTION',
                name: 'Click Login',
                action: 'CLICK',
                objectId: 'obj-login',
                parameters: {},
              },
            ],
          },
        ],
        elseNodes: [
          {
            id: 'act-3',
            nodeType: 'ACTION',
            name: 'Fallback Wait',
            action: 'WAIT_FOR_PAGE_READINESS',
            parameters: { state: 'domcontentloaded' },
          },
        ],
      },
    ];

    (api.getTestCase as any).mockResolvedValue({
      id: 'tc-reload',
      name: 'Reloaded Conditional Test',
      schemaVersion: '2.0',
      nodes: canonicalNodes,
    });

    render(
      <TestCaseEditor
        projectId="proj-1"
        testCaseId="tc-reload"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => expect(screen.getByDisplayValue('Banner Check')).toBeInTheDocument());
    expect(screen.getByDisplayValue('Open Home')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Click Login')).toBeInTheDocument();
    expect(screen.getByDisplayValue('Fallback Wait')).toBeInTheDocument();
  });
});
