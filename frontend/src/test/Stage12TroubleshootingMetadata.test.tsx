import fs from 'node:fs';
import path from 'node:path';
import { describe, expect, it } from 'vitest';
import {
  ADR_CATALOG,
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  CONFIGURATION_ENTRIES,
  DATABASE_TABLES,
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_SERVICES,
  DIAGNOSTIC_SCENARIOS,
  DOCKER_NETWORKS,
  EXTENSION_PLAYBOOKS,
  GLOSSARY_TERMS,
  GRAFANA_DASHBOARDS,
  HEALTH_CHECKS,
  METRIC_DEFINITIONS,
  OBSERVABILITY_COMPONENTS,
  PERSISTENT_VOLUMES,
  SECURITY_COMPONENTS,
  TROUBLESHOOTING_SCENARIOS,
  TRUST_BOUNDARIES,
  UNIFIED_STORAGE_SYSTEMS,
  validateStage12Metadata,
  type DiagnosticScenario,
  type Stage12ValidationInput,
} from '../data/architecture-guide';

const REPO_ROOT = path.resolve(import.meta.dirname, '../../..');

function buildBaseContext(): Omit<Stage12ValidationInput, 'scenarios'> {
  return {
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
      ...METRIC_DEFINITIONS.map((m) => m.id),
      ...GRAFANA_DASHBOARDS.map((d) => d.id),
    ]),
    validDeploymentIds: new Set([
      ...DEPLOYMENT_SERVICES.map((s) => s.id),
      ...DOCKER_NETWORKS.map((n) => n.id),
      ...PERSISTENT_VOLUMES.map((v) => v.id),
    ]),
    validStage9ScenarioIds: new Set(TROUBLESHOOTING_SCENARIOS.map((t) => t.id)),
    validStage10FindingIds: new Set(DEPLOYMENT_FINDINGS.map((f) => f.id)),
    validAdrIds: new Set(ADR_CATALOG.map((a) => a.id)),
    validGlossaryIds: new Set(GLOSSARY_TERMS.map((g) => g.id)),
    validPlaybookIds: new Set(EXTENSION_PLAYBOOKS.map((p) => p.id)),
    getLineCount: (relPath: string) => {
      const full = path.join(REPO_ROOT, relPath);
      if (!fs.existsSync(full)) return null;
      return fs.readFileSync(full, 'utf8').split('\n').length;
    },
  };
}

function makeMinimalValidScenario(id = 'diag-sample'): DiagnosticScenario {
  return {
    id,
    title: 'Sample Scenario',
    shortDescription: 'Sample diagnostic scenario',
    symptoms: ['Sample symptom'],
    category: 'execution',
    severity: 'HIGH',
    priority: 'tier-1',
    rootNodeId: 'n-root',
    affectedComponents: ['ExecutionDispatchService'],
    prerequisites: ['Logs'],
    sourceReferences: [],
    crossStageReferences: {},
    relatedScenarioIds: [],
    evidenceSummary: { summary: 'Verified sample', kind: 'verified-source' },
    verificationGuidance: ['Confirm recovery'],
    limitations: ['None'],
    lastVerifiedAgainst: 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075',
    nodes: [
      {
        id: 'n-root',
        kind: 'decision',
        title: 'Root Check',
        questionOrObservation: 'Is component healthy?',
        contextAndInstructions: 'Check health endpoint.',
        responsibleComponent: 'Control Plane',
        evidenceStatus: 'verified-source',
        sourceReferences: [],
        branches: [
          { id: 'b-yes', label: 'Yes', nextNodeId: 'n-term' },
          { id: 'b-no', label: 'No', nextNodeId: 'n-term' },
        ],
      },
      {
        id: 'n-term',
        kind: 'terminal',
        title: 'Outcome',
        questionOrObservation: 'Resolved outcome.',
        responsibleComponent: 'Control Plane',
        evidenceStatus: 'verified-source',
        sourceReferences: [],
        outcome: {
          likelyFailureLocation: 'Control Plane',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['Health check'],
          possibleCauses: ['Config issue'],
          recommendedRemediation: ['Fix config'],
          recoveryVerification: ['Health returns UP'],
        },
      },
    ],
  };
}

