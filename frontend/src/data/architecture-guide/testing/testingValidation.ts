import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type { SourceReference, SourceReferenceType } from '../types';
import type {
  CiQualityGapFinding,
  CiQualityGateStage,
  Stage14CrossStageContext,
  Stage14ValidationIssue,
  Stage14ValidationResult,
  TestInfrastructureItem,
  TestSuiteEntry,
  TestTraceabilityEntry,
  TestingCrossStageLinks,
  TestingPlaybookEntry,
  TestingSurfaceId,
  TestingSurfaceSummary,
} from './testingTypes';

export interface Stage14ValidationInput extends Stage14CrossStageContext {
  readonly surfaces: readonly TestingSurfaceSummary[];
  readonly suites: readonly TestSuiteEntry[];
  readonly infrastructure: readonly TestInfrastructureItem[];
  readonly ciStages: readonly CiQualityGateStage[];
  readonly ciFindings: readonly CiQualityGapFinding[];
  readonly traceability: readonly TestTraceabilityEntry[];
  readonly playbooks: readonly TestingPlaybookEntry[];
  readonly getLineCount?: (repoRelativePath: string) => number | null | undefined;
}

const VALID_SURFACE_IDS = new Set<TestingSurfaceId>([
  'backend',
  'execution-core',
  'worker',
  'frontend',
  'extension',
  'ops-and-load',
]);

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

const COMMIT_SHA_RE = /^[0-9a-f]{40}$/;
const UNSAFE_SECRET_RE = /\b(?:owk_boot_|owk_sess_|aut_|oat_[ps]_)[A-Za-z0-9_-]{12,}\b/;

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
  errors: Stage14ValidationIssue[],
  getLineCount?: (repoRelativePath: string) => number | null | undefined
): void {
  if (refs.length === 0) {
    errors.push({
      severity: 'error',
      code: 'STAGE14_EMPTY_SOURCE_REFS',
      message: `Entity "${entityId}" must declare at least one SourceReference.`,
      entityId,
    });
    return;
  }

  for (const ref of refs) {
    if (!isSafeRepoPath(ref.path)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_UNSAFE_SOURCE_PATH',
        message: `Entity "${entityId}" has invalid or unsafe sourceRef path "${String(ref.path)}".`,
        entityId,
      });
    }
    if (!COMMIT_SHA_RE.test(ref.commitSha)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_INVALID_COMMIT_SHA',
        message: `Entity "${entityId}" has invalid commitSha "${ref.commitSha}".`,
        entityId,
      });
    }
    if (!VALID_REF_TYPES.has(ref.referenceType)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_INVALID_REF_TYPE',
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
          code: 'STAGE14_INVALID_LINE_RANGE',
          message: `Entity "${entityId}" sourceRef "${ref.path}": ${lineIssue.reason}`,
          entityId,
        });
      }
    }
  }
}

function validateCrossStageLinks(
  links: TestingCrossStageLinks,
  entityId: string,
  ctx: Stage14CrossStageContext,
  errors: Stage14ValidationIssue[]
): void {
  const checkSet = (
    ids: readonly string[] | undefined,
    validSet: ReadonlySet<string> | undefined,
    label: string
  ) => {
    if (!ids || !validSet) return;
    for (const id of ids) {
      if (!validSet.has(id)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_CROSS_STAGE_LINK',
          message: `Entity "${entityId}" references unknown ${label} id "${id}".`,
          entityId,
        });
      }
    }
  };

  checkSet(links.components, ctx.componentIds, 'component');
  checkSet(links.apis, ctx.apiEndpointIds, 'API endpoint');
  checkSet(links.security, ctx.securityComponentIds, 'security');
  checkSet(links.observability, ctx.observabilityIds, 'observability');
  checkSet(links.deployment, ctx.deploymentServiceIds, 'deployment');
  checkSet(links.troubleshooting, ctx.troubleshootingScenarioIds, 'troubleshooting');
  checkSet(links.decisions, ctx.decisionIds, 'decision');
}

function collectUniqueIds<T extends { readonly id: string }>(
  items: readonly T[],
  label: string,
  errors: Stage14ValidationIssue[]
): Set<string> {
  const seen = new Set<string>();
  for (const item of items) {
    if (!isNonEmpty(item.id)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_EMPTY_ID',
        message: `${label} contains an entry with an empty id.`,
      });
      continue;
    }
    if (seen.has(item.id)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_DUPLICATE_ID',
        message: `Duplicate ${label} id "${item.id}".`,
        entityId: item.id,
      });
    }
    seen.add(item.id);
  }
  return seen;
}

