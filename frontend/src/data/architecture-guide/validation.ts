import { buildGitHubSourceUrl } from './sourceLinks';
import type {
  ArchitectureComponent,
  DiagramViewDefinition,
  FeatureCatalogEntry,
  FeatureCategory,
  Relationship,
  SourceReference,
} from './types';

export interface ArchitectureValidationResult {
  valid: boolean;
  errors: string[];
}

const VALID_EVIDENCE_STATUSES = new Set(['verified', 'inferred', 'unverified']);
const VALID_FEATURE_CATEGORIES = new Set<FeatureCategory>([
  'Project Management',
  'Test Authoring',
  'Object Management',
  'Browser Automation',
  'Execution & Orchestration',
  'Integrations',
  'Security',
  'Reporting & Observability',
]);

function validateSourceRefsList(
  refs: readonly SourceReference[],
  ownerLabel: string,
  errors: string[]
): void {
  for (const ref of refs) {
    if (ref.lineRange && (ref.lineRange.start < 1 || ref.lineRange.end < ref.lineRange.start)) {
      errors.push(`Invalid lineRange on ${ownerLabel}: ${ref.path}`);
    }
    if (!buildGitHubSourceUrl(ref)) {
      errors.push(`Invalid SourceReference on ${ownerLabel}: ${ref.path}`);
    }
  }
}

export function validateArchitectureMetadata(
  components: readonly ArchitectureComponent[],
  relationships: readonly Relationship[],
  views: readonly DiagramViewDefinition[]
): ArchitectureValidationResult {
  const errors: string[] = [];

  const componentMap = new Map<string, ArchitectureComponent>();
  for (const comp of components) {
    if (!comp.id || comp.id.trim().length === 0) {
      errors.push('ArchitectureComponent has empty id');
      continue;
    }
    if (!comp.displayName?.trim() || !comp.description?.trim()) {
      errors.push(`Component '${comp.id}' is missing displayName or description`);
    }
    if (!VALID_EVIDENCE_STATUSES.has(comp.evidenceStatus)) {
      errors.push(`Component '${comp.id}' has invalid evidenceStatus '${String(comp.evidenceStatus)}'`);
    }
    if (comp.evidenceStatus === 'verified' && comp.sourceRefs.length === 0) {
      errors.push(`Verified component '${comp.id}' has no sourceRefs`);
    }
    if (componentMap.has(comp.id)) {
      errors.push(`Duplicate component id: ${comp.id}`);
    } else {
      componentMap.set(comp.id, comp);
    }

    for (const ref of comp.sourceRefs) {
      if (ref.lineRange && (ref.lineRange.start < 1 || ref.lineRange.end < ref.lineRange.start)) {
        errors.push(`Invalid lineRange on component '${comp.id}': ${ref.path}`);
      }
      if (!buildGitHubSourceUrl(ref)) {
        errors.push(`Invalid SourceReference on component '${comp.id}': ${ref.path}`);
      }
    }
  }

  const relationshipMap = new Map<string, Relationship>();
  const edgeSignatures = new Set<string>();
  for (const rel of relationships) {
    if (!rel.id || rel.id.trim().length === 0) {
      errors.push('Relationship has empty id');
      continue;
    }
    if (relationshipMap.has(rel.id)) {
      errors.push(`Duplicate relationship id: ${rel.id}`);
    } else {
      relationshipMap.set(rel.id, rel);
    }

    if (!componentMap.has(rel.fromComponentId)) {
      errors.push(`Relationship '${rel.id}' references missing fromComponentId '${rel.fromComponentId}'`);
    }
    if (!componentMap.has(rel.toComponentId)) {
      errors.push(`Relationship '${rel.id}' references missing toComponentId '${rel.toComponentId}'`);
    }

    const sig = `${rel.fromComponentId}->${rel.toComponentId}:${rel.kind}:${rel.viewIds.join(',')}`;
    if (edgeSignatures.has(sig)) {
      errors.push(`Duplicate relationship edge signature: ${sig}`);
    } else {
      edgeSignatures.add(sig);
    }

    if (!VALID_EVIDENCE_STATUSES.has(rel.evidenceStatus)) {
      errors.push(`Relationship '${rel.id}' has invalid evidenceStatus '${String(rel.evidenceStatus)}'`);
    }
    if (rel.evidenceStatus === 'verified' && rel.evidenceRefs.length === 0) {
      errors.push(`Verified relationship '${rel.id}' has no evidenceRefs`);
    }

    for (const ref of rel.evidenceRefs) {
      if (ref.lineRange && (ref.lineRange.start < 1 || ref.lineRange.end < ref.lineRange.start)) {
        errors.push(`Invalid lineRange on relationship '${rel.id}': ${ref.path}`);
      }
      if (!buildGitHubSourceUrl(ref)) {
        errors.push(`Invalid SourceReference on relationship '${rel.id}': ${ref.path}`);
      }
    }
  }

  const viewIds = new Set(views.map((v) => v.id));
  for (const comp of components) {
    for (const viewId of comp.viewIds) {
      if (!viewIds.has(viewId)) {
        errors.push(`Component '${comp.id}' references unknown viewId '${viewId}'`);
      }
    }
  }

  for (const view of views) {
    const groupIds = new Set(view.groups.map((g) => g.id));
    const viewNodeIds = new Set<string>();

    for (const placement of view.nodes) {
      if (!componentMap.has(placement.componentId)) {
        errors.push(`View '${view.id}' places missing component '${placement.componentId}'`);
      }
      if (placement.groupId && !groupIds.has(placement.groupId)) {
        errors.push(`View '${view.id}' places '${placement.componentId}' in missing group '${placement.groupId}'`);
      }
      viewNodeIds.add(placement.componentId);
    }

    for (const relId of view.relationshipIds) {
      const rel = relationshipMap.get(relId);
      if (!rel) {
        errors.push(`View '${view.id}' references missing relationship '${relId}'`);
        continue;
      }
      if (!viewNodeIds.has(rel.fromComponentId) || !viewNodeIds.has(rel.toComponentId)) {
        errors.push(`View '${view.id}' relationship '${relId}' connects nodes not placed in the view`);
      }
    }
  }

  return {
    valid: errors.length === 0,
    errors,
  };
}

