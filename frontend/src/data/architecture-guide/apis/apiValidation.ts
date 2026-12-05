import { validateSourceReferenceLineRange } from '../sourceRefValidation';
import type { SourceReference } from '../types';
import type {
  AbsentIntegrationEntry,
  ApiCrossStageLinks,
  ApiVerificationStatus,
  ExternalIntegrationCategory,
  ExternalIntegrationEntry,
  HttpMethod,
  MessagingFeatureFlagEntry,
  RabbitMqDeadLetterConfig,
  RabbitMqDynamicQueueEntry,
  RabbitMqExchangeEntry,
  RabbitMqMessageEntry,
  RabbitMqPlatformQueueEntry,
  RealtimeChannelEntry,
  RealtimeProtocol,
  RestControllerEntry,
  RestEndpointEntry,
  Stage13CrossStageContext,
  Stage13ValidationIssue,
  Stage13ValidationResult,
  WorkerEndpointEntry,
  WorkerTokenFamily,
} from './apiTypes';

export interface Stage13ValidationInput extends Stage13CrossStageContext {
  readonly restControllers: readonly RestControllerEntry[];
  readonly restEndpoints: readonly RestEndpointEntry[];
  readonly workerTokenFamilies: readonly WorkerTokenFamily[];
  readonly workerEndpoints: readonly WorkerEndpointEntry[];
  readonly realtimeChannels: readonly RealtimeChannelEntry[];
  readonly rabbitMqExchanges: readonly RabbitMqExchangeEntry[];
  readonly rabbitMqPlatformQueues: readonly RabbitMqPlatformQueueEntry[];
  readonly rabbitMqDynamicQueues: readonly RabbitMqDynamicQueueEntry[];
  readonly rabbitMqDeadLetterConfig: RabbitMqDeadLetterConfig;
  readonly rabbitMqMessages: readonly RabbitMqMessageEntry[];
  readonly messagingFeatureFlags: readonly MessagingFeatureFlagEntry[];
  readonly externalIntegrations: readonly ExternalIntegrationEntry[];
  readonly absentIntegrations: readonly AbsentIntegrationEntry[];
  readonly getLineCount?: (repoRelativePath: string) => number | null | undefined;
}

const VALID_HTTP_METHODS = new Set<HttpMethod>(['GET', 'POST', 'PUT', 'PATCH', 'DELETE']);
const VALID_VERIFICATION_STATUSES = new Set<ApiVerificationStatus>([
  'verified',
  'partially-verified',
  'not-verified',
  'not-applicable',
]);
const VALID_REALTIME_PROTOCOLS = new Set<RealtimeProtocol>([
  'websocket',
  'stomp',
  'redis-pubsub',
  'sse',
  'http-polling',
]);
const VALID_INTEGRATION_CATEGORIES = new Set<ExternalIntegrationCategory>([
  'browser-automation',
  'artifact-storage',
  'in-memory-datastore',
  'observability-telemetry',
  'reverse-proxy',
]);

const isNonEmpty = (v: unknown): v is string => typeof v === 'string' && v.trim().length > 0;

function isSafeRepoPath(relPath: unknown): relPath is string {
  if (!isNonEmpty(relPath)) return false;
  if (relPath.includes('\0') || relPath.startsWith('/') || relPath.startsWith('\\')) return false;
  if (/^[A-Za-z]:/.test(relPath)) return false;
  return !relPath.split(/[\\/]/).some((p) => p === '..');
}

function isValidRouteFormat(route: string): boolean {
  if (!isNonEmpty(route) || !route.startsWith('/')) return false;
  if (route.includes(' ') || route.includes('..') || route.includes('\\')) return false;
  let depth = 0;
  for (const ch of route) {
    if (ch === '{') depth += 1;
    else if (ch === '}') {
      depth -= 1;
      if (depth < 0) return false;
    }
  }
  return depth === 0;
}

