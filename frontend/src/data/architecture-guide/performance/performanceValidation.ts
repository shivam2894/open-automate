import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type { SourceReference, SourceReferenceType } from '../types';
import type {
  LoadTestScriptEntry,
  PerformanceAlertRuleEntry,
  PerformanceComponentEntry,
  PerformanceCrossStageLinks,
  PerformanceDashboardEntry,
  PerformanceFailureScenarioEntry,
  PerformanceMetricEntry,
  PerformancePlaybookEntry,
  PrometheusScrapeJobEntry,
  ScalabilityDimensionEntry,
  Stage15CrossStageContext,
  Stage15FindingEntry,
  Stage15ValidationIssue,
  Stage15ValidationResult,
} from './performanceTypes';

export interface Stage15ValidationInput extends Stage15CrossStageContext {
  readonly loadTestScripts: readonly LoadTestScriptEntry[];
  readonly components: readonly PerformanceComponentEntry[];
  readonly metrics: readonly PerformanceMetricEntry[];
  readonly scrapeJobs: readonly PrometheusScrapeJobEntry[];
  readonly dashboards: readonly PerformanceDashboardEntry[];
  readonly alertRules: readonly PerformanceAlertRuleEntry[];
  readonly scalabilityDimensions: readonly ScalabilityDimensionEntry[];
  readonly failureScenarios: readonly PerformanceFailureScenarioEntry[];
  readonly playbooks: readonly PerformancePlaybookEntry[];
  readonly findings: readonly Stage15FindingEntry[];
  readonly getLineCount?: (repoRelativePath: string) => number | null | undefined;
}

const VALID_REF_TYPES = new Set<SourceReferenceType>([
  'entry-point',
  'controller',
  'service',
  'component',
  'entity',
  'migration',
  'config',
  'test',
  'documentation',
]);

const EXPECTED_FINDING_IDS = [
  'F15A-01',
  'F15A-02',
  'F15A-03',
  'F15A-04',
  'F15A-05',
  'F15A-06',
] as const;

const COMMIT_SHA_RE = /^[0-9a-f]{40}$/;
const UNSAFE_SECRET_OR_HOST_RE =
  /\b(?:owk_boot_|owk_sess_|aut_|oat_[ps]_)[A-Za-z0-9_-]{12,}\b|egov-oam\.pune\.cdac\.in|openautomate_devadmin@cdac\.in|password\s*=\s*(?!<|"\s*$)\S{4,}/i;

const isNonEmpty = (value: unknown): value is string =>
  typeof value === 'string' && value.trim().length > 0;

function isSafeRepoPath(relPath: unknown): relPath is string {
  if (!isNonEmpty(relPath)) return false;
  if (relPath.includes('\0') || relPath.startsWith('/') || relPath.startsWith('\\')) return false;
  if (/^[A-Za-z]:/.test(relPath)) return false;
  return !relPath.split(/[\\/]/).some((part) => part === '..');
}

function validateSourceRefs(
  refs: readonly SourceReference[],
  entityId: string,
  errors: Stage15ValidationIssue[],
  getLineCount?: (repoRelativePath: string) => number | null | undefined
): void {
  if (refs.length === 0) {
    errors.push({
      severity: 'error',
      code: 'STAGE15_EMPTY_SOURCE_REFS',
      message: `Entity "${entityId}" must declare at least one SourceReference.`,
      entityId,
    });
    return;
  }

  for (const ref of refs) {
    if (!isSafeRepoPath(ref.path)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_UNSAFE_SOURCE_PATH',
        message: `Entity "${entityId}" has invalid or unsafe sourceRef path "${String(ref.path)}".`,
        entityId,
      });
    }
    if (!COMMIT_SHA_RE.test(ref.commitSha)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_INVALID_COMMIT_SHA',
        message: `Entity "${entityId}" has invalid commitSha "${ref.commitSha}".`,
        entityId,
      });
    }
    if (!VALID_REF_TYPES.has(ref.referenceType)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_INVALID_REF_TYPE',
        message: `Entity "${entityId}" has invalid referenceType "${String(ref.referenceType)}".`,
        entityId,
      });
    }
    if (ref.lineRange) {
      const actualLines = getLineCount ? (getLineCount(ref.path) ?? undefined) : undefined;
      const lineIssue = validateSourceReferenceLineRange(ref, actualLines);
      if (lineIssue) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_INVALID_LINE_RANGE',
          message: `Entity "${entityId}" sourceRef "${ref.path}": ${lineIssue.reason}`,
          entityId,
        });
      }
    }
  }
}

