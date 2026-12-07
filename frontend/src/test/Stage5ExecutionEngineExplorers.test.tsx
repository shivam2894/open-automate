import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest';
import { render, screen, fireEvent, act } from '@testing-library/react';
import React from 'react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import {
  BROWSER_ACTIONS,
  BROWSER_LIFECYCLE_EVENTS,
  CONTROL_FLOW_FEATURES,
  ENGINE_COMPONENTS,
  ENGINE_DEPENDENCIES,
  EXECUTION_ERROR_CATEGORIES,
  LOCATOR_STRATEGIES,
  RETRY_POLICIES,
  SIMULATOR_SCENARIOS,
  STEP_PIPELINE_STAGES,
  validateStage5Metadata,
} from '../data/architecture-guide';
import { ExecutionEngineArchitectureExplorer } from '../components/admin/architecture/execution-engine/ExecutionEngineArchitectureExplorer';
import { StepExecutionPipelineExplorer } from '../components/admin/architecture/execution-engine/StepExecutionPipelineExplorer';
import { BrowserLifecycleExplorer } from '../components/admin/architecture/execution-engine/BrowserLifecycleExplorer';
import { LocatorActionExplorer } from '../components/admin/architecture/execution-engine/LocatorActionExplorer';
import { ControlFlowExplorer } from '../components/admin/architecture/execution-engine/ControlFlowExplorer';
import { ExecutionErrorExplorer } from '../components/admin/architecture/execution-engine/ExecutionErrorExplorer';
import { ExecutionSimulatorWorkbench } from '../components/admin/architecture/execution-engine/ExecutionSimulatorWorkbench';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';

