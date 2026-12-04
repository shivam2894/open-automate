import { execFileSync } from 'node:child_process';
import fs from 'node:fs';
import path from 'node:path';
import { pathToFileURL } from 'node:url';
import esbuild from 'esbuild';

const FRONTEND_DIR = path.resolve(import.meta.dirname, '..');
const REPO_ROOT = path.resolve(FRONTEND_DIR, '..');
const TMP_BUNDLE = path.join('/tmp', `openautomate-guide-validate-${Date.now()}.mjs`);

async function main() {
  // Compile TypeScript metadata & validators in-memory / temp file using Vite's esbuild
  await esbuild.build({
    stdin: {
      contents: `
        export { STAGE_0_BASELINE_SHA } from './src/data/architecture-guide/sourceLinks';
        export { validateSourceReferenceLineRange } from './src/data/architecture-guide/sourceRefValidation';
        export { ARCHITECTURE_COMPONENTS, ARCHITECTURE_RELATIONSHIPS, DIAGRAM_VIEWS } from './src/data/architecture-guide/architectureData';
        export { FEATURE_CATALOG } from './src/data/architecture-guide/featureCatalog';
        export { validateArchitectureMetadata, validateFeatureCatalogMetadata, computeFeatureCatalogReferenceMetrics } from './src/data/architecture-guide/validation';
        export { DATA_FLOWS } from './src/data/architecture-guide/dataFlows';
        export { SEQUENCE_DIAGRAMS } from './src/data/architecture-guide/sequenceDiagrams';
        export { MESSAGING_ENDPOINTS, MESSAGING_RELATIONSHIPS, EVENT_DEFINITIONS } from './src/data/architecture-guide/messagingCatalog';
        export { DATABASE_INTERACTIONS } from './src/data/architecture-guide/databaseFlows';
        export { EXECUTION_STATES, EXECUTION_TRANSITIONS } from './src/data/architecture-guide/executionLifecycle';
        export { validateStage4Metadata } from './src/data/architecture-guide/stage4Validation';
        export { ENGINE_COMPONENTS, ENGINE_DEPENDENCIES } from './src/data/architecture-guide/execution-engine/engineComponents';
        export { STEP_PIPELINE_STAGES } from './src/data/architecture-guide/execution-engine/stepExecutionPipeline';
        export { BROWSER_LIFECYCLE_EVENTS } from './src/data/architecture-guide/execution-engine/browserLifecycle';
        export { LOCATOR_STRATEGIES } from './src/data/architecture-guide/execution-engine/locatorCatalog';
        export { BROWSER_ACTIONS } from './src/data/architecture-guide/execution-engine/actionCatalog';
        export { CONTROL_FLOW_FEATURES } from './src/data/architecture-guide/execution-engine/controlFlowCatalog';
        export { EXECUTION_ERROR_CATEGORIES, RETRY_POLICIES } from './src/data/architecture-guide/execution-engine/executionErrorCatalog';
        export { SIMULATOR_SCENARIOS } from './src/data/architecture-guide/execution-engine/simulatorScenarios';
        export { validateStage5Metadata } from './src/data/architecture-guide/execution-engine/executionEngineValidation';
        export { DATABASE_TABLES, FOREIGN_KEY_RELATIONSHIPS } from './src/data/architecture-guide/database-storage/schemaCatalog';
        export { DATABASE_OVERVIEW_META, ENTITY_MAPPINGS, REPOSITORY_DEFINITIONS, QUERY_DEFINITIONS, MIGRATIONS } from './src/data/architecture-guide/database-storage/entityRepositoryCatalog';
        export { REDIS_INSTANCES, REDIS_KEY_PATTERNS, REDIS_CHANNELS, RABBITMQ_EXCHANGES, RABBITMQ_QUEUES, ARTIFACT_CATEGORIES, UNIFIED_STORAGE_SYSTEMS } from './src/data/architecture-guide/database-storage/redisRabbitArtifactCatalog';
        export { validateStage6Metadata } from './src/data/architecture-guide/database-storage/databaseStorageValidation';
        export { SECURITY_COMPONENTS, TRUST_BOUNDARIES, AUTH_MECHANISMS, AUTH_FLOW_STEPS, AUTHORIZATION_ROLES, AUTHORIZATION_MATRIX, PROJECT_ISOLATION_RULES } from './src/data/architecture-guide/security/securityArchitectureCatalog';
        export { API_TOKEN_DEFINITIONS, WORKER_SECURITY_DEFINITIONS, BROWSER_SECURITY_EXEMPTIONS } from './src/data/architecture-guide/security/tokensWorkerBrowserCatalog';
        export { NGINX_ROUTES, SECRET_DEFINITIONS, ENCRYPTION_DEFINITIONS, SECURITY_CONTROLS, SECURITY_TESTS, THREAT_CATALOG, SECURITY_FINDINGS } from './src/data/architecture-guide/security/infraSecretsThreatCatalog';
        export { validateStage7Metadata } from './src/data/architecture-guide/security/securityValidation';
        export { CONFIGURATION_ENTRIES } from './src/data/architecture-guide/configuration/configurationCatalog';
        export { CONFIG_PRECEDENCE_MODELS } from './src/data/architecture-guide/configuration/configurationRelationships';
        export { validateStage8Metadata } from './src/data/architecture-guide/configuration/configurationValidation';
        export { OBSERVABILITY_COMPONENTS, METRIC_DEFINITIONS, GRAFANA_DASHBOARDS, HEALTH_CHECKS, OBSERVABILITY_FINDINGS } from './src/data/architecture-guide/observability/observabilityCatalog';
        export { TRACE_CONFIGURATIONS, TRACE_BOUNDARIES, LOGGING_COMPONENTS, EXECUTION_OBSERVABILITY_STAGES, TROUBLESHOOTING_SCENARIOS } from './src/data/architecture-guide/observability/observabilityFlows';
        export { RECORDING_RULES, ALERT_RULES, ALERT_ROUTINGS } from './src/data/architecture-guide/observability/observabilityRelationships';
        export { validateStage9Metadata } from './src/data/architecture-guide/observability/observabilityValidation';
        export { COMPOSE_MANIFESTS, DOCKER_NETWORKS, PERSISTENT_VOLUMES, DEPLOYMENT_SERVICES, DEPLOYMENT_FINDINGS, HOST_PREREQUISITES, DEPLOYMENT_ENVIRONMENTS } from './src/data/architecture-guide/deployment/deploymentCatalog';
        export { DEPLOYMENT_FLOWS } from './src/data/architecture-guide/deployment/deploymentFlows';
        export { DEPLOYMENT_RELATIONSHIPS } from './src/data/architecture-guide/deployment/deploymentRelationships';
        export { validateStage10Metadata } from './src/data/architecture-guide/deployment/deploymentValidation';
        export { ADR_CATALOG } from './src/data/architecture-guide/decisions-extensions/adrCatalog';
        export { GLOSSARY_TERMS } from './src/data/architecture-guide/decisions-extensions/glossaryCatalog';
        export { EXTENSION_PLAYBOOKS, EXTENSION_IMPACT_EDGES } from './src/data/architecture-guide/decisions-extensions/extensionPlaybooksCatalog';
        export { validateStage11Metadata } from './src/data/architecture-guide/decisions-extensions/decisionsExtensionsValidation';
      `,
      resolveDir: FRONTEND_DIR,
      loader: 'ts',
    },
    bundle: true,
    platform: 'node',
    format: 'esm',
    define: {
      'import.meta.env': '{"DEV":false}',
    },
    outfile: TMP_BUNDLE,
  });

  try {
    const mod = await import(pathToFileURL(TMP_BUNDLE).href);
    const {
      STAGE_0_BASELINE_SHA,
      validateSourceReferenceLineRange,
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS,
      DIAGRAM_VIEWS,
      FEATURE_CATALOG,
      validateArchitectureMetadata,
      validateFeatureCatalogMetadata,
      computeFeatureCatalogReferenceMetrics,
      DATA_FLOWS,
      SEQUENCE_DIAGRAMS,
      MESSAGING_ENDPOINTS,
      MESSAGING_RELATIONSHIPS,
      EVENT_DEFINITIONS,
      DATABASE_INTERACTIONS,
      EXECUTION_STATES,
      EXECUTION_TRANSITIONS,
      validateStage4Metadata,
      ENGINE_COMPONENTS,
      ENGINE_DEPENDENCIES,
      STEP_PIPELINE_STAGES,
      BROWSER_LIFECYCLE_EVENTS,
      LOCATOR_STRATEGIES,
      BROWSER_ACTIONS,
      CONTROL_FLOW_FEATURES,
      EXECUTION_ERROR_CATEGORIES,
      RETRY_POLICIES,
      SIMULATOR_SCENARIOS,
      validateStage5Metadata,
      DATABASE_TABLES,
      FOREIGN_KEY_RELATIONSHIPS,
      DATABASE_OVERVIEW_META,
      ENTITY_MAPPINGS,
      REPOSITORY_DEFINITIONS,
      QUERY_DEFINITIONS,
      MIGRATIONS,
      REDIS_INSTANCES,
      REDIS_KEY_PATTERNS,
      REDIS_CHANNELS,
      RABBITMQ_EXCHANGES,
      RABBITMQ_QUEUES,
      ARTIFACT_CATEGORIES,
      UNIFIED_STORAGE_SYSTEMS,
      validateStage6Metadata,
      SECURITY_COMPONENTS,
      TRUST_BOUNDARIES,
      AUTH_MECHANISMS,
      AUTH_FLOW_STEPS,
      AUTHORIZATION_ROLES,
      AUTHORIZATION_MATRIX,
      PROJECT_ISOLATION_RULES,
      API_TOKEN_DEFINITIONS,
      WORKER_SECURITY_DEFINITIONS,
      BROWSER_SECURITY_EXEMPTIONS,
      NGINX_ROUTES,
      SECRET_DEFINITIONS,
      ENCRYPTION_DEFINITIONS,
      SECURITY_CONTROLS,
      SECURITY_TESTS,
      THREAT_CATALOG,
      SECURITY_FINDINGS,
      validateStage7Metadata,
      CONFIGURATION_ENTRIES,
      CONFIG_PRECEDENCE_MODELS,
      validateStage8Metadata,
      OBSERVABILITY_COMPONENTS,
      METRIC_DEFINITIONS,
      GRAFANA_DASHBOARDS,
      HEALTH_CHECKS,
      OBSERVABILITY_FINDINGS,
      TRACE_CONFIGURATIONS,
      TRACE_BOUNDARIES,
      LOGGING_COMPONENTS,
      EXECUTION_OBSERVABILITY_STAGES,
      TROUBLESHOOTING_SCENARIOS,
      RECORDING_RULES,
      ALERT_RULES,
      ALERT_ROUTINGS,
      validateStage9Metadata,
      COMPOSE_MANIFESTS,
      DOCKER_NETWORKS,
      PERSISTENT_VOLUMES,
      DEPLOYMENT_SERVICES,
      DEPLOYMENT_FINDINGS,
      HOST_PREREQUISITES,
      DEPLOYMENT_ENVIRONMENTS,
      DEPLOYMENT_FLOWS,
      DEPLOYMENT_RELATIONSHIPS,
      validateStage10Metadata,
      ADR_CATALOG,
      GLOSSARY_TERMS,
      EXTENSION_PLAYBOOKS,
      EXTENSION_IMPACT_EDGES,
      validateStage11Metadata,
    } = mod;

    if (!/^[0-9a-f]{40}$/.test(STAGE_0_BASELINE_SHA)) {
      throw new Error(`Invalid STAGE_0_BASELINE_SHA: ${STAGE_0_BASELINE_SHA}`);
    }

    const archRes = validateArchitectureMetadata(
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS,
      DIAGRAM_VIEWS
    );
    if (!archRes.valid) {
      throw new Error(`Architecture metadata validation failed:\n${archRes.errors.join('\n')}`);
    }

    const featRes = validateFeatureCatalogMetadata(
      FEATURE_CATALOG,
      ARCHITECTURE_COMPONENTS,
      ARCHITECTURE_RELATIONSHIPS
    );
    if (!featRes.valid) {
      throw new Error(`Feature catalog validation failed:\n${featRes.errors.join('\n')}`);
    }

    const stage4Res = validateStage4Metadata({
      dataFlows: DATA_FLOWS,
      sequenceDiagrams: SEQUENCE_DIAGRAMS,
      messagingEndpoints: MESSAGING_ENDPOINTS,
      messagingRelationships: MESSAGING_RELATIONSHIPS,
      eventDefinitions: EVENT_DEFINITIONS,
      databaseInteractions: DATABASE_INTERACTIONS,
      executionStates: EXECUTION_STATES,
      executionTransitions: EXECUTION_TRANSITIONS,
      components: ARCHITECTURE_COMPONENTS,
      features: FEATURE_CATALOG,
    });
    if (!stage4Res.valid) {
      throw new Error(`Stage 4 metadata validation failed:\n${stage4Res.errors.join('\n')}`);
    }

    const stage5Res = validateStage5Metadata({
      engineComponents: ENGINE_COMPONENTS,
      engineDependencies: ENGINE_DEPENDENCIES,
      pipelineStages: STEP_PIPELINE_STAGES,
      browserLifecycleEvents: BROWSER_LIFECYCLE_EVENTS,
      locatorStrategies: LOCATOR_STRATEGIES,
      browserActions: BROWSER_ACTIONS,
      controlFlowFeatures: CONTROL_FLOW_FEATURES,
      errorCategories: EXECUTION_ERROR_CATEGORIES,
      retryPolicies: RETRY_POLICIES,
      simulatorScenarios: SIMULATOR_SCENARIOS,
    });
    if (!stage5Res.valid) {
      throw new Error(`Stage 5 metadata validation failed:\n${stage5Res.errors.join('\n')}`);
    }

    const stage6Res = validateStage6Metadata({
      tables: DATABASE_TABLES,
      foreignKeys: FOREIGN_KEY_RELATIONSHIPS,
      entities: ENTITY_MAPPINGS,
      repositories: REPOSITORY_DEFINITIONS,
      queries: QUERY_DEFINITIONS,
      migrations: MIGRATIONS,
      redisInstances: REDIS_INSTANCES,
      redisKeyPatterns: REDIS_KEY_PATTERNS,
      redisChannels: REDIS_CHANNELS,
      rabbitMqExchanges: RABBITMQ_EXCHANGES,
      rabbitMqQueues: RABBITMQ_QUEUES,
      artifactCategories: ARTIFACT_CATEGORIES,
      storageSystems: UNIFIED_STORAGE_SYSTEMS,
    });
    if (!stage6Res.valid) {
      throw new Error(`Stage 6 metadata validation failed:\n${stage6Res.errors.join('\n')}`);
    }

    const stage7Res = validateStage7Metadata({
      securityComponents: SECURITY_COMPONENTS,
      trustBoundaries: TRUST_BOUNDARIES,
      authMechanisms: AUTH_MECHANISMS,
      authFlowSteps: AUTH_FLOW_STEPS,
      roles: AUTHORIZATION_ROLES,
      authorizationRules: AUTHORIZATION_MATRIX,
      projectIsolationRules: PROJECT_ISOLATION_RULES,
      apiTokenDefinitions: API_TOKEN_DEFINITIONS,
      workerSecurityDefinitions: WORKER_SECURITY_DEFINITIONS,
      browserExemptions: BROWSER_SECURITY_EXEMPTIONS,
      nginxRoutes: NGINX_ROUTES,
      secretCategories: SECRET_DEFINITIONS,
      encryptionMechanisms: ENCRYPTION_DEFINITIONS,
      securityControls: SECURITY_CONTROLS,
      securityTests: SECURITY_TESTS,
      threats: THREAT_CATALOG,
      findings: SECURITY_FINDINGS,
    });
    if (!stage7Res.valid) {
      throw new Error(`Stage 7 metadata validation failed:\n${stage7Res.errors.join('\n')}`);
    }

    const stage8Res = validateStage8Metadata({
      entries: CONFIGURATION_ENTRIES,
      precedenceModels: CONFIG_PRECEDENCE_MODELS,
      validFeatureIds: new Set(FEATURE_CATALOG.map((f) => f.id)),
    });
    if (!stage8Res.valid) {
      throw new Error(`Stage 8 metadata validation failed:\n${stage8Res.errors.join('\n')}`);
    }

    const stage9Res = validateStage9Metadata({
      components: OBSERVABILITY_COMPONENTS,
      metrics: METRIC_DEFINITIONS,
      traceConfigs: TRACE_CONFIGURATIONS,
      traceBoundaries: TRACE_BOUNDARIES,
      loggingComponents: LOGGING_COMPONENTS,
      dashboards: GRAFANA_DASHBOARDS,
      recordingRules: RECORDING_RULES,
      alertRules: ALERT_RULES,
      alertRoutings: ALERT_ROUTINGS,
      healthChecks: HEALTH_CHECKS,
      executionStages: EXECUTION_OBSERVABILITY_STAGES,
      findings: OBSERVABILITY_FINDINGS,
      troubleshootingScenarios: TROUBLESHOOTING_SCENARIOS,
      validConfigIds: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
    });
    if (!stage9Res.valid) {
      throw new Error(`Stage 9 metadata validation failed:\n${stage9Res.errors.join('\n')}`);
    }

    const stage10Res = validateStage10Metadata({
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
    if (!stage10Res.valid) {
      throw new Error(`Stage 10 metadata validation failed:\n${stage10Res.errors.join('\n')}`);
    }

    const stage11Res = validateStage11Metadata({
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
    if (!stage11Res.valid) {
      throw new Error(`Stage 11 metadata validation failed:\n${stage11Res.errors.join('\n')}`);
    }

    const metrics = computeFeatureCatalogReferenceMetrics(FEATURE_CATALOG);

    // Collect all unique repository paths from architecture & feature metadata and verify at STAGE_0_BASELINE_SHA
    const uniquePaths = new Set();
    for (const c of ARCHITECTURE_COMPONENTS) {
      for (const r of c.sourceRefs) uniquePaths.add(r.path);
    }
    for (const r of ARCHITECTURE_RELATIONSHIPS) {
      for (const ref of r.evidenceRefs) uniquePaths.add(ref.path);
    }
    for (const f of FEATURE_CATALOG) {
      for (const n of f.implementationTrace) {
        for (const r of n.sourceRefs) uniquePaths.add(r.path);
      }
      for (const t of f.testRefs) uniquePaths.add(t.path);
      const groups = [
        f.frontendRefs?.pages,
        f.frontendRefs?.components,
        f.frontendRefs?.hooksAndClients,
        f.backendRefs?.controllers,
        f.backendRefs?.services,
        f.backendRefs?.repositories,
        f.executionLayerRefs?.coreClasses,
        f.executionLayerRefs?.workerClasses,
        f.extensionRefs?.modules,
        f.configAndObservability?.sourceRefs,
      ];
      for (const g of groups) {
        if (!g) continue;
        for (const r of g) uniquePaths.add(r.path);
      }
    }

    for (const df of DATA_FLOWS) {
      for (const n of df.nodes) {
        for (const r of n.sourceRefs) uniquePaths.add(r.path);
        for (const t of n.testRefs) uniquePaths.add(t.path);
      }
      for (const e of df.edges) {
        for (const r of e.sourceRefs) uniquePaths.add(r.path);
      }
    }
    for (const seq of SEQUENCE_DIAGRAMS) {
      for (const m of seq.messages) {
        for (const r of m.sourceRefs) uniquePaths.add(r.path);
      }
      for (const t of seq.testRefs) uniquePaths.add(t.path);
    }
    for (const ep of MESSAGING_ENDPOINTS) {
      for (const r of ep.sourceRefs) uniquePaths.add(r.path);
    }
    for (const ev of EVENT_DEFINITIONS) {
      for (const r of ev.sourceRefs) uniquePaths.add(r.path);
      for (const t of ev.testRefs) uniquePaths.add(t.path);
    }
    for (const db of DATABASE_INTERACTIONS) {
      uniquePaths.add(db.migrationFile);
      for (const b of db.boundaries) {
        for (const r of b.sourceRefs) uniquePaths.add(r.path);
      }
      for (const t of db.testRefs) uniquePaths.add(t.path);
    }
    for (const st of EXECUTION_STATES) {
      for (const r of st.sourceRefs) uniquePaths.add(r.path);
      for (const t of st.testRefs) uniquePaths.add(t.path);
    }
    for (const tr of EXECUTION_TRANSITIONS) {
      for (const r of tr.sourceRefs) uniquePaths.add(r.path);
    }

    for (const item of [
      ...ENGINE_COMPONENTS,
      ...STEP_PIPELINE_STAGES,
      ...BROWSER_LIFECYCLE_EVENTS,
      ...LOCATOR_STRATEGIES,
      ...BROWSER_ACTIONS,
      ...CONTROL_FLOW_FEATURES,
      ...EXECUTION_ERROR_CATEGORIES,
    ]) {
      for (const r of item.sourceRefs) uniquePaths.add(r.path);
      for (const t of item.testRefs) uniquePaths.add(t.path);
    }
    for (const rp of RETRY_POLICIES) {
      for (const r of rp.sourceRefs) uniquePaths.add(r.path);
    }
    for (const sc of SIMULATOR_SCENARIOS) {
      for (const st of sc.steps) {
        for (const r of st.sourceRefs) uniquePaths.add(r.path);
      }
    }

    for (const r of DATABASE_OVERVIEW_META.sourceRefs) uniquePaths.add(r.path);
    for (const t of DATABASE_TABLES) uniquePaths.add(t.migrationFile);
    for (const item of [
      ...DATABASE_TABLES,
      ...FOREIGN_KEY_RELATIONSHIPS,
      ...ENTITY_MAPPINGS,
      ...REPOSITORY_DEFINITIONS,
      ...QUERY_DEFINITIONS,
      ...MIGRATIONS,
      ...REDIS_INSTANCES,
      ...REDIS_KEY_PATTERNS,
      ...REDIS_CHANNELS,
      ...RABBITMQ_EXCHANGES,
      ...RABBITMQ_QUEUES,
      ...ARTIFACT_CATEGORIES,
      ...UNIFIED_STORAGE_SYSTEMS,
    ]) {
      if (item.sourceRef) uniquePaths.add(item.sourceRef.path);
      for (const r of item.sourceRefs ?? []) uniquePaths.add(r.path);
      for (const t of item.testRefs ?? []) uniquePaths.add(t.path);
    }

    for (const item of [
      ...SECURITY_COMPONENTS,
      ...TRUST_BOUNDARIES,
      ...AUTH_MECHANISMS,
      ...AUTH_FLOW_STEPS,
      ...AUTHORIZATION_ROLES,
      ...AUTHORIZATION_MATRIX,
      ...PROJECT_ISOLATION_RULES,
      ...API_TOKEN_DEFINITIONS,
      ...WORKER_SECURITY_DEFINITIONS,
      ...BROWSER_SECURITY_EXEMPTIONS,
      ...NGINX_ROUTES,
      ...SECRET_DEFINITIONS,
      ...ENCRYPTION_DEFINITIONS,
      ...SECURITY_CONTROLS,
      ...SECURITY_TESTS,
      ...THREAT_CATALOG,
      ...SECURITY_FINDINGS,
    ]) {
      if (item.sourceRef) uniquePaths.add(item.sourceRef.path);
      if (item.testRef) uniquePaths.add(item.testRef.path);
      for (const r of item.sourceRefs ?? []) uniquePaths.add(r.path);
      for (const t of item.testRefs ?? []) uniquePaths.add(t.path);
    }

    for (const item of CONFIGURATION_ENTRIES) {
      for (const r of item.sourceFiles) uniquePaths.add(r.path);
      for (const t of item.relatedTests) uniquePaths.add(t.path);
    }
    for (const pm of CONFIG_PRECEDENCE_MODELS) {
      for (const r of pm.sourceRefs) uniquePaths.add(r.path);
    }

    for (const item of [
      ...OBSERVABILITY_COMPONENTS,
      ...METRIC_DEFINITIONS,
      ...GRAFANA_DASHBOARDS,
      ...HEALTH_CHECKS,
      ...OBSERVABILITY_FINDINGS,
      ...TRACE_CONFIGURATIONS,
      ...TRACE_BOUNDARIES,
      ...LOGGING_COMPONENTS,
      ...EXECUTION_OBSERVABILITY_STAGES,
      ...TROUBLESHOOTING_SCENARIOS,
      ...RECORDING_RULES,
      ...ALERT_RULES,
      ...ALERT_ROUTINGS,
    ]) {
      for (const r of item.sourceFiles ?? []) uniquePaths.add(r.path);
      for (const t of item.relatedTests ?? []) uniquePaths.add(t.path);
    }

    for (const item of [
      ...COMPOSE_MANIFESTS,
      ...DOCKER_NETWORKS,
      ...PERSISTENT_VOLUMES,
      ...DEPLOYMENT_SERVICES,
      ...DEPLOYMENT_FINDINGS,
      ...DEPLOYMENT_FLOWS,
      ...DEPLOYMENT_FLOWS.flatMap((fl) => fl.steps),
      ...DEPLOYMENT_RELATIONSHIPS,
      ...HOST_PREREQUISITES,
      ...DEPLOYMENT_ENVIRONMENTS,
      ...ADR_CATALOG,
      ...GLOSSARY_TERMS,
      ...EXTENSION_PLAYBOOKS,
      ...EXTENSION_IMPACT_EDGES,
    ]) {
      for (const r of item.sourceFiles ?? []) uniquePaths.add(r.path);
    }

    const missingAtSha = [];
    const pathsVerifiedAtGitHead = [];
    const workingTreeOnlyPaths = [];
    for (const relPath of uniquePaths) {
      try {
        execFileSync('git', ['cat-file', '-e', `${STAGE_0_BASELINE_SHA}:${relPath}`], {
          cwd: REPO_ROOT,
          stdio: 'ignore',
        });
        pathsVerifiedAtGitHead.push(relPath);
      } catch {
        if (fs.existsSync(path.join(REPO_ROOT, relPath))) {
          workingTreeOnlyPaths.push(relPath);
        } else {
          missingAtSha.push(relPath);
        }
      }
    }

    if (missingAtSha.length > 0) {
      throw new Error(
        `Missing ${missingAtSha.length} file(s) at baseline SHA ${STAGE_0_BASELINE_SHA}:\n${missingAtSha.join('\n')}`
      );
    }

    // Validate Stage 9 SourceReference line ranges against baseline or current working-tree file line counts
    const lineCountCache = new Map();
    const getEffectiveLineCount = (relPath) => {
      if (lineCountCache.has(relPath)) return lineCountCache.get(relPath);
      let baseCount = 0;
      let wtCount = 0;
      try {
        const content = execFileSync('git', ['show', `${STAGE_0_BASELINE_SHA}:${relPath}`], {
          cwd: REPO_ROOT,
          encoding: 'utf8',
          maxBuffer: 10 * 1024 * 1024,
        });
        baseCount = content.split('\n').length;
      } catch {
        // File may be newly added in working tree
      }
      const abs = path.join(REPO_ROOT, relPath);
      if (fs.existsSync(abs)) {
        wtCount = fs.readFileSync(abs, 'utf8').split('\n').length;
      }
      const count = Math.max(baseCount, wtCount) || undefined;
      lineCountCache.set(relPath, count);
      return count;
    };

    const stage9LineRangeErrors = [];
    let stage9LineRangesVerified = 0;
    for (const item of [
      ...OBSERVABILITY_COMPONENTS,
      ...METRIC_DEFINITIONS,
      ...GRAFANA_DASHBOARDS,
      ...HEALTH_CHECKS,
      ...OBSERVABILITY_FINDINGS,
      ...TRACE_CONFIGURATIONS,
      ...TRACE_BOUNDARIES,
      ...LOGGING_COMPONENTS,
      ...EXECUTION_OBSERVABILITY_STAGES,
      ...TROUBLESHOOTING_SCENARIOS,
      ...RECORDING_RULES,
      ...ALERT_RULES,
      ...ALERT_ROUTINGS,
    ]) {
      for (const r of item.sourceFiles ?? []) {
        const err = validateSourceReferenceLineRange(r, getEffectiveLineCount(r.path));
        if (err) stage9LineRangeErrors.push(err.reason);
        else if (r.lineRange) stage9LineRangesVerified += 1;
      }
    }
    if (stage9LineRangeErrors.length > 0) {
      throw new Error(`Stage 9 line-range validation failed:\n${stage9LineRangeErrors.join('\n')}`);
    }

    const stage10LineRangeErrors = [];
    let stage10LineRangesVerified = 0;
    for (const item of [
      ...COMPOSE_MANIFESTS,
      ...DOCKER_NETWORKS,
      ...PERSISTENT_VOLUMES,
      ...DEPLOYMENT_SERVICES,
      ...DEPLOYMENT_FINDINGS,
      ...DEPLOYMENT_FLOWS,
      ...DEPLOYMENT_FLOWS.flatMap((fl) => fl.steps),
      ...DEPLOYMENT_RELATIONSHIPS,
      ...HOST_PREREQUISITES,
      ...DEPLOYMENT_ENVIRONMENTS,
    ]) {
      for (const r of item.sourceFiles ?? []) {
        const err = validateSourceReferenceLineRange(r, getEffectiveLineCount(r.path));
        if (err) stage10LineRangeErrors.push(err.reason);
        else if (r.lineRange) stage10LineRangesVerified += 1;
      }
    }
    if (stage10LineRangeErrors.length > 0) {
      throw new Error(`Stage 10 line-range validation failed:\n${stage10LineRangeErrors.join('\n')}`);
    }

    const stage11LineRangeErrors = [];
    let stage11LineRangesVerified = 0;
    for (const item of [
      ...ADR_CATALOG,
      ...GLOSSARY_TERMS,
      ...EXTENSION_PLAYBOOKS,
      ...EXTENSION_IMPACT_EDGES,
    ]) {
      for (const r of item.sourceFiles ?? []) {
        const err = validateSourceReferenceLineRange(r, getEffectiveLineCount(r.path));
        if (err) stage11LineRangeErrors.push(err.reason);
        else if (r.lineRange) stage11LineRangesVerified += 1;
      }
    }
    if (stage11LineRangeErrors.length > 0) {
      throw new Error(`Stage 11 line-range validation failed:\n${stage11LineRangeErrors.join('\n')}`);
    }

    console.log('Architecture Guide Validation PASSED:', {
      baselineSha: STAGE_0_BASELINE_SHA,
      components: ARCHITECTURE_COMPONENTS.length,
      relationships: ARCHITECTURE_RELATIONSHIPS.length,
      views: DIAGRAM_VIEWS.length,
      features: metrics.featureCount,
      totalAssociations: metrics.totalAssociations,
      uniqueAllReferences: metrics.uniqueAllReferences,
      stage4: stage4Res.counts,
      stage5: stage5Res.counts,
      stage6: stage6Res.counts,
      stage7: stage7Res.counts,
      stage8: stage8Res.counts,
      stage9: stage9Res.counts,
      stage9LineRangesVerified,
      stage10: stage10Res.counts,
      stage10LineRangesVerified,
      stage11: stage11Res.counts,
      stage11LineRangesVerified,
      pathsVerifiedAtGitHead: pathsVerifiedAtGitHead.length,
      workingTreeOnlyPaths: workingTreeOnlyPaths.length,
      workingTreeOnlyPathList: workingTreeOnlyPaths,
      totalUniquePathsVerified: uniquePaths.size,
    });
  } finally {
    fs.rmSync(TMP_BUNDLE, { force: true });
  }
}

main().catch((err) => {
  console.error('Architecture Guide Validation FAILED:', err.message);
  process.exit(1);
});
