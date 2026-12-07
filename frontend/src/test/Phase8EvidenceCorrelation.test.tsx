import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ExecutionTreeViewer } from '../components/execution/ExecutionTreeViewer';
import { ExecutionResultsModal } from '../components/execution/ExecutionResultsModal';
import { ConditionalNode, LoopNode, StepExecutionResult, TestNode } from '../types';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    getExecutionResult: vi.fn(),
    listExecutionArtifacts: vi.fn(),
    getExecutionConsoleLogs: vi.fn(),
    getTestCase: vi.fn(),
    getExecutionScreenshotUrl: vi.fn((_p, _e, f) => `/shots/${f}`),
    getExecutionTraceUrl: vi.fn((_p, _e, f) => `/traces/${f}`),
    getExecutionVideoUrl: vi.fn((_p, _e, f) => `/videos/${f}`),
  },
  ApiClientError: class extends Error {},
}));

vi.mock('../hooks/useExecutionStream', () => ({
  useExecutionStream: vi.fn(),
}));

import { useExecutionStream } from '../hooks/useExecutionStream';

describe('Phase 8 Evidence Correlation & Tree Filtering', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('paginates high-count loop iterations in ExecutionTreeViewer', () => {
    const loopNode: LoopNode = {
      id: 'loop-1',
      nodeType: 'LOOP',
      name: 'Large Loop',
      loopType: 'FOR_COUNT',
      count: 25,
      bodyNodes: [
        {
          id: 'act-1',
          nodeType: 'ACTION',
          name: 'Loop Action',
          action: 'CLICK',
          objectId: 'obj-1',
          parameters: {},
        },
      ],
    };

    const stepResults: StepExecutionResult[] = [
      {
        invocationId: 'inv-loop',
        authoredNodeId: 'loop-1',
        nodeType: 'LOOP',
        stepIndex: 1,
        stepId: 'loop-1',
        stepName: 'Large Loop',
        action: 'CLICK',
        status: 'PASSED',
        durationMs: 100,
        loopIteration: 25,
      },
      ...Array.from({ length: 25 }, (_, i) => ({
        invocationId: `inv-iter-${i + 1}`,
        parentInvocationId: 'inv-loop',
        authoredNodeId: 'act-1',
        nodeType: 'ACTION' as const,
        stepIndex: i + 2,
        stepId: 'act-1',
        stepName: `Loop Action #${i + 1}`,
        action: 'CLICK' as const,
        status: 'PASSED' as const,
        durationMs: 5,
        loopIteration: i + 1,
      })),
    ];

    render(
      <ExecutionTreeViewer
        nodes={[loopNode]}
        stepResults={stepResults}
        renderInvocationRow={(step) => (
          <div data-testid={`row-${step.invocationId}`}>{step.stepName}</div>
        )}
      />
    );

    expect(screen.getByText('Showing iterations 1–10 of 25')).toBeTruthy();
    expect(screen.getByText('Iteration #1')).toBeTruthy();
    expect(screen.queryByText('Iteration #11')).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: 'Next' }));
    expect(screen.getByText('Showing iterations 11–20 of 25')).toBeTruthy();
    expect(screen.getByText('Iteration #11')).toBeTruthy();
  });

  it('hides BRANCH_NOT_TAKEN and filters to failure path when toggled', () => {
    const condNode: ConditionalNode = {
      id: 'cond-1',
      nodeType: 'CONDITIONAL',
      name: 'Auth Check',
      branches: [
        {
          branchKey: 'if',
          label: 'IF',
          condition: { operator: 'AND', clauses: [] },
          nodes: [
            { id: 'act-fail', nodeType: 'ACTION', name: 'Fail Step', action: 'CLICK', objectId: 'o1', parameters: {} },
          ],
        },
      ],
      elseNodes: [
        { id: 'act-else', nodeType: 'ACTION', name: 'Else Step', action: 'CLICK', objectId: 'o2', parameters: {} },
      ],
    };

    const stepResults: StepExecutionResult[] = [
      {
        invocationId: 'inv-cond',
        authoredNodeId: 'cond-1',
        nodeType: 'CONDITIONAL',
        stepIndex: 1,
        stepId: 'cond-1',
        stepName: 'Auth Check',
        action: 'CLICK',
        status: 'FAILED',
        durationMs: 10,
        branchKey: 'if',
        conditionOutcome: true,
      },
      {
        invocationId: 'inv-fail',
        parentInvocationId: 'inv-cond',
        authoredNodeId: 'act-fail',
        nodeType: 'ACTION',
        stepIndex: 2,
        stepId: 'act-fail',
        stepName: 'Fail Step',
        action: 'CLICK',
        status: 'FAILED',
        durationMs: 15,
      },
      {
        invocationId: 'inv-bnt',
        parentInvocationId: 'inv-cond',
        authoredNodeId: 'act-else',
        nodeType: 'ACTION',
        stepIndex: 3,
        stepId: 'act-else',
        stepName: 'Else Step',
        action: 'CLICK',
        status: 'SKIPPED',
        skipReason: 'BRANCH_NOT_TAKEN',
        branchKey: 'else',
        durationMs: 0,
      },
    ];

    const { rerender } = render(
      <ExecutionTreeViewer
        nodes={[condNode]}
        stepResults={stepResults}
        hideBranchNotTaken={false}
        renderInvocationRow={(step) => <div>{step.stepName}</div>}
      />
    );

    expect(screen.getByText('BRANCH_NOT_TAKEN')).toBeTruthy();

    rerender(
      <ExecutionTreeViewer
        nodes={[condNode]}
        stepResults={stepResults}
        hideBranchNotTaken={true}
        showFailurePathOnly={true}
        renderInvocationRow={(step) => <div>{step.stepName}</div>}
      />
    );

    expect(screen.queryByText('BRANCH_NOT_TAKEN')).toBeNull();
    expect(screen.getByText('Fail Step')).toBeTruthy();
  });

  it('correlates console errors by invocationId in ExecutionResultsModal', async () => {
    vi.mocked(api.listExecutionArtifacts).mockResolvedValue([]);
    vi.mocked(api.getTestCase).mockResolvedValue({
      id: 'tc-1',
      name: 'Loop Test',
      nodes: [] as TestNode[],
    } as any);
    vi.mocked(api.getExecutionConsoleLogs).mockResolvedValue([
      {
        invocationId: 'inv-iter-2',
        stepIndex: 2,
        level: 'ERROR',
        text: 'Iter 2 exact error',
        timestamp: Date.now(),
      } as any,
    ]);
    vi.mocked(useExecutionStream).mockReturnValue({
      execution: {
        executionId: 'exec-1',
        projectId: 'proj-1',
        testCaseId: 'tc-1',
        testCaseName: 'Loop Test',
        status: 'FAILED',
        totalSteps: 2,
        passedSteps: 1,
        failedSteps: 1,
        durationMs: 100,
        stepResults: [
          {
            invocationId: 'inv-iter-1',
            stepIndex: 2,
            executionSeq: 1,
            stepId: 'act-1',
            stepName: 'Iter 1',
            action: 'CLICK',
            status: 'PASSED',
            durationMs: 10,
          },
          {
            invocationId: 'inv-iter-2',
            stepIndex: 2,
            executionSeq: 2,
            stepId: 'act-1',
            stepName: 'Iter 2',
            action: 'CLICK',
            status: 'FAILED',
            errorMessage: 'Failed on iter 2',
            durationMs: 15,
          },
        ],
        screenshots: [],
      } as any,
      setExecution: vi.fn(),
      isLoading: false,
      error: null,
      isReconnecting: false,
      bufferOverflow: false,
      syncCount: 0,
      triggerSync: vi.fn(),
    });

    render(
      <ExecutionResultsModal
        isOpen={true}
        projectId="proj-1"
        executionId="exec-1"
        onClose={vi.fn()}
      />
    );

    await waitFor(() => {
      expect(screen.getAllByText(/Iter 2 exact error/).length).toBeGreaterThan(0);
    });
    expect(screen.getByText('Hide Branch-Not-Taken')).toBeTruthy();
    expect(screen.getByText('Show Failure Path')).toBeTruthy();
  });
});