vi.mock('@xyflow/react', async () => {
  const ReactMod = await import('react');
  return {
    ReactFlow: ({
      nodes,
      onNodeClick,
      children,
    }: {
      nodes: Array<{ id: string }>;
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

describe('Stage 5 — Execution Engine Deep Dive & Simulators', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  it('validates all Stage 5 metadata and rejects dangling dependencies', () => {
    const valid = validateStage5Metadata({
      engineComponents: ENGINE_COMPONENTS,
      engineDependencies: ENGINE_DEPENDENCIES,
      pipelineStages: STEP_PIPELINE_STAGES,
      browserLifecycleEvents: BROWSER_LIFECYCLE_EVENTS,
      locatorStrategies: LOCATOR_STRATEGIES,
      browserActions: BROWSER_ACTIONS,
      controlFlowFeatures: CONTROL_FLOW_FEATURES,
      errorCategories: EXECUTION_ERROR_CATEGORIES,
      retryPolicies: RETRY_POLICIES,
      simulatorScenarios: SIMULATOR_SCENARIOS,
    });
    expect(valid.valid).toBe(true);
    expect(valid.counts.browserActions).toBe(71);
    expect(valid.counts.locatorStrategies).toBe(8);
    expect(valid.counts.simulatorScenarios).toBe(10);

    const broken = validateStage5Metadata({
      engineComponents: ENGINE_COMPONENTS,
      engineDependencies: [
        ...ENGINE_DEPENDENCIES,
        {
          id: 'bad-dep',
          fromComponentId: 'eng-flow-engine',
          toComponentId: 'missing-comp',
          label: 'bad',
          kind: 'invokes',
        },
      ],
      pipelineStages: STEP_PIPELINE_STAGES,
      browserLifecycleEvents: BROWSER_LIFECYCLE_EVENTS,
      locatorStrategies: LOCATOR_STRATEGIES,
      browserActions: BROWSER_ACTIONS,
      controlFlowFeatures: CONTROL_FLOW_FEATURES,
      errorCategories: EXECUTION_ERROR_CATEGORIES,
      retryPolicies: RETRY_POLICIES,
      simulatorScenarios: SIMULATOR_SCENARIOS,
    });
    expect(broken.valid).toBe(false);
    expect(broken.errors.some((e) => e.includes('missing-comp'))).toBe(true);
  });

  it('11.1 Engine Architecture Explorer: renders components, Local/Grid table, textual equivalent, and Stage 4 link', () => {
    const onSelect = vi.fn();
    const onOpenStage4 = vi.fn();

    render(
      <ExecutionEngineArchitectureExplorer
        selectedComponentId="eng-flow-engine"
        onSelectComponent={onSelect}
        learningLevel="engineer"
        reducedMotion={true}
        onOpenStage4={onOpenStage4}
      />
    );

    expect(screen.getByText(/Local vs. Grid Execution Caller Comparison/i)).toBeInTheDocument();
    expect(screen.getByLabelText('Textual engine architecture equivalent')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'RemoteExecutionRunner (Grid Caller)' }));
    expect(onSelect).toHaveBeenCalledWith('eng-grid-caller');

    fireEvent.click(screen.getByRole('button', { name: /Stage 4 Flow/i }));
    expect(onOpenStage4).toHaveBeenCalledWith('data-flows', 'df-local-execution');
  });

  it('11.2 Step Pipeline Explorer: supports 7-stage navigation, sample I/O, and restart', () => {
    render(<StepExecutionPipelineExplorer learningLevel="engineer" />);
    expect(screen.getAllByText('Stage 1 of 7').length).toBeGreaterThanOrEqual(1);

    fireEvent.click(screen.getByRole('button', { name: 'Next pipeline stage' }));
    expect(screen.getAllByText('Stage 2 of 7').length).toBeGreaterThanOrEqual(1);
    expect(screen.getByRole('heading', { name: /Variable Interpolation/i })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Restart pipeline walkthrough' }));
    expect(screen.getAllByText('Stage 1 of 7').length).toBeGreaterThanOrEqual(1);
  });

  it('11.3 Browser Lifecycle Explorer: displays ownership, cleanup, failure path, and textual equivalent', () => {
    render(<BrowserLifecycleExplorer learningLevel="engineer" />);
    expect(screen.getByLabelText('Textual browser lifecycle equivalent')).toBeInTheDocument();

    fireEvent.click(screen.getByText('Trace Export, Context Closure & Video Finalization'));
    expect(screen.getByText(/ARTIFACT_FINALIZATION_FAILURE/i)).toBeInTheDocument();
  });

  it('11.4 Locator & Action Explorer: filters 71 actions, selects locator strategy, and switches walkthrough', () => {
    render(<LocatorActionExplorer learningLevel="engineer" />);
    expect(screen.getByText(/71 Verified ActionTypes/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('tab', { name: 'ROLE' }));
    expect(screen.getByText(/ARIA Role/i)).toBeInTheDocument();

    fireEvent.change(screen.getByLabelText('Filter actions by category'), {
      target: { value: 'Assertions' },
    });
    expect(screen.getByRole('button', { name: /VERIFY_TEXT/i })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'WAIT_FOR_ELEMENT_VISIBLE' }));
    expect(screen.getByText(/WaitActionHandler -> locator\.waitFor/i)).toBeInTheDocument();
  });

  it('11.5 Control Flow & Loop Simulators: toggles conditional variable and advances loop iterations deterministically', () => {
    render(<ControlFlowExplorer learningLevel="explore" />);

    // Conditional Simulator: toggle loginSuccessful to false
    fireEvent.click(screen.getByRole('button', { name: /true \(toggle\)/i }));
    expect(screen.getByText(/FALSE Branch: Capture Login Error/i)).toBeInTheDocument();

    // Loop Simulator: advance to iteration 1
    fireEvent.click(screen.getByRole('button', { name: /Next Iteration/i }));
    expect(screen.getByText('Iteration 2 of 3')).toBeInTheDocument();
    expect(screen.getByText(/item = "Item B" \| index = "1"/i)).toBeInTheDocument();
  });

  it('11.6 Error & Result Explorer: distinguishes retry layers, decision tree, and Stage 4 cross-links', () => {
    const onOpenStage4 = vi.fn();
    render(<ExecutionErrorExplorer learningLevel="engineer" onOpenStage4={onOpenStage4} />);

    fireEvent.click(screen.getByRole('button', { name: 'Fatal (Cancel/Fence/Crash)' }));
    expect(screen.getByText(/bypasses RetryNode and TryCatchNode/i)).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Open Stage 4 DB Step Result Persistence/i }));
    expect(onOpenStage4).toHaveBeenCalledWith('database', 'db-step-results');
  });

  it('11.7 Simulator Workbench: plays deterministically without calling fetch or real execution APIs', () => {
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    render(
      <ExecutionSimulatorWorkbench
        selectedScenarioId="sim-2-click-fill"
        onSelectScenario={vi.fn()}
        reducedMotion={true}
      />
    );

    expect(screen.getByText('Step 1 of 3')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: '2x' }));
    fireEvent.click(screen.getByRole('button', { name: 'Start simulation' }));

    act(() => {
      vi.advanceTimersByTime(700);
    });
    expect(screen.getByText('Step 2 of 3')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Restart simulation' }));
    expect(screen.getByText('Step 1 of 3')).toBeInTheDocument();
    expect(fetchSpy).not.toHaveBeenCalled();
  });

  it('11.8 ArchitectureGuidePage: deep links directly to Stage 5 Locators & Actions', async () => {
    vi.useRealTimers();
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=engine&sub=locators-actions']}>
        <Routes>
          <Route path="/admin/architecture" element={<ArchitectureGuidePage />} />
        </Routes>
      </MemoryRouter>
    );

    const heading = await screen.findByText(/Locator Resolution Strategies \(8 Verified Strategies\)/i);
    expect(heading).toBeInTheDocument();
  });
});
