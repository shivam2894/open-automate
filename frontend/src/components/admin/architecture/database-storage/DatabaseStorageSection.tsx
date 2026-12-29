import React, { useMemo, useState } from 'react';
import {
  Code2,
  Database,
  FileCode2,
  FolderArchive,
  GitFork,
  Layers,
  Lock,
  MailCheck,
  Table2,
  Zap,
} from 'lucide-react';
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
  type LearningLevel,
  type Stage4SubSectionId,
  type Stage6SubSectionId,
} from '../../../../data/architecture-guide';
import { ArtifactStorageExplorer } from './ArtifactStorageExplorer';
import { DatabaseLocksExplorer } from './DatabaseLocksExplorer';
import { DatabaseOverviewExplorer } from './DatabaseOverviewExplorer';
import { EntityRelationshipExplorer } from './EntityRelationshipExplorer';
import { EntityRepositoryExplorer } from './EntityRepositoryExplorer';
import { GuideSubNav } from '../shared/GuideSubNav';
import { MigrationExplorer } from './MigrationExplorer';
import { RabbitMqStorageExplorer } from './RabbitMqStorageExplorer';
import { RedisStorageExplorer } from './RedisStorageExplorer';
import { SchemaExplorer } from './SchemaExplorer';
import { UnifiedStorageArchitectureMap } from './UnifiedStorageArchitectureMap';

interface DatabaseStorageSectionProps {
  activeSubSection: Stage6SubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage6SubSectionId, itemId?: string | null) => void;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage6SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'overview', label: 'DB Overview', Icon: Database },
  { id: 'schema', label: 'Schema (40 Tables)', Icon: Table2 },
  { id: 'er-diagram', label: 'ER Explorer', Icon: GitFork },
  { id: 'migrations', label: 'Flyway Migrations', Icon: FileCode2 },
  { id: 'entities-repos', label: 'Entities & Queries', Icon: Code2 },
  { id: 'locks', label: 'Locks & Concurrency', Icon: Lock },
  { id: 'redis', label: 'Redis (6379 / 6380)', Icon: Zap },
  { id: 'rabbitmq', label: 'RabbitMQ Quorum', Icon: MailCheck },
  { id: 'artifacts', label: 'Artifact Storage', Icon: FolderArchive },
  { id: 'unified-map', label: 'Unified Storage Map', Icon: Layers },
];

export const DatabaseStorageSection: React.FC<DatabaseStorageSectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenStage4,
}) => {
  const [learningLevel, setLearningLevel] = useState<LearningLevel>('engineer');

  const counts = useMemo(
    () =>
      computeStage6MetadataCounts({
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
      }),
    []
  );

  return (
    <div className="space-y-5" data-testid="database-storage-section">
      {/* Stage 6 Header + Depth Toggle */}
      <div className="rounded-xl border border-border bg-card/85 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-base font-semibold text-foreground">
            Stage 6 — Database &amp; Storage Explorer
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
            {counts.tables} PostgreSQL tables • {counts.columns} columns • {counts.foreignKeys} SQL
            FKs • Dual Redis (6379/6380) • {counts.rabbitMqQueues} static RabbitMQ Quorum queues
            (+2 dynamic/worker) • {counts.artifactCategories} Artifact categories
          </p>
        </div>
        <div className="flex items-center gap-1.5" role="group" aria-label="Explanation depth">
          {(['understand', 'explore', 'engineer'] as const).map((lvl) => (
            <button
              key={lvl}
              type="button"
              onClick={() => setLearningLevel(lvl)}
              className={`rounded-lg px-2.5 py-1 text-xs capitalize transition-colors ${
                learningLevel === lvl
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-800 dark:text-sky-200'
                  : 'bg-surface-raised/80 border border-border text-foreground/85 hover:bg-surface-raised'
              }`}
            >
              {lvl}
            </button>
          ))}
        </div>
      </div>

      {/* Sub-Navigation Tabs */}
      <GuideSubNav
        ariaLabel="Database and storage sub-sections"
        items={SUB_TABS}
        activeId={activeSubSection}
        onSelect={(id) => onNavigateSubSection(id as Stage6SubSectionId, null)}
      />

      {/* Active Sub-View */}
      {activeSubSection === 'overview' && (
        <DatabaseOverviewExplorer
          counts={counts}
          tables={DATABASE_TABLES}
          onNavigateSubSection={onNavigateSubSection}
          onOpenStage4={onOpenStage4}
        />
      )}

      {activeSubSection === 'schema' && (
        <SchemaExplorer
          tables={DATABASE_TABLES}
          foreignKeys={FOREIGN_KEY_RELATIONSHIPS}
          initialTableName={selectedItemId}
          onOpenStage4={onOpenStage4}
        />
      )}

      {activeSubSection === 'er-diagram' && (
        <EntityRelationshipExplorer
          tables={DATABASE_TABLES}
          foreignKeys={FOREIGN_KEY_RELATIONSHIPS}
          onNavigateSubSection={onNavigateSubSection}
        />
      )}

      {activeSubSection === 'migrations' && <MigrationExplorer migrations={MIGRATIONS} />}

      {activeSubSection === 'entities-repos' && (
        <EntityRepositoryExplorer
          entities={ENTITY_MAPPINGS}
          repositories={REPOSITORY_DEFINITIONS}
          queries={QUERY_DEFINITIONS}
        />
      )}

      {activeSubSection === 'locks' && <DatabaseLocksExplorer />}

      {activeSubSection === 'redis' && (
        <RedisStorageExplorer
          instances={REDIS_INSTANCES}
          keyPatterns={REDIS_KEY_PATTERNS}
          channels={REDIS_CHANNELS}
        />
      )}

      {activeSubSection === 'rabbitmq' && (
        <RabbitMqStorageExplorer
          exchanges={RABBITMQ_EXCHANGES}
          queues={RABBITMQ_QUEUES}
          onOpenStage4={onOpenStage4}
        />
      )}

      {activeSubSection === 'artifacts' && (
        <ArtifactStorageExplorer categories={ARTIFACT_CATEGORIES} />
      )}

      {activeSubSection === 'unified-map' && (
        <UnifiedStorageArchitectureMap
          systems={UNIFIED_STORAGE_SYSTEMS}
          counts={counts}
          onNavigateSubSection={onNavigateSubSection}
        />
      )}
    </div>
  );
};

export default DatabaseStorageSection;
