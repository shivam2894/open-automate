import type { SourceReference } from '../types';
import type {
  ConfigCategoryId,
  ConfigEvidenceStatus,
  ConfigPrecedenceModel,
  ConfigProductArea,
  ConfigValueType,
  ConfigurationEntry,
  Stage8MetadataCounts,
} from './configurationTypes';

const VALID_AREAS = new Set<ConfigProductArea>([
  'backend',
  'worker',
  'frontend',
  'extension',
  'infrastructure',
  'observability',
]);

const VALID_CATEGORIES = new Set<ConfigCategoryId>([
  'application',
  'database-flyway',
  'redis',
  'rabbitmq',
  'execution-engine',
  'worker',
  'auth-security',
  'websocket-realtime',
  'artifact-storage',
  'frontend-extension',
  'observability',
  'infra-deployment',
]);

const VALID_VALUE_TYPES = new Set<ConfigValueType>([
  'string',
  'integer',
  'boolean',
  'duration',
  'list',
  'enum',
  'path',
]);

const VALID_EVIDENCE = new Set<ConfigEvidenceStatus>([
  'verified-source',
  'partially-verified',
  'runtime-pending',
]);

const FORBIDDEN_SECRET_PATTERNS: ReadonlyArray<{ label: string; regex: RegExp }> = [
  { label: 'Private IPv4 literal', regex: /\b(?:10\.\d{1,3}|172\.(?:1[6-9]|2\d|3[01])|192\.168)\.\d{1,3}\.\d{1,3}\b/ },
  { label: 'Raw oat_/owk_ token literal', regex: /\b(?:oat_[ps]_[0-9A-Za-z]{12}_[0-9A-Za-z_-]{43}|owk_(?:boot|sess)_[0-9A-Za-z_-]{20,})\b/ },
  { label: 'Embedded DB password URL', regex: /jdbc:postgresql:\/\/[^/\s]+:[^@\s]+@/i },
];

export interface Stage8ValidationResult {
  valid: boolean;
  errors: string[];
  counts: Stage8MetadataCounts;
}

export function computeStage8MetadataCounts(params: {
  entries: readonly ConfigurationEntry[];
  precedenceModels: readonly ConfigPrecedenceModel[];
}): Stage8MetadataCounts {
  const sources = new Set<string>();
  const tests = new Set<string>();

  const byProductArea: Record<ConfigProductArea, number> = {
    backend: 0,
    worker: 0,
    frontend: 0,
    extension: 0,
    infrastructure: 0,
    observability: 0,
  };
  const byCategory: Record<ConfigCategoryId, number> = {
    application: 0,
    'database-flyway': 0,
    redis: 0,
    rabbitmq: 0,
    'execution-engine': 0,
    worker: 0,
    'auth-security': 0,
    'websocket-realtime': 0,
    'artifact-storage': 0,
    'frontend-extension': 0,
    observability: 0,
    'infra-deployment': 0,
  };
  const byEvidenceStatus: Record<ConfigEvidenceStatus, number> = {
    'verified-source': 0,
    'partially-verified': 0,
    'runtime-pending': 0,
  };

  let secretEntries = 0;
  let requiredEntries = 0;
  let dependencyEdges = 0;

  const addRef = (r: SourceReference) => sources.add(`${r.path}#${r.symbol ?? ''}`);

  for (const e of params.entries) {
    byProductArea[e.productArea] = (byProductArea[e.productArea] ?? 0) + 1;
    byCategory[e.category] = (byCategory[e.category] ?? 0) + 1;
    byEvidenceStatus[e.evidenceStatus] = (byEvidenceStatus[e.evidenceStatus] ?? 0) + 1;
    if (e.secret) secretEntries += 1;
    if (e.required) requiredEntries += 1;
    dependencyEdges += e.dependencies.length;
    e.sourceFiles.forEach(addRef);
    e.relatedTests.forEach((t) => tests.add(t.path));
  }
  for (const p of params.precedenceModels) {
    p.sourceRefs.forEach(addRef);
  }

  return {
    totalEntries: params.entries.length,
    secretEntries,
    requiredEntries,
    byProductArea,
    byCategory,
    byEvidenceStatus,
    precedenceModels: params.precedenceModels.length,
    dependencyEdges,
    uniqueSourceRefs: sources.size,
    uniqueTestRefs: tests.size,
  };
}

