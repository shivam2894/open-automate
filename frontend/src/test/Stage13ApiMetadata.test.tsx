import { describe, expect, it } from 'vitest';
import {
  ABSENT_INTEGRATIONS,
  ADR_CATALOG,
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  CONFIGURATION_ENTRIES,
  DATABASE_TABLES,
  DEPLOYMENT_SERVICES,
  DIAGNOSTIC_SCENARIOS,
  DOCKER_NETWORKS,
  EXTERNAL_INTEGRATIONS,
  FRONTEND_API_MODULES,
  GRAFANA_DASHBOARDS,
  HEALTH_CHECKS,
  METRIC_DEFINITIONS,
  OBSERVABILITY_COMPONENTS,
  PERSISTENT_VOLUMES,
  REALTIME_CHANNELS,
  REST_CONTROLLERS,
  REST_ENDPOINTS,
  SECURITY_COMPONENTS,
  STAGE13_MESSAGING_FEATURE_FLAGS,
  STAGE13_RABBITMQ_DEAD_LETTER_CONFIG,
  STAGE13_RABBITMQ_DYNAMIC_QUEUES,
  STAGE13_RABBITMQ_EXCHANGES,
  STAGE13_RABBITMQ_MESSAGES,
  STAGE13_RABBITMQ_PLATFORM_QUEUES,
  TRUST_BOUNDARIES,
  UNIFIED_STORAGE_SYSTEMS,
  WORKER_API_ENDPOINTS,
  WORKER_TOKEN_FAMILIES,
  findUnsafeExampleViolations,
  validateStage13Metadata,
  type HttpMethod,
  type Stage13ValidationInput,
} from '../data/architecture-guide';

function buildValidInput(): Stage13ValidationInput {
  return {
    restControllers: REST_CONTROLLERS,
    restEndpoints: REST_ENDPOINTS,
    workerTokenFamilies: WORKER_TOKEN_FAMILIES,
    workerEndpoints: WORKER_API_ENDPOINTS,
    realtimeChannels: REALTIME_CHANNELS,
    rabbitMqExchanges: STAGE13_RABBITMQ_EXCHANGES,
    rabbitMqPlatformQueues: STAGE13_RABBITMQ_PLATFORM_QUEUES,
    rabbitMqDynamicQueues: STAGE13_RABBITMQ_DYNAMIC_QUEUES,
    rabbitMqDeadLetterConfig: STAGE13_RABBITMQ_DEAD_LETTER_CONFIG,
    rabbitMqMessages: STAGE13_RABBITMQ_MESSAGES,
    messagingFeatureFlags: STAGE13_MESSAGING_FEATURE_FLAGS,
    externalIntegrations: EXTERNAL_INTEGRATIONS,
    absentIntegrations: ABSENT_INTEGRATIONS,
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
    validAdrIds: new Set(ADR_CATALOG.map((a) => a.id)),
    validScenarioIds: new Set(DIAGNOSTIC_SCENARIOS.map((s) => s.id)),
  };
}

