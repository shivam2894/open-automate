import { describe, expect, it } from 'vitest';
import {
  ARCHITECTURE_COMPONENTS,
  COMPOSE_MANIFESTS,
  CONFIGURATION_ENTRIES,
  DEPLOYMENT_ENVIRONMENTS,
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_FLOWS,
  DEPLOYMENT_RELATIONSHIPS,
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  HEALTH_CHECKS,
  HOST_PREREQUISITES,
  OBSERVABILITY_COMPONENTS,
  OBSERVABILITY_FINDINGS,
  PERSISTENT_VOLUMES,
  validateSourceReferenceLineRange,
  validateStage10Metadata,
} from '../data/architecture-guide';

const buildValidInput = () => ({
  manifests: COMPOSE_MANIFESTS,
  networks: DOCKER_NETWORKS,
  volumes: PERSISTENT_VOLUMES,
  services: DEPLOYMENT_SERVICES,
  findings: DEPLOYMENT_FINDINGS,
  flows: DEPLOYMENT_FLOWS,
  relationships: DEPLOYMENT_RELATIONSHIPS,
  hostPrerequisites: HOST_PREREQUISITES,
  environments: DEPLOYMENT_ENVIRONMENTS,
  validStage2Ids: new Set(ARCHITECTURE_COMPONENTS.map((c) => c.id)),
  validConfigIds: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
  validObservabilityIds: new Set([
    ...OBSERVABILITY_COMPONENTS.map((c) => c.id),
    ...HEALTH_CHECKS.map((h) => h.id),
    ...OBSERVABILITY_FINDINGS.map((f) => f.id),
  ]),
});

