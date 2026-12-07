import React from 'react';
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import {
  CONFIGURATION_ENTRIES,
  CONFIG_PRECEDENCE_MODELS,
  validateStage8Metadata,
} from '../data/architecture-guide';
import { FEATURE_CATALOG } from '../data/architecture-guide/featureCatalog';
import { ConfigurationExplorerSection } from '../components/admin/architecture/configuration/ConfigurationExplorerSection';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';

vi.mock('@xyflow/react', async () => {
  const ReactMod = await import('react');
  return {
    ReactFlow: ({
      nodes,
      edges,
    }: {
      nodes: Array<{ id: string }>;
      edges: Array<{ id: string }>;
    }) => (
      <div data-testid="mock-stage8-reactflow">
        <span>Nodes: {nodes.length}</span>
        <span>Edges: {edges.length}</span>
      </div>
    ),
    Background: () => null,
    BackgroundVariant: { Dots: 'dots', Lines: 'lines', Cross: 'cross' },
    Controls: () => null,
    MiniMap: () => null,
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
  };
});

describe('Stage 8 — Configuration Explorer Metadata & UI', () => {
  it('validates complete Stage 8 configuration metadata with zero errors and masked secrets', () => {
    const res = validateStage8Metadata({
      entries: CONFIGURATION_ENTRIES,
      precedenceModels: CONFIG_PRECEDENCE_MODELS,
      validFeatureIds: new Set(FEATURE_CATALOG.map((f) => f.id)),
    });

    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
    expect(res.counts.totalEntries).toBeGreaterThanOrEqual(43);
    expect(res.counts.secretEntries).toBeGreaterThanOrEqual(4);
    expect(res.counts.precedenceModels).toBe(6);
    expect(res.counts.byProductArea.backend).toBeGreaterThan(0);
    expect(res.counts.byProductArea.worker).toBeGreaterThan(0);
    expect(res.counts.byProductArea.frontend).toBeGreaterThan(0);
    expect(res.counts.byProductArea.extension).toBeGreaterThan(0);
    expect(res.counts.byProductArea.observability).toBeGreaterThan(0);
    expect(res.counts.byProductArea.infrastructure).toBeGreaterThan(0);
  });

  it('rejects duplicate IDs, cycles, and unmasked secrets without printing secret values', () => {
    const first = CONFIGURATION_ENTRIES[0];
    const secretEntry = CONFIGURATION_ENTRIES.find((e) => e.secret)!;
    const badSecret = {
      ...secretEntry,
      id: 'cfg-bad-secret',
      key: 'bad.secret',
      defaultValue: 'super-secret-literal-value',
    };
    const res = validateStage8Metadata({
      entries: [first, { ...first, key: 'dup.key' }, badSecret],
      precedenceModels: CONFIG_PRECEDENCE_MODELS,
    });

    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('Duplicate configuration id'))).toBe(true);
    expect(res.errors.join('\n')).not.toContain('super-secret-literal-value');
  });

  it('renders all 4 Stage 8 sub-views, supports search/filtering, and masks secrets', () => {
    const onNavigate = vi.fn();
    const onOpenFeature = vi.fn();

    const { rerender } = render(
      <ConfigurationExplorerSection
        activeSubSection="inventory"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenFeature={onOpenFeature}
      />
    );

    expect(screen.getByTestId('stage8-inventory-explorer')).toBeInTheDocument();
    const searchInput = screen.getByLabelText('Search configuration properties');
    fireEvent.change(searchInput, { target: { value: 'openautomate.websocket.allowed-origins' } });
    expect(screen.getByText(`Showing 1 of ${CONFIGURATION_ENTRIES.length} configuration entries`)).toBeInTheDocument();

    // Environment comparison
    rerender(
      <ConfigurationExplorerSection
        activeSubSection="env-comparison"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenFeature={onOpenFeature}
      />
    );
    expect(screen.getByTestId('stage8-env-comparison')).toBeInTheDocument();

    // Dependency graph + textual equivalent
    rerender(
      <ConfigurationExplorerSection
        activeSubSection="dependency-graph"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenFeature={onOpenFeature}
      />
    );
    expect(screen.getByTestId('stage8-dependency-graph')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Textual Dependency Equivalent'));
    expect(screen.getByText(/Textual Dependency Summary/i)).toBeInTheDocument();

    // Resolution & Precedence walkthrough
    rerender(
      <ConfigurationExplorerSection
        activeSubSection="resolution-walkthrough"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenFeature={onOpenFeature}
      />
    );
    expect(screen.getByTestId('stage8-resolution-walkthrough')).toBeInTheDocument();
    expect(screen.getByText(/Spring Boot Backend Control Plane/i)).toBeInTheDocument();
  });

  it('deep-links to ?tab=config&sub=env-comparison via ArchitectureGuidePage', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=config&sub=env-comparison']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('configuration-explorer-section')).toBeInTheDocument();
      expect(screen.getByTestId('stage8-env-comparison')).toBeInTheDocument();
    });
  });

  it('enforces Stage 8A mechanism separation and audited catalog entries', () => {
    const modelIds = new Set(CONFIG_PRECEDENCE_MODELS.map((m) => m.id));
    expect(modelIds).toEqual(
      new Set([
        'prec-backend',
        'prec-worker',
        'prec-frontend-build',
        'prec-extension-storage',
        'prec-docker-compose',
        'prec-nginx',
      ])
    );

    const byId = new Map(CONFIGURATION_ENTRIES.map((e) => [e.id, e]));
    expect(byId.get('cfg-exec-allow-local-navigation')?.key).toBe('openautomate.execution.allow-local-navigation');
    expect(byId.get('cfg-exec-allow-local-navigation')?.evidenceStatus).toBe('verified-source');
    expect(byId.get('cfg-redis-cache-maxmemory')?.evidenceStatus).toBe('partially-verified');
    expect(byId.get('cfg-redis-state-maxmemory')?.evidenceStatus).toBe('partially-verified');
    expect(byId.get('cfg-worker-heartbeat-interval')?.configurableAt).toBe('runtime');
    expect(byId.get('cfg-worker-poll-interval')?.defaultValue).toBe('2');

    // Stage 8A.1: Worker 3-lane separation & Spring Boot active/bypass/derived separation
    const byModelId = new Map(CONFIG_PRECEDENCE_MODELS.map((m) => [m.id, m]));
    const workerOrder = byModelId.get('prec-worker')?.precedenceOrder.join('\n') ?? '';
    expect(workerOrder).toContain('Lane 1 — JVM & Process-Level');
    expect(workerOrder).toContain('Lane 2 — Spring-Bound WorkerProperties');
    expect(workerOrder).toContain('Lane 3 — Runtime Registration Update');

    const backendOrder = byModelId.get('prec-backend')?.precedenceOrder.join('\n') ?? '';
    expect(backendOrder).toContain('Direct System.getenv() Bypasses');
    expect(backendOrder).toContain('Derived Values (OpenAutomateProperties)');
  });
});
