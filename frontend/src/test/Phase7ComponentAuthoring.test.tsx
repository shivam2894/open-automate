import { describe, it, expect, vi, beforeEach } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { ComponentLibrarySection } from '../components/tests/ComponentLibrarySection';
import { CallComponentNodeCard } from '../components/tests/CallComponentNodeCard';
import { ExecutionTreeViewer } from '../components/execution/ExecutionTreeViewer';
import { CallComponentNode, FlowComponent, StepExecutionResult } from '../types';
import { api } from '../api/client';

vi.mock('../api/client', () => ({
  api: {
    listComponents: vi.fn(),
    createComponent: vi.fn(),
    updateComponent: vi.fn(),
    deleteComponent: vi.fn(),
  },
  ApiClientError: class extends Error {
    status: number;
    constructor(message: string, status: number) {
      super(message);
      this.status = status;
    }
  },
}));

const sampleComponents: FlowComponent[] = [
  {
    schemaVersion: '1.0',
    id: 'comp-login',
    name: 'Login Flow',
    description: 'Reusable login sequence',
    inputParameters: [
      { name: 'username', type: 'STRING', required: true },
      { name: 'password', type: 'SECRET', required: true },
    ],
    outputParameters: [
      { name: 'sessionUser', type: 'STRING', required: false },
    ],
    nodes: [
      {
        id: 'c-step-1',
        nodeType: 'ACTION',
        name: 'Type username',
        action: 'SET_TEXT',
        objectId: 'obj-user',
        parameters: { text: '${username}' },
      },
    ],
  },
];

describe('Phase 7 Reusable Components UI', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(api.listComponents).mockResolvedValue(sampleComponents);
    vi.mocked(api.createComponent).mockImplementation(async (_projectId, payload) => ({
      schemaVersion: payload.schemaVersion || '1.0',
      id: payload.id || 'comp-new',
      name: payload.name || 'New Component',
      description: payload.description,
      inputParameters: payload.inputParameters || [],
      outputParameters: payload.outputParameters || [],
      nodes: payload.nodes || [],
    }));
  });

  it('lists and creates reusable components in ComponentLibrarySection', async () => {
    render(<ComponentLibrarySection projectId="proj-1" />);

    expect(await screen.findByText('Login Flow')).toBeTruthy();
    expect(screen.getByText(/2 input\(s\) · 1 output\(s\) · 1 step\(s\)/)).toBeTruthy();

    fireEvent.click(screen.getByRole('button', { name: /New Component/i }));
    fireEvent.change(screen.getByLabelText('Component Name'), {
      target: { value: 'Checkout Helper' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Add Step/i }));
    fireEvent.change(screen.getByPlaceholderText('Step name'), {
      target: { value: 'Click Checkout' },
    });
    fireEvent.click(screen.getByRole('button', { name: /Save Component/i }));

    await waitFor(() => {
      expect(api.createComponent).toHaveBeenCalledWith(
        'proj-1',
        expect.objectContaining({
          name: 'Checkout Helper',
          nodes: [
            expect.objectContaining({
              nodeType: 'ACTION',
              name: 'Click Checkout',
            }),
          ],
        })
      );
    });
  });

  it('edits CALL_COMPONENT input arguments and output bindings in CallComponentNodeCard', () => {
    const initialNode: CallComponentNode = {
      id: 'call-1',
      nodeType: 'CALL_COMPONENT',
      name: 'Call Login',
      componentId: 'comp-login',
      inputBindings: { username: 'alice' },
      outputBindings: {},
    };
    const onUpdateNode = vi.fn();

    render(
      <CallComponentNodeCard
        node={initialNode}
        allNodes={[initialNode]}
        parentCondId={null}
        branchKey={null}
        siblingIndex={0}
        siblingCount={1}
        nodePath="nodes[0]"
        availableComponents={sampleComponents}
        validationResult={null}
        focusedNodeId={null}
        nodeRefs={{ current: {} }}
        onUpdateNode={onUpdateNode}
        onDeleteNode={vi.fn()}
        onReorderNode={vi.fn()}
        onMoveNode={vi.fn()}
      />
    );

    expect(screen.getByText('CALL_COMPONENT')).toBeTruthy();
    expect(screen.getByText('username')).toBeTruthy();
    expect(screen.getByText('password')).toBeTruthy();
    expect(screen.getByText('sessionUser')).toBeTruthy();

    const inputEl = screen.getByDisplayValue('alice');
    fireEvent.change(inputEl, { target: { value: '${rowUser}' } });
    expect(onUpdateNode).toHaveBeenCalledTimes(1);
    const updater = onUpdateNode.mock.calls[0][1];
    const updated = updater(initialNode);
    expect(updated.inputBindings.username).toBe('${rowUser}');
  });

  it('renders CALL_COMPONENT and nested child invocations in ExecutionTreeViewer', () => {
    const nodes: CallComponentNode[] = [
      {
        id: 'call-1',
        nodeType: 'CALL_COMPONENT',
        name: 'Login Component',
        componentId: 'comp-login',
        inputBindings: { username: 'alice' },
        outputBindings: { sessionUser: 'loggedInUser' },
      },
    ];
    const stepResults: StepExecutionResult[] = [
      {
        invocationId: 'inv-call-1',
        authoredNodeId: 'call-1',
        nodeType: 'CALL_COMPONENT',
        stepIndex: 1,
        stepId: 'call-1',
        stepName: 'Login Component',
        status: 'PASSED',
        durationMs: 25,
        executionSeq: 1,
      },
      {
        invocationId: 'inv-child-1',
        parentInvocationId: 'inv-call-1',
        authoredNodeId: 'c-step-1',
        nodeType: 'ACTION',
        stepIndex: 2,
        stepId: 'c-step-1',
        stepName: 'Type username',
        action: 'SET_TEXT',
        status: 'PASSED',
        durationMs: 12,
        executionSeq: 2,
      },
    ];

    render(
      <ExecutionTreeViewer
        nodes={nodes}
        stepResults={stepResults}
        renderInvocationRow={(step) => (
          <div data-testid={`inv-row-${step.invocationId}`}>{step.stepName}</div>
        )}
      />
    );

    expect(screen.getByText('COMPONENT')).toBeTruthy();
    expect(screen.getByText('Login Component')).toBeTruthy();
    expect(screen.getByTestId('inv-row-inv-child-1')).toBeTruthy();
    expect(screen.getByText('Type username')).toBeTruthy();
  });
});
