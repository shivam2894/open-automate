import type {
  EvidenceVerificationStatus,
  FeatureTestRef,
  LearningLevel,
  SourceReference,
} from './types';

export type Stage4SubSectionId =
  | 'data-flows'
  | 'sequences'
  | 'messaging'
  | 'database'
  | 'lifecycle';

export type CommunicationMechanism =
  | 'http-request'
  | 'worker-polling'
  | 'db-transaction'
  | 'outbox-event'
  | 'rabbitmq-amqp'
  | 'redis-pubsub'
  | 'redis-cache'
  | 'websocket-stomp'
  | 'local-invocation'
  | 'filesystem-io'
  | 'playwright-cdp';

export interface DataFlowNode {
  id: string;
  label: string;
  componentId?: string;
  category:
    | 'actor'
    | 'frontend'
    | 'edge'
    | 'backend'
    | 'execution-core'
    | 'worker'
    | 'datastore'
    | 'messaging'
    | 'browser'
    | 'storage';
  responsibility: string;
  classesAndMethods: readonly string[];
  incomingData: string;
  outgoingData: string;
  dependencies: readonly string[];
  relatedApis: readonly string[];
  relatedDbTables: readonly string[];
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  position: { x: number; y: number };
  evidenceStatus: EvidenceVerificationStatus;
}

export interface DataFlowEdge {
  id: string;
  fromNodeId: string;
  toNodeId: string;
  stepOrder: number;
  label: string;
  mechanism: CommunicationMechanism;
  syncMode: 'sync' | 'async' | 'in-process';
  payloadSummary: string;
  sourceRefs: readonly SourceReference[];
}

export interface DataFlow {
  id: string;
  title: string;
  subtitle: string;
  understandSummary: string;
  exploreSummary: string;
  engineerSummary: string;
  nodes: readonly DataFlowNode[];
  edges: readonly DataFlowEdge[];
  textualFlow: readonly string[];
  relatedSequenceIds: readonly string[];
  relatedFeatureIds: readonly string[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface SequenceParticipant {
  id: string;
  label: string;
  role: string;
  componentId?: string;
  laneOrder: number;
}

export interface SequenceBranch {
  id: string;
  label: string;
  kind: 'success' | 'failure' | 'retry' | 'timeout' | 'cancellation' | 'worker-loss' | 'recovery';
  description: string;
  targetStepId?: string;
}

export interface SequenceMessage {
  id: string;
  stepNumber: number;
  fromParticipantId: string;
  toParticipantId: string;
  operation: string;
  mechanism: CommunicationMechanism;
  syncMode: 'sync' | 'async' | 'in-process';
  payloadDescription: string;
  whyItHappens: string;
  understandNote: string;
  databaseInteraction?: string;
  branchId?: string;
  sourceRefs: readonly SourceReference[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface SequenceDiagram {
  id: string;
  title: string;
  category: 'execution' | 'worker-grid' | 'recovery' | 'realtime';
  summary: string;
  understandSummary: string;
  participants: readonly SequenceParticipant[];
  branches: readonly SequenceBranch[];
  messages: readonly SequenceMessage[];
  relatedDataFlowId?: string;
  relatedFeatureIds: readonly string[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export type MessagingEndpointKind =
  | 'publisher'
  | 'exchange'
  | 'queue'
  | 'dlq'
  | 'consumer'
  | 'outbox'
  | 'redis-pubsub'
  | 'stomp-topic'
  | 'db-poller';

export interface MessagingEndpoint {
  id: string;
  name: string;
  kind: MessagingEndpointKind;
  componentId?: string;
  description: string;
  durabilityOrConfig: string;
  sourceRefs: readonly SourceReference[];
  position: { x: number; y: number };
  evidenceStatus: EvidenceVerificationStatus;
}

export interface MessagingRelationship {
  id: string;
  fromEndpointId: string;
  toEndpointId: string;
  mechanism: 'amqp-publish' | 'amqp-bind' | 'amqp-consume' | 'amqp-dlx' | 'outbox-relay' | 'redis-pubsub' | 'stomp-deliver' | 'sql-poll';
  routingKeyOrChannel?: string;
  description: string;
}

export interface EventDefinition {
  id: string;
  name: string;
  deliveryMechanism: 'rabbitmq-quorum' | 'transactional-outbox' | 'redis-pubsub-stomp' | 'db-skip-locked-poll' | 'http-poll';
  purpose: string;
  producerEndpointId: string;
  consumerEndpointId: string;
  exchangeName?: string;
  queueName?: string;
  routingKey?: string;
  stompDestination?: string;
  trigger: string;
  payloadStructure: string;
  persistenceBehavior: string;
  retryBehavior: string;
  failureHandling: string;
  idempotencyBehavior: string;
  relatedTables: readonly string[];
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface TableOperation {
  table: string;
  entity?: string;
  operation: 'READ' | 'INSERT' | 'UPDATE' | 'DELETE' | 'LOCK';
  lockingStrategy: string;
  purpose: string;
}

export interface TransactionBoundary {
  id: string;
  stepOrder: number;
  title: string;
  boundaryKind: 'single-tx' | 'independent-tx' | 'eventual-consistency' | 'cross-service-http' | 'idempotent-op';
  description: string;
  tables: readonly TableOperation[];
  constraintsAndIndexes: readonly string[];
  idempotencyMechanism: string;
  clockUsage: string;
  sourceRefs: readonly SourceReference[];
}

export interface DatabaseInteraction {
  id: string;
  title: string;
  summary: string;
  dataOwnership: string;
  migrationFile: string;
  boundaries: readonly TransactionBoundary[];
  relatedSequenceIds: readonly string[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export type ExecutionModeScope = 'local' | 'grid' | 'both';

export interface ExecutionState {
  id: string;
  enumValue: string;
  enumType: 'ExecutionStatus' | 'AssignmentStatus' | 'DispatchQueueStatus';
  modeScope: ExecutionModeScope;
  meaning: string;
  howEntered: string;
  performedBy: string;
  databaseUpdates: readonly string[];
  relatedEvents: readonly string[];
  failureConditions: readonly string[];
  isTerminal: boolean;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  position: { x: number; y: number };
  evidenceStatus: EvidenceVerificationStatus;
}

export interface ExecutionTransition {
  id: string;
  fromStateId: string;
  toStateId: string;
  modeScope: ExecutionModeScope;
  trigger: string;
  performedBy: string;
  outcomeKind: 'normal' | 'failure' | 'cancellation' | 'recovery' | 'retry';
  databaseEffect: string;
  relatedSequenceId?: string;
  sourceRefs: readonly SourceReference[];
}

export interface Stage4MetadataCounts {
  dataFlows: number;
  dataFlowNodes: number;
  dataFlowEdges: number;
  sequenceDiagrams: number;
  participants: number;
  messages: number;
  eventDefinitions: number;
  messagingEndpoints: number;
  messagingRelationships: number;
  databaseInteractions: number;
  transactionBoundaries: number;
  executionStates: number;
  executionTransitions: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}

export type Stage4LearningLevel = LearningLevel;