describe('Stage 12B — Troubleshooting Metadata & DAG Validation', () => {
  it('validates all 10 approved Tier-1 scenarios, source line ranges, and cross-stage links with zero errors', () => {
    const res = validateStage12Metadata({
      ...buildBaseContext(),
      scenarios: DIAGNOSTIC_SCENARIOS,
    });

    expect(res.errors).toEqual([]);
    expect(res.valid).toBe(true);
    expect(res.counts.scenarios).toBe(10);
    expect(res.counts.decisionNodes).toBeGreaterThanOrEqual(20);
    expect(res.counts.terminalNodes).toBeGreaterThanOrEqual(28);
    expect(res.counts.branchOptions).toBeGreaterThanOrEqual(40);

    const expectedIds = [
      'diag-exec-stuck-queued',
      'diag-worker-online-no-work',
      'diag-exec-stuck-running-fenced',
      'diag-pw-browser-launch-locator',
      'diag-infra-nginx-502-504',
      'diag-db-startup-flyway-hibernate',
      'diag-redis-state-cache',
      'diag-msg-rabbitmq-outbox-dlq',
      'diag-fe-websocket-stale-ui',
      'diag-sec-auth-csrf-401-403',
    ];
    expect(DIAGNOSTIC_SCENARIOS.map((s) => s.id)).toEqual(expectedIds);
  });

  it('supports convergent DAG branches reaching the same shared node', () => {
    const convergent = makeMinimalValidScenario('diag-convergent');
    const res = validateStage12Metadata({
      ...buildBaseContext(),
      scenarios: [convergent],
    });
    expect(res.valid).toBe(true);
    expect(res.errors).toEqual([]);
  });

  it('enforces RabbitMQ vs HTTP polling distinction in diag-exec-stuck-queued and diag-msg-rabbitmq-outbox-dlq', () => {
    const queued = DIAGNOSTIC_SCENARIOS.find((s) => s.id === 'diag-exec-stuck-queued')!;
    const rabbitmq = DIAGNOSTIC_SCENARIOS.find((s) => s.id === 'diag-msg-rabbitmq-outbox-dlq')!;
    expect(queued.evidenceSummary.summary).toMatch(/NOT RabbitMQ/i);
    expect(rabbitmq.evidenceSummary.summary).toMatch(/HTTPS polling, not RabbitMQ/i);
  });

  describe('Negative Validation Fixtures (all 20 integrity rules)', () => {
    const ctx = buildBaseContext();

    it('1. rejects duplicate scenario IDs', () => {
      const a = makeMinimalValidScenario('diag-dup');
      const b = makeMinimalValidScenario('diag-dup');
      const res = validateStage12Metadata({ ...ctx, scenarios: [a, b] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('duplicate scenario id'))).toBe(true);
    });

    it('2. rejects duplicate node IDs within a scenario', () => {
      const s = makeMinimalValidScenario();
      s.nodes = [...s.nodes, { ...s.nodes[1] }];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('duplicate node id'))).toBe(true);
    });

    it('3. rejects missing rootNodeId', () => {
      const s = makeMinimalValidScenario();
      s.rootNodeId = '';
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('missing rootNodeId'))).toBe(true);
    });

    it('4. rejects invalid rootNodeId', () => {
      const s = makeMinimalValidScenario();
      s.rootNodeId = 'n-nonexistent';
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('does not exist in nodes'))).toBe(true);
    });

    it('5. rejects missing branch target', () => {
      const s = makeMinimalValidScenario();
      if (s.nodes[0].kind === 'decision') {
        s.nodes[0].branches[0].nextNodeId = 'n-missing';
      }
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('missing branch target'))).toBe(true);
    });

    it('6. rejects self-loop', () => {
      const s = makeMinimalValidScenario();
      if (s.nodes[0].kind === 'decision') {
        s.nodes[0].branches[0].nextNodeId = 'n-root';
      }
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('self-loop'))).toBe(true);
    });

    it('7. rejects multi-node cycle', () => {
      const s = makeMinimalValidScenario();
      s.nodes = [
        {
          id: 'n-root',
          kind: 'decision',
          title: 'A',
          questionOrObservation: 'Q1?',
          contextAndInstructions: 'C1',
          responsibleComponent: 'Comp',
          evidenceStatus: 'verified-source',
          sourceReferences: [],
          branches: [{ id: 'b1', label: 'To B', nextNodeId: 'n-b' }],
        },
        {
          id: 'n-b',
          kind: 'decision',
          title: 'B',
          questionOrObservation: 'Q2?',
          contextAndInstructions: 'C2',
          responsibleComponent: 'Comp',
          evidenceStatus: 'verified-source',
          sourceReferences: [],
          branches: [{ id: 'b2', label: 'Back to root', nextNodeId: 'n-root' }],
        },
      ];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('cycle detected'))).toBe(true);
    });

    it('8. rejects unreachable node', () => {
      const s = makeMinimalValidScenario();
      s.nodes = [
        ...s.nodes,
        {
          id: 'n-orphan',
          kind: 'terminal',
          title: 'Orphan',
          questionOrObservation: 'Orphan',
          responsibleComponent: 'Comp',
          evidenceStatus: 'verified-source',
          sourceReferences: [],
          outcome: {
            likelyFailureLocation: 'Loc',
            evidenceStatus: 'verified-source',
            supportingEvidence: ['Ev'],
            possibleCauses: ['Cause'],
            recommendedRemediation: ['Fix'],
            recoveryVerification: ['Verify'],
          },
        },
      ];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('unreachable node'))).toBe(true);
    });

    it('9. rejects dead-end decision node', () => {
      const s = makeMinimalValidScenario();
      s.nodes = [
        {
          id: 'n-root',
          kind: 'decision',
          title: 'DeadEnd',
          questionOrObservation: 'Q?',
          contextAndInstructions: 'C',
          responsibleComponent: 'Comp',
          evidenceStatus: 'verified-source',
          sourceReferences: [],
          branches: [],
        },
      ];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('dead-end'))).toBe(true);
    });

    it('10. rejects empty branch label', () => {
      const s = makeMinimalValidScenario();
      if (s.nodes[0].kind === 'decision') {
        s.nodes[0].branches[0].label = '   ';
      }
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('empty branch label'))).toBe(true);
    });

    it('11. rejects decision node with no branches', () => {
      const s = makeMinimalValidScenario();
      if (s.nodes[0].kind === 'decision') {
        s.nodes[0].branches = [];
      }
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('no outgoing branches'))).toBe(true);
    });

    it('12. rejects terminal node with outgoing branches', () => {
      const s = makeMinimalValidScenario();
      (s.nodes[1] as unknown as { branches: unknown[] }).branches = [
        { id: 'b-bad', label: 'Bad', nextNodeId: 'n-root' },
      ];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('terminal node cannot have outgoing branches'))).toBe(true);
    });

    it('13. rejects terminal node without outcome', () => {
      const s = makeMinimalValidScenario();
      (s.nodes[1] as unknown as { outcome: undefined }).outcome = undefined;
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('terminal node missing outcome'))).toBe(true);
    });

    it('14. rejects missing related scenario', () => {
      const s = makeMinimalValidScenario();
      s.relatedScenarioIds = ['diag-does-not-exist'];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('missing relatedScenarioId'))).toBe(true);
    });

    it('15. rejects invalid source path', () => {
      const s = makeMinimalValidScenario();
      s.sourceReferences = [
        {
          path: '../etc/passwd',
          symbol: 'bad',
          commitSha: 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075',
          referenceType: 'config',
        },
      ];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('unsafe or empty source reference path'))).toBe(true);
    });

    it('16. rejects invalid line range', () => {
      const s = makeMinimalValidScenario();
      s.sourceReferences = [
        {
          path: 'backend/src/main/resources/application-prod.properties',
          symbol: 'bad',
          lineRange: { start: 1, end: 99999 },
          commitSha: 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075',
          referenceType: 'config',
        },
      ];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.length).toBeGreaterThan(0);
    });

    it('17. rejects invalid cross-stage reference', () => {
      const s = makeMinimalValidScenario();
      s.crossStageReferences = { configIds: ['cfg-does-not-exist'] };
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('invalid config cross-stage reference'))).toBe(true);
    });

    it('18. rejects unsupported evidence classification', () => {
      const s = makeMinimalValidScenario();
      (s.evidenceSummary as unknown as { kind: string }).kind = 'guessed-claim';
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('unsupported evidenceStatus'))).toBe(true);
    });

    it('19. rejects duplicate branch IDs within a node', () => {
      const s = makeMinimalValidScenario();
      if (s.nodes[0].kind === 'decision') {
        s.nodes[0].branches = [
          { id: 'b-same', label: 'Yes', nextNodeId: 'n-term' },
          { id: 'b-same', label: 'No', nextNodeId: 'n-term' },
        ];
      }
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('duplicate branch id'))).toBe(true);
    });

    it('20. rejects scenario with no meaningful symptoms', () => {
      const s = makeMinimalValidScenario();
      s.symptoms = ['   '];
      const res = validateStage12Metadata({ ...ctx, scenarios: [s] });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.includes('meaningful non-empty symptom'))).toBe(true);
    });
  });
});
