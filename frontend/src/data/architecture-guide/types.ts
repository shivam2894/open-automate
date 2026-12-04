export type LearningLevel = 'understand' | 'explore' | 'engineer';

export type ContentStatus = 'planned' | 'in_progress' | 'available';

export type SectionCategory =
  | 'overview'
  | 'architecture'
  | 'execution'
  | 'platform'
  | 'operations'
  | 'engineering';

export type GuideSectionIconId =
  | 'compass'
  | 'network'
  | 'layers'
  | 'git-compare'
  | 'cpu'
  | 'database'
  | 'shield'
  | 'sliders'
  | 'activity'
  | 'container'
  | 'stethoscope'
  | 'book-open'
  | 'wrench';

export type SourceReferenceType =
  | 'entry-point'
  | 'controller'
  | 'service'
  | 'component'
  | 'entity'
  | 'migration'
  | 'config'
  | 'test'
  | 'documentation';

export type EvidenceVerificationStatus =
  | 'verified'
  | 'inferred'
  | 'unverified';

export type EvidenceType =
  | 'direct-source-inspection'
  | 'command-output'
  | 'test-execution'
  | 'migration-inspection'
  | 'config-inspection';

export interface LineRange {
  start: number;
  end: number;
}

export interface SourceReference {
  path: string;
  symbol?: string;
  lineRange?: LineRange;
  commitSha: string;
  referenceType: SourceReferenceType;
}

export interface EvidenceMetadata {
  evidenceType: EvidenceType;
  sourceRef: SourceReference;
  verificationStatus: EvidenceVerificationStatus;
  revisionContext: string;
  lastVerifiedDate?: string;
}

export interface GuideSection {
  id: string;
  title: string;
  description: string;
  category: SectionCategory;
  learningLevel: LearningLevel;
  status: ContentStatus;
  route?: string;
  icon: GuideSectionIconId;
  sortOrder: number;
  plannedCapabilities?: readonly string[];
}

export type ArchitectureComponentCategory =
  | 'actor'
  | 'frontend'
  | 'backend'
  | 'execution-core'
  | 'worker'
  | 'extension'
  | 'datastore'
  | 'messaging'
  | 'edge'
  | 'observability'
  | 'external';

export type DiagramViewId =
  | 'system-context'
  | 'logical-architecture'
  | 'deployment-topology';

export interface ArchitectureComponent {
  id: string;
  displayName: string;
  description: string;
  category: ArchitectureComponentCategory;
  kindLabel: string;
  responsibilities: readonly string[];
  interfaces?: readonly string[];
  sourceRefs: readonly SourceReference[];
  relatedSectionIds: readonly string[];
  viewIds: readonly DiagramViewId[];
  relatedComponentIds: readonly string[];
  evidenceStatus: EvidenceVerificationStatus;
}

export type RelationshipKind =
  | 'http-api'
  | 'stomp-ws'
  | 'sql-jpa'
  | 'redis'
  | 'amqp'
  | 'otlp'
  | 'scrape'
  | 'ipc-bridge'
  | 'library-dep'
  | 'git-io'
  | 'browser-drive';

export type RelationshipDirection = 'unidirectional' | 'bidirectional';

export type RelationshipSyncMode = 'sync' | 'async' | 'in-process' | 'unknown';

export interface Relationship {
  id: string;
  fromComponentId: string;
  toComponentId: string;
  kind: RelationshipKind;
  mechanism: string;
  direction: RelationshipDirection;
  syncMode: RelationshipSyncMode;
  description: string;
  viewIds: readonly DiagramViewId[];
  evidenceRefs: readonly SourceReference[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface DiagramGroup {
  id: string;
  label: string;
  subtitle?: string;
  position: { x: number; y: number };
  dimensions: { width: number; height: number };
  tone: 'emerald' | 'cyan' | 'slate' | 'amber';
}

export interface DiagramNodePlacement {
  componentId: string;
  groupId?: string;
  position: { x: number; y: number };
}

export interface DiagramViewDefinition {
  id: DiagramViewId;
  title: string;
  questionAnswered: string;
  description: string;
  groups: readonly DiagramGroup[];
  nodes: readonly DiagramNodePlacement[];
  relationshipIds: readonly string[];
}

export interface OnboardingStep {
  id: string;
  stepNumber: number;
  title: string;
  learningObjective: string;
  explanation: string;
  estimatedMinutes: number;
  keyPaths: readonly string[];
  sourceRefs: readonly SourceReference[];
  nextStepId?: string;
  relatedViewId?: DiagramViewId;
}

export type FeatureCategory =
  | 'Project Management'
  | 'Test Authoring'
  | 'Object Management'
  | 'Browser Automation'
  | 'Execution & Orchestration'
  | 'Integrations'
  | 'Security'
  | 'Reporting & Observability';

export type ProductArea =
  | 'frontend'
  | 'backend'
  | 'execution-core'
  | 'worker'
  | 'extension'
  | 'infrastructure';

export type FeatureLayerId =
  | 'ui'
  | 'frontend-client'
  | 'backend-api'
  | 'business-service'
  | 'execution-layer'
  | 'persistence'
  | 'external-infra';

export interface FeatureImplementationNode {
  id: string;
  layer: FeatureLayerId;
  layerLabel: string;
  title: string;
  description: string;
  sourceRefs: readonly SourceReference[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface FeatureApiEndpoint {
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE' | 'WS/STOMP';
  path: string;
  controller: string;
  purpose: string;
}

export interface FeatureDatabaseRef {
  table: string;
  entity?: string;
  migration: string;
  responsibility: string;
}

export interface FeatureTestRef {
  path: string;
  suiteName: string;
  scope: 'frontend' | 'backend' | 'execution-core' | 'worker' | 'extension';
  verifies: string;
}

export interface FeatureCatalogEntry {
  id: string;
  name: string;
  summary: string;
  overview: {
    whatItDoes: string;
    whyItExists: string;
    userEntryPoint: string;
    responsibilities: readonly string[];
    boundaries: readonly string[];
  };
  category: FeatureCategory;
  productAreas: readonly ProductArea[];
  implementationTrace: readonly FeatureImplementationNode[];
  frontendRefs?: {
    pages: readonly SourceReference[];
    components: readonly SourceReference[];
    hooksAndClients: readonly SourceReference[];
    stateNotes?: string;
  };
  backendRefs?: {
    controllers: readonly SourceReference[];
    services: readonly SourceReference[];
    repositories: readonly SourceReference[];
    securityNotes?: string;
  };
  executionLayerRefs?: {
    coreClasses: readonly SourceReference[];
    workerClasses: readonly SourceReference[];
    lifecycleNotes: string;
  };
  extensionRefs?: {
    modules: readonly SourceReference[];
    bridgeNotes: string;
  };
  apis: readonly FeatureApiEndpoint[];
  databaseRefs: readonly FeatureDatabaseRef[];
  testRefs: readonly FeatureTestRef[];
  configAndObservability?: {
    properties: readonly string[];
    envVars: readonly string[];
    metricsOrLogs?: readonly string[];
    sourceRefs: readonly SourceReference[];
  };
  relatedComponentIds: readonly string[];
  relatedRelationshipIds: readonly string[];
  evidenceStatus: EvidenceVerificationStatus;
  limitations?: readonly string[];
}
