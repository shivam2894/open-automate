import { describe, expect, it } from 'vitest';
import {
  ADR_CATALOG,
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  CI_QUALITY_GAP_FINDINGS,
  CI_QUALITY_GATE_STAGES,
  DEPLOYMENT_SERVICES,
  DIAGNOSTIC_SCENARIOS,
  DOCKER_NETWORKS,
  GRAFANA_DASHBOARDS,
  HEALTH_CHECKS,
  METRIC_DEFINITIONS,
  OBSERVABILITY_COMPONENTS,
  PERSISTENT_VOLUMES,
  SECURITY_COMPONENTS,
  TEST_INFRASTRUCTURE_CATALOG,
  TEST_SUITES_CATALOG,
  TEST_TRACEABILITY_CATALOG,
  TESTING_PLAYBOOKS,
  TESTING_SURFACES,
  TRUST_BOUNDARIES,
  validateStage14Metadata,
} from '../data/architecture-guide';
import type { Stage14ValidationInput } from '../data/architecture-guide/testing';

function createValidStage14Input(): Stage14ValidationInput {
  return {
    surfaces: TESTING_SURFACES,
    suites: TEST_SUITES_CATALOG,
    infrastructure: TEST_INFRASTRUCTURE_CATALOG,
    ciStages: CI_QUALITY_GATE_STAGES,
    ciFindings: CI_QUALITY_GAP_FINDINGS,
    traceability: TEST_TRACEABILITY_CATALOG,
    playbooks: TESTING_PLAYBOOKS,
    componentIds: new Set(ARCHITECTURE_COMPONENTS.map((c) => c.id)),
    securityComponentIds: new Set([
      ...SECURITY_COMPONENTS.map((c) => c.id),
      ...TRUST_BOUNDARIES.map((b) => b.id),
      ...AUTH_MECHANISMS.map((m) => m.id),
      ...AUTHORIZATION_ROLES.map((r) => r.id),
    ]),
    observabilityIds: new Set([
      ...OBSERVABILITY_COMPONENTS.map((c) => c.id),
      ...HEALTH_CHECKS.map((h) => h.id),
      ...METRIC_DEFINITIONS.map((m) => m.id),
      ...GRAFANA_DASHBOARDS.map((d) => d.id),
    ]),
    deploymentServiceIds: new Set([
      ...DEPLOYMENT_SERVICES.map((s) => s.id),
      ...DOCKER_NETWORKS.map((n) => n.id),
      ...PERSISTENT_VOLUMES.map((v) => v.id),
    ]),
    decisionIds: new Set(ADR_CATALOG.map((a) => a.id)),
    troubleshootingScenarioIds: new Set(DIAGNOSTIC_SCENARIOS.map((s) => s.id)),
  };
}