const UNSAFE_TOKEN_LITERAL_RE = /\b(?:owk_boot_|owk_sess_|aut_|oat_[ps]_)[A-Za-z0-9_-]{12,}\b/;
const UNREDACTED_AUTH_HEADER_RE = /Authorization:\s*Bearer\s+(?!<)[A-Za-z0-9._-]{8,}/i;
const UNREDACTED_COOKIE_RE = /(?:JSESSIONID|XSRF-TOKEN)=(?!<)[A-Za-z0-9._-]{8,}/i;
const PRIVATE_REGISTRY_RE = /\b[a-z0-9.-]+\.(?:internal|local|corp)(?::\d+)?\//i;
const UNREDACTED_PASSWORD_RE = /"password"\s*:\s*"(?!REDACTED"|<)[^{}"]{3,}"/i;

export function findUnsafeExampleViolations(text: string): string[] {
  const hits: string[] = [];
  if (UNSAFE_TOKEN_LITERAL_RE.test(text)) hits.push('realistic token literal');
  if (UNREDACTED_AUTH_HEADER_RE.test(text)) hits.push('unredacted Authorization Bearer header');
  if (UNREDACTED_COOKIE_RE.test(text)) hits.push('unredacted session/CSRF cookie value');
  if (PRIVATE_REGISTRY_RE.test(text)) hits.push('private registry/internal hostname');
  if (UNREDACTED_PASSWORD_RE.test(text)) hits.push('unredacted password literal');
  return hits;
}

export function validateStage13Metadata(input: Stage13ValidationInput): Stage13ValidationResult {
  const issues: Stage13ValidationIssue[] = [];
  const uniqueSourcePaths = new Set<string>();
  let crossStageReferences = 0;

  const pushIssue = (code: string, catalogId: string, field: string, message: string) => {
    issues.push({ code, severity: 'error', catalogId, field, message });
  };

  const checkCtx = (set: unknown, label: string) => {
    if (!(set instanceof Set) || set.size === 0) {
      pushIssue('CTX_INVALID', 'cross-stage-context', label, `'${label}' must be a non-empty Set`);
    }
  };
  checkCtx(input.validStage2Ids, 'validStage2Ids');
  checkCtx(input.validStage6Ids, 'validStage6Ids');
  checkCtx(input.validStage7Ids, 'validStage7Ids');
  checkCtx(input.validConfigIds, 'validConfigIds');
  checkCtx(input.validObservabilityIds, 'validObservabilityIds');
  checkCtx(input.validDeploymentIds, 'validDeploymentIds');
  checkCtx(input.validAdrIds, 'validAdrIds');
  checkCtx(input.validScenarioIds, 'validScenarioIds');

  const checkSourceRefs = (refs: readonly SourceReference[] | undefined, catalogId: string, field: string) => {
    if (!Array.isArray(refs)) return;
    for (const ref of refs) {
      if (!isSafeRepoPath(ref?.path)) {
        pushIssue('SOURCE_PATH_UNSAFE', catalogId, field, `Unsafe or empty source path '${String(ref?.path)}'`);
        continue;
      }
      uniqueSourcePaths.add(ref.path);
      if (input.getLineCount) {
        const count = input.getLineCount(ref.path);
        if (count === undefined || count === null || count <= 0) {
          pushIssue('SOURCE_FILE_MISSING', catalogId, field, `Missing source file '${ref.path}'`);
        } else {
          const err = validateSourceReferenceLineRange(ref, count);
          if (err) pushIssue('SOURCE_RANGE_INVALID', catalogId, field, err.reason);
        }
      } else if (ref.lineRange && (ref.lineRange.start < 1 || ref.lineRange.end < ref.lineRange.start)) {
        pushIssue(
          'SOURCE_RANGE_INVALID',
          catalogId,
          field,
          `Invalid lineRange [${ref.lineRange.start}..${ref.lineRange.end}] in '${ref.path}'`
        );
      }
    }
  };

  const checkCrossLinks = (links: ApiCrossStageLinks | undefined, catalogId: string) => {
    if (!links) return;
    const groups: Array<[readonly string[] | undefined, ReadonlySet<string>, string]> = [
      [links.stage2ComponentIds, input.validStage2Ids, 'stage2ComponentIds'],
      [links.stage6TableIds, input.validStage6Ids, 'stage6TableIds'],
      [links.stage7SecurityIds, input.validStage7Ids, 'stage7SecurityIds'],
      [links.stage8ConfigIds, input.validConfigIds, 'stage8ConfigIds'],
      [links.stage9ObservabilityIds, input.validObservabilityIds, 'stage9ObservabilityIds'],
      [links.stage10DeploymentIds, input.validDeploymentIds, 'stage10DeploymentIds'],
      [links.stage11AdrIds, input.validAdrIds, 'stage11AdrIds'],
      [links.stage12ScenarioIds, input.validScenarioIds, 'stage12ScenarioIds'],
    ];
    for (const [ids, validSet, field] of groups) {
      if (!ids) continue;
      for (const id of ids) {
        crossStageReferences += 1;
        if (!validSet.has(id)) {
          pushIssue('CROSS_STAGE_DANGLING', catalogId, field, `Unknown cross-stage ID '${id}' in ${field}`);
        }
      }
    }
  };

  // 1. REST Controllers
  const controllerIds = new Set<string>();
  for (const ctrl of input.restControllers) {
    if (!isNonEmpty(ctrl.id) || controllerIds.has(ctrl.id)) {
      pushIssue('REST_CTRL_DUP_ID', ctrl.id || 'unknown', 'id', `Duplicate or empty controller ID '${ctrl.id}'`);
    }
    controllerIds.add(ctrl.id);
    if (!isNonEmpty(ctrl.className) || !isNonEmpty(ctrl.summary)) {
      pushIssue('REST_CTRL_INCOMPLETE', ctrl.id, 'summary', `Controller '${ctrl.id}' missing className or summary`);
    }
    checkSourceRefs([ctrl.sourceRef, ...ctrl.testRefs], ctrl.id, 'sourceRef');
  }

  // 2. REST Endpoints
  const endpointIds = new Set<string>();
  const methodPathPairs = new Set<string>();
  for (const ep of input.restEndpoints) {
    if (!isNonEmpty(ep.id) || endpointIds.has(ep.id)) {
      pushIssue('REST_EP_DUP_ID', ep.id || 'unknown', 'id', `Duplicate or empty endpoint ID '${ep.id}'`);
    }
    endpointIds.add(ep.id);
    if (!controllerIds.has(ep.controllerId)) {
      pushIssue('REST_EP_MISSING_CTRL', ep.id, 'controllerId', `Unknown controllerId '${ep.controllerId}'`);
    }
    if (!VALID_HTTP_METHODS.has(ep.method)) {
      pushIssue('REST_EP_INVALID_METHOD', ep.id, 'method', `Invalid HTTP method '${String(ep.method)}'`);
    }
    if (!isValidRouteFormat(ep.path)) {
      pushIssue('REST_EP_INVALID_PATH', ep.id, 'path', `Malformed endpoint path '${ep.path}'`);
    }
    if (!VALID_VERIFICATION_STATUSES.has(ep.verificationStatus)) {
      pushIssue('INVALID_VERIFICATION_STATUS', ep.id, 'verificationStatus', `Invalid status '${ep.verificationStatus}'`);
    }
    if (!Array.isArray(ep.authMechanisms) || ep.authMechanisms.length === 0 || !isNonEmpty(ep.authorizationRule)) {
      pushIssue('REST_EP_MISSING_AUTH', ep.id, 'authorizationRule', `Missing authMechanisms or authorizationRule`);
    }

    const methods = [ep.method, ...(ep.aliasMethods ?? [])];
    const paths = [ep.path, ...(ep.aliasPaths ?? [])];
    for (const m of methods) {
      if (!VALID_HTTP_METHODS.has(m)) {
        pushIssue('REST_EP_INVALID_METHOD', ep.id, 'aliasMethods', `Invalid alias method '${String(m)}'`);
      }
      for (const p of paths) {
        if (!isValidRouteFormat(p)) {
          pushIssue('REST_EP_INVALID_PATH', ep.id, 'aliasPaths', `Malformed alias path '${p}'`);
        }
        const key = `${m} ${p}`;
        if (methodPathPairs.has(key)) {
          pushIssue('REST_EP_DUP_MAPPING', ep.id, 'method+path', `Duplicate method/path mapping '${key}'`);
        }
        methodPathPairs.add(key);
      }
    }

    if (ep.safeExample) {
      const combined = `${ep.safeExample.requestSnippet}\n${ep.safeExample.responseSnippet ?? ''}`;
      for (const v of findUnsafeExampleViolations(combined)) {
        pushIssue('SECURITY_UNSAFE_EXAMPLE', ep.id, 'safeExample', `Unsafe example content detected (${v})`);
      }
    }

    checkSourceRefs([ep.controllerSourceRef, ep.handlerSourceRef, ...ep.traceability.testRefs], ep.id, 'sourceRefs');
    checkCrossLinks(ep.crossStageLinks, ep.id);
  }

  // 3. Worker Token Families & Worker Endpoints
  const tokenFamilyIds = new Set<string>();
  for (const tf of input.workerTokenFamilies) {
    if (!isNonEmpty(tf.id) || tokenFamilyIds.has(tf.id)) {
      pushIssue('WORKER_TOK_DUP_ID', tf.id || 'unknown', 'id', `Duplicate or empty token family ID '${tf.id}'`);
    }
    tokenFamilyIds.add(tf.id);
    if (!VALID_VERIFICATION_STATUSES.has(tf.verificationStatus)) {
      pushIssue('INVALID_VERIFICATION_STATUS', tf.id, 'verificationStatus', `Invalid status '${tf.verificationStatus}'`);
    }
    checkSourceRefs(tf.sourceRefs, tf.id, 'sourceRefs');
  }
  for (const requiredPrefix of ['owk_boot_*', 'owk_sess_*', 'aut_*']) {
    if (!input.workerTokenFamilies.some((t) => t.prefix === requiredPrefix)) {
      pushIssue('WORKER_TOK_MISSING', 'workerTokenFamilies', 'prefix', `Missing required token family '${requiredPrefix}'`);
    }
  }

  const workerEndpointIds = new Set<string>();
  for (const wep of input.workerEndpoints) {
    if (!isNonEmpty(wep.id) || workerEndpointIds.has(wep.id)) {
      pushIssue('WORKER_EP_DUP_ID', wep.id || 'unknown', 'id', `Duplicate or empty worker endpoint ID '${wep.id}'`);
    }
    workerEndpointIds.add(wep.id);
    if (wep.direction !== 'Worker -> Control Plane') {
      pushIssue('WORKER_EP_BAD_DIRECTION', wep.id, 'direction', `Invalid worker direction '${String(wep.direction)}'`);
    }
    if (!VALID_HTTP_METHODS.has(wep.method) || !isValidRouteFormat(wep.path)) {
      pushIssue('WORKER_EP_BAD_ROUTE', wep.id, 'path', `Invalid worker method/path '${wep.method} ${wep.path}'`);
    }
    for (const tfId of wep.acceptedTokenFamilyIds) {
      if (!tokenFamilyIds.has(tfId)) {
        pushIssue('WORKER_EP_UNKNOWN_TOK', wep.id, 'acceptedTokenFamilyIds', `Unknown token family '${tfId}'`);
      }
    }
    checkSourceRefs([wep.controllerSourceRef, wep.workerClientSourceRef, ...wep.testRefs], wep.id, 'sourceRefs');
    checkCrossLinks(wep.crossStageLinks, wep.id);
  }

  // 4. Realtime Channels (ensure STOMP, WebSocket, Redis Pub/Sub, SSE, HTTP polling remain distinct)
  const realtimeIds = new Set<string>();
  for (const ch of input.realtimeChannels) {
    if (!isNonEmpty(ch.id) || realtimeIds.has(ch.id)) {
      pushIssue('RT_DUP_ID', ch.id || 'unknown', 'id', `Duplicate or empty realtime channel ID '${ch.id}'`);
    }
    realtimeIds.add(ch.id);
    if (!VALID_REALTIME_PROTOCOLS.has(ch.protocol)) {
      pushIssue('RT_INVALID_PROTOCOL', ch.id, 'protocol', `Invalid realtime protocol '${String(ch.protocol)}'`);
    }
    if (ch.protocol === 'sse' && ch.endpointOrDestination.includes('/ws/')) {
      pushIssue('RT_PROTOCOL_CONFLATION', ch.id, 'endpointOrDestination', 'SSE channel cannot point to /ws/ WebSocket endpoint');
    }
    if (ch.protocol === 'stomp' && ch.endpointOrDestination.includes('/logs/stream')) {
      pushIssue('RT_PROTOCOL_CONFLATION', ch.id, 'endpointOrDestination', 'STOMP channel cannot conflate SSE log stream');
    }
    checkSourceRefs([...ch.sourceRefs, ...ch.testRefs], ch.id, 'sourceRefs');
    checkCrossLinks(ch.crossStageLinks, ch.id);
  }

  // 5. RabbitMQ Exchanges, Platform Queues, Dynamic Queues, DLQ & Messages
  const exchangeIds = new Set<string>();
  for (const ex of input.rabbitMqExchanges) {
    if (!isNonEmpty(ex.id) || exchangeIds.has(ex.id)) {
      pushIssue('RMQ_EX_DUP_ID', ex.id || 'unknown', 'id', `Duplicate or empty exchange ID '${ex.id}'`);
    }
    exchangeIds.add(ex.id);
    checkSourceRefs([ex.sourceRef], ex.id, 'sourceRef');
  }

  const queueIds = new Set<string>();
  for (const q of input.rabbitMqPlatformQueues) {
    if (!isNonEmpty(q.id) || queueIds.has(q.id)) {
      pushIssue('RMQ_Q_DUP_ID', q.id || 'unknown', 'id', `Duplicate or empty queue ID '${q.id}'`);
    }
    queueIds.add(q.id);
    if (q.name.includes('{workerId}')) {
      pushIssue('RMQ_Q_DYNAMIC_AS_FIXED', q.id, 'name', `Dynamic per-worker queue '${q.name}' cannot be in platformQueues`);
    }
    if (!exchangeIds.has(q.boundExchangeId)) {
      pushIssue('RMQ_Q_UNKNOWN_EXCHANGE', q.id, 'boundExchangeId', `Unknown boundExchangeId '${q.boundExchangeId}'`);
    }
    if (!exchangeIds.has(q.deadLetterExchangeId)) {
      pushIssue('RMQ_Q_UNKNOWN_DLX', q.id, 'deadLetterExchangeId', `Unknown deadLetterExchangeId '${q.deadLetterExchangeId}'`);
    }
    if (!Array.isArray(q.routingKeys) || q.routingKeys.length === 0 || !isNonEmpty(q.consumerComponent)) {
      pushIssue('RMQ_Q_INCOMPLETE', q.id, 'routingKeys', `Queue '${q.id}' missing routingKeys or consumerComponent`);
    }
    checkSourceRefs([q.sourceRef], q.id, 'sourceRef');
  }

  const dynamicQueueIds = new Set<string>();
  for (const dq of input.rabbitMqDynamicQueues) {
    if (!isNonEmpty(dq.id) || dynamicQueueIds.has(dq.id) || queueIds.has(dq.id)) {
      pushIssue('RMQ_DYN_DUP_ID', dq.id || 'unknown', 'id', `Duplicate dynamic queue ID '${dq.id}'`);
    }
    dynamicQueueIds.add(dq.id);
    if (!exchangeIds.has(dq.boundExchangeId)) {
      pushIssue('RMQ_DYN_UNKNOWN_EXCHANGE', dq.id, 'boundExchangeId', `Unknown boundExchangeId '${dq.boundExchangeId}'`);
    }
    checkSourceRefs([dq.sourceRef], dq.id, 'sourceRef');
  }

  for (const ex of input.rabbitMqExchanges) {
    for (const qid of ex.boundQueueIds) {
      if (!queueIds.has(qid) && !dynamicQueueIds.has(qid)) {
        pushIssue('RMQ_EX_DANGLING_QUEUE', ex.id, 'boundQueueIds', `Exchange '${ex.id}' references unknown queue '${qid}'`);
      }
    }
  }

  checkSourceRefs(input.rabbitMqDeadLetterConfig.sourceRefs, input.rabbitMqDeadLetterConfig.id, 'sourceRefs');

  const msgIds = new Set<string>();
  for (const msg of input.rabbitMqMessages) {
    if (!isNonEmpty(msg.id) || msgIds.has(msg.id)) {
      pushIssue('RMQ_MSG_DUP_ID', msg.id || 'unknown', 'id', `Duplicate message ID '${msg.id}'`);
    }
    msgIds.add(msg.id);
    if (!isNonEmpty(msg.producerComponent) || !isNonEmpty(msg.consumerComponent)) {
      pushIssue('RMQ_MSG_MISSING_ACTOR', msg.id, 'producer/consumer', `Message '${msg.id}' missing producer or consumer`);
    }
    if (!exchangeIds.has(msg.exchangeId)) {
      pushIssue('RMQ_MSG_UNKNOWN_EXCHANGE', msg.id, 'exchangeId', `Unknown exchangeId '${msg.exchangeId}'`);
    }
    if (!queueIds.has(msg.destinationQueueId) && !dynamicQueueIds.has(msg.destinationQueueId)) {
      pushIssue('RMQ_MSG_UNKNOWN_QUEUE', msg.id, 'destinationQueueId', `Unknown destinationQueueId '${msg.destinationQueueId}'`);
    }
    checkSourceRefs([...msg.sourceRefs, ...msg.testRefs], msg.id, 'sourceRefs');
    checkCrossLinks(msg.crossStageLinks, msg.id);
  }

  for (const flag of input.messagingFeatureFlags) {
    if (!isNonEmpty(flag.propertyKey) || !isNonEmpty(flag.controlledScope) || !isNonEmpty(flag.doesNotControl)) {
      pushIssue('RMQ_FLAG_INCOMPLETE', flag.id, 'propertyKey', `Incomplete messaging feature flag '${flag.id}'`);
    }
    checkSourceRefs([flag.sourceRef], flag.id, 'sourceRef');
  }

  // 6. External & Absent Integrations
  const integrationIds = new Set<string>();
  for (const ext of input.externalIntegrations) {
    if (!isNonEmpty(ext.id) || integrationIds.has(ext.id)) {
      pushIssue('EXT_DUP_ID', ext.id || 'unknown', 'id', `Duplicate integration ID '${ext.id}'`);
    }
    integrationIds.add(ext.id);
    if (!VALID_INTEGRATION_CATEGORIES.has(ext.category)) {
      pushIssue('EXT_INVALID_CATEGORY', ext.id, 'category', `Invalid category '${String(ext.category)}'`);
    }
    if (!Array.isArray(ext.configRefs) || ext.configRefs.length === 0) {
      pushIssue('EXT_MISSING_CONFIG', ext.id, 'configRefs', `Integration '${ext.id}' missing configRefs`);
    }
    checkSourceRefs([...ext.sourceRefs, ...ext.testRefs], ext.id, 'sourceRefs');
    checkCrossLinks(ext.crossStageLinks, ext.id);
  }

  for (const abs of input.absentIntegrations) {
    if (abs.status !== 'not-found-in-current-repository') {
      pushIssue('ABS_INVALID_STATUS', abs.id, 'status', `Absent integration '${abs.id}' has invalid status '${String(abs.status)}'`);
    }
  }

  return {
    valid: issues.length === 0,
    errors: issues.map((i) => `[${i.code}] (${i.catalogId}.${i.field}) ${i.message}`),
    issues,
    counts: {
      restControllers: input.restControllers.length,
      restHandlerEntries: input.restEndpoints.length,
      restUniqueMethodPathPairs: methodPathPairs.size,
      workerEndpoints: input.workerEndpoints.length,
      workerTokenFamilies: input.workerTokenFamilies.length,
      realtimeChannels: input.realtimeChannels.length,
      rabbitMqExchanges: input.rabbitMqExchanges.length,
      rabbitMqPlatformQueues: input.rabbitMqPlatformQueues.length,
      rabbitMqDynamicQueues: input.rabbitMqDynamicQueues.length,
      rabbitMqMessages: input.rabbitMqMessages.length,
      externalIntegrations: input.externalIntegrations.length,
      absentIntegrations: input.absentIntegrations.length,
      crossStageReferences,
      uniqueSourcePaths: uniqueSourcePaths.size,
    },
  };
}
