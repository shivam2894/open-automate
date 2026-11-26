import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor, within } from '@testing-library/react';
import React from 'react';
import { TestCaseEditor } from '../components/tests/TestCaseEditor';
import { api } from '../api/client';
import { RetryNode, TryCatchNode, WaitNode } from '../types';
import {
  collectNodePaths,
  createDefaultActionNode,
  createDefaultRetryNode,
  createDefaultTryCatchNode,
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

describe('Phase 5 — WaitNode, RetryNode & TryCatchNode Authoring', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    (api.listObjects as any).mockResolvedValue([
      { id: 'obj-banner', name: 'Ready Banner', targetScope: 'DEFAULT' },
      { id: 'obj-submit', name: 'Submit Button', targetScope: 'DEFAULT' },
    ]);
    (api.validateDraft as any).mockResolvedValue({
      valid: true,
      errorCount: 0,
      warningCount: 0,
      issues: [],
    });
  });

  it('authors WaitNode, RetryNode, and TryCatchNode with nested children and saves canonical AST', async () => {
    (api.createTestCase as any).mockImplementation(async (_projId: string, payload: any) => ({
      id: 'tc-p5-1',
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

    const nameInput = await screen.findByPlaceholderText(/Verify_Successful_Login/i);
    fireEvent.change(nameInput, { target: { value: 'Phase 5 Recovery Flow' } });

    // 1. Add WaitNode
    fireEvent.click(screen.getByRole('button', { name: /Add Wait/i }));
    const waitCard = await screen.findByTestId(/wait-node-/);
    const timeoutInput = within(waitCard).getByLabelText(/Wait Timeout \(ms\)/i);
    const pollInput = within(waitCard).getByLabelText(/Wait Poll Interval \(ms\)/i);
    fireEvent.change(timeoutInput, { target: { value: '4500' } });
    fireEvent.change(pollInput, { target: { value: '150' } });

    // 2. Add RetryNode and nest an ActionNode inside it
    fireEvent.click(screen.getByRole('button', { name: /Add Retry/i }));
    const retryCard = await screen.findByTestId(/retry-node-/);
    fireEvent.change(within(retryCard).getByLabelText(/Retry Max Attempts/i), { target: { value: '4' } });
    fireEvent.change(within(retryCard).getByLabelText(/Retry Backoff \(ms\)/i), { target: { value: '250' } });
    fireEvent.click(within(retryCard).getByLabelText(/Exponential Backoff/i));
    fireEvent.click(within(retryCard).getByRole('button', { name: /Add Step/i }));

    // 3. Add TryCatchNode at root and nest steps inside TRY, CATCH, and FINALLY
    fireEvent.click(screen.getAllByRole('button', { name: /Add Try\/Catch/i })[0]);
    const tryCatchCard = await screen.findByTestId(/try-catch-node-/);
    fireEvent.change(within(tryCatchCard).getByLabelText(/Error Variable Name/i), { target: { value: 'customErr' } });

    const trySection = within(tryCatchCard).getByTestId(/try-block-/);
    const catchSection = within(tryCatchCard).getByTestId(/catch-block-/);
    const finallySection = within(tryCatchCard).getByTestId(/finally-block-/);
    fireEvent.click(within(trySection).getByRole('button', { name: /Add Step/i }));
    fireEvent.click(within(catchSection).getByRole('button', { name: /Add Step/i }));
    fireEvent.click(within(finallySection).getByRole('button', { name: /Add Step/i }));

    // Save
    fireEvent.click(screen.getByRole('button', { name: /Save Test Case/i }));

    await waitFor(() => {
      expect(api.createTestCase).toHaveBeenCalledTimes(1);
    });

    const savedPayload = (api.createTestCase as any).mock.calls[0][1];
    expect(savedPayload.nodes).toHaveLength(4);

    const waitNode = savedPayload.nodes[1] as WaitNode;
    expect(waitNode.nodeType).toBe('WAIT');
    expect(waitNode.timeoutMs).toBe(4500);
    expect(waitNode.pollIntervalMs).toBe(150);

    const retryNode = savedPayload.nodes[2] as RetryNode;
    expect(retryNode.nodeType).toBe('RETRY');
    expect(retryNode.policy?.maxAttempts).toBe(4);
    expect(retryNode.policy?.backoffMs).toBe(250);
    expect(retryNode.policy?.exponentialBackoff).toBe(true);
    expect(retryNode.nodes).toHaveLength(1);
    expect(retryNode.nodes[0].nodeType).toBe('ACTION');

    const tcNode = savedPayload.nodes[3] as TryCatchNode;
    expect(tcNode.nodeType).toBe('TRY_CATCH');
    expect(tcNode.errorVariableName).toBe('customErr');
    expect(tcNode.tryNodes).toHaveLength(1);
    expect(tcNode.catchNodes).toHaveLength(1);
    expect(tcNode.finallyNodes).toHaveLength(1);
  });

  it('supports tree helpers (collectNodePaths, findNodeById, deleteNodeById, listTargetContainers) for RETRY and TRY_CATCH', () => {
    const retry = createDefaultRetryNode('retry-1');
    const retryChild = createDefaultActionNode('act-r1');
    retry.nodes = [retryChild];

    const tc = createDefaultTryCatchNode('tc-1');
    const tryChild = createDefaultActionNode('act-t1');
    const catchChild = createDefaultActionNode('act-c1');
    const finallyChild = createDefaultActionNode('act-f1');
    tc.tryNodes = [tryChild];
    tc.catchNodes = [catchChild];
    tc.finallyNodes = [finallyChild];

    const tree = [retry, tc];
    const paths = collectNodePaths(tree);
    expect(paths.map((p) => p.nodePath)).toEqual([
      'nodes[0]',
      'nodes[0].nodes[0]',
      'nodes[1]',
      'nodes[1].tryNodes[0]',
      'nodes[1].catchNodes[0]',
      'nodes[1].finallyNodes[0]',
    ]);

    expect(findNodeById(tree, 'act-c1')?.id).toBe('act-c1');

    const targets = listTargetContainers(tree, retryChild);
    expect(targets.some((t) => t.parentCondId === 'tc-1' && t.branchKey === 'catch' && t.allowed)).toBe(true);

    const afterDelete = deleteNodeById(tree, 'act-c1');
    expect(findNodeById(afterDelete, 'act-c1')).toBeNull();
  });
});
