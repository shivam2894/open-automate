import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type {
  AlertRouting,
  AlertRule,
  DashboardDefinition,
  ExecutionObservabilityStage,
  HealthCheckDefinition,
  LoggingComponent,
  MetricDefinition,
  ObservabilityComponent,
  ObservabilityFinding,
  RecordingRule,
  Stage9MetadataCounts,
  TraceBoundary,
  TraceConfiguration,
  TroubleshootingScenario,
} from './observabilityTypes';

export interface Stage9ValidationInput {
  components: readonly ObservabilityComponent[];
  metrics: readonly MetricDefinition[];
  traceConfigs: readonly TraceConfiguration[];
  traceBoundaries: readonly TraceBoundary[];
  loggingComponents: readonly LoggingComponent[];
  dashboards: readonly DashboardDefinition[];
  recordingRules: readonly RecordingRule[];
  alertRules: readonly AlertRule[];
  alertRoutings: readonly AlertRouting[];
  healthChecks: readonly HealthCheckDefinition[];
  executionStages: readonly ExecutionObservabilityStage[];
  findings: readonly ObservabilityFinding[];
  troubleshootingScenarios: readonly TroubleshootingScenario[];
  /** Optional canonical Configuration Explorer IDs passed by caller to avoid circular imports. */
  validConfigIds?: ReadonlySet<string>;
}

export interface Stage9ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage9MetadataCounts;
}

const SECRET_OR_PRIVATE_NET_RE =
  /(?:172\.(?:2[0-9]|3[0-1])\.[0-9]{1,3}\.[0-9]{1,3}|10\.208\.[0-9]{1,3}\.[0-9]{1,3}|cdac\.in|password\s*[:=]\s*['"][^'"]+['"]|owk_boot_[a-zA-Z0-9]{8,}|oat_[a-zA-Z0-9]{8,})/i;

