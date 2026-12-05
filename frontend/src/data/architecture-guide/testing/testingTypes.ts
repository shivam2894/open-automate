import type { SourceReference } from '../types';

export type TestingSurfaceId =
  | 'backend'
  | 'execution-core'
  | 'worker'
  | 'frontend'
  | 'extension'
  | 'ops-and-load';

export type TestExecutionRunner =
  | 'maven-surefire'
  | 'maven-failsafe'
  | 'vitest-jsdom'
  | 'vitest-node'
  | 'python-unittest'
  | 'k6-cli'
  | 'shell-script'
  | 'not-wired-in-pom';

export type TestClassificationCategory =
  | 'harness'
  | 'placeholder-empty'
  | 'web-mvc-test'
  | 'multi-node-harness'
  | 'spring-boot-test'
  | 'mockito-unit'
  | 'plain-junit-unit'
  | 'playwright-browser'
  | 'non-playwright-unit'
  | 'vitest-suite'
  | 'python-unittest-suite'
  | 'k6-load-script';

export type TestingCaseMetricUnit =
  | 'junit-test-annotations'
  | 'vitest-test-calls'
  | 'python-unittest-methods'
  | 'k6-scenarios';

export type CiGateWiringStatus =
  | 'configured-in-jenkinsfile'
  | 'manual-or-optional'
  | 'unwired-from-ci'
  | 'broken-or-unconfigured';

export type TraceabilityVerificationStatus =
  | 'verified'
  | 'partially-verified'
  | 'not-found-in-current-repository';

export interface TestingCrossStageLinks {
  readonly components?: readonly string[];
  readonly apis?: readonly string[];
  readonly security?: readonly string[];
  readonly observability?: readonly string[];
  readonly deployment?: readonly string[];
  readonly troubleshooting?: readonly string[];
  readonly decisions?: readonly string[];
}

export interface TestingPrimaryCategoryCount {
  readonly category: TestClassificationCategory;
  readonly label: string;
  readonly fileCount: number;
  readonly description: string;
}

export interface TestingSecondaryTagCount {
  readonly tag: string;
  readonly fileCount: number;
  readonly note: string;
}

export interface TestingCaseMetric {
  readonly count: number;
  readonly unit: TestingCaseMetricUnit;
  readonly note: string;
}

export interface TestingSurfaceSummary {
  readonly id: TestingSurfaceId;
  readonly name: string;
  readonly directory: string;
  readonly buildTool: string;
  readonly totalTestFiles: number;
  readonly primaryCategories: readonly TestingPrimaryCategoryCount[];
  readonly secondaryTags: readonly TestingSecondaryTagCount[];
  readonly caseMetric: TestingCaseMetric;
  readonly runners: readonly TestExecutionRunner[];
  readonly keyNotes: readonly string[];
  readonly sourceRefs: readonly SourceReference[];
}

export interface TestSuiteEntry {
  readonly id: string;
  readonly name: string;
  readonly surfaceId: TestingSurfaceId;
  readonly filePath: string;
  readonly primaryCategory: TestClassificationCategory;
  readonly secondaryTags: readonly string[];
  readonly executionRunner: TestExecutionRunner;
  readonly ciGateStatus: CiGateWiringStatus;
  readonly selectionCriteria: string;
  readonly productionTargets: readonly string[];
  readonly infrastructureDependencies: readonly string[];
  readonly summary: string;
  readonly crossStageLinks: TestingCrossStageLinks;
  readonly sourceRefs: readonly SourceReference[];
}

export interface TestInfrastructureItem {
  readonly id: string;
  readonly name: string;
  readonly category:
    | 'database'
    | 'messaging'
    | 'browser'
    | 'cluster-harness'
    | 'mocking-and-http'
    | 'js-runtime'
    | 'ops-and-load';
  readonly surfaces: readonly TestingSurfaceId[];
  readonly summary: string;
  readonly configurationDetails: readonly string[];
  readonly safetyGuards: readonly string[];
  readonly knownLimitations: readonly string[];
  readonly sourceRefs: readonly SourceReference[];
}

export interface CiQualityGateStage {
  readonly id: string;
  readonly stageNumber: number;
  readonly stageName: string;
  readonly status: CiGateWiringStatus;
  readonly commands: readonly string[];
  readonly condition: string;
  readonly summary: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface CiQualityGapFinding {
  readonly id: string;
  readonly title: string;
  readonly severity: 'high' | 'medium' | 'low';
  readonly status: CiGateWiringStatus;
  readonly affectedSurfaces: readonly TestingSurfaceId[];
  readonly summary: string;
  readonly recommendation: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface TestTraceabilityEntry {
  readonly id: string;
  readonly domain: string;
  readonly featureSummary: string;
  readonly verificationStatus: TraceabilityVerificationStatus;
  readonly productionComponents: readonly string[];
  readonly testSuiteIds: readonly string[];
  readonly additionalTestFiles: readonly string[];
  readonly executionMechanism: TestExecutionRunner;
  readonly ciGateStageIds: readonly string[];
  readonly gapNote?: string;
  readonly crossStageLinks: TestingCrossStageLinks;
  readonly sourceRefs: readonly SourceReference[];
}

export interface TestingPlaybookEntry {
  readonly id: string;
  readonly title: string;
  readonly audience: 'developer' | 'ci-maintainer' | 'release-operator';
  readonly surfaces: readonly TestingSurfaceId[];
  readonly preconditions: readonly string[];
  readonly commands: readonly string[];
  readonly expectedSignals: readonly string[];
  readonly caveats: readonly string[];
  readonly sourceRefs: readonly SourceReference[];
}

export interface Stage14CrossStageContext {
  readonly componentIds: ReadonlySet<string>;
  readonly apiEndpointIds?: ReadonlySet<string>;
  readonly securityComponentIds?: ReadonlySet<string>;
  readonly observabilityIds?: ReadonlySet<string>;
  readonly deploymentServiceIds?: ReadonlySet<string>;
  readonly troubleshootingScenarioIds?: ReadonlySet<string>;
  readonly decisionIds?: ReadonlySet<string>;
}

export interface Stage14ValidationIssue {
  readonly severity: 'error' | 'warning';
  readonly code: string;
  readonly message: string;
  readonly entityId?: string;
}

export interface Stage14ValidationResult {
  readonly valid: boolean;
  readonly errors: readonly Stage14ValidationIssue[];
  readonly warnings: readonly Stage14ValidationIssue[];
}
