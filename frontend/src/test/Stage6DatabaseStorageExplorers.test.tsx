import React from 'react';
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import {
  ARTIFACT_CATEGORIES,
  DATABASE_TABLES,
  ENTITY_MAPPINGS,
  FOREIGN_KEY_RELATIONSHIPS,
  MIGRATIONS,
  QUERY_DEFINITIONS,
  RABBITMQ_EXCHANGES,
  RABBITMQ_QUEUES,
  REDIS_CHANNELS,
  REDIS_INSTANCES,
  REDIS_KEY_PATTERNS,
  REPOSITORY_DEFINITIONS,
  UNIFIED_STORAGE_SYSTEMS,
  computeStage6MetadataCounts,
  validateStage6Metadata,
} from '../data/architecture-guide';
import { DatabaseStorageSection } from '../components/admin/architecture/database-storage/DatabaseStorageSection';
import { ArchitectureGuidePage } from '../pages/admin/ArchitectureGuidePage';

vi.mock('@xyflow/react', () => ({
  ReactFlow: ({
    nodes,
    edges,
    onNodeClick,
    onEdgeClick,
  }: {
    nodes: Array<{ id: string }>;
    edges: Array<{ id: string; source: string; target: string }>;
    onNodeClick?: (_e: unknown, node: { id: string }) => void;
    onEdgeClick?: (_e: unknown, edge: { id: string }) => void;
  }) => (
    <div data-testid="mock-stage6-reactflow">
      <span>Nodes: {nodes.length}</span>
      <span>Edges: {edges.length}</span>
      {nodes[0] && (
        <button type="button" onClick={() => onNodeClick?.({}, nodes[0])}>
          Select First ER Table
        </button>
      )}
      {edges[0] && (
        <button type="button" onClick={() => onEdgeClick?.({}, edges[0])}>
          Select First ER Edge
        </button>
      )}
    </div>
  ),
  Background: () => null,
  Controls: () => null,
  MarkerType: { ArrowClosed: 'arrowclosed' },
}));

