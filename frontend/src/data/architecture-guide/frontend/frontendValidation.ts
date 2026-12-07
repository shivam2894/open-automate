import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type { SourceReference } from '../types';
import type {
  FrontendAccessibilityEntry,
  FrontendApiModuleEntry,
  FrontendAppEntry,
  FrontendAuthSecurityEntry,
  FrontendBootstrapStep,
  FrontendBuildDeployEntry,
  FrontendCommandEntry,
  FrontendCrossStageLink,
  FrontendDataFlowEntry,
  FrontendDesignSystemEntry,
  FrontendDiagramSpec,
  FrontendDirectoryEntry,
  FrontendErrorResilienceEntry,
  FrontendFormPatternEntry,
  FrontendRealtimeChannelEntry,
  FrontendRouteEntry,
  FrontendRouteReconciliation,
  FrontendStateMechanismEntry,
  FrontendTestingMetrics,
  FrontendTestingTopicEntry,
  FrontendWorkflowPlaybook,
  Stage16EvidenceStatus,
  Stage16FindingEntry,
  Stage16ValidationIssue,
  Stage16ValidationResult,
} from './frontendTypes';

export interface Stage16ValidationInput {
  readonly applications: readonly FrontendAppEntry[];
  readonly directories: readonly FrontendDirectoryEntry[];
  readonly routeReconciliation: FrontendRouteReconciliation;
  readonly routes: readonly FrontendRouteEntry[];
  readonly bootstrapSteps: readonly FrontendBootstrapStep[];
  readonly authSecurity: readonly FrontendAuthSecurityEntry[];
  readonly stateMechanisms: readonly FrontendStateMechanismEntry[];
  readonly apiModules: readonly FrontendApiModuleEntry[];
  readonly dataFlows: readonly FrontendDataFlowEntry[];
  readonly designSystem: readonly FrontendDesignSystemEntry[];
  readonly formPatterns: readonly FrontendFormPatternEntry[];
  readonly realtimeChannels: readonly FrontendRealtimeChannelEntry[];
  readonly errorHandling: readonly FrontendErrorResilienceEntry[];
  readonly findings: readonly Stage16FindingEntry[];
  readonly testingMetrics: FrontendTestingMetrics;
  readonly testingTopics: readonly FrontendTestingTopicEntry[];
  readonly buildDeployment: readonly FrontendBuildDeployEntry[];
  readonly accessibility: readonly FrontendAccessibilityEntry[];
  readonly commands: readonly FrontendCommandEntry[];
  readonly workflows: readonly FrontendWorkflowPlaybook[];
  readonly diagrams: readonly FrontendDiagramSpec[];
  readonly crossStageLinks: readonly FrontendCrossStageLink[];
  readonly crossStageTargets?: Readonly<Record<string, ReadonlySet<string>>>;
  readonly validGuideTabs?: ReadonlySet<string>;
  readonly validSubTabsByTab?: Readonly<Record<string, ReadonlySet<string>>>;
  readonly getLineCount?: (repoRelativePath: string) => number | null | undefined;
}

const VALID_EVIDENCE_STATUSES = new Set<Stage16EvidenceStatus>([
  'VERIFIED',
  'PARTIALLY VERIFIED',
  'HISTORICAL CONTEXT',
  'NOT VERIFIED',
  'NOT FOUND IN CURRENT REPOSITORY',
]);