export function validateFeatureCatalogMetadata(
  features: readonly FeatureCatalogEntry[],
  components: readonly ArchitectureComponent[],
  relationships: readonly Relationship[]
): ArchitectureValidationResult {
  const errors: string[] = [];
  const featureIds = new Set<string>();
  const componentIds = new Set(components.map((c) => c.id));
  const relationshipIds = new Set(relationships.map((r) => r.id));

  for (const feature of features) {
    if (!feature.id || feature.id.trim().length === 0) {
      errors.push('FeatureCatalogEntry has empty id');
      continue;
    }
    if (featureIds.has(feature.id)) {
      errors.push(`Duplicate feature id: ${feature.id}`);
    } else {
      featureIds.add(feature.id);
    }

    if (!feature.name?.trim() || !feature.summary?.trim() || !feature.overview?.whatItDoes?.trim()) {
      errors.push(`Feature '${feature.id}' is missing required name, summary, or overview`);
    }
    if (!VALID_FEATURE_CATEGORIES.has(feature.category)) {
      errors.push(`Feature '${feature.id}' has invalid category '${String(feature.category)}'`);
    }
    if (!VALID_EVIDENCE_STATUSES.has(feature.evidenceStatus)) {
      errors.push(`Feature '${feature.id}' has invalid evidenceStatus '${String(feature.evidenceStatus)}'`);
    }
    if (feature.productAreas.length === 0) {
      errors.push(`Feature '${feature.id}' has no productAreas`);
    }
    if (feature.implementationTrace.length === 0) {
      errors.push(`Feature '${feature.id}' has empty implementationTrace`);
    }

    const traceNodeIds = new Set<string>();
    let totalFeatureRefs = 0;

    for (const node of feature.implementationTrace) {
      if (!node.id?.trim() || !node.title?.trim()) {
        errors.push(`Feature '${feature.id}' has trace node missing id or title`);
      } else if (traceNodeIds.has(node.id)) {
        errors.push(`Feature '${feature.id}' has duplicate trace node id '${node.id}'`);
      } else {
        traceNodeIds.add(node.id);
      }

      if (!VALID_EVIDENCE_STATUSES.has(node.evidenceStatus)) {
        errors.push(`Feature '${feature.id}' trace node '${node.id}' has invalid evidenceStatus`);
      }
      if (node.evidenceStatus === 'verified' && node.sourceRefs.length === 0) {
        errors.push(`Verified trace node '${node.id}' in feature '${feature.id}' has no sourceRefs`);
      }
      totalFeatureRefs += node.sourceRefs.length;
      validateSourceRefsList(node.sourceRefs, `feature '${feature.id}' node '${node.id}'`, errors);
    }

    const layerRefGroups: Array<[string, readonly SourceReference[] | undefined]> = [
      ['frontendRefs.pages', feature.frontendRefs?.pages],
      ['frontendRefs.components', feature.frontendRefs?.components],
      ['frontendRefs.hooksAndClients', feature.frontendRefs?.hooksAndClients],
      ['backendRefs.controllers', feature.backendRefs?.controllers],
      ['backendRefs.services', feature.backendRefs?.services],
      ['backendRefs.repositories', feature.backendRefs?.repositories],
      ['executionLayerRefs.coreClasses', feature.executionLayerRefs?.coreClasses],
      ['executionLayerRefs.workerClasses', feature.executionLayerRefs?.workerClasses],
      ['extensionRefs.modules', feature.extensionRefs?.modules],
      ['configAndObservability.sourceRefs', feature.configAndObservability?.sourceRefs],
    ];
    for (const [label, refs] of layerRefGroups) {
      if (refs) {
        totalFeatureRefs += refs.length;
        validateSourceRefsList(refs, `feature '${feature.id}' (${label})`, errors);
      }
    }

    if (feature.evidenceStatus === 'verified' && totalFeatureRefs === 0) {
      errors.push(`Verified feature '${feature.id}' has no supporting source references`);
    }

    for (const compId of feature.relatedComponentIds) {
      if (!componentIds.has(compId)) {
        errors.push(`Feature '${feature.id}' references missing component '${compId}'`);
      }
    }
    for (const relId of feature.relatedRelationshipIds) {
      if (!relationshipIds.has(relId)) {
        errors.push(`Feature '${feature.id}' references missing relationship '${relId}'`);
      }
    }
  }

  return {
    valid: errors.length === 0,
    errors,
  };
}

