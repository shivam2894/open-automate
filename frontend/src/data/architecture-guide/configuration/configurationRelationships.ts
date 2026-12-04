import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type { ConfigPrecedenceModel, ConfigResolutionStep } from './configurationTypes';

const sref = (path: string, symbol: string, start: number, end: number) => ({
  path,
  symbol,
  lineRange: { start, end },
  commitSha: STAGE_0_BASELINE_SHA,
  referenceType: 'config' as const,
});

export const CONFIG_PRECEDENCE_MODELS: readonly ConfigPrecedenceModel[] = [
  {
    id: 'prec-backend',
    subsystem: 'Spring Boot Backend Control Plane',
    productArea: 'backend',
    mechanismKind: 'property-precedence',
    precedenceOrder: [
      '[Active Spring Property Sources]: Command-line args -> JVM -D properties -> OS / Docker Compose env vars -> application-{profile}.properties -> application.properties -> Java defaults (SPRING_APPLICATION_JSON & programmatic PropertySource are not configured)',
      '[Direct System.getenv() Bypasses]: DlqEvidenceService (OPENAUTOMATE_DLQ_ENCRYPTION_KEY), GitCredentialEncryptionService (OPENAUTOMATE_ENCRYPTION_KEY), ClusterNodeRegistryService (OPENAUTOMATE_NODE_ID), ArtifactStorageAuthorityService (NOTIFY_SOCKET)',
      '[Derived Values (OpenAutomateProperties)]: data-dir, default-workspace, artifacts-dir, logging.dir, and playwright-browsers-path are computed from openautomate.base-dir when unset',
      '[Fail-Closed Startup Validation]: WebSocketOriginPolicy, TomcatTrustedProxyConfiguration, and DlqEvidenceService abort startup if required prod settings are missing or invalid',
    ],
    notes: 'Separates Spring Boot active property sources from direct System.getenv() reads (which bypass Spring relaxed binding) and OpenAutomateProperties derived paths.',
    sourceRefs: [
      sref('backend/src/main/resources/application.properties', 'spring.profiles.active', 7, 29),
      sref('backend/src/main/resources/application-prod.properties', 'prod overrides', 7, 23),
      sref('backend/src/main/java/com/openautomate/service/persistence/DlqEvidenceService.java', 'System.getenv', 132, 159),
    ],
  },
  {
    id: 'prec-worker',
    subsystem: 'Standalone Grid Execution Worker',
    productArea: 'worker',
    mechanismKind: 'property-precedence',
    precedenceOrder: [
      '[Lane 1 — JVM & Process-Level]: -Djava.io.tmpdir (WorkerStagingManager System.getProperty), -Dplaywright.cli.dir (Playwright driver), and direct System.getenv() in WorkerCapabilityDetector (FILTER_BROWSER, PLAYWRIGHT_BROWSERS_PATH, DISPLAY, WAYLAND_DISPLAY)',
      '[Lane 2 — Spring-Bound WorkerProperties]: Command-line args -> OPENAUTOMATE_WORKER_* env vars -> worker/src/main/resources/application.properties -> WorkerProperties defaults & clamping (e.g. heartbeatIntervalSeconds >= 1)',
      '[Lane 3 — Runtime Registration Update]: WorkerLifecycleManager adopts heartbeatIntervalSeconds from Control Plane WorkerRegistrationResponse (> 0) into the runtime scheduler (not a Spring property override)',
    ],
    notes: 'Worker runs with WebApplicationType.NONE (0 inbound ports) and excludes RabbitMQ autoconfig. JVM/process properties, Spring-bound WorkerProperties, and runtime registration updates are separate mechanisms.',
    sourceRefs: [
      sref('worker/src/main/resources/application.properties', 'worker defaults', 4, 36),
      sref('worker/src/main/java/com/openautomate/worker/staging/WorkerStagingManager.java', 'java.io.tmpdir', 42, 42),
      sref('worker/src/main/java/com/openautomate/worker/capability/WorkerCapabilityDetector.java', 'System.getenv', 144, 219),
      sref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'getHeartbeatIntervalSeconds', 176, 179),
    ],
  },
  {
    id: 'prec-frontend-build',
    subsystem: 'Frontend Vite Build-Time vs. Runtime API',
    productArea: 'frontend',
    mechanismKind: 'build-time-vs-runtime-state',
    precedenceOrder: [
      '[Build-Time Static Replacement]: VITE_REPO_BLOB_URL, VITE_LOCAL_WORKSPACE_ROOT (dev-only), import.meta.env.DEV are baked into dist/ at vite build time',
      '[Runtime Static Default]: frontend/src/api/client.ts uses relative /api/v1 (no VITE_API_URL override)',
      '[Dev Proxy vs Prod Ingress]: Vite server.proxy forwards /api -> localhost:8080 in dev; Nginx proxies /api/ in prod',
    ],
    notes: 'Independent mechanisms (not a single override chain). Build-time VITE_* variables cannot be changed after static bundle creation.',
    sourceRefs: [
      sref('frontend/vite.config.ts', 'server.proxy', 22, 30),
      sref('frontend/src/data/architecture-guide/sourceLinks.ts', 'import.meta.env', 32, 99),
    ],
  },
  {
    id: 'prec-extension-storage',
    subsystem: 'MV3 Browser Extension Constants & Chrome Storage',
    productArea: 'extension',
    mechanismKind: 'build-time-vs-runtime-state',
    precedenceOrder: [
      '[Build-Time Constants]: extension/src/common/constants.ts (PAIRING_CHALLENGE_TTL_MS=60000, MAX_RECORDED_STEPS=500, MAX_MESSAGE_PAYLOAD_BYTES=65536)',
      '[Persistent Runtime State]: Extension local storage via chrome.storage API (openautomate_config, openautomate_approved_origins, openautomate_active_pairing)',
      '[Ephemeral Session State]: chrome.storage.session (openautomate_pending_challenge, openautomate_session_buffer, openautomate_spy_session)',
    ],
    notes: 'Chrome storage holds user/extension runtime state, not an override layer for build-time constants.',
    sourceRefs: [
      sref('extension/src/common/constants.ts', 'constants', 5, 61),
      sref('extension/src/common/storage.ts', 'storage helpers', 24, 250),
    ],
  },
  {
    id: 'prec-docker-compose',
    subsystem: 'Docker Compose Interpolation & Container Injection',
    productArea: 'infrastructure',
    mechanismKind: 'compose-interpolation-and-env',
    precedenceOrder: [
      '[Compose Model Interpolation]: Host shell env -> .env file -> ${VAR:-default} defaults inside docker-compose.yml',
      '[Container Runtime Env]: Image ENV (Dockerfile) -> service environment: block (docker-compose.yml uses explicit environment: blocks, no env_file:)',
      '[Mounted Config Files (Separate Mechanism)]: Service-specific .conf/.yml files mounted :ro (e.g. redis-cache.conf, 20-openautomate.conf, prometheus.yml)',
    ],
    notes: 'Mounted files do not universally override env vars; e.g. Redis loads redis.conf and receives --requirepass from container env via command.',
    sourceRefs: [sref('docker/docker-compose.yml', 'control-plane & redis', 227, 650)],
  },
  {
    id: 'prec-nginx',
    subsystem: 'Nginx Ingress: Directives, TLS Inputs & auth_request',
    productArea: 'infrastructure',
    mechanismKind: 'tls-and-dynamic-authz',
    precedenceOrder: [
      '[1. Static Nginx Directives]: docker/nginx/conf.d/default.conf (routing, TLSv1.2/1.3, client_max_body_size 100M, header stripping)',
      '[2. TLS Certificate Inputs]: Mounted /etc/nginx/certs/server.crt & server.key (reload/restart required on cert rotation)',
      '[3. Dynamic HTTP Authorization Subrequest]: auth_request /api/v1/auth/verify-dev-admin on /grafana/, /rabbitmq/, /portainer/',
    ],
    notes: 'Three distinct operational mechanisms (static directives, certificate files, and runtime HTTP subrequests) — not a configuration precedence chain.',
    sourceRefs: [sref('docker/nginx/conf.d/default.conf', 'server block & auth_request', 32, 255)],
  },
];

