import type { SourceReference } from '../types';

export type ApiVerificationStatus =
  | 'verified'
  | 'partially-verified'
  | 'not-verified'
  | 'not-applicable';

export type HttpMethod = 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';

export type CommunicationDirection =
  | 'Frontend -> Control Plane'
  | 'Worker -> Control Plane'
  | 'Control Plane -> Client (Push)'
  | 'Control Plane <-> RabbitMQ'
  | 'External Webhook -> Control Plane'
  | 'Component -> External Service';

export type AuthMechanismKind =
  | 'session-csrf'
  | 'pat-token'
  | 'service-account-token'
  | 'worker-bootstrap-token'
  | 'worker-session-token'
  | 'worker-upload-token'
  | 'public'
  | 'webhook-secret';

export type RestFunctionalDomain =
  | 'auth-tokens-workspace'
  | 'projects-git-resources'
  | 'test-authoring-datasets'
  | 'suites-executions-artifacts'
  | 'admin-observability-grid'
  | 'infrastructure-health';

export type RealtimeProtocol =
  | 'websocket'
  | 'stomp'
  | 'redis-pubsub'
  | 'sse'
  | 'http-polling';

export type ExternalIntegrationCategory =
  | 'browser-automation'
  | 'artifact-storage'
  | 'in-memory-datastore'
  | 'observability-telemetry'
  | 'reverse-proxy';

export interface ApiCrossStageLinks {
  readonly stage2ComponentIds?: readonly string[];
  readonly stage6TableIds?: readonly string[];
  readonly stage7SecurityIds?: readonly string[];
  readonly stage8ConfigIds?: readonly string[];
  readonly stage9ObservabilityIds?: readonly string[];
  readonly stage10DeploymentIds?: readonly string[];
  readonly stage11AdrIds?: readonly string[];
  readonly stage12ScenarioIds?: readonly string[];
}

export interface DtoFieldMetadata {
  readonly name: string;
  readonly type: string;
  readonly required: boolean;
  readonly purpose: string;
  readonly validationConstraint?: string;
}

export interface DtoContractRef {
  readonly name: string;
  readonly location: 'request-body' | 'query-params' | 'path-variables' | 'response-body' | 'headers' | 'multipart';
  readonly fields?: readonly DtoFieldMetadata[];
}

export interface SafeApiExample {
  readonly title: string;
  readonly requestSnippet: string;
  readonly responseSnippet?: string;
  readonly notes?: string;
}

export interface RestTraceability {
  readonly frontendMethods: readonly string[];
  readonly serviceRefs: readonly string[];
  readonly repositoryRefs: readonly string[];
  readonly databaseTables: readonly string[];
  readonly testRefs: readonly SourceReference[];
}

export interface RestControllerEntry {
  readonly id: string;
  readonly className: string;
  readonly basePath: string;
  readonly domain: RestFunctionalDomain;
  readonly summary: string;
  readonly sourceRef: SourceReference;
  readonly handlerCount: number;
  readonly uniqueMethodPathCount: number;
  readonly testRefs: readonly SourceReference[];
}

export interface RestEndpointEntry {
  readonly id: string;
  readonly name: string;
  readonly method: HttpMethod;
  readonly path: string;
  readonly aliasMethods?: readonly HttpMethod[];
  readonly aliasPaths?: readonly string[];
  readonly overloadedMappingNote?: string;
  readonly domain: RestFunctionalDomain;
  readonly purpose: string;
  readonly controllerId: string;
  readonly controllerClass: string;
  readonly handlerMethod: string;
  readonly controllerSourceRef: SourceReference;
  readonly handlerSourceRef: SourceReference;
  readonly requestDto?: DtoContractRef;
  readonly responseDto?: DtoContractRef;
  readonly pathVariables?: readonly string[];
  readonly queryParams?: readonly string[];
  readonly authMechanisms: readonly AuthMechanismKind[];
  readonly authorizationRule: string;
  readonly projectPermission?: string;
  readonly errorStatuses: readonly number[];
  readonly traceability: RestTraceability;
  readonly safeExample?: SafeApiExample;
  readonly crossStageLinks?: ApiCrossStageLinks;
  readonly verificationStatus: ApiVerificationStatus;
  readonly notes?: string;
}