describe('Stage 6 — Database & Storage Explorer Metadata & UI', () => {
  it('validates complete Stage 6 metadata with zero errors and accurate dynamic counts', () => {
    const res = validateStage6Metadata({
      tables: DATABASE_TABLES,
      foreignKeys: FOREIGN_KEY_RELATIONSHIPS,
      entities: ENTITY_MAPPINGS,
      repositories: REPOSITORY_DEFINITIONS,
      queries: QUERY_DEFINITIONS,
      migrations: MIGRATIONS,
      redisInstances: REDIS_INSTANCES,
      redisKeyPatterns: REDIS_KEY_PATTERNS,
      redisChannels: REDIS_CHANNELS,
      rabbitMqExchanges: RABBITMQ_EXCHANGES,
      rabbitMqQueues: RABBITMQ_QUEUES,
      artifactCategories: ARTIFACT_CATEGORIES,
      storageSystems: UNIFIED_STORAGE_SYSTEMS,
    });

    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
    expect(res.counts.tables).toBe(40);
    expect(res.counts.columns).toBe(601);
    expect(res.counts.foreignKeys).toBe(75);
    expect(res.counts.indexes).toBe(48);
    expect(res.counts.entities).toBe(40);
    expect(res.counts.redisInstances).toBe(2);
    expect(res.counts.redisKeyPatterns).toBe(8);
    expect(res.counts.rabbitMqExchanges).toBe(7);
    expect(res.counts.rabbitMqQueues).toBe(7);
    expect(res.counts.artifactCategories).toBe(6);

    const counts = computeStage6MetadataCounts({
      tables: DATABASE_TABLES,
      foreignKeys: FOREIGN_KEY_RELATIONSHIPS,
      entities: ENTITY_MAPPINGS,
      repositories: REPOSITORY_DEFINITIONS,
      queries: QUERY_DEFINITIONS,
      migrations: MIGRATIONS,
      redisInstances: REDIS_INSTANCES,
      redisKeyPatterns: REDIS_KEY_PATTERNS,
      redisChannels: REDIS_CHANNELS,
      rabbitMqExchanges: RABBITMQ_EXCHANGES,
      rabbitMqQueues: RABBITMQ_QUEUES,
      artifactCategories: ARTIFACT_CATEGORIES,
      storageSystems: UNIFIED_STORAGE_SYSTEMS,
    });
    expect(counts.uniqueSourceRefs).toBeGreaterThanOrEqual(100);
  });

  it('renders Database Overview and supports navigating across all 9 Stage 6 sub-tabs', () => {
    const onNavigate = vi.fn();
    const onOpenStage4 = vi.fn();

    const { rerender } = render(
      <DatabaseStorageSection
        activeSubSection="overview"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );

    expect(screen.getByTestId('stage6-overview-explorer')).toBeInTheDocument();
    expect(screen.getByText(/Deterministic 7-Tier Lock Acquisition Order/i)).toBeInTheDocument();

    // Schema Explorer
    rerender(
      <DatabaseStorageSection
        activeSubSection="schema"
        selectedItemId="executions"
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-schema-explorer')).toBeInTheDocument();
    const searchInput = screen.getByLabelText('Search schema tables and columns');
    fireEvent.change(searchInput, { target: { value: 'transactional_outbox' } });
    expect(screen.getByText('Showing 1 of 40 tables')).toBeInTheDocument();

    // ER Explorer
    rerender(
      <DatabaseStorageSection
        activeSubSection="er-diagram"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-er-explorer')).toBeInTheDocument();
    fireEvent.click(screen.getByText('Select First ER Edge'));
    expect(screen.getByText(/Cardinality:/i)).toBeInTheDocument();

    // Flyway Migrations
    rerender(
      <DatabaseStorageSection
        activeSubSection="migrations"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-migration-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/V1__init_openautomate_platform\.sql/i).length).toBeGreaterThan(0);

    // Entities & Queries
    rerender(
      <DatabaseStorageSection
        activeSubSection="entities-repos"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-entities-repos-explorer')).toBeInTheDocument();
    fireEvent.click(screen.getByText(/Critical Queries & Locks/i));
    expect(screen.getAllByText(/FOR UPDATE SKIP LOCKED/i).length).toBeGreaterThan(0);

    // Redis (6379 / 6380)
    rerender(
      <DatabaseStorageSection
        activeSubSection="redis"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-redis-explorer')).toBeInTheDocument();
    expect(screen.getByText('Port 6379')).toBeInTheDocument();
    expect(screen.getByText('Port 6380')).toBeInTheDocument();
    expect(screen.getAllByText(/openautomate:pubsub:execution:\*/i).length).toBeGreaterThan(0);

    // RabbitMQ Quorum
    rerender(
      <DatabaseStorageSection
        activeSubSection="rabbitmq"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-rabbitmq-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/queue\.platform\.dead-letter/i).length).toBeGreaterThan(0);

    // Artifact Storage
    rerender(
      <DatabaseStorageSection
        activeSubSection="artifacts"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-artifact-explorer')).toBeInTheDocument();
    expect(screen.getAllByText(/ArtifactStorageReconciliationTask/i).length).toBeGreaterThan(0);

    // Unified Storage Map
    rerender(
      <DatabaseStorageSection
        activeSubSection="unified-map"
        selectedItemId={null}
        onNavigateSubSection={onNavigate}
        onOpenStage4={onOpenStage4}
      />
    );
    expect(screen.getByTestId('stage6-unified-map')).toBeInTheDocument();
    expect(screen.getByText('Unified Storage Architecture Map')).toBeInTheDocument();
  });

  it('deep-links to ?tab=storage&sub=schema via ArchitectureGuidePage', async () => {
    render(
      <MemoryRouter initialEntries={['/admin/architecture?tab=storage&sub=schema&item=executions']}>
        <ArchitectureGuidePage />
      </MemoryRouter>
    );

    await waitFor(() => {
      expect(screen.getByTestId('database-storage-section')).toBeInTheDocument();
      expect(screen.getByTestId('stage6-schema-explorer')).toBeInTheDocument();
    });
  });
});
