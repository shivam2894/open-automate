import { describe, expect, it } from 'vitest';
import {
  ADR_CATALOG,
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  CONFIGURATION_ENTRIES,
  DATABASE_TABLES,
  DEPLOYMENT_SERVICES,
  EXTENSION_IMPACT_EDGES,
  EXTENSION_PLAYBOOKS,
  GLOSSARY_TERMS,
  HEALTH_CHECKS,
  OBSERVABILITY_COMPONENTS,
  SECURITY_COMPONENTS,
  TRUST_BOUNDARIES,
  UNIFIED_STORAGE_SYSTEMS,
  validateStage11Metadata,
} from '../data/architecture-guide';

const buildValidInput = () => ({
  adrs: ADR_CATALOG,
  glossary: GLOSSARY_TERMS,
  playbooks: EXTENSION_PLAYBOOKS,
  impactEdges: EXTENSION_IMPACT_EDGES,
  validStage2Ids: new Set(ARCHITECTURE_COMPONENTS.map((c) => c.id)),
  validStage6Ids: new Set([
    ...DATABASE_TABLES.map((t) => t.id),
    ...UNIFIED_STORAGE_SYSTEMS.map((s) => s.id),
  ]),
  validStage7Ids: new Set([
    ...SECURITY_COMPONENTS.map((c) => c.id),
    ...TRUST_BOUNDARIES.map((b) => b.id),
    ...AUTH_MECHANISMS.map((a) => a.id),
    ...AUTHORIZATION_ROLES.map((r) => r.id),
  ]),
  validConfigIds: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
  validObservabilityIds: new Set([
    ...OBSERVABILITY_COMPONENTS.map((c) => c.id),
    ...HEALTH_CHECKS.map((h) => h.id),
  ]),
  validDeploymentIds: new Set(DEPLOYMENT_SERVICES.map((s) => s.id)),
});

