import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { ExecutionResultsModal } from '../components/execution/ExecutionResultsModal';
import { api } from '../api/client';
import { ExecutionResult, TestCase } from '../types';

vi.mock('../api/client', () => ({
  api: {
    getExecution: vi.fn(),
    getTestCase: vi.fn(),
    listExecutionArtifacts: vi.fn().mockResolvedValue([]),
    getExecutionConsoleLogs: vi.fn().mockResolvedValue([]),
    getExecutionJsonReportUrl: vi.fn(() => '/report.json'),
    getExecutionHtmlReportUrl: vi.fn(() => '/report.html'),
    getExecutionScreenshotUrl: vi.fn((_p, _e, f) => `/screenshots/${f}`),
    getExecutionTraceUrl: vi.fn((_p, _e, f) => `/traces/${f}`),
    getExecutionVideoUrl: vi.fn((_p, _e, f) => `/videos/${f}`),
  },
}));

describe('Phase 3 — Hierarchical ExecutionTreeViewer in ExecutionResultsModal', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('combines authored AST with invocation records, expands selected branch, and dims collapsed BRANCH_NOT_TAKEN subtrees without inventing invocation rows', async () => {
    const authoredTc: TestCase = {
      id: 'tc-tree-1',
      name: 'Authored Conditional Flow',
      tags: [],
      schemaVersion: '2.0',
      createdAt: '2026-11-23T00:00:00Z',
      updatedAt: '2026-11-23T00:00:00Z',
      nodes: [
        {
          id: 'act-open',
          nodeType: 'ACTION',
          name: 'Open App',
          action: 'OPEN_URL',
          parameters: { url: 'https://example.com' },
        },
        {
          id: 'cond-outer',
          nodeType: 'CONDITIONAL',
          name: 'Outer Decision',
          branches: [
            {
              branchKey: 'if',
              label: 'Banner Exists',
              nodes: [
                {
                  id: 'act-if-only',
                  nodeType: 'ACTION',
                  name: 'Click Missing Banner',
                  action: 'CLICK',
                  objectId: 'obj-missing',
                  parameters: {},
                },
              ],
            },
            {
              branchKey: 'else_if_1',
              label: 'Login Visible',
              nodes: [
                {
                  id: 'act-selected',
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
              id: 'act-else-only',
              nodeType: 'ACTION',
              name: 'Else Fallback',
              action: 'OPEN_URL',
              parameters: { url: 'https://example.com/fallback' },
            },
          ],
        },
      ],
    };

    const execResult: ExecutionResult = {
      executionId: 'exec-tree-1',
      projectId: 'proj-1',
      testCaseId: 'tc-tree-1',
      testCaseName: 'Authored Conditional Flow',
      status: 'PASSED',
      durationMs: 47,
      totalSteps: 5,
      stepResults: [
        {
          invocationId: 'inv-open',
          authoredNodeId: 'act-open',
          nodeType: 'ACTION',
          executionSeq: 1,
          stepIndex: 1,
          stepId: 'act-open',
          stepName: 'Open App',
          action: 'OPEN_URL',
          status: 'PASSED',
          durationMs: 40,
        },
        {
          invocationId: 'inv-cond',
          authoredNodeId: 'cond-outer',
          nodeType: 'CONDITIONAL',
          executionSeq: 2,
          stepIndex: 2,
          stepId: 'cond-outer',
          stepName: 'Outer Decision',
          status: 'PASSED',
          conditionOutcome: true,
          branchKey: 'else_if_1',
          conditionSummary: 'ELEMENT_VISIBLE(obj-login) -> true',
          durationMs: 12,
        },
        {
          invocationId: 'inv-skip-if',
          authoredNodeId: 'cond-outer',
          parentInvocationId: 'inv-cond',
          nodeType: 'CONDITIONAL',
          executionSeq: 3,
          stepId: 'cond-outer-if',
          stepIndex: 3,
          stepName: 'Branch skipped: if',
          status: 'SKIPPED',
          branchKey: 'if',
          skipReason: 'BRANCH_NOT_TAKEN',
          durationMs: 0,
        },
        {
          invocationId: 'inv-skip-else',
          authoredNodeId: 'cond-outer',
          parentInvocationId: 'inv-cond',
          nodeType: 'CONDITIONAL',
          executionSeq: 4,
          stepId: 'cond-outer-else',
          stepIndex: 4,
          stepName: 'Branch skipped: else',
          status: 'SKIPPED',
          branchKey: 'else',
          skipReason: 'BRANCH_NOT_TAKEN',
          durationMs: 0,
        },
        {
          invocationId: 'inv-selected-click',
          authoredNodeId: 'act-selected',
          parentInvocationId: 'inv-cond',
          nodeType: 'ACTION',
          executionSeq: 5,
          stepIndex: 5,
          stepId: 'act-selected',
          stepName: 'Click Login',
          action: 'CLICK',
          status: 'PASSED',
          branchKey: 'else_if_1',
          durationMs: 25,
        },
      ],
    };

    (api.getExecution as any).mockResolvedValue(execResult);
    (api.getTestCase as any).mockResolvedValue(authoredTc);

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-1"
        executionId="exec-tree-1"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => expect(screen.getByTestId('exec-branch-cond-outer-if')).toBeInTheDocument());

    // Conditional outcome & selected branch
    expect(screen.getAllByText('Outer Decision').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('TRUE')).toBeInTheDocument();
    expect(screen.getAllByText('Branch: else_if_1').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByText('ELEMENT_VISIBLE(obj-login) -> true')).toBeInTheDocument();
    expect(screen.getAllByText('Click Login').length).toBeGreaterThanOrEqual(1);

    // Skipped branches show BRANCH_NOT_TAKEN and are collapsed by default
    const ifBranchEl = screen.getByTestId('exec-branch-cond-outer-if');
    expect(within(ifBranchEl).getByText('BRANCH_NOT_TAKEN')).toBeInTheDocument();
    expect(screen.queryByText('Click Missing Banner')).not.toBeInTheDocument();

    // Expanding skipped branch reveals authored unexecuted subtree without inventing invocation rows
    fireEvent.click(screen.getByLabelText('Expand skipped branch if'));
    expect(screen.getByText('Click Missing Banner')).toBeInTheDocument();
    expect(screen.getByText('(not executed)')).toBeInTheDocument();

    // Collapse & re-expand entire conditional block
    const treeViewer = screen.getByTestId('execution-tree-viewer');
    fireEvent.click(screen.getByLabelText('Collapse Outer Decision'));
    expect(within(treeViewer).queryAllByText('Click Login')).toHaveLength(0);
    fireEvent.click(screen.getByLabelText('Expand Outer Decision'));
    expect(within(treeViewer).getByText('Click Login')).toBeInTheDocument();
  });

  it('distinguishes Condition Evaluation Error from FALSE and marks ELSE as not entered', async () => {
    const authoredTc: TestCase = {
      id: 'tc-err-1',
      name: 'Eval Error Flow',
      tags: [],
      schemaVersion: '2.0',
      createdAt: '2026-11-23T00:00:00Z',
      updatedAt: '2026-11-23T00:00:00Z',
      nodes: [
        {
          id: 'cond-err',
          nodeType: 'CONDITIONAL',
          name: 'Ambiguous Selector Check',
          branches: [{ branchKey: 'if', label: 'IF', nodes: [] }],
          elseNodes: [
            {
              id: 'act-else',
              nodeType: 'ACTION',
              name: 'Should Not Run',
              action: 'CLICK',
              objectId: 'obj-1',
              parameters: {},
            },
          ],
        },
      ],
    };

    const execResult: ExecutionResult = {
      executionId: 'exec-err-1',
      projectId: 'proj-1',
      testCaseId: 'tc-err-1',
      testCaseName: 'Eval Error Flow',
      status: 'ERROR',
      durationMs: 18,
      totalSteps: 1,
      stepResults: [
        {
          invocationId: 'inv-err',
          authoredNodeId: 'cond-err',
          nodeType: 'CONDITIONAL',
          executionSeq: 1,
          stepId: 'cond-err',
          stepIndex: 1,
          stepName: 'Ambiguous Selector Check',
          status: 'ERROR',
          errorCode: 'CONDITION_EVALUATION_ERROR',
          errorMessage: 'Strict mode violation: locator matched 3 elements',
          durationMs: 18,
        },
      ],
    };

    (api.getExecution as any).mockResolvedValue(execResult);
    (api.getTestCase as any).mockResolvedValue(authoredTc);

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-1"
        executionId="exec-err-1"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => expect(screen.getByText('NOT_ENTERED_EVALUATION_ERROR')).toBeInTheDocument());
    expect(screen.getByText('Condition Evaluation Error')).toBeInTheDocument();
    expect(
      screen.getByText(/Evaluation error \(ELSE not entered\): Strict mode violation/)
    ).toBeInTheDocument();
    expect(screen.queryByText('FALSE')).not.toBeInTheDocument();
  });
});