export function validateStage9Metadata(input: Stage9ValidationInput): Stage9ValidationResult {
  const errors: string[] = [];

  const checkUniqueIds = (items: ReadonlyArray<{ id: string }>, label: string) => {
    const seen = new Set<string>();
    for (const item of items) {
      if (!item.id) {
        errors.push(`${label} entry missing id`);
      } else if (seen.has(item.id)) {
        errors.push(`Duplicate ${label} id: ${item.id}`);
      }
      seen.add(item.id);
    }
    return seen;
  };

  const componentIds = checkUniqueIds(input.components, 'component');
  const metricIds = checkUniqueIds(input.metrics, 'metric');
  checkUniqueIds(input.traceConfigs, 'traceConfig');
  checkUniqueIds(input.traceBoundaries, 'traceBoundary');
  checkUniqueIds(input.loggingComponents, 'loggingComponent');
  const dashboardIds = checkUniqueIds(input.dashboards, 'dashboard');
  const recordingRuleIds = checkUniqueIds(input.recordingRules, 'recordingRule');
  const alertRuleIds = checkUniqueIds(input.alertRules, 'alertRule');
  const routingIds = checkUniqueIds(input.alertRoutings, 'alertRouting');
  checkUniqueIds(input.healthChecks, 'healthCheck');
  checkUniqueIds(input.executionStages, 'executionStage');
  checkUniqueIds(input.findings, 'finding');
  checkUniqueIds(input.troubleshootingScenarios, 'troubleshootingScenario');

  if (componentIds.size === 0) errors.push('No observability components defined');

  // Cross-stage configuration-ID validation (when caller supplies canonical CONFIGURATION_ENTRIES IDs)
  if (input.validConfigIds) {
    for (const comp of input.components) {
      const seenCfg = new Set<string>();
      for (const cfgId of comp.relatedConfigIds) {
        if (!cfgId || cfgId.trim().length === 0) {
          errors.push(
            `Cross-stage config validation: observability component '${comp.id}' has empty relatedConfigIds entry`
          );
          continue;
        }
        if (seenCfg.has(cfgId)) {
          errors.push(
            `Cross-stage config validation: duplicate relatedConfigIds entry '${cfgId}' on observability component '${comp.id}'`
          );
        }
        seenCfg.add(cfgId);
        if (!input.validConfigIds.has(cfgId)) {
          errors.push(
            `Cross-stage config validation: observability component '${comp.id}' references unknown configuration ID '${cfgId}'`
          );
        }
      }
    }
  }

  // Unique dashboard UIDs
  const uids = new Set<string>();
  for (const dash of input.dashboards) {
    if (!dash.uid) {
      errors.push(`Dashboard ${dash.id} missing uid`);
    } else if (uids.has(dash.uid)) {
      errors.push(`Duplicate dashboard uid: ${dash.uid}`);
    }
    uids.add(dash.uid);
    for (const mId of dash.relatedMetricIds) {
      if (!metricIds.has(mId)) errors.push(`Dashboard ${dash.id} references unknown metric ${mId}`);
    }
    for (const aId of dash.relatedAlertIds) {
      if (!alertRuleIds.has(aId)) errors.push(`Dashboard ${dash.id} references unknown alert ${aId}`);
    }
  }

  for (const m of input.metrics) {
    for (const dId of m.dashboardIds) {
      if (!dashboardIds.has(dId)) errors.push(`Metric ${m.id} references unknown dashboard ${dId}`);
    }
    for (const aId of m.alertRuleIds) {
      if (!alertRuleIds.has(aId)) errors.push(`Metric ${m.id} references unknown alert ${aId}`);
    }
    if (m.id === 'metric-worker-telemetry-drops' && m.exportStatus !== 'not-exported') {
      errors.push('openautomate_worker_telemetry_drops_total must remain marked not-exported');
    }
    if (m.evidenceStatus === 'runtime-verified') {
      errors.push(`Metric ${m.id} cannot be marked runtime-verified without live Prometheus proof`);
    }
  }

  for (const rr of input.recordingRules) {
    for (const dep of rr.dependsOnRules) {
      if (!recordingRuleIds.has(dep)) errors.push(`Recording rule ${rr.id} references unknown rule ${dep}`);
    }
  }

  for (const ar of input.alertRules) {
    if (!routingIds.has(ar.routingId)) errors.push(`Alert ${ar.id} references unknown routing ${ar.routingId}`);
    for (const dep of ar.dependsOnRules) {
      if (!recordingRuleIds.has(dep)) errors.push(`Alert ${ar.id} references unknown recording rule ${dep}`);
    }
    for (const mId of ar.dependsOnMetrics) {
      if (!metricIds.has(mId)) errors.push(`Alert ${ar.id} references unknown metric ${mId}`);
    }
  }

  for (const ts of input.troubleshootingScenarios) {
    for (const dId of ts.relatedDashboardIds) {
      if (!dashboardIds.has(dId)) errors.push(`Scenario ${ts.id} references unknown dashboard ${dId}`);
    }
    for (const aId of ts.relatedAlertIds) {
      if (!alertRuleIds.has(aId)) errors.push(`Scenario ${ts.id} references unknown alert ${aId}`);
    }
  }

  // Secret / private network literal check
  const serialized = JSON.stringify(input);
  if (SECRET_OR_PRIVATE_NET_RE.test(serialized)) {
    errors.push('Stage 9 metadata contains disallowed secret, private IP, or internal hostname literal');
  }

  const uniqueSources = new Set<string>();
  const uniqueTests = new Set<string>();
  const collectRefs = (refs: ReadonlyArray<{ path: string; symbol?: string; commitSha: string; referenceType: 'entry-point' | 'controller' | 'service' | 'component' | 'entity' | 'migration' | 'config' | 'test' | 'documentation'; lineRange?: { start: number; end: number } }>) => {
    for (const r of refs) {
      const rangeErr = validateSourceReferenceLineRange(r);
      if (rangeErr) errors.push(rangeErr.reason);
      uniqueSources.add(`${r.path}:${r.lineRange?.start ?? 0}-${r.lineRange?.end ?? 0}`);
    }
  };
  input.components.forEach((c) => collectRefs(c.sourceFiles));
  input.metrics.forEach((m) => {
    collectRefs(m.sourceFiles);
    m.relatedTests.forEach((t) => uniqueTests.add(`${t.path}:${t.suiteName}`));
  });
  input.traceConfigs.forEach((c) => collectRefs(c.sourceFiles));
  input.traceBoundaries.forEach((b) => collectRefs(b.sourceFiles));
  input.loggingComponents.forEach((l) => collectRefs(l.sourceFiles));
  input.dashboards.forEach((d) => collectRefs(d.sourceFiles));
  input.recordingRules.forEach((r) => collectRefs(r.sourceFiles));
  input.alertRules.forEach((a) => collectRefs(a.sourceFiles));
  input.alertRoutings.forEach((r) => collectRefs(r.sourceFiles));
  input.healthChecks.forEach((h) => collectRefs(h.sourceFiles));
  input.executionStages.forEach((e) => collectRefs(e.sourceFiles));
  input.findings.forEach((f) => collectRefs(f.sourceFiles));
  input.troubleshootingScenarios.forEach((t) => collectRefs(t.sourceFiles));

  return {
    valid: errors.length === 0,
    errors,
    counts: {
      components: input.components.length,
      metrics: input.metrics.length,
      exportedMetrics: input.metrics.filter((m) => m.exportStatus !== 'not-exported').length,
      nonExportedMetrics: input.metrics.filter((m) => m.exportStatus === 'not-exported').length,
      dashboards: input.dashboards.length,
      totalDashboardPanels: input.dashboards.reduce((sum, d) => sum + d.panelCount, 0),
      recordingRules: input.recordingRules.length,
      alertRules: input.alertRules.length,
      criticalAlerts: input.alertRules.filter((a) => a.severity === 'CRITICAL').length,
      warningAlerts: input.alertRules.filter((a) => a.severity === 'WARNING').length,
      traceBoundaries: input.traceBoundaries.length,
      loggingComponents: input.loggingComponents.length,
      healthChecks: input.healthChecks.length,
      executionStages: input.executionStages.length,
      troubleshootingScenarios: input.troubleshootingScenarios.length,
      findings: input.findings.length,
      uniqueSourceRefs: uniqueSources.size,
      uniqueTestRefs: uniqueTests.size,
    },
  };
}
