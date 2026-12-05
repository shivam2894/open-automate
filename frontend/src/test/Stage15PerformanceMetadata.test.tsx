import { describe, expect, it } from 'vitest';
import {
  CI_QUALITY_GAP_FINDINGS,
  CI_QUALITY_GATE_STAGES,
  CONFIGURATION_ENTRIES,
  DIAGNOSTIC_SCENARIOS,
  DOCKER_NETWORKS,
  DEPLOYMENT_SERVICES,
  ENGINE_COMPONENTS,
  LOAD_TEST_SCRIPTS,
  OBSERVABILITY_COMPONENTS,
  PERFORMANCE_ALERT_RULES,
  PERFORMANCE_COMPONENTS,
  PERFORMANCE_DASHBOARDS,
  PERFORMANCE_FAILURE_SCENARIOS,
  PERFORMANCE_METRICS,
  PERFORMANCE_PLAYBOOKS,
  PROMETHEUS_SCRAPE_JOBS,
  QUERY_DEFINITIONS,
  REALTIME_CHANNELS,
  REDIS_INSTANCES,
  SCALABILITY_DIMENSIONS,
  STAGE15_FINDINGS,
  validateStage15Metadata,
} from '../data/architecture-guide';
import type { Stage15ValidationInput } from '../data/architecture-guide/performance';

function createValidStage15Input(): Stage15ValidationInput {
  return {
    loadTestScripts: LOAD_TEST_SCRIPTS,
    components: PERFORMANCE_COMPONENTS,
    metrics: PERFORMANCE_METRICS,
    scrapeJobs: PROMETHEUS_SCRAPE_JOBS,
    dashboards: PERFORMANCE_DASHBOARDS,
    alertRules: PERFORMANCE_ALERT_RULES,
    scalabilityDimensions: SCALABILITY_DIMENSIONS,
    failureScenarios: PERFORMANCE_FAILURE_SCENARIOS,
    playbooks: PERFORMANCE_PLAYBOOKS,
    findings: STAGE15_FINDINGS,
    stage5Ids: new Set(ENGINE_COMPONENTS.map((c) => c.id)),
    stage6Ids: new Set([
      ...QUERY_DEFINITIONS.map((q) => q.id),
      ...REDIS_INSTANCES.map((r) => r.id),
    ]),
    stage8Ids: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
    stage9Ids: new Set(OBSERVABILITY_COMPONENTS.map((c) => c.id)),
    stage10Ids: new Set([
      ...DEPLOYMENT_SERVICES.map((s) => s.id),
      ...DOCKER_NETWORKS.map((n) => n.id),
      'manifest-canonical',
    ]),
    stage12Ids: new Set(DIAGNOSTIC_SCENARIOS.map((s) => s.id)),
    stage13Ids: new Set(REALTIME_CHANNELS.map((c) => c.id)),
    stage14Ids: new Set([
      ...CI_QUALITY_GATE_STAGES.map((s) => s.id),
      ...CI_QUALITY_GAP_FINDINGS.map((f) => f.id),
    ]),
  };
}