export const CONFIG_RESOLUTION_WALKTHROUGH: readonly ConfigResolutionStep[] = [
  {
    stepNumber: 1,
    title: 'Process Startup & Profile Selection',
    mechanism: 'SpringApplication reads SPRING_PROFILES_ACTIVE (or defaults to dev in application.properties).',
    hypotheticalExample: 'Hypothetical: SPRING_PROFILES_ACTIVE=prod selects application-prod.properties.',
    notes: 'Explanatory walkthrough — not connected to live runtime.',
  },
  {
    stepNumber: 2,
    title: 'Profile & Base Property Loading',
    mechanism: 'application-{profile}.properties overlays base application.properties.',
    hypotheticalExample: 'Hypothetical: server.servlet.session.cookie.secure resolves to true in prod.',
    notes: 'Base properties remain fallback when profile file omits a key.',
  },
  {
    stepNumber: 3,
    title: 'Environment Variable & Compose Override',
    mechanism: 'OS/Docker Compose env vars override property files via relaxed binding.',
    hypotheticalExample: 'Hypothetical: OPENAUTOMATE_WEBSOCKET_ALLOWED_ORIGINS=https://example.org overrides empty default.',
    notes: 'Secrets (DB, Redis, RabbitMQ, DLQ key) are injected here externally.',
  },
  {
    stepNumber: 4,
    title: 'Spring Configuration Binding & Clamping',
    mechanism: '@ConfigurationProperties (OpenAutomateProperties / WorkerProperties) and @Value bind & validate values.',
    hypotheticalExample: 'Hypothetical: maxGlobalWorkers=1 is clamped to Math.max(2, 1) -> 2.',
    notes: 'Invalid fail-closed settings (e.g. empty prod WebSocket allowlist) abort startup.',
  },
  {
    stepNumber: 5,
    title: 'Consuming Bean Initialization',
    mechanism: 'Beans (WebSocketConfig, BrowserCookiePolicy, RedisDualInstanceConfiguration) receive resolved values.',
    hypotheticalExample: 'Hypothetical: WebSocketConfig registers exact allowed origins on /ws/executions.',
    notes: 'Most backend/worker properties require an application restart to take effect.',
  },
];