describe('Stage 13B — API & Integration Metadata Catalogs & Validation', () => {
  it('validates all REST, Worker, Realtime, RabbitMQ, and External Integration catalogs with zero errors', () => {
    const res = validateStage13Metadata(buildValidInput());
    expect(res.errors).toEqual([]);
    expect(res.valid).toBe(true);
    expect(res.counts.restControllers).toBe(37);
    expect(res.counts.restHandlerEntries).toBe(220);
    expect(res.counts.restUniqueMethodPathPairs).toBe(241);
    expect(res.counts.workerEndpoints).toBe(14);
    expect(res.counts.workerTokenFamilies).toBe(3);
    expect(res.counts.realtimeChannels).toBe(6);
    expect(res.counts.rabbitMqExchanges).toBe(7);
    expect(res.counts.rabbitMqPlatformQueues).toBe(7);
    expect(res.counts.rabbitMqDynamicQueues).toBe(2);
    expect(res.counts.rabbitMqMessages).toBe(4);
    expect(res.counts.externalIntegrations).toBe(9);
    expect(res.counts.absentIntegrations).toBe(3);
  });

  it('verifies frontend API module counts (177 client.ts methods + 21 domain module functions = 198)', () => {
    const totalFrontendFns = FRONTEND_API_MODULES.reduce((acc, m) => acc + m.functionCount, 0);
    expect(FRONTEND_API_MODULES).toHaveLength(5);
    expect(totalFrontendFns).toBe(198);
  });

  it('allows harmless token-family prefix explanations and safe placeholder examples', () => {
    expect(
      findUnsafeExampleViolations(
        'Worker uses owk_boot_* for registration, owk_sess_* for polling, and aut_* for artifact upload. Header: Authorization: Bearer <WORKER_TOKEN>'
      )
    ).toEqual([]);
  });

  describe('Negative validation cases', () => {
    it('1. rejects duplicate endpoint ID', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restEndpoints: [...base.restEndpoints, { ...base.restEndpoints[0], path: '/api/v1/unique-dup-id-test' }],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'REST_EP_DUP_ID')).toBe(true);
    });

    it('2. rejects invalid HTTP method', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restEndpoints: [{ ...base.restEndpoints[0], method: 'TRACE' as unknown as HttpMethod }, ...base.restEndpoints.slice(1)],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'REST_EP_INVALID_METHOD')).toBe(true);
    });

    it('3. rejects malformed endpoint path', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restEndpoints: [{ ...base.restEndpoints[0], path: 'api/v1/{unclosed' }, ...base.restEndpoints.slice(1)],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'REST_EP_INVALID_PATH')).toBe(true);
    });

    it('4. rejects duplicate method/path mapping', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restEndpoints: [
          ...base.restEndpoints,
          { ...base.restEndpoints[0], id: 'ep-dup-mapping-test' },
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'REST_EP_DUP_MAPPING')).toBe(true);
    });

    it('5. rejects missing controller reference', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restEndpoints: [{ ...base.restEndpoints[0], controllerId: 'ctrl-nonexistent' }, ...base.restEndpoints.slice(1)],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'REST_EP_MISSING_CTRL')).toBe(true);
    });

    it('6. rejects unsafe source path', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restControllers: [
          { ...base.restControllers[0], sourceRef: { ...base.restControllers[0].sourceRef, path: '../etc/passwd' } },
          ...base.restControllers.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'SOURCE_PATH_UNSAFE')).toBe(true);
    });

    it('7. rejects invalid source line range', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restControllers: [
          { ...base.restControllers[0], sourceRef: { ...base.restControllers[0].sourceRef, lineRange: { start: 50, end: 10 } } },
          ...base.restControllers.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'SOURCE_RANGE_INVALID')).toBe(true);
    });

    it('8. rejects invalid cross-stage reference', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        workerEndpoints: [
          { ...base.workerEndpoints[0], crossStageLinks: { stage12ScenarioIds: ['diag-does-not-exist'] } },
          ...base.workerEndpoints.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'CROSS_STAGE_DANGLING')).toBe(true);
    });

    it('9. rejects Worker endpoint referencing unknown token family', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        workerEndpoints: [
          { ...base.workerEndpoints[0], acceptedTokenFamilyIds: ['tok-unknown'] },
          ...base.workerEndpoints.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'WORKER_EP_UNKNOWN_TOK')).toBe(true);
    });

    it('10. rejects missing required token family', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        workerTokenFamilies: base.workerTokenFamilies.filter((t) => t.prefix !== 'aut_*'),
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'WORKER_TOK_MISSING')).toBe(true);
    });

    it('11. rejects incorrect Worker communication direction', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        workerEndpoints: [
          { ...base.workerEndpoints[0], direction: 'Control Plane -> Worker' as unknown as 'Worker -> Control Plane' },
          ...base.workerEndpoints.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'WORKER_EP_BAD_DIRECTION')).toBe(true);
    });

    it('12. rejects STOMP and SSE incorrectly conflated', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        realtimeChannels: [
          { ...base.realtimeChannels[0], protocol: 'sse', endpointOrDestination: '/ws/executions' },
          ...base.realtimeChannels.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RT_PROTOCOL_CONFLATION')).toBe(true);
    });

    it('13. rejects RabbitMQ queue referencing nonexistent exchange', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        rabbitMqPlatformQueues: [
          { ...base.rabbitMqPlatformQueues[0], boundExchangeId: 'rmq-ex-missing' },
          ...base.rabbitMqPlatformQueues.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_Q_UNKNOWN_EXCHANGE')).toBe(true);
    });

    it('14. rejects duplicate exchange or queue ID', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        rabbitMqExchanges: [...base.rabbitMqExchanges, base.rabbitMqExchanges[0]],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_EX_DUP_ID')).toBe(true);
    });

    it('15. rejects empty routing key list on RabbitMQ queue', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        rabbitMqPlatformQueues: [
          { ...base.rabbitMqPlatformQueues[0], routingKeys: [] },
          ...base.rabbitMqPlatformQueues.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_Q_INCOMPLETE')).toBe(true);
    });

    it('16. rejects RabbitMQ message referencing empty producer', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        rabbitMqMessages: [{ ...base.rabbitMqMessages[0], producerComponent: '' }, ...base.rabbitMqMessages.slice(1)],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_MSG_MISSING_ACTOR')).toBe(true);
    });

    it('17. rejects RabbitMQ message referencing empty consumer', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        rabbitMqMessages: [{ ...base.rabbitMqMessages[0], consumerComponent: '  ' }, ...base.rabbitMqMessages.slice(1)],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_MSG_MISSING_ACTOR')).toBe(true);
    });

    it('18. rejects dynamic per-worker queue placed in fixed platformQueues', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        rabbitMqPlatformQueues: [
          { ...base.rabbitMqPlatformQueues[0], name: 'openautomate.execution.worker.{workerId}' },
          ...base.rabbitMqPlatformQueues.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_Q_DYNAMIC_AS_FIXED')).toBe(true);
    });

    it('19. rejects realistic unsafe token literal in example', () => {
      expect(findUnsafeExampleViolations('token=owk_sess_abc123XYZ987654321')).toContain('realistic token literal');
    });

    it('20. rejects unredacted Authorization Bearer header in example', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        restEndpoints: [
          {
            ...base.restEndpoints[0],
            safeExample: { title: 'Unsafe', requestSnippet: 'Authorization: Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9' },
          },
          ...base.restEndpoints.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'SECURITY_UNSAFE_EXAMPLE')).toBe(true);
    });

    it('21. rejects private registry hostname in example', () => {
      expect(findUnsafeExampleViolations('https://registry.internal:5000/openautomate/worker')).toContain(
        'private registry/internal hostname'
      );
    });

    it('22. rejects invalid integration config reference', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        externalIntegrations: [
          { ...base.externalIntegrations[0], configRefs: [] },
          ...base.externalIntegrations.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'EXT_MISSING_CONFIG')).toBe(true);
    });

    it('23. rejects invalid deployment cross-link', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        externalIntegrations: [
          { ...base.externalIntegrations[0], crossStageLinks: { stage10DeploymentIds: ['vol-nonexistent'] } },
          ...base.externalIntegrations.slice(1),
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'CROSS_STAGE_DANGLING')).toBe(true);
    });

    it('24. rejects incorrect absence status for an absent integration', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        absentIntegrations: [
          { ...base.absentIntegrations[0], status: 'implemented' as unknown as 'not-found-in-current-repository' },
        ],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'ABS_INVALID_STATUS')).toBe(true);
    });

    it('25. rejects inconsistent/incomplete messaging feature-flag metadata', () => {
      const base = buildValidInput();
      const res = validateStage13Metadata({
        ...base,
        messagingFeatureFlags: [{ ...base.messagingFeatureFlags[0], doesNotControl: '' }],
      });
      expect(res.valid).toBe(false);
      expect(res.issues.some((i) => i.code === 'RMQ_FLAG_INCOMPLETE')).toBe(true);
    });
  });
});