function validateCrossStageLinks(
  links: PerformanceCrossStageLinks,
  entityId: string,
  ctx: Stage15CrossStageContext,
  errors: Stage15ValidationIssue[]
): void {
  const check = (
    ids: readonly string[] | undefined,
    validSet: ReadonlySet<string> | undefined,
    label: string
  ) => {
    if (!ids || !validSet) return;
    for (const id of ids) {
      if (!validSet.has(id)) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_UNKNOWN_CROSS_STAGE_LINK',
          message: `Entity "${entityId}" references unknown ${label} id "${id}".`,
          entityId,
        });
      }
    }
  };
  check(links.stage5Ids, ctx.stage5Ids, 'Stage 5');
  check(links.stage6Ids, ctx.stage6Ids, 'Stage 6');
  check(links.stage8Ids, ctx.stage8Ids, 'Stage 8');
  check(links.stage9Ids, ctx.stage9Ids, 'Stage 9');
  check(links.stage10Ids, ctx.stage10Ids, 'Stage 10');
  check(links.stage12Ids, ctx.stage12Ids, 'Stage 12');
  check(links.stage13Ids, ctx.stage13Ids, 'Stage 13');
  check(links.stage14Ids, ctx.stage14Ids, 'Stage 14');
}

function collectUniqueIds<T extends { readonly id: string }>(
  items: readonly T[],
  label: string,
  errors: Stage15ValidationIssue[]
): Set<string> {
  const seen = new Set<string>();
  for (const item of items) {
    if (!isNonEmpty(item.id)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_EMPTY_ID',
        message: `${label} contains an entry with an empty id.`,
      });
      continue;
    }
    if (seen.has(item.id)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_DUPLICATE_ID',
        message: `Duplicate ${label} id "${item.id}".`,
        entityId: item.id,
      });
    }
    seen.add(item.id);
  }
  return seen;
}

/**
 * Validates Stage 15B Performance, Load Testing & Scalability metadata against anti-fabrication rules.
 */