export function validateStage8Metadata(params: {
  entries: readonly ConfigurationEntry[];
  precedenceModels: readonly ConfigPrecedenceModel[];
  validFeatureIds?: ReadonlySet<string>;
}): Stage8ValidationResult {
  const errors: string[] = [];
  const ids = new Set<string>();
  const areaKeys = new Set<string>();

  for (const e of params.entries) {
    if (ids.has(e.id)) errors.push(`Duplicate configuration id '${e.id}'`);
    ids.add(e.id);

    const areaKey = `${e.productArea}:${e.key}`;
    if (areaKeys.has(areaKey)) errors.push(`Duplicate configuration key '${e.key}' in '${e.productArea}'`);
    areaKeys.add(areaKey);

    if (!e.description.trim()) errors.push(`Configuration '${e.id}' is missing description`);
    if (e.sourceFiles.length === 0) errors.push(`Configuration '${e.id}' is missing sourceFiles`);
    if (!VALID_AREAS.has(e.productArea)) errors.push(`Configuration '${e.id}' invalid productArea '${e.productArea}'`);
    if (!VALID_CATEGORIES.has(e.category)) errors.push(`Configuration '${e.id}' invalid category '${e.category}'`);
    if (!VALID_VALUE_TYPES.has(e.valueType)) errors.push(`Configuration '${e.id}' invalid valueType '${e.valueType}'`);
    if (!VALID_EVIDENCE.has(e.evidenceStatus)) errors.push(`Configuration '${e.id}' invalid evidenceStatus '${e.evidenceStatus}'`);

    if (e.secret) {
      // Never print secret values in error messages
      if (!e.defaultValue.includes('<SECRET')) {
        errors.push(`Secret configuration '${e.id}' must use a symbolic <SECRET ...> placeholder in defaultValue`);
      }
      if (e.prodBehavior && !e.prodBehavior.toLowerCase().includes('secret')) {
        errors.push(`Secret configuration '${e.id}' prodBehavior must indicate external secret supply`);
      }
    }

    if (params.validFeatureIds) {
      for (const fid of e.relatedFeatures) {
        if (!params.validFeatureIds.has(fid)) {
          errors.push(`Configuration '${e.id}' references unknown feature '${fid}'`);
        }
      }
    }
  }

  // Validate dependency IDs & check for cycles
  const depMap = new Map<string, readonly string[]>();
  for (const e of params.entries) {
    depMap.set(e.id, e.dependencies);
    for (const depId of e.dependencies) {
      if (!ids.has(depId)) {
        errors.push(`Configuration '${e.id}' references unknown dependency '${depId}'`);
      }
    }
  }

  const visiting = new Set<string>();
  const visited = new Set<string>();
  const hasCycle = (nodeId: string): boolean => {
    if (visiting.has(nodeId)) return true;
    if (visited.has(nodeId)) return false;
    visiting.add(nodeId);
    for (const dep of depMap.get(nodeId) ?? []) {
      if (hasCycle(dep)) return true;
    }
    visiting.delete(nodeId);
    visited.add(nodeId);
    return false;
  };
  for (const e of params.entries) {
    if (hasCycle(e.id)) {
      errors.push(`Dependency cycle detected involving configuration '${e.id}'`);
      break;
    }
  }

  // Scan serialized metadata for forbidden secret/IP literals without echoing matched values
  const serialized = JSON.stringify(params.entries);
  for (const pat of FORBIDDEN_SECRET_PATTERNS) {
    if (pat.regex.test(serialized)) {
      errors.push(`Stage 8 metadata contains forbidden literal (${pat.label})`);
    }
  }

  return {
    valid: errors.length === 0,
    errors,
    counts: computeStage8MetadataCounts(params),
  };
}
