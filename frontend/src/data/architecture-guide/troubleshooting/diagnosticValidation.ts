import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type { SourceReference } from '../types';
import type {
  DiagnosticCrossStageReference,
  DiagnosticEvidenceKind,
  DiagnosticScenario,
  DiagnosticStepNode,
  Stage12CrossStageContext,
  Stage12ValidationResult,
} from './troubleshootingTypes';

export interface Stage12ValidationInput extends Stage12CrossStageContext {
  scenarios: readonly DiagnosticScenario[];
  getLineCount?: (repoRelativePath: string) => number | null | undefined;
}

const VALID_EVIDENCE_KINDS = new Set<DiagnosticEvidenceKind>([
  'verified-source',
  'documented-architecture',
  'inferred-conceptual',
]);

const isNonEmpty = (v: unknown): v is string =>
  typeof v === 'string' && v.trim().length > 0;

function isSafeRepoPath(relPath: unknown): relPath is string {
  if (!isNonEmpty(relPath)) return false;
  if (relPath.includes('\0') || relPath.startsWith('/') || relPath.startsWith('\\')) return false;
  if (/^[A-Za-z]:/.test(relPath)) return false;
  const parts = relPath.split(/[\\/]/);
  return !parts.some((p) => p === '..');
}

/**
 * Validates Stage 12 Troubleshooting & Diagnostic Trees metadata.
 *
 * Graph integrity uses a 3-color DFS traversal (UNVISITED=0, VISITING=1, VISITED=2)
 * per scenario from `rootNodeId`, running in O(V + E) time and O(V) space.
 */