describe('Stage 10B — Deployment Metadata & Validation', () => {
  it('validates canonical deployment catalog, flows, relationships, and invariants with zero errors', () => {
    const res = validateStage10Metadata(buildValidInput());
    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
    expect(res.counts.canonicalServices).toBe(19);
    expect(res.counts.canonicalManifests).toBe(1);
    expect(res.counts.activeSecondaryManifests).toBe(3);
    expect(res.counts.deprecatedLegacyManifests).toBe(3);
    expect(res.counts.additionalManifests).toBe(6);
    expect(res.counts.totalManifests).toBe(7);
    expect(res.counts.networks).toBe(9);
    expect(res.counts.internalNetworks).toBe(7);
    expect(res.counts.externalNetworks).toBe(2);
    expect(res.counts.namedVolumes).toBe(10);
    expect(res.counts.findings).toBe(8);
    expect(res.counts.highFindings).toBe(3);
    expect(res.counts.mediumFindings).toBe(4);
    expect(res.counts.lowFindings).toBe(1);
    expect(res.counts.flows).toBe(10);
  });

  it('rejects duplicate service IDs, service names, and manifest paths', () => {
    const base = buildValidInput();
    const res = validateStage10Metadata({
      ...base,
      services: [DEPLOYMENT_SERVICES[0], ...DEPLOYMENT_SERVICES.slice(0, 18)],
      manifests: [COMPOSE_MANIFESTS[0], ...COMPOSE_MANIFESTS.slice(0, 6)],
    });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('duplicate id'))).toBe(true);
    expect(res.errors.some((e) => e.includes('duplicate serviceName'))).toBe(true);
    expect(res.errors.some((e) => e.includes('duplicate path'))).toBe(true);
  });

  it('rejects incorrect inventory totals for services, manifests, networks, volumes, and findings', () => {
    const base = buildValidInput();
    const res = validateStage10Metadata({
      ...base,
      services: DEPLOYMENT_SERVICES.slice(0, 18),
      manifests: COMPOSE_MANIFESTS.slice(0, 6),
      networks: DOCKER_NETWORKS.slice(0, 8),
      volumes: PERSISTENT_VOLUMES.slice(0, 9),
      findings: DEPLOYMENT_FINDINGS.slice(0, 7),
    });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('expected 19 canonical Compose services'))).toBe(true);
    expect(res.errors.some((e) => e.includes('expected 1 canonical + 3 active + 3 legacy = 7 manifests'))).toBe(true);
    expect(res.errors.some((e) => e.includes('expected 9 networks'))).toBe(true);
    expect(res.errors.some((e) => e.includes('expected 10 named volumes'))).toBe(true);
    expect(res.errors.some((e) => e.includes('expected 8 findings'))).toBe(true);
  });

  it('rejects broken network, volume, dependency, flow, relationship, source, and cross-stage references', () => {
    const base = buildValidInput();
    const badSvc = {
      ...DEPLOYMENT_SERVICES[0],
      networkIds: ['net-missing'],
      volumeIds: ['vol-missing'],
      dependsOnServiceIds: ['svc-missing'],
      relatedStage2Ids: ['dep-missing'],
      relatedConfigIds: ['cfg-missing'],
      relatedObservabilityIds: ['obs-missing'],
      sourceFiles: [{ ...DEPLOYMENT_SERVICES[0].sourceFiles[0], path: '../bad', lineRange: { start: 0, end: -1 } }],
    };
    const badFlow = {
      ...DEPLOYMENT_FLOWS[0],
      steps: [{ ...DEPLOYMENT_FLOWS[0].steps[0], order: 99 }],
    };
    const badRel = {
      ...DEPLOYMENT_RELATIONSHIPS[0],
      toType: 'network' as const,
      toId: 'net-missing',
    };
    const badFinding = {
      ...DEPLOYMENT_FINDINGS[0],
      severity: 'CRITICAL' as unknown as 'HIGH',
      status: 'fixed' as unknown as 'open',
    };

    const res = validateStage10Metadata({
      ...base,
      services: [badSvc, ...DEPLOYMENT_SERVICES.slice(1)],
      flows: [badFlow, ...DEPLOYMENT_FLOWS.slice(1)],
      relationships: [badRel, ...DEPLOYMENT_RELATIONSHIPS.slice(1)],
      findings: [badFinding, ...DEPLOYMENT_FINDINGS.slice(1)],
    });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes("unknown network 'net-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown volume 'vol-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown service 'svc-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown Stage 2 ID 'dep-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown Stage 8 config ID 'cfg-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown Stage 9 ID 'obs-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes('invalid SourceReference'))).toBe(true);
    expect(res.errors.some((e) => e.includes('expected 1'))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown toId network 'net-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes('invalid severity'))).toBe(true);
    expect(res.errors.some((e) => e.includes('invalid status'))).toBe(true);
  });

  it('requires non-empty cross-stage validation context sets at runtime (F10B1-01)', () => {
    const base = buildValidInput();
    const res = validateStage10Metadata({
      ...base,
      validStage2Ids: undefined as unknown as ReadonlySet<string>,
      validConfigIds: new Set<string>(),
      validObservabilityIds: undefined as unknown as ReadonlySet<string>,
    });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes("'validStage2Ids' must be a non-empty Set"))).toBe(true);
    expect(res.errors.some((e) => e.includes("'validConfigIds' must be a non-empty Set"))).toBe(true);
    expect(res.errors.some((e) => e.includes("'validObservabilityIds' must be a non-empty Set"))).toBe(true);
  });

  it('validates finding-origin and pipeline-step-origin relationships and rejects unsupported/broken endpoints (F10B1-02)', () => {
    const base = buildValidInput();
    const validFindingRel = {
      ...DEPLOYMENT_RELATIONSHIPS[0],
      id: 'rel-valid-finding',
      fromType: 'finding' as const,
      fromId: DEPLOYMENT_FINDINGS[0].id,
      relationship: 'affected-by-finding' as const,
      toType: 'service' as const,
      toId: DEPLOYMENT_SERVICES[0].id,
    };
    const validStepRel = {
      ...DEPLOYMENT_RELATIONSHIPS[0],
      id: 'rel-valid-step',
      fromType: 'pipeline-step' as const,
      fromId: DEPLOYMENT_FLOWS[0].steps[0].id,
      relationship: 'cross-stage-link' as const,
      toType: 'stage-2' as const,
      toId: 'dep-control-plane',
    };

    const validRes = validateStage10Metadata({
      ...base,
      relationships: [...DEPLOYMENT_RELATIONSHIPS, validFindingRel, validStepRel],
    });
    expect(validRes.valid).toBe(true);

    const badRels = [
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-from-finding', fromType: 'finding' as const, fromId: 'F10A-999' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-from-step', fromType: 'pipeline-step' as const, fromId: 'step-missing' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-from-type', fromType: 'unknown-from' as unknown as 'service', fromId: 'svc-nginx' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-type', toType: 'unknown-to' as unknown as 'network', toId: 'net-frontend' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-blank-ids', fromId: '   ', toId: '' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-vol', toType: 'volume' as const, toId: 'vol-missing' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-svc', toType: 'service' as const, toId: 'svc-missing' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-find', toType: 'finding' as const, toId: 'F10A-missing' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-s2', toType: 'stage-2' as const, toId: 'dep-missing' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-cfg', toType: 'config' as const, toId: 'cfg-missing' },
      { ...DEPLOYMENT_RELATIONSHIPS[0], id: 'rel-bad-to-obs', toType: 'observability' as const, toId: 'obs-missing' },
    ];

    const badRes = validateStage10Metadata({
      ...base,
      relationships: [...DEPLOYMENT_RELATIONSHIPS, ...badRels],
    });
    expect(badRes.valid).toBe(false);
    expect(badRes.errors.some((e) => e.includes('rel-bad-from-finding') && e.includes('unknown fromId finding'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-from-step') && e.includes('unknown fromId pipeline-step'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-from-type') && e.includes("unsupported fromType 'unknown-from'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-type') && e.includes("unsupported toType 'unknown-to'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-blank-ids') && e.includes("field 'fromId' is missing or empty"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-blank-ids') && e.includes("field 'toId' is missing or empty"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-vol') && e.includes('unknown toId volume'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-svc') && e.includes('unknown toId service'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-find') && e.includes('unknown toId finding'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-s2') && e.includes('unknown toId Stage 2'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-cfg') && e.includes('unknown toId Stage 8 config'))).toBe(true);
    expect(badRes.errors.some((e) => e.includes('rel-bad-to-obs') && e.includes('unknown toId Stage 9 observability'))).toBe(true);
  });

  it('rejects duplicate/blank container names, empty/missing flow steps, duplicate orders, and blank step text (F10B1-03)', () => {
    const base = buildValidInput();
    const dupContainerSvc = {
      ...DEPLOYMENT_SERVICES[1],
      containerName: `  ${DEPLOYMENT_SERVICES[0].containerName.toUpperCase()}  `,
    };
    const blankContainerSvc = {
      ...DEPLOYMENT_SERVICES[2],
      containerName: '   ',
    };
    const emptyFlow = {
      ...DEPLOYMENT_FLOWS[0],
      steps: [],
    };
    const missingStepsFlow = {
      ...DEPLOYMENT_FLOWS[1],
      steps: undefined as unknown as typeof DEPLOYMENT_FLOWS[1]['steps'],
    };
    const badStepFlow = {
      ...DEPLOYMENT_FLOWS[2],
      steps: [
        {
          ...DEPLOYMENT_FLOWS[2].steps[0],
          title: '   ',
          responsibleComponent: '',
          input: ' ',
          output: '',
          failureCondition: '  ',
          recoveryAction: '',
        },
        {
          ...DEPLOYMENT_FLOWS[2].steps[1],
          id: DEPLOYMENT_FLOWS[2].steps[0].id,
          order: 1,
        },
      ],
    };

    const res = validateStage10Metadata({
      ...base,
      services: [DEPLOYMENT_SERVICES[0], dupContainerSvc, blankContainerSvc, ...DEPLOYMENT_SERVICES.slice(3)],
      flows: [emptyFlow, missingStepsFlow, badStepFlow, ...DEPLOYMENT_FLOWS.slice(3)],
    });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('duplicate containerName') && e.includes(DEPLOYMENT_SERVICES[0].id))).toBe(true);
    expect(res.errors.some((e) => e.includes("field 'containerName' is missing or empty"))).toBe(true);
    expect(res.errors.some((e) => e.includes(emptyFlow.id) && e.includes("field 'steps' must be a non-empty array"))).toBe(true);
    expect(res.errors.some((e) => e.includes(missingStepsFlow.id) && e.includes("field 'steps' must be a non-empty array"))).toBe(true);
    expect(res.errors.some((e) => e.includes('duplicate step id'))).toBe(true);
    expect(res.errors.some((e) => e.includes('duplicate step order 1'))).toBe(true);
    for (const field of ['title', 'responsibleComponent', 'input', 'output', 'failureCondition', 'recoveryAction']) {
      expect(res.errors.some((e) => e.includes(`missing or blank required field '${field}'`))).toBe(true);
    }
  });

  it.each([
    { label: 'POSIX absolute path', path: '/etc/passwd', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'absolute POSIX' },
    { label: 'Windows drive-letter path', path: 'C:\\openautomate\\file.yml', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'Windows drive-letter' },
    { label: 'UNC backslash path', path: '\\\\server\\share\\file.yml', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'UNC' },
    { label: 'UNC forward-slash path', path: '//server/share/file.yml', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'UNC' },
    { label: 'parent-directory traversal', path: 'docker/../../secret.yml', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'traversal' },
    { label: 'backslash separator', path: 'docker\\docker-compose.yml', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'backslash' },
    { label: 'empty path', path: '   ', lineRange: { start: 1, end: 2 }, baseline: 100, expected: 'empty' },
    { label: 'baseline overflow', path: 'docker/docker-compose.yml', lineRange: { start: 1, end: 150 }, baseline: 100, expected: 'exceeds baseline file length' },
    { label: 'non-positive baselineLineCount', path: 'docker/docker-compose.yml', lineRange: { start: 1, end: 2 }, baseline: 0, expected: 'Invalid baselineLineCount' },
  ])('validateSourceReferenceLineRange rejects $label (F10B1-04)', ({ path, lineRange, baseline, expected }) => {
    const err = validateSourceReferenceLineRange(
      { path, symbol: 'test', lineRange, commitSha: '064a482b3ecb4e5747abe5ffa7361c6dae614600', referenceType: 'config' },
      baseline
    );
    expect(err).not.toBeNull();
    expect(err?.reason).toContain(expected);
  });
});
