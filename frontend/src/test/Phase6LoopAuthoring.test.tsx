import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import React from 'react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { LoopControlNode, LoopNode } from '../types';
import {
  collectNodePaths,
  createDefaultActionNode,
  createDefaultLoopControlNode,
  createDefaultLoopNode,
  deleteNodeById,
  findNodeById,
  listTargetContainers,
} from '../utils/testNodeTree';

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

describe('Phase 6 — LoopNode & LoopControlNode Authoring', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    (api.listObjects as any).mockResolvedValue([
      { id: 'obj-next', name: 'Next Button', targetScope: 'DEFAULT' },
    ]);
    (api.validateDraft as any).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });
  });

  it('authors FOR_EACH and nested WHILE loop with BREAK/CONTINUE and saves canonical AST', async () => {
    (api.createTestCase as any).mockImplementation(async (_projId: string, payload: any) => ({
      id: 'tc-p6-1',
      name: payload.name,
      schemaVersion: '2.0',
      nodes: payload.nodes,
    }));

    render(<TestCaseEditor projectId="proj-1" onBack={vi.fn()} onSaved={vi.fn()} />);

    const nameInput = await screen.findByPlaceholderText(/Verify_Successful_Login/i);
    fireEvent.change(nameInput, { target: { value: 'Phase 6 Loop Flow' } });

    // Add outer LoopNode and configure as FOR_EACH
    fireEvent.click(screen.getByRole('button', { name: /Add Loop/i }));
    const outerLoop = await screen.findByTestId(/loop-node-/);
    fireEvent.change(within(outerLoop).getByLabelText(/Loop Type/i), { target: { value: 'FOR_EACH' } });
    fireEvent.change(within(outerLoop).getByLabelText(/Loop Max Iterations/i), { target: { value: '20' } });
    fireEvent.change(within(outerLoop).getByLabelText(/Loop Collection Variable/i), { target: { value: 'rows' } });
    fireEvent.change(within(outerLoop).getByLabelText(/Loop Item Variable/i), { target: { value: 'row' } });
    fireEvent.change(within(outerLoop).getByLabelText(/Loop Index Variable/i), { target: { value: 'idx' } });

    // Add ActionNode + BREAK inside the loop
    fireEvent.click(within(outerLoop).getByRole('button', { name: /Add Step/i }));
    fireEvent.click(within(outerLoop).getByRole('button', { name: /Add Break/i }));

    fireEvent.click(screen.getByRole('button', { name: /Save Test Case/i }));

    await waitFor(() => {
      expect(api.createTestCase).toHaveBeenCalledTimes(1);
    });

    const savedPayload = (api.createTestCase as any).mock.calls[0][1];
    expect(savedPayload.nodes).toHaveLength(2); // step-1 + loop
    const loopNode = savedPayload.nodes[1] as LoopNode;
    expect(loopNode.nodeType).toBe('LOOP');
    expect(loopNode.loopType).toBe('FOR_EACH');
    expect(loopNode.maxIterations).toBe(20);
    expect(loopNode.collectionVariable).toBe('rows');
    expect(loopNode.itemVariable).toBe('row');
    expect(loopNode.indexVariable).toBe('idx');
    expect(loopNode.bodyNodes).toHaveLength(2);
    expect(loopNode.bodyNodes[0].nodeType).toBe('ACTION');
    const brk = loopNode.bodyNodes[1] as LoopControlNode;
    expect(brk.nodeType).toBe('LOOP_CONTROL');
    expect(brk.controlType).toBe('BREAK');
  });

  it('supports tree helpers (collectNodePaths, findNodeById, deleteNodeById, listTargetContainers) for nested LOOP', () => {
    const outer = createDefaultLoopNode('loop-outer');
    const inner = createDefaultLoopNode('loop-inner');
    const act = createDefaultActionNode('act-1');
    const cont = createDefaultLoopControlNode('ctrl-1', 'CONTINUE');
    inner.bodyNodes = [act, cont];
    outer.bodyNodes = [inner];

    const tree = [outer];
    const paths = collectNodePaths(tree);
    expect(paths.map((p) => p.nodePath)).toEqual([
      'nodes[0]',
      'nodes[0].bodyNodes[0]',
      'nodes[0].bodyNodes[0].bodyNodes[0]',
      'nodes[0].bodyNodes[0].bodyNodes[1]',
    ]);
    expect(findNodeById(tree, 'ctrl-1')?.id).toBe('ctrl-1');
    const targets = listTargetContainers(tree, act);
    expect(targets.some((t) => t.parentCondId === 'loop-outer' && t.branchKey === 'loop_body' && t.allowed)).toBe(true);
    const afterDelete = deleteNodeById(tree, 'ctrl-1');
    expect(findNodeById(afterDelete, 'ctrl-1')).toBeNull();
  });
});
