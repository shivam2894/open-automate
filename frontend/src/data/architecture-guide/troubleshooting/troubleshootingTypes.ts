import type { CrossStageLinkGroup } from '../decisions-extensions/decisionsExtensionsTypes';
import type { SourceReference } from '../types';

export type Stage12SubSectionId = 'trees' | 'matrix';

export type DiagnosticCategory =
  | 'execution'
  | 'worker'
  | 'database'
  | 'redis'
  | 'messaging'
  | 'browser'
  | 'frontend'
  | 'security'
  | 'infrastructure';

export type DiagnosticSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM';

export type DiagnosticEvidenceKind =
  | 'verified-source'
  | 'documented-architecture'
  | 'inferred-conceptual';

export type DiagnosticVerificationStatus = 'verified' | 'partial' | 'conceptual';

export type DiagnosticSourceReference = SourceReference;

export interface DiagnosticCrossStageReference extends CrossStageLinkGroup {
  stage9ScenarioIds?: readonly string[];
  stage10FindingIds?: readonly string[];
  adrIds?: readonly string[];
  glossaryIds?: readonly string[];
  playbookIds?: readonly string[];
}

export interface DiagnosticEvidence {
  summary: string;
  kind: DiagnosticEvidenceKind;
  sourceReferences?: readonly DiagnosticSourceReference[];
}

export interface DiagnosticBranchOption {
  id: string;
  label: string;
  observationHint?: string;
  nextNodeId: string;
}

export interface DiagnosticOutcome {
  likelyFailureLocation: string;
  evidenceStatus: DiagnosticEvidenceKind;
  supportingEvidence: readonly string[];
  possibleCauses: readonly string[];
  recommendedRemediation: readonly string[];
  recoveryVerification: readonly string[];
}

interface DiagnosticStepNodeBase {
  id: string;
  title: string;
  responsibleComponent: string;
  evidenceStatus: DiagnosticEvidenceKind;
  relevantLogs?: readonly string[];
  relevantMetrics?: readonly string[];
  relevantDbRecords?: readonly string[];
  safeDiagnosticCommands?: readonly string[];
  sourceReferences: readonly DiagnosticSourceReference[];
  crossStageReferences?: DiagnosticCrossStageReference;
}

export interface DiagnosticDecisionNode extends DiagnosticStepNodeBase {
  kind: 'decision';
  questionOrObservation: string;
  contextAndInstructions: string;
  expectedObservation?: string;
  branches: readonly DiagnosticBranchOption[];
}

export interface DiagnosticTerminalNode extends DiagnosticStepNodeBase {
  kind: 'terminal';
  questionOrObservation: string;
  outcome: DiagnosticOutcome;
}

export type DiagnosticStepNode = DiagnosticDecisionNode | DiagnosticTerminalNode;

export interface DiagnosticScenario {
  id: string;
  title: string;
  shortDescription: string;
  symptoms: readonly string[];
  category: DiagnosticCategory;
  severity: DiagnosticSeverity;
  priority: 'tier-1' | 'tier-2';
  rootNodeId: string;
  nodes: readonly DiagnosticStepNode[];
  affectedComponents: readonly string[];
  prerequisites: readonly string[];
  sourceReferences: readonly DiagnosticSourceReference[];
  crossStageReferences: DiagnosticCrossStageReference;
  relatedScenarioIds: readonly string[];
  evidenceSummary: DiagnosticEvidence;
  verificationGuidance: readonly string[];
  limitations: readonly string[];
  lastVerifiedAgainst: string;
}

export interface Stage12CrossStageContext {
  validStage2Ids: ReadonlySet<string>;
  validStage6Ids: ReadonlySet<string>;
  validStage7Ids: ReadonlySet<string>;
  validConfigIds: ReadonlySet<string>;
  validObservabilityIds: ReadonlySet<string>;
  validDeploymentIds: ReadonlySet<string>;
  validStage9ScenarioIds?: ReadonlySet<string>;
  validStage10FindingIds?: ReadonlySet<string>;
  validAdrIds?: ReadonlySet<string>;
  validGlossaryIds?: ReadonlySet<string>;
  validPlaybookIds?: ReadonlySet<string>;
}

export interface Stage12MetadataCounts {
  scenarios: number;
  decisionNodes: number;
  terminalNodes: number;
  branchOptions: number;
  uniqueSourceReferences: number;
  crossStageReferences: number;
}

export interface Stage12ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage12MetadataCounts;
}
