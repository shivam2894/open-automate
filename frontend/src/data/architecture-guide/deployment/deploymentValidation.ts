import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type {
  ComposeManifestDefinition,
  DeploymentEnvironmentProfile,
  DeploymentFinding,
  DeploymentFlow,
  DeploymentRelationship,
  DeploymentServiceDefinition,
  DockerNetworkDefinition,
  HostPrerequisite,
  PersistentVolumeDefinition,
  Stage10MetadataCounts,
} from './deploymentTypes';

export interface Stage10CrossStageContext {
  validStage2Ids: ReadonlySet<string>;
  validConfigIds: ReadonlySet<string>;
  validObservabilityIds: ReadonlySet<string>;
}

export interface Stage10ValidationInput extends Stage10CrossStageContext {
  manifests: readonly ComposeManifestDefinition[];
  networks: readonly DockerNetworkDefinition[];
  volumes: readonly PersistentVolumeDefinition[];
  services: readonly DeploymentServiceDefinition[];
  findings: readonly DeploymentFinding[];
  flows: readonly DeploymentFlow[];
  relationships: readonly DeploymentRelationship[];
  hostPrerequisites: readonly HostPrerequisite[];
  environments: readonly DeploymentEnvironmentProfile[];
}

export interface Stage10ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage10MetadataCounts;
}

const VALID_SEVERITIES = new Set(['HIGH', 'MEDIUM', 'LOW']);
const VALID_FINDING_STATUSES = new Set(['open', 'partially-resolved']);
const VALID_FROM_TYPES = new Set<DeploymentRelationship['fromType']>([
  'service',
  'pipeline-step',
  'finding',
]);
const VALID_TO_TYPES = new Set<DeploymentRelationship['toType']>([
  'network',
  'volume',
  'service',
  'config',
  'observability',
  'finding',
  'stage-2',
]);
const REQUIRED_STEP_TEXT_FIELDS = [
  'title',
  'responsibleComponent',
  'input',
  'output',
  'failureCondition',
  'recoveryAction',
] as const;