const VALID_SEVERITIES = new Set(['high', 'medium', 'low']);
const VALID_FINDING_STATUSES = new Set(['open-documented-gap']);
const COMMIT_SHA_RE = /^[0-9a-f]{40}$/;
const UNSAFE_SECRET_RE =
  /\b(?:owk_boot_|owk_sess_|aut_|oat_[ps]_)[A-Za-z0-9_-]{12,}\b|password\s*=\s*(?!<|"\s*$)\S{4,}|Bearer\s+[A-Za-z0-9._-]{16,}/i;

const isNonEmpty = (value: unknown): value is string =>
  typeof value === 'string' && value.trim().length > 0;

function checkNoSecret(text: string, entityId: string, errors: Stage16ValidationIssue[]): void {
  if (UNSAFE_SECRET_RE.test(text)) {
    errors.push({
      severity: 'error',
      code: 'STAGE16_SECRET_LEAK',
      message: `Entity "${entityId}" contains a secret-like or credential pattern.`,
      entityId,
    });
  }
}

function validateRefs(
  refs: readonly SourceReference[],
  entityId: string,
  evidenceStatus: Stage16EvidenceStatus,
  errors: Stage16ValidationIssue[],
  getLineCount?: (repoRelativePath: string) => number | null | undefined,
  negativeExplanation?: string
): void {
  const isNegativeOrHistorical =
    evidenceStatus === 'NOT FOUND IN CURRENT REPOSITORY' ||
    evidenceStatus === 'HISTORICAL CONTEXT' ||
    evidenceStatus === 'NOT VERIFIED';

  if (refs.length === 0) {
    if (isNegativeOrHistorical) {
      if (!isNonEmpty(negativeExplanation)) {
        errors.push({
          severity: 'error',
          code: 'STAGE16_MISSING_NEGATIVE_EXPLANATION',
          message: `Entity "${entityId}" has status "${evidenceStatus}" with no sourceRefs and must explain how absence/historical status was verified.`,
          entityId,
        });
      }
      return;
    }
    errors.push({
      severity: 'error',
      code: 'STAGE16_EMPTY_SOURCE_REFS',
      message: `Entity "${entityId}" (${evidenceStatus}) must declare at least one SourceReference.`,
      entityId,
    });
    return;
  }

  for (const ref of refs) {
    if (!COMMIT_SHA_RE.test(ref.commitSha)) {
      errors.push({
        severity: 'error',
        code: 'STAGE16_INVALID_COMMIT_SHA',
        message: `Entity "${entityId}" has invalid commitSha "${ref.commitSha}".`,
        entityId,
      });
    }
    const lineCount = getLineCount ? getLineCount(ref.path) ?? undefined : undefined;
    const err = validateSourceReferenceLineRange(ref, lineCount);
    if (err) {
      errors.push({
        severity: 'error',
        code: 'STAGE16_INVALID_SOURCE_REF',
        message: `Entity "${entityId}": ${err.reason}`,
        entityId,
      });
    }
  }
}

export function validateStage16Metadata(input: Stage16ValidationInput): Stage16ValidationResult {
  const errors: Stage16ValidationIssue[] = [];
  const warnings: Stage16ValidationIssue[] = [];
  const seenIds = new Set<string>();

  const registerId = (id: string, kind: string) => {
    if (!isNonEmpty(id)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_ID', message: `Blank ID in ${kind}.` });
      return;
    }
    if (seenIds.has(id)) {
      errors.push({ severity: 'error', code: 'STAGE16_DUPLICATE_ID', message: `Duplicate Stage 16 ID "${id}" (${kind}).`, entityId: id });
    }
    seenIds.add(id);
  };

  const checkEvidence = (status: Stage16EvidenceStatus, entityId: string) => {
    if (!VALID_EVIDENCE_STATUSES.has(status)) {
      errors.push({
        severity: 'error',
        code: 'STAGE16_INVALID_EVIDENCE_STATUS',
        message: `Entity "${entityId}" has invalid evidenceStatus "${String(status)}".`,
        entityId,
      });
    }
  };

  // Applications
  for (const app of input.applications) {
    registerId(app.id, 'applications');
    checkEvidence(app.evidenceStatus, app.id);
    if (!isNonEmpty(app.plainLanguageSummary)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_EXPLANATION', message: `App "${app.id}" missing plainLanguageSummary.`, entityId: app.id });
    }
    checkNoSecret(JSON.stringify(app), app.id, errors);
    validateRefs(app.sourceRefs, app.id, app.evidenceStatus, errors, input.getLineCount, app.absenceOrHistoricalNote);
  }

  // Directories
  for (const dir of input.directories) {
    registerId(dir.id, 'directories');
    checkEvidence(dir.evidenceStatus, dir.id);
    if (!isNonEmpty(dir.responsibility) || !isNonEmpty(dir.countDefinition)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_EXPLANATION', message: `Directory "${dir.id}" missing responsibility or countDefinition.`, entityId: dir.id });
    }
    validateRefs(dir.sourceRefs, dir.id, dir.evidenceStatus, errors, input.getLineCount);
  }

  // Route Reconciliation & Routes
  const rr = input.routeReconciliation;
  if (rr.wrapperRouteElements + rr.leafRouteElements !== rr.totalRouteElementsInAppTsx) {
    errors.push({
      severity: 'error',
      code: 'STAGE16_ROUTE_RECONCILIATION_MISMATCH',
      message: `Route reconciliation mismatch: wrapper (${rr.wrapperRouteElements}) + leaf (${rr.leafRouteElements}) != total (${rr.totalRouteElementsInAppTsx}).`,
    });
  }
  if (rr.concreteNavigablePaths + rr.catchAllFallbackRoutes !== rr.leafRouteElements) {
    errors.push({
      severity: 'error',
      code: 'STAGE16_ROUTE_LEAF_MISMATCH',
      message: `Leaf route mismatch: concrete (${rr.concreteNavigablePaths}) + catchAll (${rr.catchAllFallbackRoutes}) != leaf (${rr.leafRouteElements}).`,
    });
  }
  if (rr.topLevelPageFiles + rr.adminSubdirPageFiles !== rr.pageComponentFilesTotal) {
    errors.push({
      severity: 'error',
      code: 'STAGE16_PAGE_COUNT_MISMATCH',
      message: `Page file mismatch: topLevel (${rr.topLevelPageFiles}) + admin (${rr.adminSubdirPageFiles}) != total (${rr.pageComponentFilesTotal}).`,
    });
  }
  const concreteRoutes = input.routes.filter((r) => r.routeKind !== 'catch-all');
  const catchAllRoutes = input.routes.filter((r) => r.routeKind === 'catch-all');
  if (concreteRoutes.length !== rr.concreteNavigablePaths || catchAllRoutes.length !== rr.catchAllFallbackRoutes) {
    errors.push({
      severity: 'error',
      code: 'STAGE16_ROUTE_CATALOG_COUNT_MISMATCH',
      message: `Route catalog entries (${concreteRoutes.length} concrete, ${catchAllRoutes.length} catch-all) do not match reconciliation (${rr.concreteNavigablePaths}, ${rr.catchAllFallbackRoutes}).`,
    });
  }
  for (const r of input.routes) {
    registerId(r.id, 'routes');
    checkEvidence(r.evidenceStatus, r.id);
    if (!isNonEmpty(r.path) || !isNonEmpty(r.targetComponent) || !isNonEmpty(r.plainLanguagePurpose)) {
      errors.push({ severity: 'error', code: 'STAGE16_INVALID_ROUTE', message: `Route "${r.id}" missing required fields.`, entityId: r.id });
    }
    validateRefs(r.sourceRefs, r.id, r.evidenceStatus, errors, input.getLineCount);
  }

  // Bootstrap, Auth, State, APIs, DataFlows, DS, Forms, Realtime, ErrorHandling
  for (const b of input.bootstrapSteps) {
    registerId(b.id, 'bootstrapSteps');
    checkEvidence(b.evidenceStatus, b.id);
    if (!isNonEmpty(b.plainLanguageExplanation)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_EXPLANATION', message: `Bootstrap "${b.id}" missing explanation.`, entityId: b.id });
    }
    validateRefs(b.sourceRefs, b.id, b.evidenceStatus, errors, input.getLineCount);
  }

  for (const a of input.authSecurity) {
    registerId(a.id, 'authSecurity');
    checkEvidence(a.evidenceStatus, a.id);
    checkNoSecret(JSON.stringify(a), a.id, errors);
    if (!isNonEmpty(a.plainLanguageExplanation) || !isNonEmpty(a.backendAuthorityBoundary)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_EXPLANATION', message: `Auth "${a.id}" missing explanation or backend boundary.`, entityId: a.id });
    }
    validateRefs(a.sourceRefs, a.id, a.evidenceStatus, errors, input.getLineCount);
  }

  for (const s of input.stateMechanisms) {
    registerId(s.id, 'stateMechanisms');
    checkEvidence(s.evidenceStatus, s.id);
    if (!isNonEmpty(s.purpose)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_EXPLANATION', message: `State "${s.id}" missing purpose.`, entityId: s.id });
    }
    validateRefs(s.sourceRefs, s.id, s.evidenceStatus, errors, input.getLineCount);
  }

  for (const mod of input.apiModules) {
    registerId(mod.id, 'apiModules');
    checkEvidence(mod.evidenceStatus, mod.id);
    if (!isNonEmpty(mod.filePath) || !isNonEmpty(mod.exportedSurface)) {
      errors.push({ severity: 'error', code: 'STAGE16_INVALID_API_MODULE', message: `API module "${mod.id}" missing filePath or exportedSurface.`, entityId: mod.id });
    }
    validateRefs(mod.sourceRefs, mod.id, mod.evidenceStatus, errors, input.getLineCount);
  }

  for (const flow of input.dataFlows) {
    registerId(flow.id, 'dataFlows');
    checkEvidence(flow.evidenceStatus, flow.id);
    if (flow.steps.length < 5) {
      errors.push({ severity: 'error', code: 'STAGE16_INCOMPLETE_DATA_FLOW', message: `Flow "${flow.id}" must trace end-to-end steps.`, entityId: flow.id });
    }
    validateRefs(flow.sourceRefs, flow.id, flow.evidenceStatus, errors, input.getLineCount);
  }

  for (const ds of input.designSystem) {
    registerId(ds.id, 'designSystem');
    checkEvidence(ds.evidenceStatus, ds.id);
    validateRefs(ds.sourceRefs, ds.id, ds.evidenceStatus, errors, input.getLineCount);
  }

  for (const fp of input.formPatterns) {
    registerId(fp.id, 'formPatterns');
    checkEvidence(fp.evidenceStatus, fp.id);
    validateRefs(fp.sourceRefs, fp.id, fp.evidenceStatus, errors, input.getLineCount);
  }

  for (const rt of input.realtimeChannels) {
    registerId(rt.id, 'realtimeChannels');
    checkEvidence(rt.evidenceStatus, rt.id);
    if (!isNonEmpty(rt.backendRabbitMqDistinction)) {
      errors.push({ severity: 'error', code: 'STAGE16_MISSING_DISTINCTION', message: `Realtime "${rt.id}" missing backendRabbitMqDistinction.`, entityId: rt.id });
    }
    validateRefs(rt.sourceRefs, rt.id, rt.evidenceStatus, errors, input.getLineCount);
  }

  for (const eh of input.errorHandling) {
    registerId(eh.id, 'errorHandling');
    checkEvidence(eh.evidenceStatus, eh.id);
    validateRefs(eh.sourceRefs, eh.id, eh.evidenceStatus, errors, input.getLineCount);
  }

  // Findings (F16A-01..12)
  for (const f of input.findings) {
    registerId(f.id, 'findings');
    checkEvidence(f.evidenceStatus, f.id);
    if (!VALID_SEVERITIES.has(f.severity)) {
      errors.push({ severity: 'error', code: 'STAGE16_INVALID_FINDING_SEVERITY', message: `Finding "${f.id}" has invalid severity "${String(f.severity)}".`, entityId: f.id });
    }
    if (!VALID_FINDING_STATUSES.has(f.status)) {
      errors.push({ severity: 'error', code: 'STAGE16_INVALID_FINDING_STATUS', message: `Finding "${f.id}" has invalid status "${String(f.status)}".`, entityId: f.id });
    }
    if (!isNonEmpty(f.summary) || !isNonEmpty(f.impact)) {
      errors.push({ severity: 'error', code: 'STAGE16_EMPTY_EXPLANATION', message: `Finding "${f.id}" missing summary or impact.`, entityId: f.id });
    }
    validateRefs(f.sourceRefs, f.id, f.evidenceStatus, errors, input.getLineCount);
  }

  // Testing Metrics & Topics
  if (input.testingMetrics.executedTestCases < input.testingMetrics.declaredTestCalls) {
    errors.push({
      severity: 'error',
      code: 'STAGE16_INVALID_TEST_COUNTS',
      message: 'executedTestCases cannot be less than declaredTestCalls.',
    });
  }
  validateRefs(input.testingMetrics.sourceRefs, 'testing-metrics', input.testingMetrics.evidenceStatus, errors, input.getLineCount);
  for (const tt of input.testingTopics) {
    registerId(tt.id, 'testingTopics');
    checkEvidence(tt.evidenceStatus, tt.id);
    validateRefs(tt.sourceRefs, tt.id, tt.evidenceStatus, errors, input.getLineCount);
  }

  // Build, Accessibility, Commands
  for (const bd of input.buildDeployment) {
    registerId(bd.id, 'buildDeployment');
    checkEvidence(bd.evidenceStatus, bd.id);
    validateRefs(bd.sourceRefs, bd.id, bd.evidenceStatus, errors, input.getLineCount);
  }

  for (const acc of input.accessibility) {
    registerId(acc.id, 'accessibility');
    checkEvidence(acc.evidenceStatus, acc.id);
    validateRefs(acc.sourceRefs, acc.id, acc.evidenceStatus, errors, input.getLineCount, acc.absenceNote);
  }

  for (const cmd of input.commands) {
    registerId(cmd.id, 'commands');
    checkEvidence(cmd.evidenceStatus, cmd.id);
    validateRefs(cmd.sourceRefs, cmd.id, cmd.evidenceStatus, errors, input.getLineCount);
  }

  // Workflows (1..N contiguous)
  input.workflows.forEach((wf, idx) => {
    registerId(wf.id, 'workflows');
    checkEvidence(wf.evidenceStatus, wf.id);
    if (wf.order !== idx + 1) {
      errors.push({
        severity: 'error',
        code: 'STAGE16_WORKFLOW_ORDER_INVALID',
        message: `Workflow "${wf.id}" has order ${wf.order}, expected ${idx + 1}.`,
        entityId: wf.id,
      });
    }
    if (!isNonEmpty(wf.beginnerFriendlyExplanation) || wf.steps.length === 0) {
      errors.push({ severity: 'error', code: 'STAGE16_WORKFLOW_INCOMPLETE', message: `Workflow "${wf.id}" missing explanation or steps.`, entityId: wf.id });
    }
    wf.steps.forEach((step, sIdx) => {
      if (step.order !== sIdx + 1) {
        errors.push({
          severity: 'error',
          code: 'STAGE16_WORKFLOW_STEP_ORDER_INVALID',
          message: `Workflow "${wf.id}" step order ${step.order} != ${sIdx + 1}.`,
          entityId: wf.id,
        });
      }
    });
    validateRefs(wf.sourceRefs, wf.id, wf.evidenceStatus, errors, input.getLineCount);
  });

  // Diagrams
  for (const diag of input.diagrams) {
    registerId(diag.id, 'diagrams');
    checkEvidence(diag.evidenceStatus, diag.id);
    if (diag.nodes.length === 0) {
      errors.push({ severity: 'error', code: 'STAGE16_DIAGRAM_EMPTY_NODES', message: `Diagram "${diag.id}" has no nodes.`, entityId: diag.id });
    }
    if (diag.textualEquivalent.length === 0) {
      errors.push({ severity: 'error', code: 'STAGE16_DIAGRAM_MISSING_TEXTUAL_EQUIVALENT', message: `Diagram "${diag.id}" must provide textualEquivalent steps.`, entityId: diag.id });
    }
    const nodeIds = new Set<string>();
    for (const node of diag.nodes) {
      if (nodeIds.has(node.id)) {
        errors.push({ severity: 'error', code: 'STAGE16_DIAGRAM_DUPLICATE_NODE', message: `Diagram "${diag.id}" has duplicate node "${node.id}".`, entityId: diag.id });
      }
      nodeIds.add(node.id);
      validateRefs(node.sourceRefs, `${diag.id}:${node.id}`, diag.evidenceStatus, errors, input.getLineCount);
    }
    for (const edge of diag.edges) {
      if (!nodeIds.has(edge.source) || !nodeIds.has(edge.target)) {
        errors.push({
          severity: 'error',
          code: 'STAGE16_DIAGRAM_INVALID_EDGE',
          message: `Diagram "${diag.id}" edge "${edge.id}" references unknown node ("${edge.source}" -> "${edge.target}").`,
          entityId: diag.id,
        });
      }
    }
    validateRefs(diag.sourceRefs, diag.id, diag.evidenceStatus, errors, input.getLineCount);
  }

  // Cross-stage links
  for (const link of input.crossStageLinks) {
    registerId(link.id, 'crossStageLinks');
    checkEvidence(link.evidenceStatus, link.id);
    if (input.validGuideTabs && !input.validGuideTabs.has(link.targetTab)) {
      errors.push({
        severity: 'error',
        code: 'STAGE16_INVALID_CROSS_STAGE_TAB',
        message: `Link "${link.id}" targets unknown guide tab "${link.targetTab}".`,
        entityId: link.id,
      });
    }
    if (link.targetSubSection && input.validSubTabsByTab && input.validSubTabsByTab[link.targetTab]) {
      if (!input.validSubTabsByTab[link.targetTab].has(link.targetSubSection)) {
        errors.push({
          severity: 'error',
          code: 'STAGE16_INVALID_CROSS_STAGE_SUBTAB',
          message: `Link "${link.id}" targets unknown sub-tab "${link.targetSubSection}" under tab "${link.targetTab}".`,
          entityId: link.id,
        });
      }
    }
    if (link.targetExists && link.targetScope === 'item' && input.crossStageTargets) {
      const targetSet = input.crossStageTargets[link.targetTab];
      if (!targetSet || !targetSet.has(link.targetCatalogId)) {
        errors.push({
          severity: 'error',
          code: 'STAGE16_BROKEN_CROSS_STAGE_TARGET',
          message: `Link "${link.id}" references non-existent targetCatalogId "${link.targetCatalogId}" in tab "${link.targetTab}".`,
          entityId: link.id,
        });
      }
    }
    validateRefs(link.sourceRefs, link.id, link.evidenceStatus, errors, input.getLineCount);
  }

  return {
    valid: errors.length === 0,
    errors,
    warnings,
    counts: {
      applications: input.applications.length,
      directories: input.directories.length,
      routes: input.routes.length,
      bootstrapSteps: input.bootstrapSteps.length,
      authSecurityEntries: input.authSecurity.length,
      stateMechanisms: input.stateMechanisms.length,
      apiModules: input.apiModules.length,
      dataFlows: input.dataFlows.length,
      designSystemEntries: input.designSystem.length,
      formPatterns: input.formPatterns.length,
      realtimeChannels: input.realtimeChannels.length,
      errorResilienceEntries: input.errorHandling.length,
      findings: input.findings.length,
      testingTopics: input.testingTopics.length,
      buildDeployEntries: input.buildDeployment.length,
      accessibilityEntries: input.accessibility.length,
      commands: input.commands.length,
      workflows: input.workflows.length,
      diagrams: input.diagrams.length,
      crossStageLinks: input.crossStageLinks.length,
    },
  };
}
