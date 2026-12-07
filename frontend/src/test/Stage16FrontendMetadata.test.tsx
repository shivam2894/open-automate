import { describe, expect, it } from 'vitest';
import {
  ADR_CATALOG,
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  CI_QUALITY_GATE_STAGES,
  CONFIG_PRECEDENCE_MODELS,
  CONFIGURATION_ENTRIES,
  DEPLOYMENT_SERVICES,
  DIAGNOSTIC_SCENARIOS,
  DOCKER_NETWORKS,
  EXTENSION_PLAYBOOKS,
  FRONTEND_ACCESSIBILITY_ITEMS,
  STAGE16_FRONTEND_API_MODULES,
  FRONTEND_APPLICATIONS,
  FRONTEND_AUTH_SECURITY,
  FRONTEND_BOOTSTRAP_STEPS,
  FRONTEND_BUILD_DEPLOYMENT,
  FRONTEND_COMMAND_CATALOG,
  FRONTEND_CROSS_STAGE_LINKS,
  FRONTEND_DATA_FLOWS,
  FRONTEND_DESIGN_SYSTEM,
  FRONTEND_DIAGRAMS,
  FRONTEND_ERROR_HANDLING,
  FRONTEND_FORM_PATTERNS,
  FRONTEND_REALTIME_CHANNELS,
  FRONTEND_ROUTE_RECONCILIATION,
  FRONTEND_ROUTES,
  FRONTEND_SOURCE_DIRECTORIES,
  FRONTEND_STATE_MECHANISMS,
  FRONTEND_TESTING_METRICS,
  FRONTEND_TESTING_TOPICS,
  FRONTEND_WORKFLOW_PLAYBOOKS,
  GLOSSARY_TERMS,
  OBSERVABILITY_COMPONENTS,
  PERFORMANCE_COMPONENTS,
  REALTIME_CHANNELS,
  SECURITY_COMPONENTS,
  STAGE_0_BASELINE_SHA,
  STAGE16_FINDINGS,
  TESTING_SURFACES,
  TRUST_BOUNDARIES,
  validateStage16Metadata,
} from '../data/architecture-guide';
import type { Stage16ValidationInput } from '../data/architecture-guide/frontend';

function createValidStage16Input(): Stage16ValidationInput {
  return {
    applications: FRONTEND_APPLICATIONS,
    directories: FRONTEND_SOURCE_DIRECTORIES,
    routeReconciliation: FRONTEND_ROUTE_RECONCILIATION,
    routes: FRONTEND_ROUTES,
    bootstrapSteps: FRONTEND_BOOTSTRAP_STEPS,
    authSecurity: FRONTEND_AUTH_SECURITY,
    stateMechanisms: FRONTEND_STATE_MECHANISMS,
    apiModules: STAGE16_FRONTEND_API_MODULES,
    dataFlows: FRONTEND_DATA_FLOWS,
    designSystem: FRONTEND_DESIGN_SYSTEM,
    formPatterns: FRONTEND_FORM_PATTERNS,
    realtimeChannels: FRONTEND_REALTIME_CHANNELS,
    errorHandling: FRONTEND_ERROR_HANDLING,
    findings: STAGE16_FINDINGS,
    testingMetrics: FRONTEND_TESTING_METRICS,
    testingTopics: FRONTEND_TESTING_TOPICS,
    buildDeployment: FRONTEND_BUILD_DEPLOYMENT,
    accessibility: FRONTEND_ACCESSIBILITY_ITEMS,
    commands: FRONTEND_COMMAND_CATALOG,
    workflows: FRONTEND_WORKFLOW_PLAYBOOKS,
    diagrams: FRONTEND_DIAGRAMS,
    crossStageLinks: FRONTEND_CROSS_STAGE_LINKS,
    validGuideTabs: new Set([
      'home', 'overview', 'onboarding', 'explorer', 'features', 'flows', 'engine',
      'storage', 'security', 'config', 'observability', 'deployment', 'troubleshooting',
      'decisions', 'extensions', 'apis', 'testing', 'performance',
    ]),
    validSubTabsByTab: {
      security: new Set(['overview', 'authentication', 'authorization', 'project-isolation', 'tokens-worker', 'browser-security', 'infrastructure', 'secrets-encryption', 'controls-threats']),
      config: new Set(['inventory', 'env-comparison', 'dependency-graph', 'resolution-walkthrough', 'precedence-secrets']),
      observability: new Set(['overview', 'metrics', 'tracing', 'logging', 'dashboards', 'rules-alerts', 'health', 'execution', 'security', 'troubleshooting']),
      deployment: new Set(['overview', 'services', 'manifests', 'networks', 'storage', 'config-secrets', 'pipeline', 'lifecycle', 'environments', 'troubleshooting']),
      decisions: new Set(['adrs', 'reconciliation', 'glossary']),
      extensions: new Set(['playbooks', 'local-setup', 'checklists']),
      apis: new Set(['overview', 'rest', 'worker', 'websocket', 'rabbitmq', 'integrations']),
      testing: new Set(['overview', 'architecture', 'suites', 'environments', 'ci-gates', 'traceability', 'playbooks']),
      performance: new Set(['overview', 'architecture', 'load-tests', 'metrics', 'scalability', 'troubleshooting', 'playbooks']),
    },
    crossStageTargets: {
      explorer: new Set(ARCHITECTURE_COMPONENTS.map((c) => c.id)),
      security: new Set([
        ...SECURITY_COMPONENTS.map((c) => c.id),
        ...TRUST_BOUNDARIES.map((b) => b.id),
        ...AUTH_MECHANISMS.map((m) => m.id),
        ...AUTHORIZATION_ROLES.map((r) => r.id),
      ]),
      config: new Set([
        ...CONFIGURATION_ENTRIES.map((e) => e.id),
        ...CONFIG_PRECEDENCE_MODELS.map((p) => p.id),
      ]),
      observability: new Set(OBSERVABILITY_COMPONENTS.map((c) => c.id)),
      deployment: new Set([
        ...DEPLOYMENT_SERVICES.map((s) => s.id),
        ...DOCKER_NETWORKS.map((n) => n.id),
      ]),
      extensions: new Set(EXTENSION_PLAYBOOKS.map((p) => p.id)),
      troubleshooting: new Set(DIAGNOSTIC_SCENARIOS.map((s) => s.id)),
      apis: new Set(REALTIME_CHANNELS.map((c) => c.id)),
      testing: new Set([
        ...TESTING_SURFACES.map((s) => s.id),
        ...CI_QUALITY_GATE_STAGES.map((s) => s.id),
      ]),
      performance: new Set(PERFORMANCE_COMPONENTS.map((c) => c.id)),
    },
  };
}

