import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import { useState } from 'react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { ConditionalNode, ExecutionResult, TestCase } from '../types';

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
    getExecution: vi.fn(),
    listExecutionArtifacts: vi.fn().mockResolvedValue([]),
    getExecutionConsoleLogs: vi.fn().mockResolvedValue([]),
    getExecutionJsonReportUrl: vi.fn(() => '/report.json'),
    getExecutionHtmlReportUrl: vi.fn(() => '/report.html'),
    getExecutionScreenshotUrl: vi.fn((_p, _e, f) => `/screenshots/${f}`),
    getExecutionTraceUrl: vi.fn((_p, _e, f) => `/traces/${f}`),
    getExecutionVideoUrl: vi.fn((_p, _e, f) => `/videos/${f}`),
  },
  ApiClientError: class ApiClientError extends Error {
    status: number;
    constructor(msg: string, status: number) {
      super(msg);
      this.status = status;
    }
  },
}));

describe('Phase 3 E2E — Author, Save, Reload, Validate, Execute & Inspect Nested Conditional Tree', () => {
  let savedStore: Record<string, TestCase> = {};

  beforeEach(() => {
    vi.clearAllMocks();
    savedStore = {};

    (api.listObjects as any).mockResolvedValue([
      { id: 'obj-btn', name: 'Continue Button', targetScope: 'DEFAULT' },
      { id: 'obj-banner', name: 'Promo Banner', targetScope: 'DEFAULT' },
    ]);

    (api.validateDraft as any).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });

    (api.createTestCase as any).mockImplementation(async (_projId: string, payload: any) => {
      const tc: TestCase = {
        id: 'tc-e2e-p3',
        name: payload.name,
        description: payload.description,
        tags: payload.tags,
        schemaVersion: '2.0',
        nodes: payload.nodes,
        createdAt: '2026-11-23T00:00:00Z',
        updatedAt: '2026-11-23T00:00:00Z',
      };
      savedStore[tc.id] = JSON.parse(JSON.stringify(tc));
      return tc;
    });

    (api.updateTestCase as any).mockImplementation(async (_projId: string, id: string, payload: any) => {
      const tc: TestCase = {
        id,
        name: payload.name,
        description: payload.description,
        tags: payload.tags,
        schemaVersion: '2.0',
        nodes: payload.nodes,
        createdAt: '2026-11-23T00:00:00Z',
        updatedAt: '2026-11-23T00:00:00Z',
      };
      savedStore[id] = JSON.parse(JSON.stringify(tc));
      return tc;
    });

    (api.getTestCase as any).mockImplementation(async (_projId: string, id: string) => {
      return JSON.parse(JSON.stringify(savedStore[id]));
    });

    (api.startExecution as any).mockImplementation(async (_projId: string, id: string) => {
      const tc = savedStore[id];
      const cond = tc.nodes.find((n) => n.nodeType === 'CONDITIONAL') as ConditionalNode;
      const elseIfChild = cond.branches[1].nodes[0];

      const execResult: ExecutionResult = {
        executionId: 'exec-e2e-p3',
        projectId: 'proj-1',
        testCaseId: id,
        testCaseName: tc.name,
        status: 'PASSED',
        durationMs: 65,
        totalSteps: 5,
        stepResults: [
          {
            invocationId: 'inv-1',
            authoredNodeId: tc.nodes[0].id,
            nodeType: 'ACTION',
            executionSeq: 1,
            stepId: tc.nodes[0].id,
            stepIndex: 1,
            stepName: tc.nodes[0].name || 'Open Home Page',
            action: 'OPEN_URL',
            status: 'PASSED',
            durationMs: 30,
          },
          {
            invocationId: 'inv-2',
            authoredNodeId: cond.id,
            nodeType: 'CONDITIONAL',
            executionSeq: 2,
            stepId: cond.id,
            stepIndex: 2,
            stepName: cond.name || 'Conditional Check',
            status: 'PASSED',
            conditionOutcome: true,
            branchKey: 'else_if_1',
            conditionSummary: 'ELEMENT_VISIBLE(obj-btn) -> true',
            durationMs: 15,
          },
          {
            invocationId: 'inv-3',
            authoredNodeId: cond.id,
            parentInvocationId: 'inv-2',
            nodeType: 'CONDITIONAL',
            executionSeq: 3,
            stepId: `${cond.id}-if`,
            stepIndex: 3,
            stepName: 'Branch skipped: if',
            status: 'SKIPPED',
            branchKey: 'if',
            skipReason: 'BRANCH_NOT_TAKEN',
            durationMs: 0,
          },
          {
            invocationId: 'inv-4',
            authoredNodeId: cond.id,
            parentInvocationId: 'inv-2',
            nodeType: 'CONDITIONAL',
            executionSeq: 4,
            stepId: `${cond.id}-else`,
            stepIndex: 4,
            stepName: 'Branch skipped: else',
            status: 'SKIPPED',
            branchKey: 'else',
            skipReason: 'BRANCH_NOT_TAKEN',
            durationMs: 0,
          },
          {
            invocationId: 'inv-5',
            authoredNodeId: elseIfChild.id,
            parentInvocationId: 'inv-2',
            nodeType: 'ACTION',
            executionSeq: 5,
            stepId: elseIfChild.id,
            stepIndex: 5,
            stepName: elseIfChild.name || 'Click Continue',
            action: 'CLICK',
            status: 'PASSED',
            branchKey: 'else_if_1',
            durationMs: 20,
          },
        ],
      };
      (api.getExecution as any).mockResolvedValue(execResult);
      return { executionId: 'exec-e2e-p3', status: 'PASSED' };
    });
  });

  it('completes full Phase 3 E2E authoring, save, reload, validate, execute, and tree inspection workflow', async () => {
    const Harness = () => {
      const [editingId, setEditingId] = useState<string | undefined>(undefined);
      const [reloadKey, setReloadKey] = useState(0);
      return (
        <TestCaseEditor
          key={`${editingId || 'new'}-${reloadKey}`}
          projectId="proj-e2e"
          testCaseId={editingId}
          onBack={vi.fn()}
          onSaved={(tc) => {
            setEditingId(tc.id);
            setReloadKey((k) => k + 1);
          }}
        />
      );
    };

    render(<Harness />);
    await waitFor(() => expect(api.listObjects).toHaveBeenCalled());

    // 1. Author test case + IF / ELSE IF / ELSE + child nodes
    fireEvent.change(screen.getByPlaceholderText('e.g. Verify_Successful_Login'), {
      target: { value: 'Phase3_E2E_Conditional' },
    });
    fireEvent.click(screen.getAllByRole('button', { name: /Add IF Block/i })[0]);
    fireEvent.change(screen.getByLabelText('Conditional Block Name'), {
      target: { value: 'Checkout Decision' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Add ELSE IF/i }));
    fireEvent.click(screen.getByRole('button', { name: /Add ELSE$/i }));

    // Add ActionNode inside ELSE IF branch
    const elseIfBranch = screen.getByTestId(/branch-cond-.*-else_if_1/);
    fireEvent.click(within(elseIfBranch).getByRole('button', { name: /^Add Step$/i }));

    // 2. Save & reload
    fireEvent.click(screen.getByRole('button', { name: /Save Test Case/i }));
    await waitFor(() => expect(api.createTestCase).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(api.getTestCase).toHaveBeenCalledWith('proj-e2e', 'tc-e2e-p3'));
    await waitFor(() => expect(screen.getByDisplayValue('Checkout Decision')).toBeInTheDocument());

    // 3. Validate reloaded hierarchical test case
    fireEvent.click(screen.getByRole('button', { name: /Validate/i }));
    await waitFor(() => expect(screen.getByText('Validation Passed')).toBeInTheDocument());

    // 4. Execute and inspect ExecutionResultsModal hierarchical tree
    fireEvent.click(screen.getByRole('button', { name: /^Execute$/i }));
    await waitFor(() => expect(api.startExecution).toHaveBeenCalledWith('proj-e2e', 'tc-e2e-p3', expect.any(Object)));

    await waitFor(() => expect(screen.getAllByText('Branch: else_if_1').length).toBeGreaterThanOrEqual(1));
    expect(screen.getByText('TRUE')).toBeInTheDocument();
    expect(screen.getAllByText('BRANCH_NOT_TAKEN').length).toBe(2);
  });
});
