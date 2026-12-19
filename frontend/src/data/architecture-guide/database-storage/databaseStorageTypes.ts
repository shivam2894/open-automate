import type {
  EvidenceVerificationStatus,
  FeatureTestRef,
  SourceReference,
} from '../types';
import type { Stage4SubSectionId } from '../stage4Types';

export type Stage6SubSectionId =
  | 'overview'
  | 'schema'
  | 'er-diagram'
  | 'migrations'
  | 'entities-repos'
  | 'locks'
  | 'redis'
  | 'rabbitmq'
  | 'artifacts'
  | 'unified-map';

export type DatabaseDomainId =
  | 'Identity & Security'
  | 'Projects, Suites & Datasets'
  | 'Execution, Grid & Telemetry'
  | 'Artifacts & Traces'
  | 'Cluster, Messaging & Operations';

export interface DatabaseColumn {
  name: string;
  dataType: string;
  nullable: boolean;
  defaultValue: string | null;
  isPrimaryKey: boolean;
  isForeignKey: boolean;
  foreignKeyTarget?: string;
  isUnique: boolean;
  purpose?: string;
}

export interface DatabaseIndex {
  name: string;
  columns: string;
  unique: boolean;
  method: string;
  partialCondition?: string;
}

export interface ForeignKeyRelationship {
  id: string;
  fromTable: string;
  fromColumn: string;
  toTable: string;
  toColumn: string;
  cardinality: 'one-to-one' | 'many-to-one' | 'many-to-many';
  enforcement: 'database-enforced' | 'application-level' | 'inferred';
  constraintSummary: string;
}

export interface DatabaseTable {
  id: string;
  name: string;
  domain: DatabaseDomainId;
  owningModule: 'backend' | 'backend (shared with worker via API)';
  purpose: string;
  migrationFile: string;
  lineRange: { start: number; end: number };
  entityClass: string | null;
  repositoryInterface: string | null;
  jdbcServices: readonly string[];
  columns: readonly DatabaseColumn[];
  constraints: readonly string[];
  indexes: readonly DatabaseIndex[];
  relatedStage4Sub?: Stage4SubSectionId;
  relatedStage4ItemId?: string;
  evidenceStatus: EvidenceVerificationStatus;
}

export interface EntityMapping {
  id: string;
  className: string;
  tableName: string;
  primaryKey: string;
  annotations: readonly string[];
  repositoryName: string;
  sourceRef: SourceReference;
  evidenceStatus: EvidenceVerificationStatus;
}

export interface RepositoryDefinition {
  id: string;
  name: string;
  kind: 'Spring Data JPA' | 'JdbcTemplate / NamedParameterJdbcTemplate';
  tableNames: readonly string[];
  keyMethods: readonly string[];
  relatedServices: readonly string[];
  sourceRef: SourceReference;
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface QueryDefinition {
  id: string;
  name: string;
  purpose: string;
  tablesAccessed: readonly string[];
  accessMode: 'READ' | 'WRITE' | 'READ/WRITE';
  lockingBehavior: string;
  idempotency: string;
  transactionContext: string;
  sourceRef: SourceReference;
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface MigrationDefinition {
  id: string;
  version: string;
  description: string;
  migrationType: 'Versioned SQL (Consolidated Baseline)' | 'Versioned SQL (Additive Migration)';
  filePath: string;
  tablesCreated: readonly string[];
  triggersCreated: readonly string[];
  safetyNotes: readonly string[];
  sourceRef: SourceReference;
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface RedisInstance {
  id: string;
  name: string;
  port: number;
  evictionPolicy: string;
  maxMemory: string;
  persistence: string;
  poolConfig: string;
  purpose: string;
  sourceRefs: readonly SourceReference[];
}

export interface RedisKeyPattern {
  id: string;
  instanceId: string;
  pattern: string;
  dataType: string;
  ttl: string;
  owningService: string;
  purpose: string;
  fallbackBehavior: string;
  sourceRef: SourceReference;
}

export interface RedisChannel {
  id: string;
  instanceId: string;
  channelPattern: string;
  publisher: string;
  subscriber: string;
  purpose: string;
  fallbackBehavior: string;
  sourceRef: SourceReference;
}

export interface RabbitMqExchangeDef {
  id: string;
  name: string;
  type: 'direct' | 'topic';
  durable: boolean;
  purpose: string;
  sourceRef: SourceReference;
}

export interface RabbitMqQueueDef {
  id: string;
  name: string;
  queueType: 'quorum';
  exchangeName: string;
  routingKeys: string;
  deliveryLimit: number | null;
  deadLetterConfig: string;
  ackMode: string;
  consumer: string;
  sourceRef: SourceReference;
}

export interface ArtifactCategoryDef {
  id: string;
  category: string;
  creationComponent: string;
  storageMechanism: string;
  logicalPathPattern: string;
  maxSizeLimit: string;
  metadataTable: string;
  downloadEndpoint: string;
  authorization: string;
  checksumAndIdempotency: string;
  localVsGrid: string;
  sourceRefs: readonly SourceReference[];
}

export interface StorageSystemRow {
  id: string;
  system: string;
  responsibility: string;
  persistence: string;
  primaryConsumers: string;
  retentionOrEviction: string;
  sourceRefs: readonly SourceReference[];
}

export interface Stage6MetadataCounts {
  tables: number;
  columns: number;
  indexes: number;
  foreignKeys: number;
  triggers: number;
  entities: number;
  repositories: number;
  queries: number;
  migrations: number;
  redisInstances: number;
  redisKeyPatterns: number;
  redisChannels: number;
  rabbitMqExchanges: number;
  rabbitMqQueues: number;
  artifactCategories: number;
  storageSystems: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}
