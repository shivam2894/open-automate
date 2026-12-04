import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type {
  AdrRecord,
  CrossStageLinkGroup,
  ExtensionImpactEdge,
  ExtensionModuleName,
  ExtensionPlaybook,
  GlossaryTerm,
  Stage11CrossStageContext,
  Stage11MetadataCounts,
  VerificationClassification,
} from './decisionsExtensionsTypes';

export interface Stage11ValidationInput extends Stage11CrossStageContext {
  adrs: readonly AdrRecord[];
  glossary: readonly GlossaryTerm[];
  playbooks: readonly ExtensionPlaybook[];
  impactEdges: readonly ExtensionImpactEdge[];
}

export interface Stage11ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage11MetadataCounts;
}

const VALID_RECONCILIATION_STATUSES = new Set([
  'verified-implemented',
  'superseded-in-code',
  'partially-implemented',
  'not-implemented',
  'not-verified',
]);

const VALID_CLASSIFICATIONS = new Set<VerificationClassification>([
  'Required',
  'Conditional',
  'Manual',
  'Runtime-Only',
]);

const VALID_MODULES = new Set<ExtensionModuleName>([
  'execution-core',
  'backend',
  'worker',
  'frontend',
  'extension',
  'docker',
]);

const VALID_EVIDENCE_KINDS = new Set([
  'verified-source',
  'documented-architecture',
  'inferred-conceptual',
]);

const isNonEmptyStr = (v: unknown): v is string =>
  typeof v === 'string' && v.trim().length > 0;