export function validateStage15Metadata(input: Stage15ValidationInput): Stage15ValidationResult {
  const errors: Stage15ValidationIssue[] = [];
  const warnings: Stage15ValidationIssue[] = [];

  // 1. Findings (all 6 Stage 15A findings must be preserved)
  const findingIds = collectUniqueIds(input.findings, 'finding', errors);
  for (const expectedId of EXPECTED_FINDING_IDS) {
    if (!findingIds.has(expectedId)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_MISSING_FINDING',
        message: `Missing required Stage 15A finding "${expectedId}".`,
        entityId: expectedId,
      });
    }
  }
  for (const f of input.findings) {
    validateSourceRefs(f.sourceRefs, f.id, errors, input.getLineCount);
  }

  // 2. Load Test Scripts
  collectUniqueIds(input.loadTestScripts, 'load test script', errors);
  for (const script of input.loadTestScripts) {
    if (!isSafeRepoPath(script.filePath)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_UNSAFE_SCRIPT_PATH',
        message: `Script "${script.id}" has unsafe filePath "${script.filePath}".`,
        entityId: script.id,
      });
    }
    if (
      script.executionStatus === 'executed-with-results' &&
      script.retainedResultArtifacts.length === 0
    ) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_FALSE_EXECUTION_CLAIM',
        message: `Script "${script.id}" claims executed-with-results without retainedResultArtifacts.`,
        entityId: script.id,
      });
    }
    for (const fid of script.findingIds) {
      if (!findingIds.has(fid)) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_UNKNOWN_FINDING_REF',
          message: `Script "${script.id}" references unknown finding "${fid}".`,
          entityId: script.id,
        });
      }
    }
    validateCrossStageLinks(script.crossStageLinks, script.id, input, errors);
    validateSourceRefs(script.sourceRefs, script.id, errors, input.getLineCount);
  }

  // 3. Components
  collectUniqueIds(input.components, 'performance component', errors);
  for (const comp of input.components) {
    validateCrossStageLinks(comp.crossStageLinks, comp.id, input, errors);
    validateSourceRefs(comp.sourceRefs, comp.id, errors, input.getLineCount);
  }

  // 4. Dashboards, Scrape Jobs, Alert Rules, Metrics
  collectUniqueIds(input.scrapeJobs, 'Prometheus scrape job', errors);
  for (const job of input.scrapeJobs) {
    validateSourceRefs(job.sourceRefs, job.id, errors, input.getLineCount);
  }

  collectUniqueIds(input.dashboards, 'Grafana dashboard', errors);
  const dashboardFiles = new Set(input.dashboards.map((d) => d.fileName));
  for (const dash of input.dashboards) {
    if (!isSafeRepoPath(dash.filePath)) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_UNSAFE_DASHBOARD_PATH',
        message: `Dashboard "${dash.id}" has unsafe filePath "${dash.filePath}".`,
        entityId: dash.id,
      });
    }
    validateSourceRefs(dash.sourceRefs, dash.id, errors, input.getLineCount);
  }

  collectUniqueIds(input.alertRules, 'Prometheus alert rule', errors);
  const alertNames = new Set(input.alertRules.map((a) => a.alertName));
  for (const alert of input.alertRules) {
    validateSourceRefs(alert.sourceRefs, alert.id, errors, input.getLineCount);
  }

  collectUniqueIds(input.metrics, 'performance metric', errors);
  for (const metric of input.metrics) {
    if (metric.exported && !metric.instrumented) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_INVALID_METRIC_LIFECYCLE',
        message: `Metric "${metric.id}" cannot be exported without being instrumented.`,
        entityId: metric.id,
      });
    }
    if (metric.module === 'worker' && metric.scraped) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_WORKER_SCRAPE_UNSUPPORTED',
        message: `Worker metric "${metric.id}" cannot be marked scraped=true (workers lack direct Prometheus scrape endpoint).`,
        entityId: metric.id,
      });
    }
    if (metric.dashboarded && metric.dashboardRefs.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_DASHBOARDED_WITHOUT_REF',
        message: `Metric "${metric.id}" is marked dashboarded=true without dashboardRefs.`,
        entityId: metric.id,
      });
    }
    for (const dRef of metric.dashboardRefs) {
      if (!dashboardFiles.has(dRef)) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_UNKNOWN_DASHBOARD_REF',
          message: `Metric "${metric.id}" references unknown dashboard "${dRef}".`,
          entityId: metric.id,
        });
      }
    }
    if (metric.alerted && metric.alertNames.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_ALERTED_WITHOUT_NAME',
        message: `Metric "${metric.id}" is marked alerted=true without alertNames.`,
        entityId: metric.id,
      });
    }
    for (const aName of metric.alertNames) {
      if (!alertNames.has(aName)) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_UNKNOWN_ALERT_REF',
          message: `Metric "${metric.id}" references unknown alert "${aName}".`,
          entityId: metric.id,
        });
      }
    }
    validateSourceRefs(metric.sourceRefs, metric.id, errors, input.getLineCount);
  }

  // 5. Scalability Dimensions
  collectUniqueIds(input.scalabilityDimensions, 'scalability dimension', errors);
  for (const dim of input.scalabilityDimensions) {
    if (dim.unknownCapacities.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_MISSING_SCALABILITY_UNKNOWNS',
        message: `Scalability dimension "${dim.id}" must explicitly list unknownCapacities.`,
        entityId: dim.id,
      });
    }
    validateCrossStageLinks(dim.crossStageLinks, dim.id, input, errors);
    validateSourceRefs(dim.sourceRefs, dim.id, errors, input.getLineCount);
  }

  // 6. Failure Scenarios
  collectUniqueIds(input.failureScenarios, 'performance failure scenario', errors);
  for (const sc of input.failureScenarios) {
    for (const aName of sc.relatedAlertNames) {
      if (!alertNames.has(aName)) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_UNKNOWN_ALERT_REF',
          message: `Failure scenario "${sc.id}" references unknown alert "${aName}".`,
          entityId: sc.id,
        });
      }
    }
    validateCrossStageLinks(sc.crossStageLinks, sc.id, input, errors);
    validateSourceRefs(sc.sourceRefs, sc.id, errors, input.getLineCount);
  }

  // 7. Playbooks
  collectUniqueIds(input.playbooks, 'performance playbook', errors);
  for (const pb of input.playbooks) {
    if (pb.safePlaceholderCommands.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE15_EMPTY_PLAYBOOK_COMMANDS',
        message: `Playbook "${pb.id}" must provide at least one safePlaceholderCommand.`,
        entityId: pb.id,
      });
    }
    for (const cmd of pb.safePlaceholderCommands) {
      if (UNSAFE_SECRET_OR_HOST_RE.test(cmd)) {
        errors.push({
          severity: 'error',
          code: 'STAGE15_UNSAFE_PLAYBOOK_COMMAND',
          message: `Playbook "${pb.id}" contains hardcoded credentials, tokens, or external default host.`,
          entityId: pb.id,
        });
      }
    }
    validateSourceRefs(pb.sourceRefs, pb.id, errors, input.getLineCount);
  }

  return {
    valid: errors.length === 0,
    errors,
    warnings,
  };
}
