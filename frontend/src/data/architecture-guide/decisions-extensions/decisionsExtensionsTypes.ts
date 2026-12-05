import type { LearningLevel, SourceReference } from '../types';

export type Stage11DecisionsSubSectionId = 'adrs' | 'reconciliation' | 'glossary';
export type Stage11ExtensionsSubSectionId = 'playbooks' | 'local-setup' | 'checklists';

export type AdrCodeReconciliationStatus =
  | 'verified-implemented'
  | 'superseded-in-code'
  | 'partially-implemented'
  | 'not-implemented'
  | 'not-verified';

export type VerificationClassification =
  | 'Required'
  | 'Conditional'
  | 'Manual'
  | 'Runtime-Only';

export type ImpactGraphEvidenceKind =
  | 'verified-source'
  | 'documented-architecture'
  | 'inferred-conceptual';

export type ExtensionModuleName =
  | 'execution-core'
  | 'backend'
  | 'worker'
  | 'frontend'
  | 'extension'
  | 'docker';

export interface CrossStageLinkGroup {
  stage2Ids?: readonly string[];
  stage6Ids?: readonly string[];
  stage7Ids?: readonly string[];
  configIds?: readonly string[];
  observabilityIds?: readonly string[];
  deploymentIds?: readonly string[];
  unavailableRefs?: readonly string[];
}

export interface AdrRecord {
  id: string;
  adrNumber: string | null;
  duplicateNumberWarning?: string;
  sourceDocument: string;
  title: string;
  domain:
    | 'persistence'
    | 'messaging'
    | 'execution'
    | 'security'
    | 'observability'
    | 'deployment'
    | 'platform';
  documentedStatus: string;
  codeReconciliationStatus: AdrCodeReconciliationStatus;
  rationaleKnown: boolean;
  rationaleSummary: string;
  context: string;
  decision: string;
  consequences: string;
  reconciliationNotes: string;
  relatedAdrIds: readonly string[];
  relatedGlossaryIds: readonly string[];
  crossStageLinks: CrossStageLinkGroup;
  sourceFiles: readonly SourceReference[];
}

export interface GlossaryTerm {
  id: string;
  term: string;
  acronym?: string;
  fullForm?: string;
  officialDocUrl?: string;
  officialDocLabel?: string;
  category:
    | 'execution'
    | 'ast-authoring'
    | 'worker-grid'
    | 'database-storage'
    | 'security-auth'
    | 'observability-deployment'
    | 'frontend';
  definition: string;
  openAutomateMeaning: string;
  evidenceStatus: 'verified-source' | 'verified-config' | 'documented-only';
  relatedTermIds: readonly string[];
  relatedAdrIds: readonly string[];
  crossStageLinks: CrossStageLinkGroup;
  sourceFiles: readonly SourceReference[];
}

export interface PlaybookStep {
  order: number;
  title: string;
  instruction: string;
  targetFiles: readonly string[];
  verificationHint: string;
}

export interface PlaybookVerificationCommand {
  module: ExtensionModuleName;
  command: string;
  classification: VerificationClassification;
  notes: string;
}

export interface ModuleVerificationEntry {
  module: ExtensionModuleName;
  classification: VerificationClassification;
  checkDescription: string;
  command: string;
}

export interface ExtensionPlaybook {
  id: string;
  title: string;
  category: 'onboarding' | 'execution-core' | 'backend' | 'frontend' | 'observability-infra';
  learningLevel: LearningLevel;
  purpose: string;
  whenToUse: string;
  prerequisites: readonly string[];
  affectedModules: readonly ExtensionModuleName[];
  startingFilesAndSymbols: readonly string[];
  steps: readonly PlaybookStep[];
  contractsAndCompatibility: string;
  testsToAddOrUpdate: readonly string[];
  verificationCommands: readonly PlaybookVerificationCommand[];
  verificationMatrix: readonly ModuleVerificationEntry[];
  securityImplications: string;
  crossStageLinks: CrossStageLinkGroup;
  commonMistakesAndDoNotModify: readonly string[];
  relatedAdrIds: readonly string[];
  sourceFiles: readonly SourceReference[];
}

export interface ExtensionImpactEdge {
  id: string;
  from: string;
  to: string;
  label: string;
  evidenceKind: ImpactGraphEvidenceKind;
  sourceFiles: readonly SourceReference[];
}

export interface Stage11CrossStageContext {
  validStage2Ids: ReadonlySet<string>;
  validStage6Ids: ReadonlySet<string>;
  validStage7Ids: ReadonlySet<string>;
  validConfigIds: ReadonlySet<string>;
  validObservabilityIds: ReadonlySet<string>;
  validDeploymentIds: ReadonlySet<string>;
}

export interface Stage11MetadataCounts {
  adrs: number;
  verifiedImplementedAdrs: number;
  supersededAdrs: number;
  partiallyImplementedAdrs: number;
  notImplementedAdrs: number;
  notVerifiedAdrs: number;
  unknownRationaleAdrs: number;
  duplicateAdrNumbers: number;
  glossaryTerms: number;
  playbooks: number;
  playbookSteps: number;
  impactEdges: number;
  uniqueSourceRefs: number;
}