export function validateStage10Metadata(input: Stage10ValidationInput): Stage10ValidationResult {
  const errors: string[] = [];

  const checkContextSet = (set: unknown, label: string): set is ReadonlySet<string> => {
    if (!(set instanceof Set) || set.size === 0) {
      errors.push(`[CrossStageContext] '${label}' must be a non-empty Set of valid IDs`);
      return false;
    }
    return true;
  };

  const hasStage2Ctx = checkContextSet(input.validStage2Ids, 'validStage2Ids');
  const hasConfigCtx = checkContextSet(input.validConfigIds, 'validConfigIds');
  const hasObsCtx = checkContextSet(input.validObservabilityIds, 'validObservabilityIds');

  const checkUnique = <T extends { id: string }>(
    items: readonly T[],
    entityLabel: string,
    uniqueField?: { key: keyof T; label: string }
  ): Set<string> => {
    const ids = new Set<string>();
    const fieldVals = new Set<string>();
    for (const item of items) {
      if (typeof item.id !== 'string' || item.id.trim().length === 0) {
        errors.push(`[${entityLabel}] field 'id' is missing or empty`);
      } else if (ids.has(item.id)) {
        errors.push(`[${entityLabel}] duplicate id '${item.id}'`);
      } else {
        ids.add(item.id);
      }
      if (uniqueField) {
        const val = String(item[uniqueField.key] ?? '').trim();
        if (!val) {
          errors.push(`[${entityLabel}:${item.id}] field '${uniqueField.label}' is empty`);
        } else if (fieldVals.has(val)) {
          errors.push(`[${entityLabel}:${item.id}] duplicate ${uniqueField.label} '${val}'`);
        } else {
          fieldVals.add(val);
        }
      }
    }
    return ids;
  };

  checkUnique(input.manifests, 'ComposeManifest', { key: 'path', label: 'path' });
  const networkIds = checkUnique(input.networks, 'DockerNetwork', { key: 'name', label: 'name' });
  const volumeIds = checkUnique(input.volumes, 'PersistentVolume', { key: 'name', label: 'name' });
  const serviceIds = checkUnique(input.services, 'DeploymentService', { key: 'serviceName', label: 'serviceName' });
  const findingIds = checkUnique(input.findings, 'DeploymentFinding');
  checkUnique(input.flows, 'DeploymentFlow');
  checkUnique(input.relationships, 'DeploymentRelationship');
  checkUnique(input.hostPrerequisites, 'HostPrerequisite');
  checkUnique(input.environments, 'DeploymentEnvironment');

  // Container name uniqueness (normalized case-insensitive & trimmed)
  const seenContainerNames = new Map<string, string>();
  for (const svc of input.services) {
    if (typeof svc.containerName !== 'string' || svc.containerName.trim().length === 0) {
      errors.push(`[DeploymentService:${svc.id}] field 'containerName' is missing or empty`);
      continue;
    }
    const normalized = svc.containerName.trim().toLowerCase();
    const existingSvcId = seenContainerNames.get(normalized);
    if (existingSvcId) {
      errors.push(
        `[DeploymentService:${svc.id}] duplicate containerName '${svc.containerName}' (conflicts with '${existingSvcId}')`
      );
    } else {
      seenContainerNames.set(normalized, svc.id);
    }
  }

  // Volume owner checks
  for (const vol of input.volumes) {
    if (!serviceIds.has(vol.ownerServiceId)) {
      errors.push(`[PersistentVolume:${vol.id}] field 'ownerServiceId' references unknown service '${vol.ownerServiceId}'`);
    }
  }

  // Finding checks
  for (const f of input.findings) {
    if (!VALID_SEVERITIES.has(f.severity)) {
      errors.push(`[DeploymentFinding:${f.id}] invalid severity '${String(f.severity)}'`);
    }
    if (!VALID_FINDING_STATUSES.has(f.status)) {
      errors.push(`[DeploymentFinding:${f.id}] invalid status '${String(f.status)}'`);
    }
  }

  // Service reference & cross-stage integrity
  for (const svc of input.services) {
    for (const netId of svc.networkIds) {
      if (!networkIds.has(netId)) {
        errors.push(`[DeploymentService:${svc.id}] field 'networkIds' references unknown network '${netId}'`);
      }
    }
    for (const volId of svc.volumeIds) {
      if (!volumeIds.has(volId)) {
        errors.push(`[DeploymentService:${svc.id}] field 'volumeIds' references unknown volume '${volId}'`);
      }
    }
    for (const depId of svc.dependsOnServiceIds) {
      if (!serviceIds.has(depId)) {
        errors.push(`[DeploymentService:${svc.id}] field 'dependsOnServiceIds' references unknown service '${depId}'`);
      }
    }
    for (const fId of svc.relatedFindingIds) {
      if (!findingIds.has(fId)) {
        errors.push(`[DeploymentService:${svc.id}] field 'relatedFindingIds' references unknown finding '${fId}'`);
      }
    }
    if (hasStage2Ctx) {
      for (const s2Id of svc.relatedStage2Ids) {
        if (!input.validStage2Ids.has(s2Id)) {
          errors.push(`[DeploymentService:${svc.id}] field 'relatedStage2Ids' references unknown Stage 2 ID '${s2Id}'`);
        }
      }
    }
    if (hasConfigCtx) {
      for (const cfgId of svc.relatedConfigIds) {
        if (!input.validConfigIds.has(cfgId)) {
          errors.push(`[DeploymentService:${svc.id}] field 'relatedConfigIds' references unknown Stage 8 config ID '${cfgId}'`);
        }
      }
    }
    if (hasObsCtx) {
      for (const obsId of svc.relatedObservabilityIds) {
        if (!input.validObservabilityIds.has(obsId)) {
          errors.push(`[DeploymentService:${svc.id}] field 'relatedObservabilityIds' references unknown Stage 9 ID '${obsId}'`);
        }
      }
    }
  }

  // Flow ordering, non-empty steps, required step text, & service references
  let totalFlowSteps = 0;
  const allFlowStepIds = new Set<string>();
  for (const flow of input.flows) {
    for (const sId of flow.relatedServiceIds) {
      if (!serviceIds.has(sId)) {
        errors.push(`[DeploymentFlow:${flow.id}] field 'relatedServiceIds' references unknown service '${sId}'`);
      }
    }
    if (!Array.isArray(flow.steps) || flow.steps.length === 0) {
      errors.push(`[DeploymentFlow:${flow.id}] field 'steps' must be a non-empty array`);
      continue;
    }
    const stepIds = new Set<string>();
    const seenOrders = new Set<number>();
    flow.steps.forEach((step, idx) => {
      totalFlowSteps += 1;
      if (typeof step.id !== 'string' || step.id.trim().length === 0) {
        errors.push(`[DeploymentFlow:${flow.id}] step at index ${idx} missing id`);
      } else if (stepIds.has(step.id)) {
        errors.push(`[DeploymentFlow:${flow.id}] duplicate step id '${step.id}'`);
      } else {
        stepIds.add(step.id);
        allFlowStepIds.add(step.id);
      }
      if (seenOrders.has(step.order)) {
        errors.push(`[DeploymentFlow:${flow.id}] duplicate step order ${step.order} on step '${step.id}'`);
      } else {
        seenOrders.add(step.order);
      }
      if (step.order !== idx + 1) {
        errors.push(`[DeploymentFlow:${flow.id}] step '${step.id}' has order ${step.order}, expected ${idx + 1}`);
      }
      for (const field of REQUIRED_STEP_TEXT_FIELDS) {
        const val = (step as unknown as Record<string, unknown>)[field];
        if (typeof val !== 'string' || val.trim().length === 0) {
          errors.push(
            `[DeploymentFlow:${flow.id}] step '${step.id || idx}' missing or blank required field '${field}'`
          );
        }
      }
    });
  }

  // Relationship runtime type & endpoint checks
  for (const rel of input.relationships) {
    const hasFromId = typeof rel.fromId === 'string' && rel.fromId.trim().length > 0;
    const hasToId = typeof rel.toId === 'string' && rel.toId.trim().length > 0;
    if (!hasFromId) {
      errors.push(`[DeploymentRelationship:${rel.id}] field 'fromId' is missing or empty`);
    }
    if (!hasToId) {
      errors.push(`[DeploymentRelationship:${rel.id}] field 'toId' is missing or empty`);
    }

    if (!VALID_FROM_TYPES.has(rel.fromType)) {
      errors.push(`[DeploymentRelationship:${rel.id}] unsupported fromType '${String(rel.fromType)}'`);
    } else if (hasFromId) {
      if (rel.fromType === 'service' && !serviceIds.has(rel.fromId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown fromId service '${rel.fromId}'`);
      } else if (rel.fromType === 'finding' && !findingIds.has(rel.fromId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown fromId finding '${rel.fromId}'`);
      } else if (rel.fromType === 'pipeline-step' && !allFlowStepIds.has(rel.fromId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown fromId pipeline-step '${rel.fromId}'`);
      }
    }

    if (!VALID_TO_TYPES.has(rel.toType)) {
      errors.push(`[DeploymentRelationship:${rel.id}] unsupported toType '${String(rel.toType)}'`);
    } else if (hasToId) {
      if (rel.toType === 'network' && !networkIds.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId network '${rel.toId}'`);
      } else if (rel.toType === 'volume' && !volumeIds.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId volume '${rel.toId}'`);
      } else if (rel.toType === 'service' && !serviceIds.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId service '${rel.toId}'`);
      } else if (rel.toType === 'finding' && !findingIds.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId finding '${rel.toId}'`);
      } else if (rel.toType === 'stage-2' && hasStage2Ctx && !input.validStage2Ids.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId Stage 2 '${rel.toId}'`);
      } else if (rel.toType === 'config' && hasConfigCtx && !input.validConfigIds.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId Stage 8 config '${rel.toId}'`);
      } else if (rel.toType === 'observability' && hasObsCtx && !input.validObservabilityIds.has(rel.toId)) {
        errors.push(`[DeploymentRelationship:${rel.id}] unknown toId Stage 9 observability '${rel.toId}'`);
      }
    }
  }

  // SourceReference syntactic line-range & path validation
  const uniqueSources = new Set<string>();
  const collectRefs = (entityId: string, refs: DeploymentServiceDefinition['sourceFiles']) => {
    for (const ref of refs) {
      const err = validateSourceReferenceLineRange(ref);
      if (err) {
        errors.push(`[${entityId}] invalid SourceReference: ${err.reason}`);
      }
      uniqueSources.add(`${ref.path}:${ref.lineRange?.start ?? 0}-${ref.lineRange?.end ?? 0}`);
    }
  };

  input.manifests.forEach((m) => collectRefs(m.id, m.sourceFiles));
  input.networks.forEach((n) => collectRefs(n.id, n.sourceFiles));
  input.volumes.forEach((v) => collectRefs(v.id, v.sourceFiles));
  input.services.forEach((s) => collectRefs(s.id, s.sourceFiles));
  input.findings.forEach((f) => collectRefs(f.id, f.sourceFiles));
  input.flows.forEach((fl) => {
    collectRefs(fl.id, fl.sourceFiles);
    if (Array.isArray(fl.steps)) {
      fl.steps.forEach((st) => collectRefs(st.id, st.sourceFiles));
    }
  });
  input.relationships.forEach((r) => collectRefs(r.id, r.sourceFiles));
  input.hostPrerequisites.forEach((h) => collectRefs(h.id, h.sourceFiles));
  input.environments.forEach((e) => collectRefs(e.id, e.sourceFiles));

  // Computed inventory & arithmetic invariants
  const canonicalManifests = input.manifests.filter((m) => m.classification === 'canonical-production').length;
  const activeSecondaryManifests = input.manifests.filter((m) => m.classification === 'active-secondary').length;
  const deprecatedLegacyManifests = input.manifests.filter((m) => m.classification === 'deprecated-legacy').length;
  const additionalManifests = activeSecondaryManifests + deprecatedLegacyManifests;
  const totalManifests = input.manifests.length;

  const internalNetworks = input.networks.filter((n) => n.internal).length;
  const externalNetworks = input.networks.filter((n) => !n.internal).length;

  const highFindings = input.findings.filter((f) => f.severity === 'HIGH').length;
  const mediumFindings = input.findings.filter((f) => f.severity === 'MEDIUM').length;
  const lowFindings = input.findings.filter((f) => f.severity === 'LOW').length;

  if (canonicalManifests + additionalManifests !== totalManifests) {
    errors.push(`Inventory arithmetic error: canonical (${canonicalManifests}) + additional (${additionalManifests}) !== total (${totalManifests})`);
  }
  if (input.services.length !== 19) {
    errors.push(`Inventory invariant failed: expected 19 canonical Compose services, found ${input.services.length}`);
  }
  if (canonicalManifests !== 1 || activeSecondaryManifests !== 3 || deprecatedLegacyManifests !== 3 || totalManifests !== 7) {
    errors.push(`Inventory invariant failed: expected 1 canonical + 3 active + 3 legacy = 7 manifests, found ${canonicalManifests}+${activeSecondaryManifests}+${deprecatedLegacyManifests}=${totalManifests}`);
  }
  if (input.networks.length !== 9 || internalNetworks !== 7 || externalNetworks !== 2) {
    errors.push(`Inventory invariant failed: expected 9 networks (7 internal, 2 external), found ${input.networks.length} (${internalNetworks} internal, ${externalNetworks} external)`);
  }
  if (input.volumes.length !== 10) {
    errors.push(`Inventory invariant failed: expected 10 named volumes, found ${input.volumes.length}`);
  }
  if (input.findings.length !== 8 || highFindings !== 3 || mediumFindings !== 4 || lowFindings !== 1) {
    errors.push(`Inventory invariant failed: expected 8 findings (3 HIGH, 4 MEDIUM, 1 LOW), found ${input.findings.length} (${highFindings} HIGH, ${mediumFindings} MEDIUM, ${lowFindings} LOW)`);
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: {
      canonicalServices: input.services.length,
      canonicalManifests,
      activeSecondaryManifests,
      deprecatedLegacyManifests,
      additionalManifests,
      totalManifests,
      networks: input.networks.length,
      internalNetworks,
      externalNetworks,
      namedVolumes: input.volumes.length,
      findings: input.findings.length,
      highFindings,
      mediumFindings,
      lowFindings,
      flows: input.flows.length,
      flowSteps: totalFlowSteps,
      relationships: input.relationships.length,
      hostPrerequisites: input.hostPrerequisites.length,
      environments: input.environments.length,
      uniqueSourceRefs: uniqueSources.size,
      uniqueTestRefs: 0,
    },
  };
}
