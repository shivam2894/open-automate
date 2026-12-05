import type { SourceReference } from '../types';

export type LoadTestExecutionStatus = 'script-exists-not-executed' | 'executed-with-results';

export type PerformanceVerificationStatus =
  | 'verified'
  | 'partially-verified'
  | 'not-found-in-current-repository'
  | 'requires-live-runtime-verification';

export type PerformanceFindingSeverity = 'high' | 'medium' | 'low' | 'informational';

export interface PerformanceCrossStageLinks {
  readonly stage5Ids?: readonly string[];
  readonly stage6Ids?: readonly string[];
  readonly stage8Ids?: readonly string[];
  readonly stage9Ids?: readonly string[];
  readonly stage10Ids?: readonly string[];
  readonly stage12Ids?: readonly string[];
  readonly stage13Ids?: readonly string[];
  readonly stage14Ids?: readonly string[];
}

export interface LoadTestThreshold {
  readonly metric: string;
  readonly condition: string;
  readonly description: string;
}

export interface LoadTestScriptEntry {
  readonly id: string;
  readonly name: string;
  readonly filePath: string;
  readonly scriptType: 'k6-api-load' | 'k6-dispatch-burst' | 'k6-suite-endurance' | 'k6-stomp-fanout' | 'shell-preflight';
  readonly executionTool: 'k6' | 'bash';
  readonly purpose: string;
  readonly targetEndpoints: readonly string[];
  readonly profileSummary: string;
  readonly thresholds: readonly LoadTestThreshold[];
  readonly requiredEnvVars: readonly string[];
  readonly authenticationMethod: string;
  readonly safetyWarnings: readonly string[];
  readonly wiredInJenkins: boolean;
  readonly executionStatus: LoadTestExecutionStatus;
  readonly retainedResultArtifacts: readonly string[];
  readonly findingIds: readonly string[];
  readonly crossStageLinks: PerformanceCrossStageLinks;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PerformanceComponentEntry {
  readonly id: string;
  readonly name: string;
  readonly area:
    | 'control-plane'
    | 'grid-worker'
    | 'playwright-browser'
    | 'postgresql'
    | 'dual-redis'
    | 'rabbitmq'
    | 'telemetry-pipeline';
  readonly summary: string;
  readonly concurrencyControls: readonly string[];
  readonly keyConfigurations: readonly string[];
  readonly potentialBottlenecks: readonly string[];
  readonly knownLimitations: readonly string[];
  readonly crossStageLinks: PerformanceCrossStageLinks;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PerformanceMetricEntry {
  readonly id: string;
  readonly metricName: string;
  readonly module: 'backend' | 'worker';
  readonly meterType: 'Counter' | 'Gauge' | 'Timer' | 'DistributionSummary';
  readonly category:
    | 'virtual-threads'
    | 'grid-recovery'
    | 'worker-fleet'
    | 'execution-dispatch'
    | 'playwright-steps'
    | 'worker-telemetry';
  readonly instrumented: boolean;
  readonly exported: boolean;
  readonly scraped: boolean;
  readonly dashboarded: boolean;
  readonly alerted: boolean;
  readonly recordedInRules: boolean;
  readonly dashboardRefs: readonly string[];
  readonly alertNames: readonly string[];
  readonly transportNote: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PrometheusScrapeJobEntry {
  readonly id: string;
  readonly jobName: string;
  readonly target: string;
  readonly role: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PerformanceDashboardEntry {
  readonly id: string;
  readonly fileName: string;
  readonly title: string;
  readonly filePath: string;
  readonly primaryFocus: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PerformanceAlertRuleEntry {
  readonly id: string;
  readonly alertName: string;
  readonly severity: 'CRITICAL' | 'WARNING';
  readonly performanceRelated: boolean;
  readonly category: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface ScalabilityDimensionEntry {
  readonly id: string;
  readonly componentName: string;
  readonly currentArchitecture: string;
  readonly configSupportedScaling: readonly string[];
  readonly theoreticalCapabilities: readonly string[];
  readonly verifiedCapabilities: readonly string[];
  readonly knownBottlenecks: readonly string[];
  readonly unknownCapacities: readonly string[];
  readonly requiredOperationalValidation: readonly string[];
  readonly crossStageLinks: PerformanceCrossStageLinks;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PerformanceFailureScenarioEntry {
  readonly id: string;
  readonly title: string;
  readonly symptoms: readonly string[];
  readonly relevantMetrics: readonly string[];
  readonly relatedAlertNames: readonly string[];
  readonly diagnosticSteps: readonly string[];
  readonly recoveryGuidance: readonly string[];
  readonly verificationStatus: PerformanceVerificationStatus;
  readonly crossStageLinks: PerformanceCrossStageLinks;
  readonly sourceRefs: readonly SourceReference[];
}

export interface PerformancePlaybookEntry {
  readonly id: string;
  readonly title: string;
  readonly purpose: string;
  readonly preconditions: readonly string[];
  readonly requiredEnvVars: readonly string[];
  readonly safePlaceholderCommands: readonly string[];
  readonly orderedSteps: readonly string[];
  readonly expectedObservations: readonly string[];
  readonly failureSymptoms: readonly string[];
  readonly cleanupInstructions: readonly string[];
  readonly safetyWarnings: readonly string[];
  readonly verificationStatus: PerformanceVerificationStatus;
  readonly sourceRefs: readonly SourceReference[];
}

export interface Stage15FindingEntry {
  readonly id: string;
  readonly severity: PerformanceFindingSeverity;
  readonly title: string;
  readonly summary: string;
  readonly impact: string;
  readonly confidence: 'verified-in-source' | 'verified-in-config' | 'verified-on-disk';
  readonly recommendedAction: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface Stage15CrossStageContext {
  readonly stage5Ids?: ReadonlySet<string>;
  readonly stage6Ids?: ReadonlySet<string>;
  readonly stage8Ids?: ReadonlySet<string>;
  readonly stage9Ids?: ReadonlySet<string>;
  readonly stage10Ids?: ReadonlySet<string>;
  readonly stage12Ids?: ReadonlySet<string>;
  readonly stage13Ids?: ReadonlySet<string>;
  readonly stage14Ids?: ReadonlySet<string>;
}

export interface Stage15ValidationIssue {
  readonly severity: 'error' | 'warning';
  readonly code: string;
  readonly message: string;
  readonly entityId?: string;
}

export interface Stage15ValidationResult {
  readonly valid: boolean;
  readonly errors: readonly Stage15ValidationIssue[];
  readonly warnings: readonly Stage15ValidationIssue[];
}