export function validateStage12Metadata(input: Stage12ValidationInput): Stage12ValidationResult {
  const errors: string[] = [];

  const checkCtxSet = (set: unknown, label: string): set is ReadonlySet<string> => {
    if (!(set instanceof Set) || set.size === 0) {
      errors.push(`[CrossStageContext] '${label}' must be a non-empty Set of valid IDs`);
      return false;
    }
    return true;
  };

  const hasS2 = checkCtxSet(input.validStage2Ids, 'validStage2Ids');
  const hasS6 = checkCtxSet(input.validStage6Ids, 'validStage6Ids');
  const hasS7 = checkCtxSet(input.validStage7Ids, 'validStage7Ids');
  const hasS8 = checkCtxSet(input.validConfigIds, 'validConfigIds');
  const hasS9 = checkCtxSet(input.validObservabilityIds, 'validObservabilityIds');
  const hasS10 = checkCtxSet(input.validDeploymentIds, 'validDeploymentIds');

  let decisionNodes = 0;
  let terminalNodes = 0;
  let branchOptions = 0;
  let crossStageReferences = 0;
  const uniquePaths = new Set<string>();

  const validateSourceRefs = (refs: readonly SourceReference[] | undefined, owner: string) => {
    if (!Array.isArray(refs)) return;
    for (const ref of refs) {
      if (!isSafeRepoPath(ref?.path)) {
        errors.push(`[${owner}] unsafe or empty source reference path '${String(ref?.path)}'`);
        continue;
      }
      uniquePaths.add(ref.path);
      if (input.getLineCount) {
        const lineCount = input.getLineCount(ref.path);
        if (lineCount === undefined || lineCount === null || lineCount <= 0) {
          errors.push(`[${owner}] missing or unreadable source file '${ref.path}'`);
        } else {
          const rangeErr = validateSourceReferenceLineRange(ref, lineCount);
          if (rangeErr) {
            errors.push(`[${owner}] ${rangeErr.reason}`);
          }
        }
      } else if (ref.lineRange && (ref.lineRange.start < 1 || ref.lineRange.end < ref.lineRange.start)) {
        errors.push(`[${owner}] invalid lineRange [${ref.lineRange.start}..${ref.lineRange.end}] in '${ref.path}'`);
      }
    }
  };

  const validateCrossLinks = (links: DiagnosticCrossStageReference | undefined, owner: string) => {
    if (!links) return;
    const checkList = (
      ids: readonly string[] | undefined,
      validSet: ReadonlySet<string> | undefined,
      enabled: boolean,
      label: string
    ) => {
      if (!ids) return;
      for (const id of ids) {
        crossStageReferences += 1;
        if (enabled && validSet && !validSet.has(id)) {
          errors.push(`[${owner}] invalid ${label} cross-stage reference '${id}'`);
        }
      }
    };
    checkList(links.stage2Ids, input.validStage2Ids, hasS2, 'stage2');
    checkList(links.stage6Ids, input.validStage6Ids, hasS6, 'stage6');
    checkList(links.stage7Ids, input.validStage7Ids, hasS7, 'stage7');
    checkList(links.configIds, input.validConfigIds, hasS8, 'config');
    checkList(links.observabilityIds, input.validObservabilityIds, hasS9, 'observability');
    checkList(links.deploymentIds, input.validDeploymentIds, hasS10, 'deployment');
    checkList(links.stage9ScenarioIds, input.validStage9ScenarioIds, Boolean(input.validStage9ScenarioIds), 'stage9Scenario');
    checkList(links.stage10FindingIds, input.validStage10FindingIds, Boolean(input.validStage10FindingIds), 'stage10Finding');
    checkList(links.adrIds, input.validAdrIds, Boolean(input.validAdrIds), 'adr');
    checkList(links.glossaryIds, input.validGlossaryIds, Boolean(input.validGlossaryIds), 'glossary');
    checkList(links.playbookIds, input.validPlaybookIds, Boolean(input.validPlaybookIds), 'playbook');
  };

  const scenarioIds = new Set<string>();
  for (const s of input.scenarios) {
    if (!isNonEmpty(s.id)) {
      errors.push(`[Scenario] missing or empty 'id'`);
      continue;
    }
    if (scenarioIds.has(s.id)) {
      errors.push(`[Scenario:${s.id}] duplicate scenario id '${s.id}'`);
    } else {
      scenarioIds.add(s.id);
    }

    if (!isNonEmpty(s.title)) errors.push(`[Scenario:${s.id}] missing title`);
    if (!isNonEmpty(s.shortDescription)) errors.push(`[Scenario:${s.id}] missing shortDescription`);
    if (!Array.isArray(s.symptoms) || s.symptoms.length === 0 || s.symptoms.some((sym) => !isNonEmpty(sym))) {
      errors.push(`[Scenario:${s.id}] must declare at least one meaningful non-empty symptom`);
    }
    if (!s.evidenceSummary || !VALID_EVIDENCE_KINDS.has(s.evidenceSummary.kind) || !isNonEmpty(s.evidenceSummary.summary)) {
      errors.push(`[Scenario:${s.id}] invalid or missing evidenceSummary (unsupported evidenceStatus '${String(s.evidenceSummary?.kind)}')`);
    }

    validateSourceRefs(s.sourceReferences, `Scenario:${s.id}`);
    validateCrossLinks(s.crossStageReferences, `Scenario:${s.id}`);

    const nodeMap = new Map<string, DiagnosticStepNode>();
    for (const node of s.nodes ?? []) {
      if (!isNonEmpty(node.id)) {
        errors.push(`[Scenario:${s.id}] node missing 'id'`);
        continue;
      }
      if (nodeMap.has(node.id)) {
        errors.push(`[Scenario:${s.id}][Node:${node.id}] duplicate node id '${node.id}'`);
      } else {
        nodeMap.set(node.id, node);
      }

      if (!VALID_EVIDENCE_KINDS.has(node.evidenceStatus)) {
        errors.push(`[Scenario:${s.id}][Node:${node.id}] unsupported evidenceStatus '${String(node.evidenceStatus)}'`);
      }
      if (!isNonEmpty(node.questionOrObservation)) {
        errors.push(`[Scenario:${s.id}][Node:${node.id}] missing questionOrObservation`);
      }
      if (!isNonEmpty(node.responsibleComponent)) {
        errors.push(`[Scenario:${s.id}][Node:${node.id}] missing responsibleComponent`);
      }

      validateSourceRefs(node.sourceReferences, `Scenario:${s.id}][Node:${node.id}`);
      validateCrossLinks(node.crossStageReferences, `Scenario:${s.id}][Node:${node.id}`);

      if (node.kind === 'decision') {
        decisionNodes += 1;
        if (!Array.isArray(node.branches) || node.branches.length === 0) {
          errors.push(`[Scenario:${s.id}][Node:${node.id}] decision node has no outgoing branches (dead-end)`);
          continue;
        }
        const branchIds = new Set<string>();
        for (const br of node.branches) {
          branchOptions += 1;
          if (!isNonEmpty(br.id)) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}] branch missing id`);
          } else if (branchIds.has(br.id)) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}] duplicate branch id '${br.id}'`);
          } else {
            branchIds.add(br.id);
          }
          if (!isNonEmpty(br.label)) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}][Branch:${br.id}] empty branch label`);
          }
          if (!isNonEmpty(br.nextNodeId)) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}][Branch:${br.id}] missing branch nextNodeId`);
          } else if (br.nextNodeId === node.id) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}][Branch:${br.id}] self-loop to '${node.id}' is disallowed`);
          }
        }
      } else if (node.kind === 'terminal') {
        terminalNodes += 1;
        const asAny = node as unknown as { branches?: unknown };
        if (Array.isArray(asAny.branches) && asAny.branches.length > 0) {
          errors.push(`[Scenario:${s.id}][Node:${node.id}] terminal node cannot have outgoing branches`);
        }
        if (!node.outcome) {
          errors.push(`[Scenario:${s.id}][Node:${node.id}] terminal node missing outcome`);
        } else {
          if (!VALID_EVIDENCE_KINDS.has(node.outcome.evidenceStatus)) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}] outcome has unsupported evidenceStatus '${String(node.outcome.evidenceStatus)}'`);
          }
          if (!isNonEmpty(node.outcome.likelyFailureLocation)) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}] outcome missing likelyFailureLocation`);
          }
          if (!Array.isArray(node.outcome.recommendedRemediation) || node.outcome.recommendedRemediation.length === 0) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}] outcome missing actionable recommendedRemediation`);
          }
          if (!Array.isArray(node.outcome.recoveryVerification) || node.outcome.recoveryVerification.length === 0) {
            errors.push(`[Scenario:${s.id}][Node:${node.id}] outcome missing recoveryVerification`);
          }
        }
      } else {
        errors.push(`[Scenario:${s.id}][Node:${(node as { id: string }).id}] invalid node kind`);
      }
    }

    // Validate root & branch target existence
    if (!isNonEmpty(s.rootNodeId)) {
      errors.push(`[Scenario:${s.id}] missing rootNodeId`);
    } else if (!nodeMap.has(s.rootNodeId)) {
      errors.push(`[Scenario:${s.id}] rootNodeId '${s.rootNodeId}' does not exist in nodes`);
    }

    for (const node of nodeMap.values()) {
      if (node.kind === 'decision' && Array.isArray(node.branches)) {
        for (const br of node.branches) {
          if (isNonEmpty(br.nextNodeId) && !nodeMap.has(br.nextNodeId)) {
            errors.push(
              `[Scenario:${s.id}][Node:${node.id}][Branch:${br.id}] missing branch target '${br.nextNodeId}'`
            );
          }
        }
      }
    }

    // 3-color DFS from rootNodeId: cycle detection, reachability, and terminal reachability
    if (isNonEmpty(s.rootNodeId) && nodeMap.has(s.rootNodeId)) {
      const color = new Map<string, 0 | 1 | 2>();
      const reachesTerminal = new Map<string, boolean>();

      const dfs = (nodeId: string): boolean => {
        const c = color.get(nodeId) ?? 0;
        if (c === 1) {
          errors.push(`[Scenario:${s.id}][Node:${nodeId}] cycle detected involving '${nodeId}'`);
          return false;
        }
        if (c === 2) {
          return reachesTerminal.get(nodeId) ?? false;
        }

        color.set(nodeId, 1);
        const node = nodeMap.get(nodeId)!;
        let canTerminate = false;

        if (node.kind === 'terminal') {
          canTerminate = true;
        } else if (node.kind === 'decision' && Array.isArray(node.branches)) {
          for (const br of node.branches) {
            if (nodeMap.has(br.nextNodeId) && br.nextNodeId !== nodeId) {
              if (dfs(br.nextNodeId)) {
                canTerminate = true;
              }
            }
          }
        }

        color.set(nodeId, 2);
        reachesTerminal.set(nodeId, canTerminate);
        if (node.kind === 'decision' && !canTerminate) {
          errors.push(`[Scenario:${s.id}][Node:${nodeId}] decision node cannot reach any terminal outcome`);
        }
        return canTerminate;
      };

      dfs(s.rootNodeId);

      for (const nodeId of nodeMap.keys()) {
        if (!color.has(nodeId)) {
          errors.push(`[Scenario:${s.id}][Node:${nodeId}] unreachable node from root '${s.rootNodeId}'`);
        }
      }
    }
  }

  // Validate relatedScenarioIds across scenarios
  for (const s of input.scenarios) {
    for (const relId of s.relatedScenarioIds ?? []) {
      if (!scenarioIds.has(relId)) {
        errors.push(`[Scenario:${s.id}] missing relatedScenarioId '${relId}'`);
      }
    }
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: {
      scenarios: input.scenarios.length,
      decisionNodes,
      terminalNodes,
      branchOptions,
      uniqueSourceReferences: uniquePaths.size,
      crossStageReferences,
    },
  };
}
