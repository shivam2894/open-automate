import type { SectionPlainLanguageGuideData } from '../../components/admin/architecture/shared/PlainLanguageExplainer';

/**
 * Plain-language progressive-disclosure guides and migrated architecture notes
 * for all 17 content sections of the OpenAutomate Architecture & Engineering Guide.
 */
export const SECTION_PLAIN_LANGUAGE_GUIDES: Readonly<
  Record<string, SectionPlainLanguageGuideData>
> = {
  overview: {
    sectionTabId: 'overview',
    title: 'How OpenAutomate Fits Together',
    plainSummary:
      'OpenAutomate is a browser test automation platform split into two main roles: a central Control Plane (the Spring Boot backend that stores tests, schedules runs, and serves the web UI) and an Execution Plane (local threads or standalone Grid Workers that launch real Playwright browsers to run your test steps).',
    whyItExists:
      'Running browser tests inside a web server alone does not scale and creates security risks. Separating the Control Plane from the Execution Plane lets you author tests in one place while running browsers either locally for quick feedback or across isolated headless Grid Workers.',
    whenUsed:
      'Every time a user logs in, edits a test case, clicks Execute, views live step screenshots, or inspects historical test results.',
    howItWorksSteps: [
      'A user interacts with the React web application (or Chrome Recorder extension), which sends HTTP/REST requests through Nginx to the Spring Boot Control Plane.',
      'Spring Boot saves test definitions and execution records in PostgreSQL (the system of record) and caches fast-changing state in Redis.',
      'For local runs, the Control Plane runs execution-core directly; for Grid runs, it places a job in execution_dispatch_queue so a standalone Worker polls and claims it.',
      'execution-core drives Playwright browsers, masks sensitive secrets via ConsoleLogMasker, and streams live progress back to the browser over WebSocket/STOMP.',
    ],
    implementationNotes: [
      'Control Plane entry point: backend/src/main/java/com/openautomate/ (Spring Boot, Java 21).',
      'Shared browser engine: execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java.',
      'Standalone Grid Worker: worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java.',
      'Web UI: frontend/src/App.tsx (React 18 + TypeScript + Vite + Tailwind CSS).',
    ],
    failureAndRecovery:
      'If a Grid Worker crashes mid-run, its PostgreSQL lease expires and another worker can recover the execution, while claimGeneration fencing rejects late updates from the dead worker.',
    howToModify:
      'Start by deciding which boundary your change belongs to: UI (frontend/), API/scheduling/persistence (backend/), browser step semantics (execution-core/), or worker polling (worker/).',
    migratedDocInsights: [
      {
        title: 'Control Plane vs. Execution Plane Boundary',
        detail:
          'Workers intentionally exclude RabbitAutoConfiguration and open zero inbound network ports; all worker communication is outbound HTTPS polling to /api/v1/grid/workers/*.',
        evidenceStatus: 'VERIFIED',
      },
      {
        title: 'Shared execution-core Module',
        detail:
          'Both the Control Plane (for local runs) and standalone Workers (for Grid runs) depend on the exact same execution-core JAR so test step behavior never diverges.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-control-vs-execution-plane', 'term-api-rest', 'term-flow-execution-engine', 'term-websocket-stomp'],
  },
  onboarding: {
    sectionTabId: 'onboarding',
    title: 'Developer Onboarding & Local Setup',
    plainSummary:
      'This path walks a new contributor through running OpenAutomate locally, understanding the four code modules (frontend, backend, execution-core, worker), and knowing which traps to avoid on day one.',
    whyItExists:
      'Multi-service platforms with Java 21, Node.js, PostgreSQL, Redis, and RabbitMQ have subtle startup requirements that can cost new developers hours if left undocumented.',
    whenUsed:
      'When setting up a fresh workstation, onboarding a new engineer, or verifying why a local service refuses to boot.',
    howItWorksSteps: [
      'Start backing infrastructure (PostgreSQL, Redis Cache on 6379, Redis State on 6380, and optionally RabbitMQ) using Docker Compose.',
      'Build and run execution-core + backend with Java 21 (Maven), letting Flyway V1 initialize the 40 database tables.',
      'Run the React frontend dev server with Vite, which proxies API and WebSocket traffic to the backend.',
      'Optionally start a standalone Grid Worker configured with the Control Plane URL and an owk_ bootstrap token.',
    ],
    implementationNotes: [
      'Database defaults live in backend/src/main/resources/application.properties (uses Java 21 and openautomate_p03).',
      'Frontend package scripts live in frontend/package.json (dev, build, test, validate:guide).',
      'Docker Compose infrastructure definitions live in docker/docker-compose.yml.',
    ],
    failureAndRecovery:
      'If Flyway fails on startup, verify PostgreSQL is reachable and that you did not edit an already-applied migration script—Flyway enforces forward-only V2+ migrations.',
    howToModify:
      'Follow the Developer Extension Guide playbooks when adding new endpoints, TestNode types, or configuration keys so tests and architecture metadata stay in sync.',
    historicalContext:
      'Legacy setup notes previously mentioned Java 17 and an older database name; live configuration uses Java 21 and openautomate_p03.',
    migratedDocInsights: [
      {
        title: 'Java 21 & openautomate_p03 Baseline',
        detail:
          'backend/pom.xml targets Java 21 and application.properties configures openautomate_p03 rather than legacy Java 17 defaults.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-virtual-threads', 'term-flyway-v1', 'term-vite-code-splitting'],
  },
  explorer: {
    sectionTabId: 'explorer',
    title: '3-View Interactive Architecture Explorer',
    plainSummary:
      'Instead of forcing every system detail into one giant unreadable picture, this explorer splits OpenAutomate into three focused maps: System Context (who talks to OpenAutomate), Logical Components (internal software modules), and Deployment Topology (Docker containers and networks).',
    whyItExists:
      'New developers need both the 10,000-foot view and the container-level view without getting lost in unrelated boxes.',
    whenUsed:
      'When tracing how an external browser or CI pipeline reaches a backend service, Redis instance, or Playwright worker.',
    howItWorksSteps: [
      'Choose one of the three views (System Context, Logical Components, or Deployment Topology).',
      'Inspect the full-width diagram, use Fit/Reset or Expand for larger screens, and click any node to read its responsibilities and source files below the graph.',
      'Use the Textual Equivalent toggle at any time for a screen-reader-friendly list of every component and connection.',
    ],
    implementationNotes: [
      'Component catalog: frontend/src/data/architecture-guide/architectureData.ts.',
      'Diagram renderer: frontend/src/components/admin/architecture/ArchitectureFlowCanvas.tsx.',
    ],
    failureAndRecovery:
      'If a user enables OS reduced-motion preferences, animated dashed edges automatically become static lines.',
    howToModify:
      'Update ARCHITECTURE_COMPONENTS or ARCHITECTURE_RELATIONSHIPS in architectureData.ts and run npm run validate:guide to verify all referenced source paths.',
    migratedDocInsights: [
      {
        title: 'C4-Inspired Three-View Separation',
        detail:
          'Separating Context, Logical, and Deployment views prevents mixing business actors with Docker container ports in a single cluttered graph.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-nginx-reverse-proxy', 'term-control-vs-execution-plane'],
  },
  features: {
    sectionTabId: 'features',
    title: 'Feature-to-Code Catalog',
    plainSummary:
      'The Feature Catalog maps every user-facing OpenAutomate capability—such as Test Case Authoring, Conditional Execution, Object Repository, Recording, and Grid Dispatch—directly to the frontend pages, backend APIs, services, and database tables that implement it.',
    whyItExists:
      'When you are asked to fix a bug in a feature you have never worked on, searching the whole repository by guesswork wastes time. This catalog gives you the exact code path for every feature.',
    whenUsed:
      'Before modifying any product feature or when tracing how a UI button reaches the database.',
    howItWorksSteps: [
      'Filter or search the 14 product features by keyword or category.',
      'Open a feature to view its step-by-step interactive trace from React UI -> REST Controller -> Service -> Repository/Engine.',
      'Jump straight to the verified file paths and line ranges listed for each layer.',
    ],
    implementationNotes: [
      'Feature catalog metadata: frontend/src/data/architecture-guide/featureCatalog.ts.',
      'Feature detail & trace UI: frontend/src/components/admin/architecture/FeatureDetailView.tsx and FeatureTraceFlow.tsx.',
    ],
    failureAndRecovery:
      'Every feature reference is validated at build/CI check time by validate-architecture-guide.mjs so stale file paths are caught immediately.',
    howToModify:
      'When shipping a new feature or moving a controller, update featureCatalog.ts and run npm run validate:guide.',
    migratedDocInsights: [
      {
        title: 'Conditional Execution & AST Authoring',
        detail:
          'Test cases are stored as a polymorphic TestNode AST supporting ACTION, CONDITIONAL (if/else), LOOP, RETRY, TRY_CATCH, WAIT, VARIABLE, LOOP_CONTROL, and CALL_COMPONENT nodes across frontend, backend, and execution-core.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-test-node', 'term-api-rest', 'term-orm-jpa-hibernate'],
  },
  flows: {
    sectionTabId: 'flows',
    title: 'Data Flows, Sequences & Execution Lifecycle',
    plainSummary:
      'This section shows how data actually moves through OpenAutomate over time: what happens step-by-step when you click Execute, how messages travel through RabbitMQ and WebSockets, and what states an execution passes through from QUEUED to PASSED or FAILED.',
    whyItExists:
      'Static component boxes do not show timing, order of operations, or state transitions. Sequence players and lifecycle state machines make runtime order crystal clear.',
    whenUsed:
      'When debugging why an execution got stuck in RUNNING, why live updates stopped arriving in the UI, or how transactions commit around messaging.',
    howItWorksSteps: [
      'Use Data Flows to trace end-to-end request paths (e.g. Run Test, Record Steps, Upload Artifacts).',
      'Use Sequence Diagrams with Play/Pause/Step controls to watch exact method-by-method handoffs.',
      'Use Messaging, Database Interactions, and Execution Lifecycle to inspect RabbitMQ events, transaction boundaries, and allowed state transitions.',
    ],
    implementationNotes: [
      'Catalogs: dataFlows.ts, sequenceDiagrams.ts, messagingCatalog.ts, databaseFlows.ts, executionLifecycle.ts.',
      'Explorers: DataFlowExplorer.tsx, SequenceDiagramExplorer.tsx, MessagingExplorer.tsx, ExecutionLifecycleExplorer.tsx.',
    ],
    failureAndRecovery:
      'State transitions are guarded so terminal states (PASSED, FAILED, CANCELLED) cannot revert to RUNNING, and OutboxRelayService retries durable RabbitMQ publications if the broker restarts.',
    howToModify:
      'Any new execution status or transition must be updated consistently in backend entities, execution-core, frontend types, and executionLifecycle.ts.',
    migratedDocInsights: [
      {
        title: 'Two-Phase Cancellation & Live Updates',
        detail:
          'Cancelling a running Grid execution marks cancellation requested in PostgreSQL and notifies the worker via heartbeat/poll response while fencing late progress updates.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-websocket-stomp', 'term-transactional-outbox', 'term-skip-locked-lease'],
  },
  engine: {
    sectionTabId: 'engine',
    title: 'Execution Engine (execution-core & Playwright)',
    plainSummary:
      'execution-core is the shared brain that turns a saved test case tree (TestNode AST) into real browser clicks, typing, loops, conditionals, and assertions using Playwright.',
    whyItExists:
      'By keeping browser automation logic in one shared Java module, tests behave identically whether you run them locally on the Control Plane or remotely on a Grid Worker.',
    whenUsed:
      'Whenever any test case or test suite is executed locally or on a Grid Worker.',
    howItWorksSteps: [
      'FlowExecutionEngine walks the TestNode tree recursively and delegates each node type to one of 9 specialized NodeExecutors.',
      'For ACTION nodes, StepExecutor resolves target elements using 8 LocatorStrategies (ID, CSS, XPATH, TEXT, ROLE, TEST_ID, PLACEHOLDER, LABEL), including Shadow DOM piercing.',
      'BrowserSessionContext manages the isolated Playwright Browser, BrowserContext, and Page, capturing screenshots and traces on demand.',
      'ExecutionControlFlowService evaluates conditional expressions, loop bounds, retry policies, and variable substitutions.',
    ],
    implementationNotes: [
      'FlowExecutionEngine: execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java.',
      'TestNode AST: execution-core/src/main/java/com/openautomate/model/flow/TestNode.java.',
      '72 browser/assertion/checkpoint actions: execution-core/src/main/java/com/openautomate/model/ActionType.java.',
    ],
    failureAndRecovery:
      'Action failures trigger configurable RetryPolicies and Try/Catch AST branches; ConsoleLogMasker strips sensitive tokens before logs or screenshots are persisted.',
    howToModify:
      'To add a new ActionType or LocatorStrategy, update execution-core enums/executors and mirror the type definition in the frontend editor and Chrome extension.',
    migratedDocInsights: [
      {
        title: '9 NodeExecutors & Conditional Execution',
        detail:
          'FlowExecutionEngine supports ACTION, CONDITIONAL, VARIABLE, WAIT, RETRY, TRY_CATCH, LOOP, LOOP_CONTROL, and CALL_COMPONENT with scoped execution variables.',
        evidenceStatus: 'VERIFIED',
      },
      {
        title: 'Loop Circuit Breakers (100 Default / 1,000 Hard Cap)',
        detail:
          'LoopNodeExecutor enforces DEFAULT_MAX_ITERATIONS = 100 and HARD_MAX_ITERATIONS = 1000 (validated at save time by TestCaseValidationService), aborting infinite loops with LOOP_LIMIT_EXCEEDED / MAX_ITERATIONS_EXCEEDED.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-test-node', 'term-flow-execution-engine', 'term-playwright-browser', 'term-locator-strategy'],
  },
  storage: {
    sectionTabId: 'storage',
    title: 'Database, Redis, RabbitMQ & Artifact Storage',
    plainSummary:
      'OpenAutomate uses four specialized storage layers instead of stuffing everything into one place: PostgreSQL for durable records and job queues, two separate Redis instances (one for disposable cache, one for persistent runtime state), RabbitMQ for background events, and filesystem/volume storage for screenshots and videos.',
    whyItExists:
      'A cache eviction must never delete live execution snapshots, and a dropped network packet must never lose an audit record. Separating storage by durability guarantee prevents data loss and lock contention.',
    whenUsed:
      'Every database query, worker job claim (SKIP LOCKED), live execution snapshot update, or screenshot artifact upload.',
    howItWorksSteps: [
      'Flyway V1 creates all 40 PostgreSQL tables mapped by Spring Data JPA / Hibernate entities.',
      'Grid dispatch queries execution_dispatch_queue using FOR UPDATE SKIP LOCKED under a canonical 7-tier lock ordering to prevent deadlocks.',
      'Redis Cache (port 6379, allkeys-lru) stores evictable read caches, while Redis State (port 6380, noeviction + AOF) stores execution snapshots, rate limits, and token revocations.',
      'transactional_outbox writes events atomically inside DB transactions; OutboxRelayService publishes them to 7 RabbitMQ exchanges.',
    ],
    implementationNotes: [
      'Initial schema: backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql.',
      'Locks & Concurrency tab: explains @Lock(PESSIMISTIC_WRITE), @Lock(PESSIMISTIC_READ), @Version Optimistic Locking, FOR UPDATE SKIP LOCKED, and @Transactional(REQUIRES_NEW).',
      'Redis dual-instance config: docker/docker-compose.yml (ports 6379 and 6380).',
      'Outbox relay: backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java.',
    ],
    failureAndRecovery:
      'Flyway migrations are strictly forward-only (V2+); rollback scripts do not undo schema changes. Failed RabbitMQ messages route to Dead Letter Queues (DLQs).',
    howToModify:
      'Never edit V1__init_openautomate_platform.sql after it has been applied—add a new V2__... migration and update the corresponding JPA entity and schemaCatalog.ts.',
    migratedDocInsights: [
      {
        title: 'Dual Redis Eviction Separation (6379 vs 6380)',
        detail:
          'Separating allkeys-lru (6379) from noeviction (6380) ensures cache pressure never evicts active execution checkpoints or JWT revocation entries.',
        evidenceStatus: 'VERIFIED',
      },
      {
        title: 'Canonical 7-Tier Lock Ordering',
        detail:
          'PostgreSQL transactions acquire row locks in a fixed hierarchy to prevent deadlocks between worker lease claims, execution updates, and cancellations.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-orm-jpa-hibernate', 'term-hikari-pool', 'term-flyway-v1', 'term-skip-locked-lease', 'term-redis-cache-vs-state', 'term-transactional-outbox', 'term-rabbitmq-exchange-dlq'],
  },
  security: {
    sectionTabId: 'security',
    title: 'Security, Authentication & Project Isolation',
    plainSummary:
      'OpenAutomate protects every request using three tailored authentication paths—HttpOnly JWT cookies with CSRF protection for browser users, oat_ API tokens for CI/automation scripts, and owk_ bootstrap tokens for Grid Workers—combined with strict project-level isolation and RBAC.',
    whyItExists:
      'A test automation platform holds sensitive application URLs, credentials, and execution artifacts. One project must never see another project’s data, and a worker must never impersonate an admin.',
    whenUsed:
      'On every HTTP request, WebSocket STOMP handshake, Nginx admin console proxy check, and log/artifact write.',
    howItWorksSteps: [
      'Nginx terminates TLS and uses auth_request to gate admin consoles (Grafana, RabbitMQ, Portainer) behind ROLE_DEV_ADMIN.',
      'Spring Security routes requests through JWT cookie authentication (with X-XSRF-TOKEN CSRF check), ApiTokenAuthenticationFilter (Bearer oat_...), or GridBootstrapAuthenticationFilter (Bearer owk_...).',
      'ProjectSecurityService verifies project membership before any test case, object repository, or execution is read or modified.',
      'ConsoleLogMasker redacts Bearer tokens, oat_, owk_, and sensitive fields before logs are written.',
    ],
    implementationNotes: [
      'Security filter chain: backend/src/main/java/com/openautomate/config/SecurityConfig.java.',
      'WebSocket STOMP security: backend/src/main/java/com/openautomate/service/websocket/StompSecurityChannelInterceptor.java.',
      'Log redaction: execution-core/src/main/java/com/openautomate/service/execution/ConsoleLogMasker.java.',
    ],
    failureAndRecovery:
      'Stale or revoked tokens are rejected via Redis State revocation checks; stale worker updates fail with StaleWorkerFencedException.',
    howToModify:
      'Any new controller endpoint must explicitly declare authorization rules in SecurityConfig / @PreAuthorize and enforce project scoping via ProjectSecurityService.',
    migratedDocInsights: [
      {
        title: 'Prefix-Scoped Token Families (oat_p_ / oat_s_ vs owk_)',
        detail:
          'ApiTokenService issues oat_p_ (Personal Access Token) and oat_s_ (Service Account) Bearer tokens for headless CI/API callers, while owk_ tokens only authenticate Grid Worker registration on /api/v1/grid/**.',
        evidenceStatus: 'VERIFIED',
      },
      {
        title: 'Durable Account Lockout & Bootstrap Recovery',
        detail:
          'SecurityAuditService locks accounts for 15 minutes after 5 failed attempts (MAX_FAILED_ATTEMPTS = 5), persisted via DurableAccountLockoutService using @Transactional(REQUIRES_NEW) so counters survive failed-login exceptions.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-jwt-auth', 'term-csrf-protection', 'term-oat-token', 'term-owk-token', 'term-dev-admin', 'term-console-log-masker'],
  },
  config: {
    sectionTabId: 'config',
    title: 'Configuration Explorer & Environment Precedence',
    plainSummary:
      'OpenAutomate reads settings from layered sources—default property files, environment-specific profiles (dev/prod), environment variables, and Docker Compose overrides. This explorer shows where every key lives, which service reads it, and which value wins.',
    whyItExists:
      'Misconfigured URLs, pool sizes, or feature flags (like openautomate.messaging.enabled) are a leading cause of environment-only bugs.',
    whenUsed:
      'When tuning timeouts, enabling RabbitMQ messaging, configuring Redis/PostgreSQL connections, or deploying to a new environment.',
    howItWorksSteps: [
      'Search the 43 cataloged configuration entries across backend, worker, frontend, extension, infrastructure, and observability.',
      'Compare dev vs. prod values and inspect dependency edges in the full-width dependency graph.',
      'Follow the Resolution Walkthrough to see exact Spring Boot and Vite precedence order.',
    ],
    implementationNotes: [
      'Backend config: backend/src/main/resources/application.properties and application-prod.properties.',
      'Worker config: worker/src/main/resources/application.properties.',
      'Config catalog: frontend/src/data/architecture-guide/configuration/configurationCatalog.ts.',
    ],
    failureAndRecovery:
      'Missing required secrets or mismatched Redis/PostgreSQL ports fail fast at Spring Boot startup; check the Environment Comparison tab to spot missing prod overrides.',
    howToModify:
      'Add new properties to application.properties with sensible defaults, document prod overrides, and register them in configurationCatalog.ts.',
    migratedDocInsights: [
      {
        title: 'Secret vs. Non-Secret Configuration',
        detail:
          '6 of the 43 cataloged entries are secrets injected via environment variables rather than committed in plain property files.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-hikari-pool', 'term-redis-cache-vs-state', 'term-transactional-outbox'],
  },
  observability: {
    sectionTabId: 'observability',
    title: 'Monitoring, Metrics, Tracing & Logs',
    plainSummary:
      'When something slows down or fails in production, OpenAutomate gives engineers three linked signals: Metrics (Prometheus numbers & 14 Grafana dashboards), Distributed Traces (Tempo + W3C traceparent across services), and Structured Logs (Loki via Grafana Alloy).',
    whyItExists:
      'Without correlated trace IDs and low-cardinality logs, debugging an execution that hopped from React -> Nginx -> Control Plane -> PostgreSQL -> Grid Worker is guesswork.',
    whenUsed:
      'When investigating slow API responses, high queue depth, worker disconnects, or firing Prometheus alerts.',
    howItWorksSteps: [
      'Control Plane exposes /actuator/prometheus for Prometheus scraping and emits OTLP traces/logs to Grafana Alloy.',
      'Grid Workers push OTLP telemetry (traces, metrics, logs) to Grafana Alloy, which remote-writes metrics to Prometheus, tail-samples traces to Tempo, and ships logs to Loki.',
      'Grafana visualizes 14 dashboards with 244 panels, while 20 Prometheus alert rules monitor SLOs and failure states.',
    ],
    implementationNotes: [
      'Telemetry collector config: docker/docker-compose.yml (openautomate-alloy, ports 4317/4318).',
      'Dashboards & alert rules: docker/observability/ and deployment/observability/.',
    ],
    failureAndRecovery:
      'Loki indexes only bounded low-cardinality labels (service_name, environment, severity) while keeping execution_id and trace_id in JSON payloads to avoid log stream explosions.',
    howToModify:
      'When adding a new metric or log field, follow low-cardinality labeling rules and update observabilityCatalog.ts.',
    migratedDocInsights: [
      {
        title: 'W3C traceparent Propagation',
        detail:
          'Worker MDC and Control Plane HTTP/STOMP boundaries propagate W3C traceparent headers so a single execution trace links Control Plane and Worker spans in Tempo.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-opentelemetry', 'term-grafana-alloy', 'term-prometheus-grafana', 'term-loki-low-cardinality'],
  },
  deployment: {
    sectionTabId: 'deployment',
    title: 'Deployment Topology, Containers & CI/CD',
    plainSummary:
      'This section explains how OpenAutomate runs as a coordinated set of Docker containers—Nginx, frontend, backend Control Plane, Grid Workers, PostgreSQL, two Redis instances, RabbitMQ, and the observability stack—and how Jenkins builds and deploys them.',
    whyItExists:
      'Understanding which containers share which Docker networks, which volumes hold persistent data, and how deployments roll out prevents accidental data loss or broken network routes.',
    whenUsed:
      'When modifying docker-compose.yml, debugging container-to-container DNS/ports, or updating Jenkinsfile.',
    howItWorksSteps: [
      'Inspect the full-width Deployment Topology graph across Canonical Services, Docker Networks (internal vs. external), and Persistent Volumes.',
      'Use the Deployment Flow Player to step through build, deploy, and rollback sequences.',
      'Review Environment comparisons and Host Prerequisites (ports, memory, Docker engine).',
    ],
    implementationNotes: [
      'Canonical stack: docker/docker-compose.yml (19 services, 9 networks, 10 named volumes, AlmaLinux 10 SELinux :z/:Z volume labels).',
      'CI/CD pipelines: Jenkinsfile (build/test) and Jenkinsfile.deploy (modular linux/amd64 image streaming & /data/open-automate deployment).',
    ],
    failureAndRecovery:
      'Note that orchestrate_deploy.sh rollback steps do not automatically reverse Flyway V1+ database migrations—schema changes must remain backward-compatible.',
    howToModify:
      'Prefer updating docker/docker-compose.yml (canonical manifest) rather than deprecated legacy manifests, and verify healthchecks and network memberships.',
    migratedDocInsights: [
      {
        title: 'Canonical vs. Legacy Compose Manifests',
        detail:
          'docker/docker-compose.yml is the canonical 19-service stack; 3 active secondary manifests and 3 deprecated legacy manifests are explicitly distinguished in deploymentCatalog.ts.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-nginx-reverse-proxy', 'term-cicd-pipeline', 'term-flyway-v1'],
  },
  troubleshooting: {
    sectionTabId: 'troubleshooting',
    title: 'Interactive Troubleshooting Decision Trees',
    plainSummary:
      'Instead of guessing what went wrong during an incident, these interactive decision trees walk you step-by-step from a symptom (like "Execution stuck in QUEUED" or "WebSocket disconnected") to the exact root cause, SQL/log check, and fix.',
    whyItExists:
      'In a distributed system with PostgreSQL, Redis, RabbitMQ, Nginx, and Playwright workers, one symptom can have 4 different causes. Guided trees eliminate trial-and-error debugging.',
    whenUsed:
      'During live incident triage, local setup issues, or QA failures.',
    howItWorksSteps: [
      'Pick one of the 10 diagnostic scenarios matching your symptom.',
      'Step through the full-width decision tree by answering yes/no diagnostic checks.',
      'Inspect the evidence panel below the tree for exact log patterns, health endpoints, and cross-stage links.',
    ],
    implementationNotes: [
      'Scenario catalog: frontend/src/data/architecture-guide/troubleshooting/diagnosticScenariosCatalog.ts.',
      'Tree renderer: frontend/src/components/admin/architecture/troubleshooting/DiagnosticTreeGraph.tsx.',
    ],
    failureAndRecovery:
      'Every tree provides a Textual Equivalent mode for keyboard-only or screen-reader triage.',
    howToModify:
      'Add new scenarios or branches in diagnosticScenariosCatalog.ts and verify all cross-stage references with npm run validate:guide.',
    migratedDocInsights: [
      {
        title: 'Cross-Stage Incident Linking',
        detail:
          'Each terminal diagnosis links directly to the relevant Database tables, Security rules, Configuration keys, Metrics, and Glossary terms.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-skip-locked-lease', 'term-websocket-stomp', 'term-redis-cache-vs-state'],
  },
  decisions: {
    sectionTabId: 'decisions',
    title: 'Architecture Decision Records (ADRs) & Glossary',
    plainSummary:
      'Every major design choice in OpenAutomate—such as why PostgreSQL is the system of record, why Redis is split into two ports, and why Grid Workers poll outbound over HTTPS—is recorded here alongside a shared Glossary of technical terms.',
    whyItExists:
      'Without written decisions, future developers often re-introduce problems that were already solved (like replacing outbound worker polling with inbound webhooks and breaking firewall isolation).',
    whenUsed:
      'Before proposing a major architectural change or whenever you encounter an unfamiliar OpenAutomate term.',
    howItWorksSteps: [
      'Browse or search all 43 Architecture Decision Records (ADRs) by domain or implementation status.',
      'Check the Reconciliation view to see which decisions are fully verified in live code vs. partially implemented or superseded.',
      'Use the Glossary Explorer (or click any cyan term badge anywhere in the guide) to read plain-language definitions and OpenAutomate implementation details.',
    ],
    implementationNotes: [
      'ADR catalog: frontend/src/data/architecture-guide/decisions-extensions/adrCatalog.ts (43 ADRs).',
      'Glossary catalog: frontend/src/data/architecture-guide/decisions-extensions/glossaryCatalog.ts.',
    ],
    failureAndRecovery:
      'Decisions are reconciled against live code so superseded or partially implemented ADRs are clearly marked rather than presented as current fact.',
    howToModify:
      'Add new ADRs to adrCatalog.ts and new terms to glossaryCatalog.ts; GlossaryTerm badges throughout the guide automatically pick up new definitions.',
    migratedDocInsights: [
      {
        title: 'Self-Contained ADR Rationale',
        detail:
          'All 43 ADRs embed their decision summary, rationale, consequences, verification status, and live-code references directly in the guide so developers never need to hunt through external Markdown files.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-dev-admin', 'term-claim-generation', 'term-transactional-outbox', 'term-redis-cache-vs-state'],
  },
  extensions: {
    sectionTabId: 'extensions',
    title: 'Developer Extension Guide & Playbooks',
    plainSummary:
      'Ready to add a new API endpoint, a new browser ActionType, a new configuration key, or a new Grafana dashboard? This section gives you step-by-step recipes, impact maps, and pre-merge checklists.',
    whyItExists:
      'Changes in OpenAutomate often span multiple modules (for example, adding a TestNode type touches execution-core, backend, frontend, and validation). Playbooks prevent missed files.',
    whenUsed:
      'Whenever you are implementing a new feature or modifying a cross-cutting boundary.',
    howItWorksSteps: [
      'Select one of the 10 Extension Playbooks matching your task.',
      'Follow the numbered steps and target file paths in order.',
      'Inspect the full-width Extension Impact Graph in the Checklists tab to see which downstream modules are affected.',
    ],
    implementationNotes: [
      'Playbooks & impact edges: frontend/src/data/architecture-guide/decisions-extensions/extensionPlaybooksCatalog.ts.',
      'Impact graph: frontend/src/components/admin/architecture/decisions-extensions/ExtensionImpactGraph.tsx.',
    ],
    failureAndRecovery:
      'Always run backend tests, frontend Vitest, and npm run validate:guide after following a playbook to catch cross-module drift early.',
    howToModify:
      'Update extensionPlaybooksCatalog.ts whenever module boundaries or required checklists evolve.',
    migratedDocInsights: [
      {
        title: 'Cross-Module Impact Awareness',
        detail:
          '10 playbooks and 8 impact edges document exact touchpoints across backend, execution-core, worker, frontend, and observability.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-test-node', 'term-action-type', 'term-flyway-v1', 'term-cicd-pipeline'],
  },
  apis: {
    sectionTabId: 'apis',
    title: 'API, WebSocket, RabbitMQ & External Integrations',
    plainSummary:
      'This explorer catalogs every way software talks to OpenAutomate: 37 REST controllers (241 method/path pairs) for the web UI and headless callers, 14 outbound Grid Worker endpoints, 6 WebSocket/STOMP live channels, RabbitMQ exchanges/queues, and external integrations.',
    whyItExists:
      'New developers need one authoritative map of every endpoint, auth requirement, and real-time channel without grepping dozens of Java controllers.',
    whenUsed:
      'When calling an endpoint from the frontend, debugging STOMP subscriptions, or adding a new integration.',
    howItWorksSteps: [
      'Start in Overview to see the full-width API & Messaging communication topology.',
      'Drill into REST APIs (37 controllers) or Grid Worker APIs (with the animated outbound polling lifecycle player).',
      'Explore WebSocket/STOMP live channels, RabbitMQ exchanges/queues, and external integrations with exact auth and source references.',
    ],
    implementationNotes: [
      'API catalogs: frontend/src/data/architecture-guide/apis/.',
      'Interactive explorers: ApiExplorerSection.tsx, ApiArchitectureGraph.tsx, WorkerApiExplorer.tsx, RealtimeExplorer.tsx, RabbitMqExplorer.tsx.',
    ],
    failureAndRecovery:
      'RabbitMQ includes Dead Letter Queues and a messaging feature flag (openautomate.messaging.enabled); WebSocket STOMP frames are validated by StompSecurityChannelInterceptor.',
    howToModify:
      'When adding or changing a controller endpoint or STOMP topic, update the matching Stage 13 catalog and run npm run validate:guide.',
    migratedDocInsights: [
      {
        title: 'Explicitly Absent Integrations',
        detail:
          '3 commonly assumed integrations are explicitly documented as absent in the current codebase so developers do not waste time looking for non-existent webhooks or brokers.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-api-rest', 'term-websocket-stomp', 'term-worker-polling', 'term-rabbitmq-exchange-dlq'],
  },
  testing: {
    sectionTabId: 'testing',
    title: 'Testing & Quality Engineering Explorer',
    plainSummary:
      'Learn how OpenAutomate verifies itself across 6 testing surfaces—backend JUnit/Spring tests, execution-core tests, worker tests, frontend Vitest suites, Chrome extension tests, and CI quality gates—so you can run the right tests before every commit.',
    whyItExists:
      'Understanding where unit vs. integration tests live, what Testcontainers or mocks they use, and which CI quality gates are enforced vs. advisory helps engineers ship safely.',
    whenUsed:
      'Before opening a PR, when adding regression tests, or when diagnosing a failing Jenkins build.',
    howItWorksSteps: [
      'Inspect the full-width Testing Architecture graph to see how test suites map to code modules and environments.',
      'Browse the 24 test suites, 9 test infrastructure setups, 11 CI pipeline stages, and 12 testing playbooks.',
      'Review CI quality gap findings to understand current coverage boundaries honestly.',
    ],
    implementationNotes: [
      'Testing catalogs: frontend/src/data/architecture-guide/testing/.',
      'Frontend test runner: Vitest (frontend/package.json); Backend: Maven Surefire/Failsafe.',
    ],
    failureAndRecovery:
      'Full frontend Vitest runs use --testTimeout=15000 for clean completion across heavy React/Flow test suites.',
    howToModify:
      'Follow Testing Playbooks to add tests alongside code changes and keep Stage 14 traceability catalogs accurate.',
    migratedDocInsights: [
      {
        title: 'Honest CI Quality Gate Inventory',
        detail:
          '11 CI stages and 8 gap findings distinguish automated checks that block builds from manual or unconfigured checks.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-cicd-pipeline', 'term-react-hooks-context', 'term-playwright-browser'],
  },
  performance: {
    sectionTabId: 'performance',
    title: 'Performance, Load Testing & Scalability Explorer',
    plainSummary:
      'This section explains where OpenAutomate can hit bottlenecks under heavy load—PostgreSQL connection pools, SKIP LOCKED worker dispatch, Redis snapshots, Playwright browser memory, and STOMP fan-out—alongside the k6 load-test scripts and Grafana/Prometheus alerts used to measure them.',
    whyItExists:
      'Browser automation is memory- and I/O-intensive. Knowing configured limits, unmeasured capacity unknowns, and safe load-testing rules prevents accidental production saturation.',
    whenUsed:
      'When sizing worker replicas, tuning HikariCP/Redis/RabbitMQ, or investigating latency spikes.',
    howItWorksSteps: [
      'Inspect the full-width Performance Architecture graph to trace request, dispatch, and telemetry paths.',
      'Review the 4 k6 load-test scenarios (and their safety disclosures—no retained benchmark runs exist in load-tests/results/).',
      'Use Scalability Dimensions, Failure Scenarios, and Playbooks to diagnose high latency (p95/p99) or saturation.',
    ],
    implementationNotes: [
      'k6 scenarios: load-tests/scenario-a-api-load.js, scenario-b-dispatch-burst.js, scenario-c-suite-endurance.js, scenario-d-stomp-fanout.js.',
      'Performance catalogs: frontend/src/data/architecture-guide/performance/.',
    ],
    failureAndRecovery:
      'Capacity unknowns are explicitly labeled as unmeasured rather than guessed; production asset audits ensure no internal bridge IPs leak into frontend bundles.',
    howToModify:
      'Any new performance metric, alert rule, or k6 scenario should be registered in performance/ catalogs and validated via validate:guide and audit-production-assets.mjs.',
    migratedDocInsights: [
      {
        title: 'Explicit Capacity Unknowns & Safety Disclosures',
        detail:
          'Unbenchmarked limits (e.g., max concurrent Playwright browsers per worker host and HikariCP prod pool override) are transparently flagged rather than fabricated.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-load-testing-percentiles', 'term-hikari-pool', 'term-skip-locked-lease', 'term-prometheus-grafana'],
  },
  frontend: {
    sectionTabId: 'frontend',
    title: 'Frontend Architecture & Engineering Explorer',
    plainSummary:
      'Explains how the OpenAutomate React 18 + TypeScript + Vite Single-Page Application (SPA) boots, authenticates with HTTP-only session cookies and CSRF tokens, manages state without Redux/Zustand, streams live execution updates over STOMP/SSE/polling, and ships via Jenkins and Nginx.',
    whyItExists:
      'Engineers need a single source of truth for adding routes, API methods, validated forms, realtime listeners, and tests safely without reverse-engineering hundreds of component files.',
    whenUsed:
      'Whenever you build or modify a page, workspace tab, API call, modal, design-system primitive, realtime hook, or frontend test.',
    howItWorksSteps: [
      'index.html mounts main.tsx -> App.tsx (BrowserRouter + AuthProvider), priming CSRF and restoring /api/v1/auth/me.',
      'ProtectedRoute, AdminRoute, and DevAdminRoute guard UI routes (UX-only; Spring Security and Nginx enforce real security).',
      'src/api/client.ts (authFetch + handleResponse) centralizes credentials: "include" and X-XSRF-TOKEN headers.',
      'useExecutionStream pairs manual STOMP over /ws/executions with 800ms polling, a 10s watchdog, and 500-item buffer caps.',
    ],
    implementationNotes: [
      'App entry & routes: frontend/src/App.tsx (25 JSX <Route> elements -> 20 concrete paths + * catch-all, 18 page files).',
      'Separate Chrome MV3 extension: extension/ (communicates via window.postMessage); AccessLens: NOT FOUND IN CURRENT REPOSITORY.',
    ],
    failureAndRecovery:
      'Known limitations (F16A-01..12) such as no global 401 interceptor, 4 admin modules bypassing handleResponse, and no root ErrorBoundary are explicitly documented.',
    howToModify:
      'Follow the 16 verified Developer Workflows inside the Frontend Architecture Explorer and run tsc --noEmit, validate:guide, npm test, and npm run build.',
    migratedDocInsights: [
      {
        title: 'Strict Separation of Web SPA, Trace Viewer, and Chrome Extension',
        detail:
          'frontend/ is the primary React SPA; frontend/public/trace-viewer/ is a static vendored Playwright asset; extension/ is an independent Vite + MV3 build.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-react-hooks-context', 'term-websocket-stomp', 'term-api-rest'],
  },
  'local-agent': {
    sectionTabId: 'local-agent',
    title: 'Local Agent, Desktop GUI & Zero-TCP Local IPC',
    plainSummary:
      'Local Agent V1 lets users run Playwright browser tests on their own workstation ("My Local PC") using a bundled Java 21 Spring Boot daemon managed by an Electron + React Desktop GUI or the CLI over owner-only local IPC.',
    whyItExists:
      'Tests against localhost, internal corporate apps, or VPN-gated environments cannot be reached by shared server Grid containers. Running a user-owned Personal Agent locally solves private-network execution without opening inbound ports.',
    whenUsed:
      'Whenever a user downloads and installs the desktop app, pairs their computer with a one-time oap_... token, manages Playwright browsers, or runs a Test Case or Test Suite targeting My Local PC.',
    howItWorksSteps: [
      'The Electron main process (local-agent-gui/electron/main.ts) communicates with the bundled Java 21 daemon over Unix domain sockets (0600, macOS/Linux) or Win32 Named Pipes (SDDL O:BAG:DUD:(A;;FA;;;OW), Windows) authenticated by a per-session 256-bit ipc.token.',
      'The daemon redeems a single-use pairing token via outbound HTTPS POST /api/v1/local-agents/register and stores the long-lived oat_pa_... credential in macOS Keychain, Windows Credential Manager, or Linux Secret Service.',
      'For PERSONAL_AGENT runs, the Control Plane enqueues scoped assignments in execution_dispatch_queue; the daemon polls via outbound HTTPS with zero direct PostgreSQL, Redis, or RabbitMQ access.',
      'Closing the Electron window leaves an active daemon running; both the GUI and CLI attach to the same daemon guarded by AgentInstanceLock on <stateDir>/agent.lock.',
    ],
    implementationNotes: [
      'Backend Control Plane: LocalAgentController, LocalAgentRuntimeController, LocalAgentDownloadController, LocalAgentAuthService, PersonalAgentLifecycleService.',
      'Database: Flyway V4__personal_agent_support.sql and V5__personal_agent_concurrent_indexes.sql (Control Plane only).',
      'Local Agent daemon: local-agent/src/main/java/com/openautomate/localagent/ (LocalIpcServer, WindowsNamedPipeIpcTransport, AgentInstanceLock).',
      'Desktop GUI: local-agent-gui/ (contextIsolation: true, nodeIntegration: false, sandbox: true, contextBridge window.openAutomateDesktop).',
    ],
    failureAndRecovery:
      'If the Local Agent disconnects mid-execution, claimGeneration fencing and 120-second lease recovery in PersonalAgentRecoveryService transition abandoned assignments safely; duplicate daemon launches fail via FileChannel.tryLock().',
    howToModify:
      'Keep Control Plane APIs in backend/, daemon/IPC in local-agent/, desktop shell in local-agent-gui/, and web download/management UI in frontend/ without bypassing zero-TCP or Revision 2.6 boundaries.',
    migratedDocInsights: [
      {
        title: 'GUI and CLI Share One Java Daemon',
        detail:
          'The Electron GUI and CLI commands (standby, pair, status, doctor, unpair) are two interfaces to the exact same Java 21 daemon process and <stateDir>/agent.lock.',
        evidenceStatus: 'VERIFIED',
      },
      {
        title: 'Unsigned Website Distribution Integrity',
        detail:
          'Initial website installers (.dmg, .msi, .deb) are distributed unsigned per Phase R5; SHA-256 checksums verify download integrity, not publisher identity.',
        evidenceStatus: 'VERIFIED',
      },
    ],
    keyTermIds: ['term-control-vs-execution-plane', 'term-api-rest'],
  },
};
