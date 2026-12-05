import type { LoadTestScriptEntry } from './performanceTypes';

const COMMIT_SHA = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

/**
 * Complete inventory of all performance, load, endurance, and preflight scripts in load-tests/.
 * All scripts are unwired from Jenkins and have zero retained execution results.
 */
export const LOAD_TEST_SCRIPTS: readonly LoadTestScriptEntry[] = [
  {
    id: 'perf-scenario-a',
    name: 'Scenario A — Control Plane API Load & Latency',
    filePath: 'load-tests/scenario-a-api-load.js',
    scriptType: 'k6-api-load',
    executionTool: 'k6',
    purpose:
      'Measures sustained HTTP throughput and p95/p99 latency across public health endpoints and authenticated project/worker read APIs.',
    targetEndpoints: [
      'GET /healthz',
      'GET /actuator/health',
      'GET /api/v1/projects',
      'GET /api/v1/admin/workers',
    ],
    profileSummary:
      'Stages: 2m→25 VUs, 3m→100 VUs, 10m@100 VUs, 1m→0 (16m total, 0.5s pacing sleep).',
    thresholds: [
      {
        metric: 'http_req_failed',
        condition: 'rate<0.001',
        description: 'Configured target: < 0.1% HTTP error rate (not yet benchmarked).',
      },
      {
        metric: 'http_req_duration',
        condition: 'p(95)<150, p(99)<400',
        description: 'Configured target: p95 < 150ms, p99 < 400ms (not yet benchmarked).',
      },
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
      'OPENAUTOMATE_INSECURE_TLS',
    ],
    authenticationMethod: 'CSRF token + /api/v1/auth/login JSESSIONID/XSRF-TOKEN cookies (auth.js)',
    safetyWarnings: [
      'F15A-01: common/config.js defaults OPENAUTOMATE_BASE_URL to an external deployment host (<EXTERNAL_DEFAULT_HOST>) if unset.',
      'F15A-02: OPENAUTOMATE_API_TOKEN fallback in auth.js does not send Bearer headers.',
    ],
    wiredInJenkins: false,
    executionStatus: 'script-exists-not-executed',
    retainedResultArtifacts: [],
    findingIds: ['F15A-01', 'F15A-02', 'F15A-03'],
    crossStageLinks: {
      stage9Ids: ['obs-comp-control-plane'],
      stage14Ids: ['F14A-04'],
    },
    sourceRefs: [
      {
        path: 'load-tests/scenario-a-api-load.js',
        symbol: 'options & default()',
        lineRange: { start: 1, end: 74 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
      {
        path: 'load-tests/common/config.js',
        symbol: 'CONFIG',
        lineRange: { start: 1, end: 14 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
  {
    id: 'perf-scenario-b',
    name: 'Scenario B — Grid Dispatch Burst',
    filePath: 'load-tests/scenario-b-dispatch-burst.js',
    scriptType: 'k6-dispatch-burst',
    executionTool: 'k6',
    purpose:
      'Bursts 50 asynchronous Chromium test-case execution dispatches across 10 VUs and polls up to 30s for terminal state.',
    targetEndpoints: [
      'POST /api/v1/projects/{projectId}/test-cases/{testCaseId}/executions?sync=false',
      'GET /api/v1/projects/{projectId}/executions/{executionId}',
    ],
    profileSummary:
      'shared-iterations: 10 VUs, 50 total iterations, maxDuration: 5m, polls every 2s up to 15 attempts (30s).',
    thresholds: [
      {
        metric: 'http_req_failed',
        condition: 'rate<0.02',
        description: 'Configured target: < 2% dispatch/poll errors (not yet benchmarked).',
      },
      {
        metric: 'http_req_duration',
        condition: 'p(95)<500',
        description: 'Configured target: p95 < 500ms (not yet benchmarked).',
      },
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
      'OPENAUTOMATE_PROJECT_ID',
      'OPENAUTOMATE_TEST_CASE_ID',
    ],
    authenticationMethod: 'CSRF token + /api/v1/auth/login JSESSIONID/XSRF-TOKEN cookies (auth.js)',
    safetyWarnings: [
      'F15A-01: Uses hardcoded external baseUrl & UUID defaults unless overridden.',
      'F15A-04: Does not cancel queued/running executions if polling times out at 30s.',
    ],
    wiredInJenkins: false,
    executionStatus: 'script-exists-not-executed',
    retainedResultArtifacts: [],
    findingIds: ['F15A-01', 'F15A-02', 'F15A-03', 'F15A-04'],
    crossStageLinks: {
      stage6Ids: ['qry-skip-locked-claim'],
      stage12Ids: ['diag-exec-stuck-queued'],
      stage14Ids: ['F14A-04'],
    },
    sourceRefs: [
      {
        path: 'load-tests/scenario-b-dispatch-burst.js',
        symbol: 'dispatch_burst scenario',
        lineRange: { start: 1, end: 91 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'perf-scenario-c',
    name: 'Scenario C — Suite Endurance Soak',
    filePath: 'load-tests/scenario-c-suite-endurance.js',
    scriptType: 'k6-suite-endurance',
    executionTool: 'k6',
    purpose:
      'Sustained 10-minute suite execution soak with 2 VUs triggering parallelWorkers=2 against the worker fleet.',
    targetEndpoints: ['POST /api/v1/projects/{projectId}/suites/{suiteId}/execute'],
    profileSummary:
      'constant-vus: 2 VUs for 10m, 15s sleep between triggers (~80 suite executions if unblocked).',
    thresholds: [
      {
        metric: 'http_req_failed',
        condition: 'rate<0.05',
        description: 'Configured target: < 5% HTTP failure rate (not yet benchmarked).',
      },
      {
        metric: 'http_req_duration',
        condition: 'p(95)<1000',
        description: 'Configured target: p95 < 1000ms (not yet benchmarked).',
      },
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
      'OPENAUTOMATE_PROJECT_ID',
      'OPENAUTOMATE_SUITE_ID',
    ],
    authenticationMethod: 'CSRF token + /api/v1/auth/login JSESSIONID/XSRF-TOKEN cookies (auth.js)',
    safetyWarnings: [
      'F15A-01: Uses hardcoded external baseUrl & suiteId defaults unless overridden.',
      'F15A-04: Triggers suites every 15s with no completion polling or teardown cleanup; can accumulate artifacts.',
    ],
    wiredInJenkins: false,
    executionStatus: 'script-exists-not-executed',
    retainedResultArtifacts: [],
    findingIds: ['F15A-01', 'F15A-02', 'F15A-03', 'F15A-04'],
    crossStageLinks: {
      stage8Ids: ['cfg-exec-max-global-workers'],
      stage10Ids: ['manifest-canonical'],
      stage14Ids: ['F14A-04'],
    },
    sourceRefs: [
      {
        path: 'load-tests/scenario-c-suite-endurance.js',
        symbol: 'suite_endurance scenario',
        lineRange: { start: 1, end: 54 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'perf-scenario-d',
    name: 'Scenario D — STOMP WebSocket Fanout',
    filePath: 'load-tests/scenario-d-stomp-fanout.js',
    scriptType: 'k6-stomp-fanout',
    executionTool: 'k6',
    purpose:
      'Connects up to 50 concurrent WebSocket STOMP clients to /ws/executions/websocket and measures delivery latency on /topic/executions/{executionId}.',
    targetEndpoints: [
      'WS /ws/executions/websocket',
      'STOMP /topic/executions/{executionId}',
    ],
    profileSummary:
      'Stages: 1m→10, 2m→50, 5m@50, 1m→0 (9m total); holds WS open 30s per iteration with DISCONNECT receipt.',
    thresholds: [
      {
        metric: 'ws_connecting',
        condition: 'p(95)<1000',
        description: 'Configured target: WS handshake p95 < 1000ms (not yet benchmarked).',
      },
      {
        metric: 'ws_stomp_delivery_latency',
        condition: 'p(95)<250',
        description: 'Configured target: STOMP delivery latency p95 < 250ms (not yet benchmarked).',
      },
      {
        metric: 'stomp_errors_received',
        condition: 'count<5',
        description: 'Configured target: < 5 STOMP error frames (not yet benchmarked).',
      },
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
      'OPENAUTOMATE_EXECUTION_ID',
    ],
    authenticationMethod: 'CSRF token + /api/v1/auth/login JSESSIONID/XSRF-TOKEN cookies (auth.js)',
    safetyWarnings: [
      'F15A-01: Defaults OPENAUTOMATE_EXECUTION_ID to canary-execution-id and baseUrl to external host.',
    ],
    wiredInJenkins: false,
    executionStatus: 'script-exists-not-executed',
    retainedResultArtifacts: [],
    findingIds: ['F15A-01', 'F15A-02', 'F15A-03'],
    crossStageLinks: {
      stage6Ids: ['redis-state'],
      stage13Ids: ['rt-stomp-execution'],
      stage14Ids: ['F14A-04'],
    },
    sourceRefs: [
      {
        path: 'load-tests/scenario-d-stomp-fanout.js',
        symbol: 'StompWebSocketFanout',
        lineRange: { start: 1, end: 149 },
        commitSha: COMMIT_SHA,
        referenceType: 'test',
      },
    ],
  },
  {
    id: 'perf-preflight',
    name: 'Phase 11K macOS Preflight Validation Gate',
    filePath: 'load-tests/preflight.sh',
    scriptType: 'shell-preflight',
    executionTool: 'bash',
    purpose:
      'Verifies DNS, TCP 443, strict HTTPS /healthz, /actuator/health, and DevAdmin CSRF+login before running k6 scenarios.',
    targetEndpoints: [
      'GET /healthz',
      'GET /actuator/health',
      'GET /api/v1/auth/csrf',
      'POST /api/v1/auth/login',
    ],
    profileSummary: 'Single sequential 5-step preflight check (not a load test).',
    thresholds: [
      {
        metric: 'http_status',
        condition: '== 200',
        description: 'All 5 preflight gates must return HTTP 200.',
      },
    ],
    requiredEnvVars: [
      'OPENAUTOMATE_BASE_URL',
      'OPENAUTOMATE_DEVADMIN_EMAIL',
      'OPENAUTOMATE_DEVADMIN_PASSWORD',
      'SSL_CERT_FILE (optional)',
    ],
    authenticationMethod: 'Interactive or env DevAdmin password via 0600 temp file',
    safetyWarnings: [
      'F15A-01: Defaults HOST to an external deployment host (<EXTERNAL_DEFAULT_HOST>).',
      'F15A-06: Uses macOS-only dscacheutil before dig fallback.',
    ],
    wiredInJenkins: false,
    executionStatus: 'script-exists-not-executed',
    retainedResultArtifacts: [],
    findingIds: ['F15A-01', 'F15A-03', 'F15A-06'],
    crossStageLinks: {
      stage9Ids: ['obs-comp-control-plane'],
    },
    sourceRefs: [
      {
        path: 'load-tests/preflight.sh',
        symbol: '5-step preflight gate',
        lineRange: { start: 1, end: 124 },
        commitSha: COMMIT_SHA,
        referenceType: 'config',
      },
    ],
  },
];
