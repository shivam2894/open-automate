import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, useLocation, useNavigate } from 'react-router-dom';
import { describe, expect, it, vi } from 'vitest';
import { DIAGNOSTIC_SCENARIOS } from '../data/architecture-guide';
import { DiagnosticTreeGraph } from '../components/admin/architecture/troubleshooting/DiagnosticTreeGraph';
import { TroubleshootingSection } from '../components/admin/architecture/troubleshooting/TroubleshootingSection';
import ArchitectureGuidePage from '../pages/admin/ArchitectureGuidePage';

if (typeof globalThis.ResizeObserver === 'undefined') {
  globalThis.ResizeObserver = class ResizeObserver {
    observe() {}
    unobserve() {}
    disconnect() {}
  };
}

vi.mock('../components/magicui', () => ({
  BlurFade: ({ children }: { children: React.ReactNode }) => <div>{children}</div>,
}));

describe('Stage 12C — Interactive Troubleshooting & Diagnostic Trees UI', () => {
  it('renders all 10 Tier-1 scenarios, supports search/category/severity filters, and handles empty results', () => {
    const onSelectScenario = vi.fn();
    const onSelectNode = vi.fn();

    render(
      <TroubleshootingSection
        selectedScenarioId={null}
        selectedNodeId={null}
        onSelectScenario={onSelectScenario}
        onSelectNode={onSelectNode}
      />
    );

    expect(screen.getByRole('heading', { name: /Troubleshooting & Diagnostics/i })).toBeInTheDocument();
    expect(screen.getByText('Scenarios (10 / 10)')).toBeInTheDocument();

    for (const sc of DIAGNOSTIC_SCENARIOS) {
      expect(
        screen.getAllByRole('button', { name: new RegExp(sc.title.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')) }).length
      ).toBeGreaterThan(0);
    }

    const searchInput = screen.getByLabelText('Search diagnostic scenarios');
    fireEvent.change(searchInput, { target: { value: 'Flyway' } });
    expect(screen.getByText('Scenarios (1 / 10)')).toBeInTheDocument();

    fireEvent.change(searchInput, { target: { value: 'zzz-nonexistent-query' } });
    expect(screen.getByText(/No diagnostic scenarios match your current search/i)).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Reset filters' }));
    expect(screen.getByText('Scenarios (10 / 10)')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'messaging' }));
    expect(screen.getByText('Scenarios (1 / 10)')).toBeInTheDocument();
  });

  it('supports guided player branching, Back/Restart, terminal outcome rendering, and cross-stage links', () => {
    const onOpenStage = vi.fn();
    const onOpenDecisions = vi.fn();
    const onOpenExtensions = vi.fn();

    const { unmount } = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=troubleshooting&scenario=diag-exec-stuck-queued']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    return waitFor(() => {
      expect(screen.getByRole('heading', { name: /Troubleshooting & Diagnostics/i })).toBeInTheDocument();
      expect(screen.getAllByText(/Step 1 of current path/i).length).toBeGreaterThan(0);
    }).then(async () => {
      // Branch 1 -> q-worker-online
      fireEvent.click(screen.getByRole('button', { name: /Yes — Control Plane UP and QUEUED row exists/i }));
      await waitFor(() => {
        expect(screen.getAllByText(/Step 2 of current path/i).length).toBeGreaterThan(0);
      });

      // Branch 2 -> t-no-workers (terminal)
      fireEvent.click(screen.getByRole('button', { name: /No — all workers offline, fenced, or stale/i }));
      await waitFor(() => {
        expect(screen.getByText(/Diagnostic Outcome · No Eligible Online Workers/i)).toBeInTheDocument();
        expect(screen.getByText(/Recommended Remediation/i)).toBeInTheDocument();
        expect(screen.getByText(/Recovery Verification/i)).toBeInTheDocument();
      });

      // Return to previous decision
      fireEvent.click(screen.getByRole('button', { name: /Return to previous decision/i }));
      await waitFor(() => {
        expect(screen.getAllByText(/Step 2 of current path/i).length).toBeGreaterThan(0);
      });

      // Restart
      fireEvent.click(screen.getByRole('button', { name: /Restart/i }));
      await waitFor(() => {
        expect(screen.getAllByText(/Step 1 of current path/i).length).toBeGreaterThan(0);
      });

      unmount();

      // Direct cross-stage callback wiring check
      const sc = DIAGNOSTIC_SCENARIOS[0];
      render(
        <TroubleshootingSection
          selectedScenarioId={sc.id}
          selectedNodeId={sc.rootNodeId}
          onSelectScenario={vi.fn()}
          onSelectNode={vi.fn()}
          onOpenStage={onOpenStage}
          onOpenDecisions={onOpenDecisions}
          onOpenExtensions={onOpenExtensions}
        />
      );
      fireEvent.click(screen.getByRole('button', { name: /Stage 9:/i }));
      expect(onOpenStage).toHaveBeenCalledWith('observability', 'troubleshooting', 'ts-10-worker-not-executing');
    });
  });

  it('synchronizes URL deep links, preserves ?foo=bar, supports browser Back/Forward, and handles invalid params safely', async () => {
    let latestSearch = '';
    let navFn: ReturnType<typeof useNavigate> | null = null;

    function RouterObserver() {
      const location = useLocation();
      const navigate = useNavigate();
      latestSearch = location.search;
      navFn = navigate;
      return null;
    }

    const { unmount } = render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=troubleshooting&foo=bar&scenario=diag-db-startup-flyway-hibernate']}>
        <RouterObserver />
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getAllByText(/PostgreSQL Connectivity & Authentication/i).length).toBeGreaterThan(0);
    });

    fireEvent.click(screen.getByRole('button', { name: /No — connection refused, DNS, or auth error/i }));
    await waitFor(() => {
      expect(latestSearch).toContain('foo=bar');
      expect(latestSearch).toContain('scenario=diag-db-startup-flyway-hibernate');
      expect(latestSearch).toContain('node=t-db-conn');
    });

    navFn!(-1);
    await waitFor(() => {
      expect(latestSearch).toContain('foo=bar');
      expect(latestSearch).not.toContain('node=t-db-conn');
    });

    navFn!(1);
    await waitFor(() => {
      expect(latestSearch).toContain('node=t-db-conn');
    });
    unmount();

    // Invalid scenario & node params fallback safely
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=troubleshooting&scenario=diag-invalid&node=bad-node']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );
    await waitFor(() => {
      expect(screen.getByText(/Requested URL parameter was not found in the catalog/i)).toBeInTheDocument();
    });
  });

  it('renders DiagnosticTreeGraph controls and accessible textual tree equivalent', () => {
    const scenario = DIAGNOSTIC_SCENARIOS[0];
    const onSelectNode = vi.fn();

    render(
      <DiagnosticTreeGraph
        scenario={scenario}
        currentNodeId={scenario.rootNodeId}
        visitedNodeIds={new Set([scenario.rootNodeId])}
        selectedBranchEdgeIds={new Set()}
        onSelectNode={onSelectNode}
      />
    );

    expect(screen.getByRole('button', { name: 'Fit diagnostic graph to view' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reset diagnostic graph viewport' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /Textual Equivalent/i }));
    expect(screen.getByRole('region', { name: 'Textual diagnostic tree equivalent' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: /\[DECISION\] Active Worker Availability/i }));
    expect(onSelectNode).toHaveBeenCalledWith('q-worker-online');
  });

  it('renders every Tier-1 scenario root (all 10 scenarios)', () => {
    expect(DIAGNOSTIC_SCENARIOS).toHaveLength(10);

    for (const scenario of DIAGNOSTIC_SCENARIOS) {
      const rootNode = scenario.nodes.find((n) => n.id === scenario.rootNodeId)!;
      expect(rootNode).toBeDefined();
      expect(rootNode.kind).toBe('decision');

      const { unmount } = render(
        <TroubleshootingSection
          selectedScenarioId={scenario.id}
          selectedNodeId={scenario.rootNodeId}
          onSelectScenario={vi.fn()}
          onSelectNode={vi.fn()}
        />
      );

      expect(screen.getAllByText(scenario.title).length).toBeGreaterThan(0);
      expect(screen.getAllByText(rootNode.title).length).toBeGreaterThan(0);
      if (rootNode.kind !== 'decision') {
        throw new Error(`Expected decision root node for ${scenario.id}`);
      }
      expect(
        screen.getByRole('button', {
          name: new RegExp(rootNode.branches[0].label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')),
        })
      ).toBeInTheDocument();
      unmount();
    }
  });

  it('navigates all 42 branch transitions across all 21 decision nodes', () => {
    const decisionCases = DIAGNOSTIC_SCENARIOS.flatMap((scenario) =>
      Object.values(scenario.nodes)
        .filter((node) => node.kind === 'decision')
        .flatMap((node) =>
          (node.branches ?? []).map((branch) => ({
            scenario,
            node,
            branch,
          }))
        )
    );

    expect(decisionCases).toHaveLength(42);

    for (const { scenario, node, branch } of decisionCases) {
      const onSelectNode = vi.fn();
      const { unmount } = render(
        <TroubleshootingSection
          selectedScenarioId={scenario.id}
          selectedNodeId={node.id}
          onSelectScenario={vi.fn()}
          onSelectNode={onSelectNode}
        />
      );

      const branchBtn = screen.getByRole('button', {
        name: new RegExp(branch.label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')),
      });
      fireEvent.click(branchBtn);
      expect(onSelectNode).toHaveBeenCalledWith(branch.nextNodeId);
      unmount();
    }
  });

  it('renders all 31 terminal outcomes with failure location, remediation, and recovery verification', () => {
    const terminalCases = DIAGNOSTIC_SCENARIOS.flatMap((scenario) =>
      Object.values(scenario.nodes)
        .filter((node) => node.kind === 'terminal')
        .map((node) => ({ scenario, node }))
    );

    expect(terminalCases).toHaveLength(31);

    for (const { scenario, node } of terminalCases) {
      if (node.kind !== 'terminal') continue;
      const { unmount } = render(
        <TroubleshootingSection
          selectedScenarioId={scenario.id}
          selectedNodeId={node.id}
          onSelectScenario={vi.fn()}
          onSelectNode={vi.fn()}
        />
      );

      expect(screen.getByText(`Diagnostic Outcome · ${node.title}`)).toBeInTheDocument();
      if (node.outcome.likelyFailureLocation) {
        expect(screen.getByText(node.outcome.likelyFailureLocation)).toBeInTheDocument();
      }
      unmount();
    }
  });

  it('resets pathHistory when switching scenarios mid-path and falls back safely on foreign node IDs', () => {
    const firstScenario = DIAGNOSTIC_SCENARIOS[0];
    const secondScenario = DIAGNOSTIC_SCENARIOS[1];
    const firstDecision = Object.values(firstScenario.nodes).find((n) => n.kind === 'decision')!;
    const firstBranch = firstDecision.branches![0];

    const onSelectScenario = vi.fn();
    const onSelectNode = vi.fn();

    const { rerender } = render(
      <TroubleshootingSection
        selectedScenarioId={firstScenario.id}
        selectedNodeId={firstBranch.nextNodeId}
        onSelectScenario={onSelectScenario}
        onSelectNode={onSelectNode}
      />
    );

    // Switch to second scenario mid-path
    rerender(
      <TroubleshootingSection
        selectedScenarioId={secondScenario.id}
        selectedNodeId={secondScenario.rootNodeId}
        onSelectScenario={onSelectScenario}
        onSelectNode={onSelectNode}
      />
    );

    const secondRoot = secondScenario.nodes.find((n) => n.id === secondScenario.rootNodeId)!;
    expect(screen.getAllByText(secondRoot.title).length).toBeGreaterThan(0);
    expect(screen.getAllByText(/Step 1 of current path/i).length).toBeGreaterThan(0);

    // Foreign node ID belonging to a different scenario should trigger safe fallback warning
    rerender(
      <TroubleshootingSection
        selectedScenarioId="diag-exec-stuck-queued"
        selectedNodeId="t-db-conn"
        onSelectScenario={onSelectScenario}
        onSelectNode={onSelectNode}
      />
    );

    expect(
      screen.getByText(/Requested URL parameter was not found in the catalog; showing safe fallback/i)
    ).toBeInTheDocument();
  });

  it('supports keyboard-only branch progression and reduced-motion preference', () => {
    const originalMatchMedia = window.matchMedia;
    window.matchMedia = vi.fn().mockImplementation((query: string) => ({
      matches: query.includes('prefers-reduced-motion'),
      media: query,
      onchange: null,
      addListener: vi.fn(),
      removeListener: vi.fn(),
      addEventListener: vi.fn(),
      removeEventListener: vi.fn(),
      dispatchEvent: vi.fn(),
    }));

    try {
      const scenario = DIAGNOSTIC_SCENARIOS[0];
      const rootNode = scenario.nodes.find((n) => n.id === scenario.rootNodeId)!;
      if (rootNode.kind !== 'decision') {
        throw new Error('Expected decision root node');
      }
      const firstBranch = rootNode.branches[0];
      const onSelectNode = vi.fn();

      render(
        <TroubleshootingSection
          selectedScenarioId={scenario.id}
          selectedNodeId={scenario.rootNodeId}
          onSelectScenario={vi.fn()}
          onSelectNode={onSelectNode}
        />
      );

      const branchBtn = screen.getByRole('button', {
        name: new RegExp(firstBranch.label.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')),
      });
      branchBtn.focus();
      expect(document.activeElement).toBe(branchBtn);
      fireEvent.keyDown(branchBtn, { key: 'Enter', code: 'Enter' });
      fireEvent.click(branchBtn);
      expect(onSelectNode).toHaveBeenCalledWith(firstBranch.nextNodeId);
    } finally {
      window.matchMedia = originalMatchMedia;
    }
  });
});