describe('Stage 15B — Performance, Load Testing & Scalability Metadata', () => {
  describe('Positive catalog & inventory checks', () => {
    it('passes validateStage15Metadata with zero errors', () => {
      const res = validateStage15Metadata(createValidStage15Input());
      expect(res.errors).toEqual([]);
      expect(res.valid).toBe(true);
    });

    it('represents all 4 k6 scenarios and 1 preflight script as script-exists-not-executed with 0 retained runs', () => {
      expect(LOAD_TEST_SCRIPTS.map((s) => s.id)).toEqual([
        'perf-scenario-a',
        'perf-scenario-b',
        'perf-scenario-c',
        'perf-scenario-d',
        'perf-preflight',
      ]);
      for (const script of LOAD_TEST_SCRIPTS) {
        expect(script.executionStatus).toBe('script-exists-not-executed');
        expect(script.retainedResultArtifacts).toEqual([]);
        expect(script.wiredInJenkins).toBe(false);
      }
    });

    it('represents all 42 custom Java Micrometer metrics (41 backend + 1 worker) with distinct lifecycle flags', () => {
      expect(PERFORMANCE_METRICS).toHaveLength(42);
      const backendMetrics = PERFORMANCE_METRICS.filter((m) => m.module === 'backend');
      const workerMetrics = PERFORMANCE_METRICS.filter((m) => m.module === 'worker');
      expect(backendMetrics).toHaveLength(41);
      expect(workerMetrics).toHaveLength(1);
      expect(workerMetrics[0].metricName).toBe('openautomate_worker_telemetry_drops_total');
      expect(workerMetrics[0].scraped).toBe(false);
    });

    it('represents 8 scrape jobs, 14 dashboards, 20 alert rules (13 performance-related), 7 components, 6 scalability dims, 7 failure scenarios, 7 playbooks, and 6 findings', () => {
      expect(PROMETHEUS_SCRAPE_JOBS).toHaveLength(8);
      expect(PERFORMANCE_DASHBOARDS).toHaveLength(14);
      expect(PERFORMANCE_ALERT_RULES).toHaveLength(20);
      expect(PERFORMANCE_ALERT_RULES.filter((a) => a.performanceRelated)).toHaveLength(13);
      expect(PERFORMANCE_COMPONENTS).toHaveLength(7);
      expect(SCALABILITY_DIMENSIONS).toHaveLength(6);
      expect(PERFORMANCE_FAILURE_SCENARIOS).toHaveLength(7);
      expect(PERFORMANCE_PLAYBOOKS).toHaveLength(7);
      expect(STAGE15_FINDINGS.map((f) => f.id)).toEqual([
        'F15A-01',
        'F15A-02',
        'F15A-03',
        'F15A-04',
        'F15A-05',
        'F15A-06',
      ]);
    });
  });

  describe('Negative anti-fabrication validation checks (13 cases)', () => {
    it('1. rejects duplicate entity IDs', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        loadTestScripts: [...input.loadTestScripts, input.loadTestScripts[0]],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_DUPLICATE_ID')).toBe(true);
    });

    it('2. rejects missing/empty sourceRefs', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        components: [{ ...input.components[0], sourceRefs: [] }, ...input.components.slice(1)],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_EMPTY_SOURCE_REFS')).toBe(true);
    });

    it('3. rejects invalid commitSha', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        components: [
          {
            ...input.components[0],
            sourceRefs: [{ ...input.components[0].sourceRefs[0], commitSha: 'bad-sha' }],
          },
          ...input.components.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_INVALID_COMMIT_SHA')).toBe(true);
    });

    it('4. rejects out-of-bounds lineRange when getLineCount is provided', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        getLineCount: () => 2,
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_INVALID_LINE_RANGE')).toBe(true);
    });

    it('5. rejects unsafe parent traversal sourceRef path', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        playbooks: [
          {
            ...input.playbooks[0],
            sourceRefs: [{ ...input.playbooks[0].sourceRefs[0], path: '../secrets.env' }],
          },
          ...input.playbooks.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_UNSAFE_SOURCE_PATH')).toBe(true);
    });

    it('6. rejects executed-with-results script lacking retainedResultArtifacts', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        loadTestScripts: [
          {
            ...input.loadTestScripts[0],
            executionStatus: 'executed-with-results',
            retainedResultArtifacts: [],
          },
          ...input.loadTestScripts.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_FALSE_EXECUTION_CLAIM')).toBe(true);
    });

    it('7. rejects dashboarded metric lacking dashboardRefs', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        metrics: [
          { ...input.metrics[0], dashboarded: true, dashboardRefs: [] },
          ...input.metrics.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_DASHBOARDED_WITHOUT_REF')).toBe(true);
    });

    it('8. rejects alerted metric lacking alertNames', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        metrics: [
          { ...input.metrics[0], alerted: true, alertNames: [] },
          ...input.metrics.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_ALERTED_WITHOUT_NAME')).toBe(true);
    });

    it('9. rejects scalability dimension with empty unknownCapacities', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        scalabilityDimensions: [
          { ...input.scalabilityDimensions[0], unknownCapacities: [] },
          ...input.scalabilityDimensions.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_MISSING_SCALABILITY_UNKNOWNS')).toBe(true);
    });

    it('10. rejects playbook command containing external default host or token literal', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        playbooks: [
          {
            ...input.playbooks[0],
            safePlaceholderCommands: ['OPENAUTOMATE_BASE_URL=https://egov-oam.pune.cdac.in k6 run load-tests/scenario-a-api-load.js'],
          },
          ...input.playbooks.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_UNSAFE_PLAYBOOK_COMMAND')).toBe(true);
    });

    it('11. rejects unknown cross-stage IDs', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        components: [
          { ...input.components[0], crossStageLinks: { stage9Ids: ['obs-missing-id'] } },
          ...input.components.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_UNKNOWN_CROSS_STAGE_LINK')).toBe(true);
    });

    it('12. rejects worker metric marked scraped=true', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        metrics: input.metrics.map((m) =>
          m.module === 'worker' ? { ...m, scraped: true } : m
        ),
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_WORKER_SCRAPE_UNSUPPORTED')).toBe(true);
    });

    it('13. rejects missing required Stage 15A finding', () => {
      const input = createValidStage15Input();
      const res = validateStage15Metadata({
        ...input,
        findings: input.findings.filter((f) => f.id !== 'F15A-06'),
      });
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE15_MISSING_FINDING')).toBe(true);
    });
  });
});