describe('Stage 11B — Metadata Architecture, Catalogs & Validation', () => {
  it('validates canonical ADR, glossary, 10-playbook, and impact-edge catalogs with zero errors', () => {
    const res = validateStage11Metadata(buildValidInput());
    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
    expect(res.counts.adrs).toBe(ADR_CATALOG.length);
    expect(res.counts.duplicateAdrNumbers).toBe(2); // ADR-30 and ADR-31
    expect(res.counts.unknownRationaleAdrs).toBeGreaterThanOrEqual(3);
    expect(res.counts.supersededAdrs).toBe(4); // ADR-02, ADR-06, ADR-10, ADR-33
    expect(res.counts.playbooks).toBe(10);
    expect(res.counts.glossaryTerms).toBe(GLOSSARY_TERMS.length);
  });

  it('preserves duplicate historical ADR-30/ADR-31 numbers with unique catalog IDs and rejects missing duplicate warnings', () => {
    const adr30s = ADR_CATALOG.filter((a) => a.adrNumber === 'ADR-30');
    expect(adr30s).toHaveLength(2);
    expect(new Set(adr30s.map((a) => a.id)).size).toBe(2);

    const base = buildValidInput();
    const badAdrs = ADR_CATALOG.map((a) =>
      a.id === 'adr-030-incident-lifecycle' ? { ...a, duplicateNumberWarning: '' } : a
    );
    const res = validateStage11Metadata({ ...base, adrs: badAdrs });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('duplicateNumberWarning'))).toBe(true);
  });

  it('separates rationaleKnown from codeReconciliationStatus and rejects fabricated rationale placeholders', () => {
    const adr06 = ADR_CATALOG.find((a) => a.id === 'adr-006-outbound-worker-comm');
    const adr09 = ADR_CATALOG.find((a) => a.id === 'adr-009-clean-start-schema');
    expect(adr06?.codeReconciliationStatus).toBe('superseded-in-code');
    expect(adr06?.rationaleKnown).toBe(false);
    expect(adr09?.codeReconciliationStatus).toBe('verified-implemented');
    expect(adr09?.rationaleKnown).toBe(false);

    const base = buildValidInput();
    const badAdrs = ADR_CATALOG.map((a) =>
      a.id === 'adr-006-outbound-worker-comm'
        ? { ...a, rationaleSummary: 'Chosen for performance.' }
        : a
    );
    const res = validateStage11Metadata({ ...base, adrs: badAdrs });
    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('Unknown/Pending'))).toBe(true);
  });

  it('verifies all 10 playbooks, RabbitMQ conditional/not-required conclusions, and verification classifications', () => {
    expect(EXTENSION_PLAYBOOKS.map((p) => p.id)).toEqual([
      'ext-local-dev-grid',
      'ext-browser-action',
      'ext-locator-strategy',
      'ext-test-node',
      'ext-rest-endpoint',
      'ext-flyway-migration',
      'ext-frontend-feature',
      'ext-micrometer-metric',
      'ext-config-property',
      'ext-compose-service',
    ]);
    const localPb = EXTENSION_PLAYBOOKS[0];
    expect(localPb.prerequisites.some((p) => p.includes('CONDITIONAL') && p.includes('NOT required by worker'))).toBe(true);
  });

  it('requires non-empty Stage11CrossStageContext for Stages 2/6/7/8/9/10 and rejects invalid cross-stage IDs', () => {
    const base = buildValidInput();
    const missingCtxRes = validateStage11Metadata({
      ...base,
      validStage2Ids: new Set<string>(),
      validStage6Ids: new Set<string>(),
      validStage7Ids: new Set<string>(),
      validConfigIds: new Set<string>(),
      validObservabilityIds: new Set<string>(),
      validDeploymentIds: new Set<string>(),
    });
    expect(missingCtxRes.valid).toBe(false);
    for (const label of [
      'validStage2Ids',
      'validStage6Ids',
      'validStage7Ids',
      'validConfigIds',
      'validObservabilityIds',
      'validDeploymentIds',
    ]) {
      expect(missingCtxRes.errors.some((e) => e.includes(label))).toBe(true);
    }

    const badPb = {
      ...EXTENSION_PLAYBOOKS[0],
      crossStageLinks: {
        stage2Ids: ['dep-missing'],
        stage6Ids: ['tbl-missing'],
        stage7Ids: ['sec-missing'],
        configIds: ['cfg-missing'],
        observabilityIds: ['obs-missing'],
        deploymentIds: ['svc-missing'],
      },
    };
    const badRes = validateStage11Metadata({
      ...base,
      playbooks: [badPb, ...EXTENSION_PLAYBOOKS.slice(1)],
    });
    expect(badRes.valid).toBe(false);
    expect(badRes.errors.some((e) => e.includes("unknown Stage 2 ID 'dep-missing'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes("unknown Stage 6 ID 'tbl-missing'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes("unknown Stage 7 ID 'sec-missing'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes("unknown Stage 8 config ID 'cfg-missing'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes("unknown Stage 9 observability ID 'obs-missing'"))).toBe(true);
    expect(badRes.errors.some((e) => e.includes("unknown Stage 10 deployment ID 'svc-missing'"))).toBe(true);
  });

  it('rejects duplicate IDs, duplicate glossary terms, broken internal links, unsafe source paths, and invalid playbook matrices', () => {
    const base = buildValidInput();
    const res = validateStage11Metadata({
      ...base,
      adrs: [
        { ...ADR_CATALOG[0], relatedAdrIds: ['adr-missing'], relatedGlossaryIds: ['term-missing'] },
        ADR_CATALOG[0],
        ...ADR_CATALOG.slice(2),
      ],
      glossary: [
        { ...GLOSSARY_TERMS[0], relatedTermIds: ['term-missing'], relatedAdrIds: ['adr-missing'] },
        { ...GLOSSARY_TERMS[1], term: GLOSSARY_TERMS[0].term },
        ...GLOSSARY_TERMS.slice(2),
      ],
      playbooks: [
        {
          ...EXTENSION_PLAYBOOKS[0],
          affectedModules: ['invalid-mod' as unknown as 'backend'],
          verificationMatrix: [
            {
              module: 'backend',
              classification: 'Optional' as unknown as 'Required',
              checkDescription: 'bad',
              command: 'mvn test',
            },
          ],
          sourceFiles: [{ path: '/etc/passwd', symbol: 'bad', lineRange: { start: 0, end: -1 }, referenceType: 'config' }],
        },
        ...EXTENSION_PLAYBOOKS.slice(1),
      ],
      impactEdges: [
        { ...EXTENSION_IMPACT_EDGES[0], from: 'ext-missing', to: 'target-missing', evidenceKind: 'guessed' as unknown as 'verified-source' },
        ...EXTENSION_IMPACT_EDGES.slice(1),
      ],
    });

    expect(res.valid).toBe(false);
    expect(res.errors.some((e) => e.includes('duplicate id'))).toBe(true);
    expect(res.errors.some((e) => e.includes('duplicate canonical term'))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown relatedAdrId 'adr-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown relatedGlossaryId 'term-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown relatedTermId 'term-missing'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unsupported module 'invalid-mod'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("invalid verificationMatrix classification 'Optional'"))).toBe(true);
    expect(res.errors.some((e) => e.includes('invalid SourceReference'))).toBe(true);
    expect(res.errors.some((e) => e.includes("invalid evidenceKind 'guessed'"))).toBe(true);
    expect(res.errors.some((e) => e.includes("unknown from playbook 'ext-missing'"))).toBe(true);
  });
});