describe('Stage 14B — Testing & Quality Engineering Metadata', () => {
  describe('Positive catalog & reconciliation checks', () => {
    it('passes full Stage 14 metadata validation with zero errors', () => {
      const result = validateStage14Metadata(createValidStage14Input());
      expect(result.errors).toEqual([]);
      expect(result.valid).toBe(true);
    });

    it('covers all 6 testing surfaces with mutually exclusive primary categories summing to totalTestFiles', () => {
      expect(TESTING_SURFACES.map((s) => s.id)).toEqual([
        'backend',
        'execution-core',
        'worker',
        'frontend',
        'extension',
        'ops-and-load',
      ]);

      for (const surface of TESTING_SURFACES) {
        const sum = surface.primaryCategories.reduce((acc, c) => acc + c.fileCount, 0);
        expect(sum).toBe(surface.totalTestFiles);
      }

      const backend = TESTING_SURFACES.find((s) => s.id === 'backend')!;
      expect(backend.totalTestFiles).toBe(231);
      expect(backend.caseMetric.count).toBe(1581);

      const execCore = TESTING_SURFACES.find((s) => s.id === 'execution-core')!;
      expect(execCore.totalTestFiles).toBe(49);
      expect(execCore.caseMetric.count).toBe(512);

      const worker = TESTING_SURFACES.find((s) => s.id === 'worker')!;
      expect(worker.totalTestFiles).toBe(16);
      expect(worker.caseMetric.count).toBe(83);

      const frontend = TESTING_SURFACES.find((s) => s.id === 'frontend')!;
      expect(frontend.totalTestFiles).toBe(79);

      const extension = TESTING_SURFACES.find((s) => s.id === 'extension')!;
      expect(extension.totalTestFiles).toBe(11);

      const ops = TESTING_SURFACES.find((s) => s.id === 'ops-and-load')!;
      expect(ops.totalTestFiles).toBe(6);
    });

    it('includes all 11 Jenkinsfile stages and all 8 Stage 14A findings', () => {
      expect(CI_QUALITY_GATE_STAGES).toHaveLength(11);
      expect(CI_QUALITY_GATE_STAGES.map((s) => s.stageNumber)).toEqual([
        1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11,
      ]);
      expect(CI_QUALITY_GAP_FINDINGS.map((f) => f.id)).toEqual([
        'F14A-01',
        'F14A-02',
        'F14A-03',
        'F14A-04',
        'F14A-05',
        'F14A-06',
        'F14A-07',
        'F14A-08',
      ]);
    });

    it('includes 15 traceability domains and 12 verified playbooks', () => {
      expect(TEST_TRACEABILITY_CATALOG).toHaveLength(15);
      expect(TESTING_PLAYBOOKS).toHaveLength(12);
      expect(TEST_INFRASTRUCTURE_CATALOG.length).toBeGreaterThanOrEqual(9);
      expect(TEST_SUITES_CATALOG.length).toBeGreaterThanOrEqual(20);
    });
  });

  describe('Negative validation rejection checks (15 cases)', () => {
    it('1. rejects primaryCategories sum mismatch (double counting)', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        surfaces: input.surfaces.map((s) =>
          s.id === 'backend' ? { ...s, totalTestFiles: 999 } : s
        ),
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_INVENTORY_MISMATCH')).toBe(true);
    });

    it('2. rejects duplicate primary category within a surface', () => {
      const input = createValidStage14Input();
      const backend = input.surfaces[0];
      const tampered = {
        ...input,
        surfaces: [
          {
            ...backend,
            totalTestFiles: backend.totalTestFiles + 5,
            primaryCategories: [
              ...backend.primaryCategories,
              {
                category: backend.primaryCategories[0].category,
                label: 'Duplicate',
                fileCount: 5,
                description: 'dup',
              },
            ],
          },
          ...input.surfaces.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_DUPLICATE_PRIMARY_CATEGORY')).toBe(true);
    });

    it('3. rejects duplicate test suite IDs', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        suites: [...input.suites, input.suites[0]],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_DUPLICATE_ID')).toBe(true);
    });

    it('4. rejects suite referencing an unknown surfaceId', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        suites: [
          { ...input.suites[0], surfaceId: 'unknown-surface' as never },
          ...input.suites.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNKNOWN_SURFACE_REF')).toBe(true);
    });

    it('5. rejects suite referencing an unknown infrastructure dependency ID', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        suites: [
          { ...input.suites[0], infrastructureDependencies: ['infra-does-not-exist'] },
          ...input.suites.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNKNOWN_INFRA_REF')).toBe(true);
    });

    it('6. rejects unsafe parent-traversal sourceRef path', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        suites: [
          {
            ...input.suites[0],
            sourceRefs: [{ ...input.suites[0].sourceRefs[0], path: '../../etc/passwd' }],
          },
          ...input.suites.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNSAFE_SOURCE_PATH')).toBe(true);
    });

    it('7. rejects invalid commitSha in sourceRefs', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        suites: [
          {
            ...input.suites[0],
            sourceRefs: [{ ...input.suites[0].sourceRefs[0], commitSha: 'not-a-sha' }],
          },
          ...input.suites.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_INVALID_COMMIT_SHA')).toBe(true);
    });

    it('8. rejects empty sourceRefs array on an entity', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        playbooks: [{ ...input.playbooks[0], sourceRefs: [] }, ...input.playbooks.slice(1)],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_EMPTY_SOURCE_REFS')).toBe(true);
    });

    it('9. rejects out-of-bounds sourceRef lineRange when getLineCount is provided', () => {
      const input = createValidStage14Input();
      const tampered: Stage14ValidationInput = {
        ...input,
        getLineCount: () => 5,
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_INVALID_LINE_RANGE')).toBe(true);
    });

    it('10. rejects traceability entry referencing an unknown testSuiteId', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        traceability: [
          { ...input.traceability[0], testSuiteIds: ['suite-missing'] },
          ...input.traceability.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNKNOWN_SUITE_REF')).toBe(true);
    });

    it('11. rejects traceability entry referencing an unknown ciGateStageId', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        traceability: [
          { ...input.traceability[0], ciGateStageIds: ['ci-stage-99-missing'] },
          ...input.traceability.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNKNOWN_CI_STAGE_REF')).toBe(true);
    });

    it('12. rejects partially-verified or not-found traceability entry without gapNote', () => {
      const input = createValidStage14Input();
      const partialIdx = input.traceability.findIndex(
        (t) => t.verificationStatus === 'partially-verified'
      );
      const tampered = {
        ...input,
        traceability: input.traceability.map((t, idx) =>
          idx === partialIdx ? { ...t, gapNote: '' } : t
        ),
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_MISSING_GAP_NOTE')).toBe(true);
    });

    it('13. rejects duplicate CI stageNumber', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        ciStages: [
          input.ciStages[0],
          { ...input.ciStages[1], stageNumber: input.ciStages[0].stageNumber },
          ...input.ciStages.slice(2),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_DUPLICATE_STAGE_NUMBER')).toBe(true);
    });

    it('14. rejects unknown cross-stage component link', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        suites: [
          { ...input.suites[0], crossStageLinks: { components: ['non-existent-component'] } },
          ...input.suites.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNKNOWN_CROSS_STAGE_LINK')).toBe(true);
    });

    it('15. rejects realistic token literal inside playbook commands', () => {
      const input = createValidStage14Input();
      const tampered = {
        ...input,
        playbooks: [
          {
            ...input.playbooks[0],
            commands: ['curl -H "Authorization: Bearer owk_boot_AbCdEfGhIjKlMnOpQrStUvWx"'],
          },
          ...input.playbooks.slice(1),
        ],
      };
      const res = validateStage14Metadata(tampered);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE14_UNSAFE_TOKEN_IN_PLAYBOOK')).toBe(true);
    });
  });
});