describe('Stage 16B — Frontend Architecture & Engineering Metadata', () => {
  describe('Positive catalog, reconciliation & live cross-stage checks', () => {
    it('passes validateStage16Metadata with zero errors', () => {
      const res = validateStage16Metadata(createValidStage16Input());
      expect(res.errors).toEqual([]);
      expect(res.valid).toBe(true);
    });

    it('reconciles routes (25 <Route> elements: 4 wrappers + 20 concrete + 1 catch-all) and 18 page files', () => {
      expect(FRONTEND_ROUTE_RECONCILIATION.totalRouteElementsInAppTsx).toBe(25);
      expect(FRONTEND_ROUTE_RECONCILIATION.wrapperRouteElements).toBe(4);
      expect(FRONTEND_ROUTE_RECONCILIATION.leafRouteElements).toBe(21);
      expect(FRONTEND_ROUTE_RECONCILIATION.concreteNavigablePaths).toBe(20);
      expect(FRONTEND_ROUTE_RECONCILIATION.catchAllFallbackRoutes).toBe(1);
      expect(FRONTEND_ROUTE_RECONCILIATION.pageComponentFilesTotal).toBe(18);
      expect(FRONTEND_ROUTE_RECONCILIATION.reusedPageComponents).toHaveLength(2);
      expect(FRONTEND_ROUTES).toHaveLength(21);
    });

    it('reconciles live Stage 11 ADR_CATALOG (43) and GLOSSARY_TERMS (42) counts', () => {
      expect(ADR_CATALOG).toHaveLength(43);
      expect(GLOSSARY_TERMS).toHaveLength(42);
    });

    it('distinguishes primary SPA, static Trace Viewer, Chrome MV3 extension, and absent AccessLens', () => {
      expect(FRONTEND_APPLICATIONS).toHaveLength(4);
      const accessLens = FRONTEND_APPLICATIONS.find((a) => a.id === 'app-accesslens-absent');
      expect(accessLens?.evidenceStatus).toBe('NOT FOUND IN CURRENT REPOSITORY');
      expect(accessLens?.sourceRefs).toEqual([]);
    });

    it('contains all 16 ordered developer workflows, 5 full-width diagrams, 3 traced flows, and 12 findings', () => {
      expect(FRONTEND_WORKFLOW_PLAYBOOKS).toHaveLength(16);
      expect(FRONTEND_DIAGRAMS).toHaveLength(5);
      expect(FRONTEND_DATA_FLOWS).toHaveLength(3);
      expect(STAGE16_FINDINGS).toHaveLength(12);
      expect(FRONTEND_TESTING_METRICS.testFiles).toBe(85);
      expect(FRONTEND_TESTING_METRICS.executedTestCases).toBe(673);
      expect(FRONTEND_TESTING_METRICS.realBrowserTests).toBe(0);
    });
  });

  describe('Negative validator enforcement checks', () => {
    it('rejects duplicate IDs', () => {
      const input = createValidStage16Input();
      const dup = { ...input, applications: [...input.applications, input.applications[0]] };
      const res = validateStage16Metadata(dup);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE16_DUPLICATE_ID')).toBe(true);
    });

    it('rejects invalid evidenceStatus values', () => {
      const input = createValidStage16Input();
      const bad = {
        ...input,
        applications: [
          { ...input.applications[0], evidenceStatus: 'CONFIRMED' as never },
          ...input.applications.slice(1),
        ],
      };
      const res = validateStage16Metadata(bad);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE16_INVALID_EVIDENCE_STATUS')).toBe(true);
    });

    it('rejects VERIFIED implementation claims missing sourceRefs', () => {
      const input = createValidStage16Input();
      const bad = {
        ...input,
        bootstrapSteps: [
          { ...input.bootstrapSteps[0], sourceRefs: [] },
          ...input.bootstrapSteps.slice(1),
        ],
      };
      const res = validateStage16Metadata(bad);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE16_EMPTY_SOURCE_REFS')).toBe(true);
    });

    it('allows historical/not-found entries without sourceRefs when explained, and rejects when unexplained', () => {
      const input = createValidStage16Input();
      const historicalOk = {
        ...input,
        applications: [
          ...input.applications.slice(0, 3),
          {
            ...input.applications[3],
            evidenceStatus: 'HISTORICAL CONTEXT' as const,
            absenceOrHistoricalNote: 'Historical note documented.',
          },
        ],
      };
      expect(validateStage16Metadata(historicalOk).valid).toBe(true);

      const missingNote = {
        ...input,
        applications: [
          ...input.applications.slice(0, 3),
          { ...input.applications[3], absenceOrHistoricalNote: '' },
        ],
      };
      const res = validateStage16Metadata(missingNote);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE16_MISSING_NEGATIVE_EXPLANATION')).toBe(true);
    });

    it('rejects invalid line ranges and unsafe source paths', () => {
      const input = createValidStage16Input();
      const badRange = {
        ...input,
        getLineCount: () => 5,
      };
      expect(validateStage16Metadata(badRange).errors.some((e) => e.code === 'STAGE16_INVALID_SOURCE_REF')).toBe(true);

      const unsafePath = {
        ...input,
        bootstrapSteps: [
          {
            ...input.bootstrapSteps[0],
            sourceRefs: [{ path: '../etc/passwd', commitSha: STAGE_0_BASELINE_SHA, referenceType: 'config' as const }],
          },
          ...input.bootstrapSteps.slice(1),
        ],
      };
      expect(validateStage16Metadata(unsafePath).errors.some((e) => e.code === 'STAGE16_INVALID_SOURCE_REF')).toBe(true);
    });

    it('rejects broken diagram edges and missing textual equivalents', () => {
      const input = createValidStage16Input();
      const badDiagram = {
        ...input,
        diagrams: [
          {
            ...input.diagrams[0],
            edges: [{ id: 'bad-edge', source: 'missing-node', target: 'n-app-router-auth', label: 'bad', protocolOrMechanism: 'x' }],
            textualEquivalent: [],
          },
          ...input.diagrams.slice(1),
        ],
      };
      const res = validateStage16Metadata(badDiagram);
      expect(res.valid).toBe(false);
      expect(res.errors.some((e) => e.code === 'STAGE16_DIAGRAM_INVALID_EDGE')).toBe(true);
      expect(res.errors.some((e) => e.code === 'STAGE16_DIAGRAM_MISSING_TEXTUAL_EQUIVALENT')).toBe(true);
    });

    it('rejects broken cross-stage targets, invalid finding severity/status, and secret-like strings', () => {
      const input = createValidStage16Input();
      const badCrossStage = {
        ...input,
        crossStageLinks: [
          { ...input.crossStageLinks[0], targetCatalogId: 'nonexistent-id-999' },
          ...input.crossStageLinks.slice(1),
        ],
      };
      expect(validateStage16Metadata(badCrossStage).errors.some((e) => e.code === 'STAGE16_BROKEN_CROSS_STAGE_TARGET')).toBe(true);

      const badFinding = {
        ...input,
        findings: [
          { ...input.findings[0], severity: 'critical' as never, status: 'fixed' as never },
          ...input.findings.slice(1),
        ],
      };
      const findingRes = validateStage16Metadata(badFinding);
      expect(findingRes.errors.some((e) => e.code === 'STAGE16_INVALID_FINDING_SEVERITY')).toBe(true);
      expect(findingRes.errors.some((e) => e.code === 'STAGE16_INVALID_FINDING_STATUS')).toBe(true);

      const leakedSecret = {
        ...input,
        authSecurity: [
          { ...input.authSecurity[0], plainLanguageExplanation: 'Token oat_p_1234567890abcdef leaked' },
          ...input.authSecurity.slice(1),
        ],
      };
      expect(validateStage16Metadata(leakedSecret).errors.some((e) => e.code === 'STAGE16_SECRET_LEAK')).toBe(true);
    });
  });
});
