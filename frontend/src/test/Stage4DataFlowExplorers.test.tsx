import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, act } from '@testing-library/react';
import React from 'react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import {
  ARCHITECTURE_COMPONENTS,
  DATABASE_INTERACTIONS,
  DATA_FLOWS,
  EVENT_DEFINITIONS,
  EXECUTION_STATES,
  EXECUTION_TRANSITIONS,
  MESSAGING_ENDPOINTS,
  MESSAGING_RELATIONSHIPS,
  SEQUENCE_DIAGRAMS,
  validateStage4Metadata,
} from '../data/architecture-guide';
import { FEATURE_CATALOG } from '../data/architecture-guide/featureCatalog';
import { DataFlowExplorer } from '../components/admin/architecture/DataFlowExplorer';
import { SequenceDiagramExplorer } from '../components/admin/architecture/SequenceDiagramExplorer';
import { MessagingExplorer } from '../components/admin/architecture/MessagingExplorer';
import { DatabaseFlowExplorer } from '../components/admin/architecture/DatabaseFlowExplorer';
import { ExecutionLifecycleExplorer } from '../components/admin/architecture/ExecutionLifecycleExplorer';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';

vi.mock('@xyflow/react', async () => {
  const ReactMod = await import('react');
  return {
    ReactFlow: ({
      nodes,
      onNodeClick,
      children,
    }: {
      nodes: Array<{ id: string; data?: Record<string, unknown> }>;
      onNodeClick?: (e: unknown, node: { id: string }) => void;
      children?: React.ReactNode;
    }) => (
      <div data-testid="mock-react-flow">
        {nodes.map((n) => (
          <button
            key={n.id}
            type="button"
            data-testid={`rf-node-${n.id}`}
            onClick={() => onNodeClick?.({}, { id: n.id })}
          >
            {n.id}
          </button>
        ))}
        {children}
      </div>
    ),
    Background: () => null,
    BackgroundVariant: { Dots: 'dots', Lines: 'lines', Cross: 'cross' },
    Controls: () => null,
    MiniMap: () => null,
    Handle: () => null,
    BaseEdge: () => null,
    EdgeLabelRenderer: ({ children }: { children?: React.ReactNode }) => <>{children}</>,
    getBezierPath: () => ['M 0 0 L 10 10', 5, 5],
    getSmoothStepPath: () => ['M 0 0 L 10 10', 5, 5],
    useNodesState: <T,>(initial: T[]) => {
      const [nodes, setNodes] = ReactMod.useState<T[]>(initial);
      return [nodes, setNodes, () => {}] as const;
    },
    useEdgesState: <T,>(initial: T[]) => {
      const [edges, setEdges] = ReactMod.useState<T[]>(initial);
      return [edges, setEdges, () => {}] as const;
    },
    MarkerType: { ArrowClosed: 'arrowclosed' },
    Position: { Left: 'left', Right: 'right' },
  };
});