export interface WorkerTokenFamily {
  readonly id: string;
  readonly prefix: string;
  readonly name: string;
  readonly issuedBy: string;
  readonly consumedBy: string;
  readonly usagePhase: 'bootstrap' | 'session' | 'artifact-upload';
  readonly lifecycleAndExpiry: string;
  readonly storageAndHashing: string;
  readonly rotationAndRevocation: string;
  readonly acceptedEndpoints: readonly string[];
  readonly failureBehavior: string;
  readonly sourceRefs: readonly SourceReference[];
  readonly verificationStatus: ApiVerificationStatus;
}

export interface WorkerEndpointEntry {
  readonly id: string;
  readonly name: string;
  readonly method: HttpMethod;
  readonly path: string;
  readonly direction: 'Worker -> Control Plane';
  readonly purpose: string;
  readonly controllerClass: string;
  readonly handlerMethod: string;
  readonly workerClientMethod: string;
  readonly controllerSourceRef: SourceReference;
  readonly workerClientSourceRef: SourceReference;
  readonly requestContract: string;
  readonly responseContract: string;
  readonly acceptedTokenFamilyIds: readonly string[];
  readonly fencingBehavior: string;
  readonly retryAndTimeout: string;
  readonly errorStatuses: readonly number[];
  readonly testRefs: readonly SourceReference[];
  readonly crossStageLinks?: ApiCrossStageLinks;
  readonly verificationStatus: ApiVerificationStatus;
}

export interface RealtimeChannelEntry {
  readonly id: string;
  readonly name: string;
  readonly protocol: RealtimeProtocol;
  readonly direction: CommunicationDirection;
  readonly endpointOrDestination: string;
  readonly transportDetails: string;
  readonly authentication: string;
  readonly authorization: string;
  readonly publisherComponent: string;
  readonly subscriberComponent: string;
  readonly messageTypes: readonly string[];
  readonly fallbackBehavior: string;
  readonly configKeys: readonly string[];
  readonly sourceRefs: readonly SourceReference[];
  readonly testRefs: readonly SourceReference[];
  readonly crossStageLinks?: ApiCrossStageLinks;
  readonly verificationStatus: ApiVerificationStatus;
}

export interface RabbitMqExchangeEntry {
  readonly id: string;
  readonly name: string;
  readonly exchangeType: 'direct' | 'topic';
  readonly durable: boolean;
  readonly autoDelete: boolean;
  readonly routingBehavior: string;
  readonly boundQueueIds: readonly string[];
  readonly routingKeys: readonly string[];
  readonly sourceRef: SourceReference;
}

export interface RabbitMqPlatformQueueEntry {
  readonly id: string;
  readonly name: string;
  readonly durable: boolean;
  readonly queueType: 'quorum';
  readonly boundExchangeId: string;
  readonly routingKeys: readonly string[];
  readonly consumerComponent: string;
  readonly messagePurpose: string;
  readonly deliveryLimit: number;
  readonly singleActiveConsumer: boolean;
  readonly deadLetterExchangeId: string;
  readonly deadLetterRoutingKey: string;
  readonly sourceRef: SourceReference;
}

export interface RabbitMqDynamicQueueEntry {
  readonly id: string;
  readonly namingPattern: string;
  readonly provisioningMethod: string;
  readonly boundExchangeId: string;
  readonly routingKeyPattern: string;
  readonly lifecycle: string;
  readonly consumerComponent: string;
  readonly messagePurpose: string;
  readonly deliveryLimit: number;
  readonly cleanupBehavior: string;
  readonly sourceRef: SourceReference;
  readonly verificationStatus: ApiVerificationStatus;
}