export interface FeatureCatalogReferenceMetrics {
  featureCount: number;
  totalAssociations: number;
  sourceReferenceAssociations: number;
  testReferenceAssociations: number;
  uniqueAllReferences: number;
  uniqueSourceReferences: number;
  uniqueTestReferences: number;
  sameFeatureDuplicates: number;
  sharedAcrossFeaturesCount: number;
}

export function computeFeatureCatalogReferenceMetrics(
  features: readonly FeatureCatalogEntry[]
): FeatureCatalogReferenceMetrics {
  let totalAssociations = 0;
  let sourceReferenceAssociations = 0;
  let testReferenceAssociations = 0;
  let sameFeatureDuplicates = 0;

  const uniqueAll = new Set<string>();
  const uniqueSources = new Set<string>();
  const uniqueTests = new Set<string>();
  const featureSharing = new Map<string, Set<string>>();

  const recordRef = (featureId: string, key: string, isTest: boolean, seenInFeature: Set<string>) => {
    totalAssociations += 1;
    if (isTest) {
      testReferenceAssociations += 1;
      uniqueTests.add(key);
    } else {
      sourceReferenceAssociations += 1;
      uniqueSources.add(key);
    }
    uniqueAll.add(key);

    if (seenInFeature.has(key)) {
      sameFeatureDuplicates += 1;
    } else {
      seenInFeature.add(key);
    }

    let owners = featureSharing.get(key);
    if (!owners) {
      owners = new Set<string>();
      featureSharing.set(key, owners);
    }
    owners.add(featureId);
  };

  for (const feature of features) {
    const seenInFeature = new Set<string>();

    for (const node of feature.implementationTrace) {
      for (const ref of node.sourceRefs) {
        recordRef(feature.id, `${ref.path}::${ref.symbol ?? ''}::${ref.referenceType}`, false, seenInFeature);
      }
    }

    const layerGroups = [
      feature.frontendRefs?.pages,
      feature.frontendRefs?.components,
      feature.frontendRefs?.hooksAndClients,
      feature.backendRefs?.controllers,
      feature.backendRefs?.services,
      feature.backendRefs?.repositories,
      feature.executionLayerRefs?.coreClasses,
      feature.executionLayerRefs?.workerClasses,
      feature.extensionRefs?.modules,
      feature.configAndObservability?.sourceRefs,
    ];
    for (const group of layerGroups) {
      if (!group) continue;
      for (const ref of group) {
        recordRef(feature.id, `${ref.path}::${ref.symbol ?? ''}::${ref.referenceType}`, false, seenInFeature);
      }
    }

    for (const testRef of feature.testRefs) {
      recordRef(feature.id, `${testRef.path}::${testRef.suiteName}::test`, true, seenInFeature);
    }
  }

  let sharedAcrossFeaturesCount = 0;
  for (const owners of featureSharing.values()) {
    if (owners.size > 1) sharedAcrossFeaturesCount += 1;
  }

  return {
    featureCount: features.length,
    totalAssociations,
    sourceReferenceAssociations,
    testReferenceAssociations,
    uniqueAllReferences: uniqueAll.size,
    uniqueSourceReferences: uniqueSources.size,
    uniqueTestReferences: uniqueTests.size,
    sameFeatureDuplicates,
    sharedAcrossFeaturesCount,
  };
}