export function validateStage11Metadata(input: Stage11ValidationInput): Stage11ValidationResult {
  const errors: string[] = [];

  const checkCtx = (set: unknown, label: string): set is ReadonlySet<string> => {
    if (!(set instanceof Set) || set.size === 0) {
      errors.push(`[CrossStageContext] '${label}' must be a non-empty Set of valid IDs`);
      return false;
    }
    return true;
  };

  const hasS2 = checkCtx(input.validStage2Ids, 'validStage2Ids');
  const hasS6 = checkCtx(input.validStage6Ids, 'validStage6Ids');
  const hasS7 = checkCtx(input.validStage7Ids, 'validStage7Ids');
  const hasS8 = checkCtx(input.validConfigIds, 'validConfigIds');
  const hasS9 = checkCtx(input.validObservabilityIds, 'validObservabilityIds');
  const hasS10 = checkCtx(input.validDeploymentIds, 'validDeploymentIds');

  const checkUniqueIds = <T extends { id: string }>(
    items: readonly T[],
    label: string
  ): Set<string> => {
    const ids = new Set<string>();
    for (const item of items) {
      if (!isNonEmptyStr(item.id)) {
        errors.push(`[${label}] field 'id' is missing or empty`);
      } else if (ids.has(item.id)) {
        errors.push(`[${label}] duplicate id '${item.id}'`);
      } else {
        ids.add(item.id);
      }
    }
    return ids;
  };

  const adrIds = checkUniqueIds(input.adrs, 'AdrRecord');
  const glossaryIds = checkUniqueIds(input.glossary, 'GlossaryTerm');
  const playbookIds = checkUniqueIds(input.playbooks, 'ExtensionPlaybook');
  checkUniqueIds(input.impactEdges, 'ExtensionImpactEdge');

  const validateCrossLinks = (ownerLabel: string, links: CrossStageLinkGroup | undefined) => {
    if (!links) return;
    if (hasS2) {
      for (const id of links.stage2Ids ?? []) {
        if (!input.validStage2Ids.has(id)) {
          errors.push(`[${ownerLabel}] unknown Stage 2 ID '${id}'`);
        }
      }
    }
    if (hasS6) {
      for (const id of links.stage6Ids ?? []) {
        if (!input.validStage6Ids.has(id)) {
          errors.push(`[${ownerLabel}] unknown Stage 6 ID '${id}'`);
        }
      }
    }
    if (hasS7) {
      for (const id of links.stage7Ids ?? []) {
        if (!input.validStage7Ids.has(id)) {
          errors.push(`[${ownerLabel}] unknown Stage 7 ID '${id}'`);
        }
      }
    }
    if (hasS8) {
      for (const id of links.configIds ?? []) {
        if (!input.validConfigIds.has(id)) {
          errors.push(`[${ownerLabel}] unknown Stage 8 config ID '${id}'`);
        }
      }
    }
    if (hasS9) {
      for (const id of links.observabilityIds ?? []) {
        if (!input.validObservabilityIds.has(id)) {
          errors.push(`[${ownerLabel}] unknown Stage 9 observability ID '${id}'`);
        }
      }
    }
    if (hasS10) {
      for (const id of links.deploymentIds ?? []) {
        if (!input.validDeploymentIds.has(id)) {
          errors.push(`[${ownerLabel}] unknown Stage 10 deployment ID '${id}'`);
        }
      }
    }
  };

  // Duplicate historical ADR number detection
  const adrNumberCounts = new Map<string, string[]>();
  for (const adr of input.adrs) {
    if (adr.adrNumber) {
      const list = adrNumberCounts.get(adr.adrNumber) ?? [];
      list.push(adr.id);
      adrNumberCounts.set(adr.adrNumber, list);
    }
  }
  const duplicateNumbers = new Set<string>();
  for (const [num, ids] of adrNumberCounts.entries()) {
    if (ids.length > 1) duplicateNumbers.add(num);
  }

  for (const adr of input.adrs) {
    if (!isNonEmptyStr(adr.title)) errors.push(`[AdrRecord:${adr.id}] missing title`);
    if (!isNonEmptyStr(adr.sourceDocument)) errors.push(`[AdrRecord:${adr.id}] missing sourceDocument`);
    if (!isNonEmptyStr(adr.context)) errors.push(`[AdrRecord:${adr.id}] missing context`);
    if (!isNonEmptyStr(adr.decision)) errors.push(`[AdrRecord:${adr.id}] missing decision`);
    if (!isNonEmptyStr(adr.consequences)) errors.push(`[AdrRecord:${adr.id}] missing consequences`);
    if (!isNonEmptyStr(adr.reconciliationNotes)) errors.push(`[AdrRecord:${adr.id}] missing reconciliationNotes`);
    if (!VALID_RECONCILIATION_STATUSES.has(adr.codeReconciliationStatus)) {
      errors.push(`[AdrRecord:${adr.id}] invalid codeReconciliationStatus '${String(adr.codeReconciliationStatus)}'`);
    }
    if (typeof adr.rationaleKnown !== 'boolean') {
      errors.push(`[AdrRecord:${adr.id}] rationaleKnown must be boolean`);
    } else if (!adr.rationaleKnown && !/unknown|pending/i.test(adr.rationaleSummary)) {
      errors.push(`[AdrRecord:${adr.id}] rationaleKnown=false must explicitly state Unknown/Pending in rationaleSummary`);
    }
    if (adr.adrNumber && duplicateNumbers.has(adr.adrNumber) && !isNonEmptyStr(adr.duplicateNumberWarning)) {
      errors.push(`[AdrRecord:${adr.id}] shares duplicate adrNumber '${adr.adrNumber}' without duplicateNumberWarning`);
    }
    for (const relAdr of adr.relatedAdrIds) {
      if (!adrIds.has(relAdr)) {
        errors.push(`[AdrRecord:${adr.id}] unknown relatedAdrId '${relAdr}'`);
      }
    }
    for (const relTerm of adr.relatedGlossaryIds) {
      if (!glossaryIds.has(relTerm)) {
        errors.push(`[AdrRecord:${adr.id}] unknown relatedGlossaryId '${relTerm}'`);
      }
    }
    validateCrossLinks(`AdrRecord:${adr.id}`, adr.crossStageLinks);
  }

  // Glossary checks
  const seenTerms = new Set<string>();
  for (const g of input.glossary) {
    if (!isNonEmptyStr(g.term)) {
      errors.push(`[GlossaryTerm:${g.id}] missing term`);
    } else {
      const norm = g.term.trim().toLowerCase();
      if (seenTerms.has(norm)) {
        errors.push(`[GlossaryTerm:${g.id}] duplicate canonical term '${g.term}'`);
      }
      seenTerms.add(norm);
    }
    if (!isNonEmptyStr(g.definition)) errors.push(`[GlossaryTerm:${g.id}] missing definition`);
    if (!isNonEmptyStr(g.openAutomateMeaning)) errors.push(`[GlossaryTerm:${g.id}] missing openAutomateMeaning`);
    for (const rt of g.relatedTermIds) {
      if (!glossaryIds.has(rt)) errors.push(`[GlossaryTerm:${g.id}] unknown relatedTermId '${rt}'`);
    }
    for (const ra of g.relatedAdrIds) {
      if (!adrIds.has(ra)) errors.push(`[GlossaryTerm:${g.id}] unknown relatedAdrId '${ra}'`);
    }
    validateCrossLinks(`GlossaryTerm:${g.id}`, g.crossStageLinks);
  }

  // Playbook checks (10 playbooks, 13-field structure)
  if (input.playbooks.length !== 10) {
    errors.push(`[ExtensionPlaybook] expected 10 playbooks, found ${input.playbooks.length}`);
  }
  let totalPlaybookSteps = 0;
  for (const pb of input.playbooks) {
    const requiredText: Array<[string, unknown]> = [
      ['title', pb.title],
      ['purpose', pb.purpose],
      ['whenToUse', pb.whenToUse],
      ['contractsAndCompatibility', pb.contractsAndCompatibility],
      ['securityImplications', pb.securityImplications],
    ];
    for (const [field, val] of requiredText) {
      if (!isNonEmptyStr(val)) errors.push(`[ExtensionPlaybook:${pb.id}] missing required field '${field}'`);
    }
    if (!Array.isArray(pb.prerequisites) || pb.prerequisites.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] prerequisites must be non-empty`);
    }
    if (!Array.isArray(pb.affectedModules) || pb.affectedModules.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] affectedModules must be non-empty`);
    } else {
      for (const mod of pb.affectedModules) {
        if (!VALID_MODULES.has(mod)) {
          errors.push(`[ExtensionPlaybook:${pb.id}] unsupported module '${String(mod)}'`);
        }
      }
    }
    if (!Array.isArray(pb.startingFilesAndSymbols) || pb.startingFilesAndSymbols.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] startingFilesAndSymbols must be non-empty`);
    }
    if (!Array.isArray(pb.steps) || pb.steps.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] steps must be non-empty`);
    } else {
      pb.steps.forEach((st, idx) => {
        totalPlaybookSteps += 1;
        if (st.order !== idx + 1) {
          errors.push(`[ExtensionPlaybook:${pb.id}] step order ${st.order}, expected ${idx + 1}`);
        }
        if (!isNonEmptyStr(st.title) || !isNonEmptyStr(st.instruction) || !isNonEmptyStr(st.verificationHint)) {
          errors.push(`[ExtensionPlaybook:${pb.id}] step ${st.order} has blank required text`);
        }
      });
    }
    if (!Array.isArray(pb.testsToAddOrUpdate) || pb.testsToAddOrUpdate.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] testsToAddOrUpdate must be non-empty`);
    }
    if (!Array.isArray(pb.verificationCommands) || pb.verificationCommands.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] verificationCommands must be non-empty`);
    } else {
      for (const vc of pb.verificationCommands) {
        if (!VALID_MODULES.has(vc.module)) {
          errors.push(`[ExtensionPlaybook:${pb.id}] invalid verificationCommands module '${String(vc.module)}'`);
        }
        if (!VALID_CLASSIFICATIONS.has(vc.classification)) {
          errors.push(`[ExtensionPlaybook:${pb.id}] invalid classification '${String(vc.classification)}'`);
        }
      }
    }
    if (!Array.isArray(pb.verificationMatrix) || pb.verificationMatrix.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] verificationMatrix must be non-empty`);
    } else {
      for (const vm of pb.verificationMatrix) {
        if (!VALID_MODULES.has(vm.module)) {
          errors.push(`[ExtensionPlaybook:${pb.id}] invalid verificationMatrix module '${String(vm.module)}'`);
        }
        if (!VALID_CLASSIFICATIONS.has(vm.classification)) {
          errors.push(`[ExtensionPlaybook:${pb.id}] invalid verificationMatrix classification '${String(vm.classification)}'`);
        }
      }
    }
    if (!Array.isArray(pb.commonMistakesAndDoNotModify) || pb.commonMistakesAndDoNotModify.length === 0) {
      errors.push(`[ExtensionPlaybook:${pb.id}] commonMistakesAndDoNotModify must be non-empty`);
    }
    for (const adrId of pb.relatedAdrIds) {
      if (!adrIds.has(adrId)) {
        errors.push(`[ExtensionPlaybook:${pb.id}] unknown relatedAdrId '${adrId}'`);
      }
    }
    validateCrossLinks(`ExtensionPlaybook:${pb.id}`, pb.crossStageLinks);
  }

  // Impact edge validation
  for (const edge of input.impactEdges) {
    if (!VALID_EVIDENCE_KINDS.has(edge.evidenceKind)) {
      errors.push(`[ExtensionImpactEdge:${edge.id}] invalid evidenceKind '${String(edge.evidenceKind)}'`);
    }
    if (!playbookIds.has(edge.from)) {
      errors.push(`[ExtensionImpactEdge:${edge.id}] unknown from playbook '${edge.from}'`);
    }
    const validTarget =
      playbookIds.has(edge.to) ||
      (hasS2 && input.validStage2Ids.has(edge.to)) ||
      (hasS7 && input.validStage7Ids.has(edge.to)) ||
      (hasS9 && input.validObservabilityIds.has(edge.to)) ||
      (hasS10 && input.validDeploymentIds.has(edge.to));
    if (!validTarget) {
      errors.push(`[ExtensionImpactEdge:${edge.id}] unknown target '${edge.to}'`);
    }
  }

  // SourceReference syntactic validation
  const uniqueSources = new Set<string>();
  const collectRefs = (owner: string, refs: AdrRecord['sourceFiles']) => {
    for (const ref of refs) {
      const err = validateSourceReferenceLineRange(ref);
      if (err) errors.push(`[${owner}] invalid SourceReference: ${err.reason}`);
      uniqueSources.add(`${ref.path}:${ref.lineRange?.start ?? 0}-${ref.lineRange?.end ?? 0}`);
    }
  };

  input.adrs.forEach((a) => collectRefs(`AdrRecord:${a.id}`, a.sourceFiles));
  input.glossary.forEach((g) => collectRefs(`GlossaryTerm:${g.id}`, g.sourceFiles));
  input.playbooks.forEach((p) => collectRefs(`ExtensionPlaybook:${p.id}`, p.sourceFiles));
  input.impactEdges.forEach((e) => collectRefs(`ExtensionImpactEdge:${e.id}`, e.sourceFiles));

  return {
    valid: errors.length === 0,
    errors,
    counts: {
      adrs: input.adrs.length,
      verifiedImplementedAdrs: input.adrs.filter((a) => a.codeReconciliationStatus === 'verified-implemented').length,
      supersededAdrs: input.adrs.filter((a) => a.codeReconciliationStatus === 'superseded-in-code').length,
      partiallyImplementedAdrs: input.adrs.filter((a) => a.codeReconciliationStatus === 'partially-implemented').length,
      notImplementedAdrs: input.adrs.filter((a) => a.codeReconciliationStatus === 'not-implemented').length,
      notVerifiedAdrs: input.adrs.filter((a) => a.codeReconciliationStatus === 'not-verified').length,
      unknownRationaleAdrs: input.adrs.filter((a) => !a.rationaleKnown).length,
      duplicateAdrNumbers: duplicateNumbers.size,
      glossaryTerms: input.glossary.length,
      playbooks: input.playbooks.length,
      playbookSteps: totalPlaybookSteps,
      impactEdges: input.impactEdges.length,
      uniqueSourceRefs: uniqueSources.size,
    },
  };
}
