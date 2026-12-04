import type {
  EvidenceVerificationStatus,
  FeatureTestRef,
  SourceReference,
} from '../types';
import type { Stage4SubSectionId } from '../stage4Types';

export type Stage5SubSectionId =
  | 'architecture'
  | 'pipeline'
  | 'browser-lifecycle'
  | 'locators-actions'
  | 'control-flow'
  | 'errors-results'
  | 'simulator';

export type CapabilityStatus =
  | 'IMPLEMENTED_AND_VERIFIED'
  | 'IMPLEMENTED_WITH_LIMITATIONS'
  | 'PARTIALLY_IMPLEMENTED'
  | 'NOT_IMPLEMENTED'
  | 'UNKNOWN';

export interface ExecutionEngineComponent {
  id: string;
  name: string;
  module: 'execution-core' | 'backend' | 'worker' | 'playwright';
  role: string;
  understandSummary: string;
  classesAndMethods: readonly string[];
  incomingInputs: string;
  outgoingResults: string;
  dependencies: readonly string[];
  lifecycle: string;
  errorConditions: readonly string[];
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  relatedStage4Sub?: Stage4SubSectionId;
  relatedStage4ItemId?: string;
  position: { x: number; y: number };
  evidenceStatus: EvidenceVerificationStatus;
}

export interface EngineDependency {
  id: string;
  fromComponentId: string;
  toComponentId: string;
  label: string;
  kind: 'invokes' | 'owns-lifecycle' | 'configures' | 'emits-to';
}

export interface LocalVsGridComparisonRow {
  dimension: string;
  localCaller: string;
  gridCaller: string;
  sharedCoreRole: string;
}

export interface PipelineStage {
  id: string;
  stepNumber: number;
  title: string;
  phaseEnum?: string;
  whatHappens: string;
  whyItHappens: string;
  inputSample: string;
  outputSample: string;
  classesAndMethods: readonly string[];
  failureConditions: readonly string[];
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface BrowserLifecycleEvent {
  id: string;
  order: number;
  title: string;
  owner: 'ExecutionService (Local)' | 'RemoteExecutionRunner (Grid)' | 'BrowserSessionContext (Shared)' | 'Playwright Runtime';
  description: string;
  cleanupResponsibility: string;
  failurePath: string;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface LocatorStrategy {
  id: string;
  enumValue: string;
  displayName: string;
  inputSyntax: string;
  playwrightApi: string;
  resolutionBehavior: string;
  priorityAndFallback: string;
  timeoutBehavior: string;
  failureBehavior: string;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export type ActionCategoryId =
  | 'Navigation'
  | 'Click & Interaction'
  | 'Text & Forms'
  | 'Checkbox & Radio'
  | 'HTML5 Controls'
  | 'File Upload & Download'
  | 'Dialogs, Tabs & Frames'
  | 'Waits'
  | 'Assertions'
  | 'Advanced Elements'
  | 'Browser Permissions & Network';

export interface ActionParameter {
  name: string;
  required: boolean;
  description: string;
}

export interface BrowserAction {
  id: string;
  actionType: string;
  category: ActionCategoryId;
  purpose: string;
  requiresLocator: boolean;
  parameters: readonly ActionParameter[];
  implementationHandler: string;
  outputResult: string;
  errorConditions: readonly string[];
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
  evidenceStatus: EvidenceVerificationStatus;
}

export interface ControlFlowFeature {
  id: string;
  name: string;
  nodeTypeOrOrchestrator: string;
  capabilityStatus: CapabilityStatus;
  entryPoint: string;
  executionMechanism: string;
  contextPropagation: string;
  resultHandling: string;
  failureHandling: string;
  knownLimitations: string;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface RetryPolicyInfo {
  id: string;
  layer: 'Browser Action / Locator' | 'Step / Block (RetryNode)' | 'Execution (Local)' | 'Grid Assignment';
  title: string;
  mechanism: string;
  limitsAndBackoff: string;
  bypassOrFatalConditions: string;
  sourceRefs: readonly SourceReference[];
}

export interface ExecutionErrorCategory {
  id: string;
  category: string;
  detectionPoint: string;
  exceptionHandling: string;
  retryEligible: boolean;
  retryPolicyId?: string;
  resultRecording: string;
  artifactBehavior: string;
  finalStatus: string;
  relatedStage4SequenceId?: string;
  sourceRefs: readonly SourceReference[];
  testRefs: readonly FeatureTestRef[];
}

export interface SimulatorVariable {
  name: string;
  value: string;
  scope: 'FLOW' | 'LOCAL' | 'DATA' | 'SECRET';
}

export interface SimulatorStep {
  id: string;
  stepNumber: number;
  stage: string;
  actionLabel: string;
  explanation: string;
  variables: readonly SimulatorVariable[];
  emittedEvent: string;
  outcome: 'RUNNING' | 'PASSED' | 'FAILED' | 'SKIPPED' | 'ERROR' | 'CANCELLED';
  sourceRefs: readonly SourceReference[];
}

export interface SimulatorScenario {
  id: string;
  title: string;
  category: 'navigation' | 'interaction' | 'locator' | 'control-flow' | 'failure' | 'lifecycle';
  groundedStatus: 'verified-pattern' | 'illustrative-example';
  description: string;
  steps: readonly SimulatorStep[];
}

export interface Stage5MetadataCounts {
  engineComponents: number;
  engineDependencies: number;
  pipelineStages: number;
  browserLifecycleEvents: number;
  locatorStrategies: number;
  browserActions: number;
  controlFlowFeatures: number;
  errorCategories: number;
  retryPolicies: number;
  simulatorScenarios: number;
  simulatorSteps: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}
