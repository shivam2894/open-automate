import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import React from 'react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { ConditionalNode, VariableNode } from '../types';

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

describe('Phase 4 — Compound Condition Builder & VariableNode Authoring', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    (api.listObjects as any).mockResolvedValue([
      { id: 'obj-badge', name: 'Status Badge', targetScope: 'DEFAULT' },
      { id: 'obj-input', name: 'Order Input', targetScope: 'DEFAULT' },
    ]);
    (api.validateDraft as any).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });
  });

  it('authors VariableNode operations, compound AND/OR/NOT nested condition groups, regex feedback, and saves canonical AST', async () => {
    (api.createTestCase as any).mockImplementation(async (_projId: string, payload: any) => ({
      id: 'tc-p4-1',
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
      target: { value: 'Phase4_Variable_Compound_Test' },
    });

    // 1. Add VariableNode (CAPTURE_TEXT)
    fireEvent.click(screen.getByRole('button', { name: /Add Variable/i }));
    fireEvent.change(screen.getByLabelText('Variable Name'), {
      target: { value: 'capturedBadge' },
    });
    fireEvent.change(screen.getByLabelText('Variable Operation'), {
      target: { value: 'CAPTURE_TEXT' },
    });
    fireEvent.change(screen.getByLabelText('Variable Scope'), {
      target: { value: 'LOCAL' },
    });
    fireEvent.click(screen.getByLabelText('Sensitive Variable'));

    // 2. Add IF Block with compound AND/OR/NOT + nested group + regex validation feedback
    fireEvent.click(screen.getAllByRole('button', { name: /Add IF Block/i })[0]);

    // Switch group operator to ANY (OR) and toggle NOT
    fireEvent.change(screen.getByLabelText('Group Logical Operator (depth 0)'), {
      target: { value: 'OR' },
    });
    fireEvent.click(screen.getByLabelText('Negate Group (NOT) (depth 0)'));

    // Add second clause (VARIABLE_COMPARE)
    fireEvent.click(screen.getByRole('button', { name: /Add Clause/i }));
    const predicates = screen.getAllByLabelText('Condition Predicate');
    fireEvent.change(predicates[1], { target: { value: 'VARIABLE_COMPARE' } });
    fireEvent.change(screen.getByLabelText('Condition Variable Name'), {
      target: { value: 'capturedBadge' },
    });
    fireEvent.change(screen.getByLabelText('Condition Operator'), {
      target: { value: 'GREATER_THAN' },
    });
    fireEvent.change(screen.getByLabelText('Condition Expected Value'), {
      target: { value: '10' },
    });

    // Add nested group with ReDoS regex to verify live regex warning
    fireEvent.click(screen.getByRole('button', { name: /Add Group/i }));
    const nestedGroup = screen.getByTestId('condition-group-d1');
    const nestedPred = within(nestedGroup).getByLabelText('Condition Predicate');
    fireEvent.change(nestedPred, { target: { value: 'URL_MATCHES_REGEX' } });
    const nestedExpected = within(nestedGroup).getByLabelText('Condition Expected Value');
    fireEvent.change(nestedExpected, { target: { value: '(a+)+$' } });
    expect(within(nestedGroup).getByText(/Unsafe regex/i)).toBeInTheDocument();

    // Fix regex to valid pattern
    fireEvent.change(nestedExpected, { target: { value: '^https://example\\.com/\\d+$' } });
    expect(within(nestedGroup).queryByText(/Unsafe regex/i)).not.toBeInTheDocument();

    // Save and verify canonical AST
    fireEvent.click(screen.getByRole('button', { name: /Save Test Case/i }));
    await waitFor(() => expect(api.createTestCase).toHaveBeenCalledTimes(1));

    const savedNodes = (api.createTestCase as any).mock.calls[0][1].nodes;
    const savedVar = savedNodes.find((n: any) => n.nodeType === 'VARIABLE') as VariableNode;
    expect(savedVar.variableName).toBe('capturedBadge');
    expect(savedVar.operation).toBe('CAPTURE_TEXT');
    expect(savedVar.scope).toBe('LOCAL');
    expect(savedVar.sensitive).toBe(true);

    const savedCond = savedNodes.find((n: any) => n.nodeType === 'CONDITIONAL') as ConditionalNode;
    const condGroup = savedCond.branches[0].condition!;
    expect(condGroup.operator).toBe('OR');
    expect(condGroup.negated).toBe(true);
    expect(condGroup.clauses).toHaveLength(2);
    expect(condGroup.clauses![1].conditionType).toBe('VARIABLE_COMPARE');
    expect(condGroup.clauses![1].operator).toBe('GREATER_THAN');
    expect(condGroup.nestedGroups).toHaveLength(1);
    expect(condGroup.nestedGroups![0].clauses![0].conditionType).toBe('URL_MATCHES_REGEX');
  });

  it('displays backend validation issues directly on VariableNodeCard', async () => {
    (api.getTestCase as any).mockResolvedValue({
      id: 'tc-p4-val',
      name: 'Variable Validation Test',
      schemaVersion: '2.0',
      nodes: [
        {
          id: 'var-bad',
          nodeType: 'VARIABLE',
          name: 'Bad Capture',
          variableName: '',
          operation: 'CAPTURE_ATTRIBUTE',
          objectId: 'obj-badge',
          attributeName: '',
        },
      ],
    });
    (api.validateDraft as any).mockResolvedValue({
      valid: false,
      errorCount: 2,
      warningCount: 0,
      issues: [
        {
          authoredNodeId: 'var-bad',
          nodePath: 'nodes[0].variableName',
          stepIndex: 1,
          field: 'variableName',
          message: 'Variable name is required',
          severity: 'ERROR',
        },
        {
          authoredNodeId: 'var-bad',
          nodePath: 'nodes[0].attributeName',
          stepIndex: 1,
          field: 'attributeName',
          message: 'CAPTURE_ATTRIBUTE requires an attributeName',
          severity: 'ERROR',
        },
      ],
    });

    render(
      <TestCaseEditor
        projectId="proj-1"
        testCaseId="tc-p4-val"
        onBack={vi.fn()}
        onSaved={vi.fn()}
      />
    );

    await waitFor(() => expect(screen.getByTestId('variable-node-var-bad')).toBeInTheDocument());
    fireEvent.click(screen.getByRole('button', { name: /Validate/i }));
    await waitFor(() => expect(screen.getByText('Validation Issues Detected')).toBeInTheDocument());

    const varCard = screen.getByTestId('variable-node-var-bad');
    expect(within(varCard).getByText('Variable name is required')).toBeInTheDocument();
    expect(within(varCard).getByText('CAPTURE_ATTRIBUTE requires an attributeName')).toBeInTheDocument();
  });
});