/**
 * Validates all Stage 14B Testing & Quality Engineering metadata catalogs.
 */
export function validateStage14Metadata(input: Stage14ValidationInput): Stage14ValidationResult {
  const errors: Stage14ValidationIssue[] = [];
  const warnings: Stage14ValidationIssue[] = [];

  // 1. Surfaces: inventory reconciliation & mutually exclusive primary categories
  const surfaceIds = collectUniqueIds(input.surfaces, 'testing surface', errors);
  if (input.surfaces.length === 0) {
    errors.push({
      severity: 'error',
      code: 'STAGE14_EMPTY_SURFACES',
      message: 'TESTING_SURFACES must not be empty.',
    });
  }

  for (const surface of input.surfaces) {
    if (!VALID_SURFACE_IDS.has(surface.id)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_INVALID_SURFACE_ID',
        message: `Invalid testing surface id "${String(surface.id)}".`,
        entityId: surface.id,
      });
    }
    if (surface.totalTestFiles < 0 || surface.caseMetric.count < 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_NEGATIVE_COUNT',
        message: `Surface "${surface.id}" cannot have negative file or case counts.`,
        entityId: surface.id,
      });
    }
    const seenCats = new Set<string>();
    let categorySum = 0;
    for (const cat of surface.primaryCategories) {
      if (cat.fileCount < 0) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_NEGATIVE_CATEGORY_COUNT',
          message: `Surface "${surface.id}" category "${cat.category}" has negative fileCount.`,
          entityId: surface.id,
        });
      }
      if (seenCats.has(cat.category)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_DUPLICATE_PRIMARY_CATEGORY',
          message: `Surface "${surface.id}" duplicates primary category "${cat.category}".`,
          entityId: surface.id,
        });
      }
      seenCats.add(cat.category);
      categorySum += cat.fileCount;
    }
    if (categorySum !== surface.totalTestFiles) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_INVENTORY_MISMATCH',
        message: `Surface "${surface.id}" primaryCategories sum (${categorySum}) does not equal totalTestFiles (${surface.totalTestFiles}).`,
        entityId: surface.id,
      });
    }
    if (surface.runners.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_MISSING_RUNNERS',
        message: `Surface "${surface.id}" must declare at least one execution runner.`,
        entityId: surface.id,
      });
    }
    validateSourceRefs(surface.sourceRefs, surface.id, errors, input.getLineCount);
  }

  // 2. Infrastructure
  const infraIds = collectUniqueIds(input.infrastructure, 'test infrastructure item', errors);
  for (const infra of input.infrastructure) {
    if (infra.surfaces.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_INFRA_EMPTY_SURFACES',
        message: `Infrastructure "${infra.id}" must reference at least one surface.`,
        entityId: infra.id,
      });
    }
    for (const sid of infra.surfaces) {
      if (!surfaceIds.has(sid)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_SURFACE_REF',
          message: `Infrastructure "${infra.id}" references unknown surface "${sid}".`,
          entityId: infra.id,
        });
      }
    }
    validateSourceRefs(infra.sourceRefs, infra.id, errors, input.getLineCount);
  }

  // 3. Test Suites
  const suiteIds = collectUniqueIds(input.suites, 'test suite', errors);
  for (const suite of input.suites) {
    if (!surfaceIds.has(suite.surfaceId)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_UNKNOWN_SURFACE_REF',
        message: `Suite "${suite.id}" references unknown surface "${suite.surfaceId}".`,
        entityId: suite.id,
      });
    }
    if (!isSafeRepoPath(suite.filePath)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_UNSAFE_SUITE_PATH',
        message: `Suite "${suite.id}" has invalid filePath "${suite.filePath}".`,
        entityId: suite.id,
      });
    }
    if (!isNonEmpty(suite.selectionCriteria)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_MISSING_SELECTION_CRITERIA',
        message: `Suite "${suite.id}" must state selectionCriteria.`,
        entityId: suite.id,
      });
    }
    for (const depId of suite.infrastructureDependencies) {
      if (!infraIds.has(depId)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_INFRA_REF',
          message: `Suite "${suite.id}" references unknown infrastructure "${depId}".`,
          entityId: suite.id,
        });
      }
    }
    validateCrossStageLinks(suite.crossStageLinks, suite.id, input, errors);
    validateSourceRefs(suite.sourceRefs, suite.id, errors, input.getLineCount);
  }

  // 4. CI Stages & Gap Findings
  const ciStageIds = collectUniqueIds(input.ciStages, 'CI quality gate stage', errors);
  const seenStageNumbers = new Set<number>();
  for (const stage of input.ciStages) {
    if (stage.stageNumber < 1 || !Number.isInteger(stage.stageNumber)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_INVALID_STAGE_NUMBER',
        message: `CI stage "${stage.id}" has invalid stageNumber ${stage.stageNumber}.`,
        entityId: stage.id,
      });
    }
    if (seenStageNumbers.has(stage.stageNumber)) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_DUPLICATE_STAGE_NUMBER',
        message: `Duplicate CI stageNumber ${stage.stageNumber} on "${stage.id}".`,
        entityId: stage.id,
      });
    }
    seenStageNumbers.add(stage.stageNumber);
    if (stage.commands.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_EMPTY_CI_COMMANDS',
        message: `CI stage "${stage.id}" must declare at least one command.`,
        entityId: stage.id,
      });
    }
    validateSourceRefs(stage.sourceRefs, stage.id, errors, input.getLineCount);
  }

  collectUniqueIds(input.ciFindings, 'CI quality gap finding', errors);
  for (const finding of input.ciFindings) {
    for (const sid of finding.affectedSurfaces) {
      if (!surfaceIds.has(sid)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_SURFACE_REF',
          message: `CI finding "${finding.id}" references unknown surface "${sid}".`,
          entityId: finding.id,
        });
      }
    }
    validateSourceRefs(finding.sourceRefs, finding.id, errors, input.getLineCount);
  }

  // 5. Traceability
  collectUniqueIds(input.traceability, 'traceability entry', errors);
  for (const entry of input.traceability) {
    if (entry.testSuiteIds.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_TRACEABILITY_NO_SUITES',
        message: `Traceability entry "${entry.id}" must reference at least one testSuiteId.`,
        entityId: entry.id,
      });
    }
    for (const suiteId of entry.testSuiteIds) {
      if (!suiteIds.has(suiteId)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_SUITE_REF',
          message: `Traceability entry "${entry.id}" references unknown testSuiteId "${suiteId}".`,
          entityId: entry.id,
        });
      }
    }
    for (const stageId of entry.ciGateStageIds) {
      if (!ciStageIds.has(stageId)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_CI_STAGE_REF',
          message: `Traceability entry "${entry.id}" references unknown ciGateStageId "${stageId}".`,
          entityId: entry.id,
        });
      }
    }
    for (const extraPath of entry.additionalTestFiles) {
      if (!isSafeRepoPath(extraPath)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNSAFE_TEST_PATH',
          message: `Traceability entry "${entry.id}" has invalid additionalTestFiles path "${extraPath}".`,
          entityId: entry.id,
        });
      }
    }
    if (
      (entry.verificationStatus === 'partially-verified' ||
        entry.verificationStatus === 'not-found-in-current-repository') &&
      !isNonEmpty(entry.gapNote)
    ) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_MISSING_GAP_NOTE',
        message: `Traceability entry "${entry.id}" with status "${entry.verificationStatus}" must provide a gapNote.`,
        entityId: entry.id,
      });
    }
    validateCrossStageLinks(entry.crossStageLinks, entry.id, input, errors);
    validateSourceRefs(entry.sourceRefs, entry.id, errors, input.getLineCount);
  }

  // 6. Playbooks
  collectUniqueIds(input.playbooks, 'testing playbook', errors);
  for (const playbook of input.playbooks) {
    if (playbook.commands.length === 0) {
      errors.push({
        severity: 'error',
        code: 'STAGE14_EMPTY_PLAYBOOK_COMMANDS',
        message: `Playbook "${playbook.id}" must provide at least one command.`,
        entityId: playbook.id,
      });
    }
    for (const sid of playbook.surfaces) {
      if (!surfaceIds.has(sid)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNKNOWN_SURFACE_REF',
          message: `Playbook "${playbook.id}" references unknown surface "${sid}".`,
          entityId: playbook.id,
        });
      }
    }
    for (const cmd of playbook.commands) {
      if (UNSAFE_SECRET_RE.test(cmd)) {
        errors.push({
          severity: 'error',
          code: 'STAGE14_UNSAFE_TOKEN_IN_PLAYBOOK',
          message: `Playbook "${playbook.id}" contains a realistic token literal.`,
          entityId: playbook.id,
        });
      }
    }
    validateSourceRefs(playbook.sourceRefs, playbook.id, errors, input.getLineCount);
  }

  return {
    valid: errors.length === 0,
    errors,
    warnings,
  };
}
