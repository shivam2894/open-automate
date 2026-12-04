import type { FeatureTestRef, SourceReference } from '../types';

export type Stage9SubSectionId =
  | 'overview'
  | 'metrics'
  | 'tracing'
  | 'logging'
  | 'dashboards'
  | 'rules-alerts'
  | 'health'
  | 'execution'
  | 'security'
  | 'troubleshooting';

export type ObservabilityEvidenceStatus =
  | 'source-verified'
  | 'configuration-verified'
  | 'test-verified'
  | 'runtime-verified'
  | 'partially-verified'
  | 'not-verified';

export type ObservabilityProductArea =
  | 'control-plane'
  | 'worker'
  | 'execution-core'
  | 'database'
  | 'messaging'
  | 'cache'
  | 'observability'
  | 'infrastructure';

export type MetricType = 'counter' | 'gauge' | 'timer' | 'histogram' | 'recording-rule-series';

export type MetricExportStatus =
  | 'prometheus-scraped'
  | 'otlp-remote-write'
  | 'textfile-collector'
  | 'not-exported'
  | 'rule-derived';

export interface ObservabilityComponent {
  id: string;
  name: string;
  role: string;
  productArea: ObservabilityProductArea;
  ingestionPath: 'prometheus-scrape' | 'otlp-alloy' | 'storage-visualization' | 'alerting' | 'application';
  endpointOrPort: string;
  description: string;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
  relatedConfigIds: readonly string[];
}

export interface MetricDefinition {
  id: string;
  name: string;
  displayName: string;
  description: string;
  metricType: MetricType;
  productArea: ObservabilityProductArea;
  emitterSource: string;
  emitterKind: 'java-micrometer' | 'host-textfile' | 'external-exporter' | 'prometheus-recording';
  labels: readonly string[];
  refreshOrBehavior: string;
  exportMechanism: string;
  exportStatus: MetricExportStatus;
  dashboardIds: readonly string[];
  alertRuleIds: readonly string[];
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
  relatedTests: readonly FeatureTestRef[];
}

export interface TraceConfiguration {
  id: string;
  component: string;
  sdk: string;
  endpointProperty: string;
  fallbackBehavior: string;
  batchConfig: string;
  samplingNotes: string;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface TraceBoundary {
  id: string;
  boundary: string;
  fromComponent: string;
  toComponent: string;
  propagationStatus: 'implemented' | 'partial' | 'missing';
  identifiersPresent: readonly string[];
  gaps: string;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface LoggingComponent {
  id: string;
  name: string;
  stage: 'application' | 'framework' | 'appender' | 'collector' | 'storage' | 'visualization';
  productArea: ObservabilityProductArea;
  logFormat: string;
  destination: string;
  retentionOrRotation: string;
  mdcSupport: string;
  securityNotes: string;
  failureBehavior: string;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface DashboardDefinition {
  id: string;
  uid: string;
  title: string;
  category:
    | 'platform-slo'
    | 'jvm-runtime'
    | 'worker-execution'
    | 'datastore-messaging'
    | 'logs-traces'
    | 'infrastructure-quotas';
  purpose: string;
  datasources: readonly string[];
  panelCount: number;
  rowCount: number;
  refreshInterval: string;
  defaultTimeRange: string;
  variables: readonly string[];
  importantPanels: readonly string[];
  importantQueries: readonly string[];
  relatedMetricIds: readonly string[];
  relatedAlertIds: readonly string[];
  jsonPath: string;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface RecordingRule {
  id: string;
  name: string;
  group: string;
  expression: string;
  plainLanguage: string;
  labels: readonly string[];
  dependsOnMetrics: readonly string[];
  dependsOnRules: readonly string[];
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface AlertRule {
  id: string;
  name: string;
  severity: 'CRITICAL' | 'WARNING';
  forDuration: string;
  serviceLabel: string;
  summary: string;
  expression: string;
  plainLanguage: string;
  dependsOnRules: readonly string[];
  dependsOnMetrics: readonly string[];
  routingId: string;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface AlertRouting {
  id: string;
  name: string;
  receiverName: string;
  groupBy: readonly string[];
  groupWait: string;
  groupInterval: string;
  repeatInterval: string;
  deliveryPath: string;
  deliveryVerifiedAtRuntime: boolean;
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface HealthCheckDefinition {
  id: string;
  name: string;
  layer: 'application' | 'container' | 'datastore' | 'worker' | 'edge' | 'host';
  probeKind: 'liveness' | 'readiness' | 'dependency' | 'heartbeat';
  testsWhat: string;
  passingMeans: string;
  doesNotProve: string;
  failureBehavior: string;
  consumedBy: readonly string[];
  evidenceStatus: ObservabilityEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}

export interface ExecutionObservabilityStage {
  id: string;
  order: number;
  stageName: string;
  localPath: {
    component: string;
    metrics: readonly string[];
    logs: string;
    identifiers: readonly string[];
    traceCoverage: string;
    dbOrMessaging: string;
  };
  gridPath: {
    component: string;
    metrics: readonly string[];
    logs: string;
    identifiers: readonly string[];
    traceCoverage: string;
    dbOrMessaging: string;
  };
  dashboardIds: readonly string[];
  alertIds: readonly string[];
  sourceFiles: readonly SourceReference[];
}

export interface ObservabilityFinding {
  id: string;
  title: string;
  severity: 'HIGH' | 'MEDIUM' | 'LOW';
  category: 'tracing' | 'logging' | 'metrics' | 'security' | 'capacity' | 'host';
  status: 'open' | 'partially-verified';
  summary: string;
  impact: string;
  crossLinkStage?: 'stage-6' | 'stage-7' | 'stage-8';
  sourceFiles: readonly SourceReference[];
}

export interface TroubleshootingScenario {
  id: string;
  title: string;
  symptoms: string;
  likelyCauses: readonly string[];
  firstCheck: string;
  expectedEvidence: string;
  nextStep: string;
  safeRecovery: string;
  relatedDashboardIds: readonly string[];
  relatedAlertIds: readonly string[];
  sourceFiles: readonly SourceReference[];
}

export interface Stage9MetadataCounts {
  components: number;
  metrics: number;
  exportedMetrics: number;
  nonExportedMetrics: number;
  dashboards: number;
  totalDashboardPanels: number;
  recordingRules: number;
  alertRules: number;
  criticalAlerts: number;
  warningAlerts: number;
  traceBoundaries: number;
  loggingComponents: number;
  healthChecks: number;
  executionStages: number;
  troubleshootingScenarios: number;
  findings: number;
  uniqueSourceRefs: number;
  uniqueTestRefs: number;
}