export interface RabbitMqDeadLetterConfig {
  readonly id: string;
  readonly exchangeName: string;
  readonly queueName: string;
  readonly routingKey: string;
  readonly dlqArchiveTable: string;
  readonly encryptionAlgorithm: string;
  readonly retentionHorizon: string;
  readonly replayAndDiscardController: string;
  readonly sourceRefs: readonly SourceReference[];
}

export interface RabbitMqMessageEntry {
  readonly id: string;
  readonly eventType: string;
  readonly producerComponent: string;
  readonly exchangeId: string;
  readonly routingKey: string;
  readonly destinationQueueId: string;
  readonly consumerComponent: string;
  readonly payloadType: string;
  readonly ackBehavior: string;
  readonly retryAndDlqBehavior: string;
  readonly sourceRefs: readonly SourceReference[];
  readonly testRefs: readonly SourceReference[];
  readonly crossStageLinks?: ApiCrossStageLinks;
  readonly verificationStatus: ApiVerificationStatus;
}

export interface MessagingFeatureFlagEntry {
  readonly id: string;
  readonly propertyKey: string;
  readonly defaultValue: string;
  readonly testProfileValue: string;
  readonly controlledScope: string;
  readonly doesNotControl: string;
  readonly sourceRef: SourceReference;
}

export interface ExternalIntegrationEntry {
  readonly id: string;
  readonly name: string;
  readonly category: ExternalIntegrationCategory;
  readonly version?: string;
  readonly purpose: string;
  readonly consumingComponent: string;
  readonly providingService: string;
  readonly protocol: string;
  readonly direction: CommunicationDirection;
  readonly configRefs: readonly string[];
  readonly sourceRefs: readonly SourceReference[];
  readonly testRefs: readonly SourceReference[];
  readonly crossStageLinks?: ApiCrossStageLinks;
  readonly verificationStatus: ApiVerificationStatus;
}

export interface AbsentIntegrationEntry {
  readonly id: string;
  readonly name: string;
  readonly status: 'not-found-in-current-repository';
  readonly inspectedScope: string;
  readonly explanation: string;
}

export interface FrontendApiModuleSummary {
  readonly id: string;
  readonly filePath: string;
  readonly functionCount: number;
  readonly asyncCount?: number;
  readonly syncUrlBuilderCount?: number;
  readonly transport: 'REST (fetch)' | 'SSE (EventSource)';
  readonly csrfHeaderInjection: boolean;
  readonly sourceRef: SourceReference;
}

export interface Stage13CrossStageContext {
  readonly validStage2Ids: ReadonlySet<string>;
  readonly validStage6Ids: ReadonlySet<string>;
  readonly validStage7Ids: ReadonlySet<string>;
  readonly validConfigIds: ReadonlySet<string>;
  readonly validObservabilityIds: ReadonlySet<string>;
  readonly validDeploymentIds: ReadonlySet<string>;
  readonly validAdrIds: ReadonlySet<string>;
  readonly validScenarioIds: ReadonlySet<string>;
}

export interface Stage13ValidationIssue {
  readonly code: string;
  readonly severity: 'error' | 'warning';
  readonly catalogId: string;
  readonly field: string;
  readonly message: string;
}

export interface Stage13ValidationResult {
  readonly valid: boolean;
  readonly errors: readonly string[];
  readonly issues: readonly Stage13ValidationIssue[];
  readonly counts: {
    readonly restControllers: number;
    readonly restHandlerEntries: number;
    readonly restUniqueMethodPathPairs: number;
    readonly workerEndpoints: number;
    readonly workerTokenFamilies: number;
    readonly realtimeChannels: number;
    readonly rabbitMqExchanges: number;
    readonly rabbitMqPlatformQueues: number;
    readonly rabbitMqDynamicQueues: number;
    readonly rabbitMqMessages: number;
    readonly externalIntegrations: number;
    readonly absentIntegrations: number;
    readonly crossStageReferences: number;
    readonly uniqueSourcePaths: number;
  };
}