describe('Stage 4 — Metadata Validation & Explorer Components', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('validates all Stage 4 metadata and rejects invalid references', () => {
    const validResult = validateStage4Metadata({
      dataFlows: DATA_FLOWS,
      sequenceDiagrams: SEQUENCE_DIAGRAMS,
      messagingEndpoints: MESSAGING_ENDPOINTS,
      messagingRelationships: MESSAGING_RELATIONSHIPS,
      eventDefinitions: EVENT_DEFINITIONS,
      databaseInteractions: DATABASE_INTERACTIONS,
      executionStates: EXECUTION_STATES,
      executionTransitions: EXECUTION_TRANSITIONS,
      components: ARCHITECTURE_COMPONENTS,
      features: FEATURE_CATALOG,
    });
    expect(validResult.valid).toBe(true);
    expect(validResult.errors).toEqual([]);
    expect(validResult.counts.dataFlows).toBe(5);
    expect(validResult.counts.sequenceDiagrams).toBe(10);
    expect(validResult.counts.databaseInteractions).toBe(9);

    const brokenResult = validateStage4Metadata({
      dataFlows: [
        {
          ...DATA_FLOWS[0],
          edges: [
            {
              ...DATA_FLOWS[0].edges[0],
              toNodeId: 'non-existent-node',
            },
          ],
        },
      ],
      sequenceDiagrams: SEQUENCE_DIAGRAMS,
      messagingEndpoints: MESSAGING_ENDPOINTS,
      messagingRelationships: MESSAGING_RELATIONSHIPS,
      eventDefinitions: EVENT_DEFINITIONS,
      databaseInteractions: DATABASE_INTERACTIONS,
      executionStates: EXECUTION_STATES,
      executionTransitions: EXECUTION_TRANSITIONS,
      components: ARCHITECTURE_COMPONENTS,
      features: FEATURE_CATALOG,
    });
    expect(brokenResult.valid).toBe(false);
    expect(brokenResult.errors.some((e) => e.includes('non-existent-node'))).toBe(true);
  });

  it('11.1 DataFlowExplorer: supports flow selection, node inspection, textual equivalent, and cross-links', () => {
    const onSelectFlow = vi.fn();
    const onOpenSequence = vi.fn();
    const onOpenFeature = vi.fn();
    const onOpenArch = vi.fn();

    render(
      <DataFlowExplorer
        selectedFlowId="df-grid-execution"
        onSelectFlow={onSelectFlow}
        learningLevel="engineer"
        reducedMotion={true}
        onOpenSequence={onOpenSequence}
        onOpenFeature={onOpenFeature}
        onOpenArchitectureComponent={onOpenArch}
      />
    );

    expect(screen.getByRole('heading', { name: 'Grid Execution Data Flow' })).toBeInTheDocument();
    expect(screen.getByLabelText('Textual equivalent of data flow')).toBeInTheDocument();

    // Select worker node via keyboard-accessible button
    fireEvent.click(screen.getByRole('button', { name: 'Headless Worker (Outbound Client)' }));
    expect(screen.getAllByText('WorkerLifecycleManager.pollOnce').length).toBeGreaterThanOrEqual(1);

    // Switch flow
    fireEvent.click(screen.getByRole('tab', { name: 'Authentication & Authorization Data Flow' }));
    expect(onSelectFlow).toHaveBeenCalledWith('df-auth-rbac');

    // Cross-link to sequence
    fireEvent.click(screen.getByRole('button', { name: /Sequence: grid-execution/i }));
    expect(onOpenSequence).toHaveBeenCalledWith('seq-grid-execution');
  });

  it('11.2 SequenceDiagramExplorer: supports deterministic playback, speed, branches, reduced motion, and cleanup', () => {
    const onSelectSeq = vi.fn();
    const { unmount } = render(
      <SequenceDiagramExplorer
        selectedSequenceId="seq-worker-start-handshake"
        onSelectSequence={onSelectSeq}
        learningLevel="explore"
        reducedMotion={true}
        onOpenDataFlow={vi.fn()}
        onOpenFeature={vi.fn()}
      />
    );

    expect(screen.getByText('Step 1 of 4')).toBeInTheDocument();

    // Next & Previous
    fireEvent.click(screen.getByRole('button', { name: 'Next step' }));
    expect(screen.getByText('Step 2 of 4')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Previous step' }));
    expect(screen.getByText('Step 1 of 4')).toBeInTheDocument();

    // Speed + Play + End-of-sequence stop
    fireEvent.click(screen.getByRole('button', { name: '2x' }));
    fireEvent.click(screen.getByRole('button', { name: 'Play sequence' }));
    act(() => {
      vi.advanceTimersByTime(750);
    });
    expect(screen.getByText('Step 2 of 4')).toBeInTheDocument();

    act(() => {
      vi.advanceTimersByTime(3000);
    });
    expect(screen.getByText('Step 4 of 4')).toBeInTheDocument();
    // Play button should be back after reaching end of sequence
    expect(screen.getByRole('button', { name: 'Play sequence' })).toBeInTheDocument();

    // Restart
    fireEvent.click(screen.getByRole('button', { name: 'Restart sequence' }));
    expect(screen.getByText('Step 1 of 4')).toBeInTheDocument();

    // Branch selection jumps to branch target step
    fireEvent.click(screen.getByRole('button', { name: /timeout.*Timeout \/ Unconfirmed/i }));
    expect(screen.getByText('Step 4 of 4')).toBeInTheDocument();

    // Textual equivalent exists
    expect(screen.getByLabelText('Textual equivalent of sequence diagram')).toBeInTheDocument();

    unmount();
  });

  it('11.3 MessagingExplorer: supports search, mechanism filter, empty state, and topology node selection', () => {
    const onSelectEvent = vi.fn();
    const onOpenArch = vi.fn();

    render(
      <MessagingExplorer
        selectedEventId="evt-outbox-relay"
        onSelectEvent={onSelectEvent}
        learningLevel="engineer"
        reducedMotion={false}
        onOpenArchitectureComponent={onOpenArch}
      />
    );

    // Select topology node
    fireEvent.click(screen.getByRole('button', { name: 'queue.platform.dead-letter' }));
    expect(screen.getByLabelText('Selected topology endpoint inspector')).toHaveTextContent(
      'queue.platform.dead-letter'
    );

    // Search filter + empty state
    const searchInput = screen.getByLabelText('Search messaging events and topology');
    fireEvent.change(searchInput, { target: { value: 'nonexistent-queue-xyz' } });
    expect(screen.getByText(/No messaging events match/i)).toBeInTheDocument();

    fireEvent.change(searchInput, { target: { value: '' } });
    fireEvent.change(screen.getByLabelText('Filter by delivery mechanism'), {
      target: { value: 'redis-pubsub-stomp' },
    });
    expect(screen.getByText(/STEP_PROGRESS \/ HEARTBEAT/i)).toBeInTheDocument();
  });

  it('11.4 DatabaseFlowExplorer: supports table filtering, transaction boundaries, and sequence cross-links', () => {
    const onSelectDbFlow = vi.fn();
    const onOpenSeq = vi.fn();

    render(
      <DatabaseFlowExplorer
        selectedDbFlowId="db-grid-claim"
        onSelectDbFlow={onSelectDbFlow}
        learningLevel="engineer"
        onOpenSequence={onOpenSeq}
      />
    );

    expect(screen.getByText('PostgreSQL FOR UPDATE SKIP LOCKED')).toBeInTheDocument();
    expect(screen.getByLabelText('Textual transaction summary')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Sequence: worker-poll-claim/i }));
    expect(onOpenSeq).toHaveBeenCalledWith('seq-worker-poll-claim');

    fireEvent.change(screen.getByLabelText('Filter workflows by database table'), {
      target: { value: 'transactional_outbox' },
    });
    expect(screen.getByRole('heading', { name: /Transactional Outbox/i })).toBeInTheDocument();
  });

  it('11.5 ExecutionLifecycleExplorer: supports Local vs Grid filtering, state traversal, and terminal state guard', () => {
    const onSelectState = vi.fn();
    const onOpenSeq = vi.fn();

    const { rerender } = render(
      <ExecutionLifecycleExplorer
        selectedStateId="state-queued"
        onSelectState={onSelectState}
        learningLevel="explore"
        reducedMotion={true}
        onOpenSequence={onOpenSeq}
      />
    );

    // Traverse from QUEUED -> DISPATCHED
    const traverseButtons = screen.getAllByRole('button', { name: 'Traverse →' });
    fireEvent.click(traverseButtons[0]);
    expect(onSelectState).toHaveBeenCalledWith('state-dispatched');

    // Terminal state PASSED has no outgoing transitions
    rerender(
      <ExecutionLifecycleExplorer
        selectedStateId="state-passed"
        onSelectState={onSelectState}
        learningLevel="explore"
        reducedMotion={true}
        onOpenSequence={onOpenSeq}
      />
    );
    expect(screen.getByText(/Terminal state: no valid outgoing transitions exist/i)).toBeInTheDocument();

    // Local mode filter hides QUEUED/DISPATCHED
    fireEvent.click(screen.getByRole('button', { name: 'local Path' }));
    expect(screen.queryByRole('button', { name: 'QUEUED' })).not.toBeInTheDocument();
  });

  it('11.6 ArchitectureGuidePage: deep links directly to Stage 4 sequence diagram via URL params', async () => {
    vi.useRealTimers();
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=flows&sub=sequences&item=seq-worker-poll-claim']}>
        <Routes>
          <Route path="/admin/architecture" element={<ArchitectureGuidePage />} />
        </Routes>
      </MemoryRouter>
    );

    const heading = await screen.findByRole('heading', { name: '3. Worker Polling & Assignment Claim' });
    expect(heading).toBeInTheDocument();
  });
});
