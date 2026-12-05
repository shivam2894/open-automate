import type { SourceReference } from '../types';
import type { DiagnosticScenario } from './troubleshootingTypes';

const BASELINE = 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075';

const sref = (
  path: string,
  symbol: string,
  start: number,
  end: number,
  kind: 'service' | 'controller' | 'security' | 'config' = 'service'
): SourceReference => ({
  path,
  symbol,
  lineRange: { start, end },
  commitSha: BASELINE,
  referenceType: kind === 'security' ? 'service' : kind,
});

export const DIAGNOSTIC_SCENARIOS: readonly DiagnosticScenario[] = [
  // =========================================================================
  // 1. diag-exec-stuck-queued
  // =========================================================================
  {
    id: 'diag-exec-stuck-queued',
    title: '1. Grid Execution Remains Stuck in QUEUED',
    shortDescription:
      'Isolate why a Grid test execution remains in QUEUED state instead of being claimed and started by a Worker.',
    symptoms: [
      'Execution status stays QUEUED in the UI and execution_dispatch_queue table',
      'No worker assignment appears in Grid Queue Admin',
      'Local executions succeed while Grid executions never start',
    ],
    category: 'execution',
    severity: 'CRITICAL',
    priority: 'tier-1',
    rootNodeId: 'q-cp-health',
    affectedComponents: [
      'ExecutionDispatchService',
      'GridAssignmentController',
      'WorkerLifecycleManager',
      'ExecutionDispatchQueueJpaRepository',
    ],
    prerequisites: ['Access to Control Plane /actuator/health/readiness, PostgreSQL, and Worker logs'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'enqueueExecution', 130, 185),
      sref('backend/src/main/java/com/openautomate/controller/GridAssignmentController.java', 'pollAssignments', 87, 115, 'controller'),
      sref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'pollOnce', 450, 520),
    ],
    crossStageReferences: {
      stage6Ids: ['tbl-execution_dispatch_queue', 'tbl-executions'],
      configIds: ['cfg-worker-poll-interval', 'cfg-exec-max-global-workers'],
      observabilityIds: ['obs-comp-control-plane', 'metric-worker-available'],
      stage9ScenarioIds: ['ts-10-worker-not-executing'],
      glossaryIds: ['term-worker-polling', 'term-claim-generation'],
      adrIds: ['adr-006-outbound-worker-comm'],
    },
    relatedScenarioIds: ['diag-worker-online-no-work', 'diag-exec-stuck-running-fenced'],
    evidenceSummary: {
      summary:
        'Grid dispatch uses PostgreSQL SELECT ... FOR UPDATE SKIP LOCKED polled by Workers over HTTPS (/api/v1/grid/workers/{workerId}/assignments/poll), NOT RabbitMQ.',
      kind: 'verified-source',
    },
    verificationGuidance: [
      'Confirm execution_dispatch_queue row transitions from QUEUED to ASSIGNED',
      'Confirm Worker emits execution start and step progress events',
    ],
    limitations: [
      'Local execution runs in-process via ExecutionService and does not use execution_dispatch_queue.',
    ],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'q-cp-health',
        kind: 'decision',
        title: 'Control Plane Readiness & Queue Entry',
        questionOrObservation: 'Is Control Plane healthy and is a QUEUED row present in execution_dispatch_queue?',
        contextAndInstructions:
          'Verify /actuator/health/readiness returns UP and check ExecutionDispatchService.enqueueExecution created the dispatch queue row.',
        expectedObservation: 'Readiness returns UP and execution_dispatch_queue has status = QUEUED.',
        responsibleComponent: 'ExecutionDispatchService',
        evidenceStatus: 'verified-source',
        relevantMetrics: ['openautomate_executions_active'],
        relevantDbRecords: ['execution_dispatch_queue (status, required_browser_engine, next_visible_at)'],
        safeDiagnosticCommands: [
          'curl -fsS http://127.0.0.1:8081/actuator/health/readiness',
        ],
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'enqueueExecution', 130, 185),
        ],
        branches: [
          { id: 'b-cp-no', label: 'No — Control Plane unhealthy or row missing', nextNodeId: 't-cp-or-enqueue' },
          { id: 'b-cp-yes', label: 'Yes — Control Plane UP and QUEUED row exists', nextNodeId: 'q-worker-online' },
        ],
      },
      {
        id: 'q-worker-online',
        kind: 'decision',
        title: 'Active Worker Availability',
        questionOrObservation: 'Is at least one unfenced Worker ONLINE/BUSY with a recent heartbeat (<30s)?',
        contextAndInstructions:
          'ExecutionDispatchService checks ExecutionWorkerEntity status and lastHeartbeatAt within 30 seconds.',
        expectedObservation: 'At least one worker is ONLINE, not fenced, and sending heartbeats.',
        responsibleComponent: 'WorkerLifecycleManager',
        evidenceStatus: 'verified-source',
        relevantMetrics: ['openautomate_worker_available'],
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'hasAvailableWorkers', 110, 125),
        ],
        branches: [
          { id: 'b-wrk-no', label: 'No — all workers offline, fenced, or stale', nextNodeId: 't-no-workers' },
          { id: 'b-wrk-yes', label: 'Yes — worker is ONLINE and polling', nextNodeId: 'q-engine-poll' },
        ],
      },
      {
        id: 'q-engine-poll',
        kind: 'decision',
        title: 'Browser Engine & Poll Claim Eligibility',
        questionOrObservation: 'Does a polling Worker support the queued required_browser_engine and pass /poll?',
        contextAndInstructions:
          'Workers poll POST /api/v1/grid/workers/{workerId}/assignments/poll over HTTPS; claimNextEligibleTask filters by supported browser engines.',
        responsibleComponent: 'GridAssignmentController',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/controller/GridAssignmentController.java', 'pollAssignments', 87, 115, 'controller'),
        ],
        branches: [
          { id: 'b-eng-no', label: 'No — engine mismatch or /poll rejected', nextNodeId: 't-poll-mismatch' },
          { id: 'b-eng-yes', label: 'Yes — /poll returns ASSIGNED but /ack fails', nextNodeId: 't-ack-handoff' },
        ],
      },
      {
        id: 't-cp-or-enqueue',
        kind: 'terminal',
        title: 'Control Plane Readiness or Enqueue Failure',
        questionOrObservation: 'Failure isolated before dispatch queue eligibility.',
        responsibleComponent: 'ExecutionDispatchService',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'enqueueExecution', 130, 185),
        ],
        outcome: {
          likelyFailureLocation: 'Control Plane startup/DB transaction or ExecutionController enqueue path',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['enqueueExecution persists ExecutionDispatchQueueEntity and updates ExecutionStatus.QUEUED'],
          possibleCauses: ['Control Plane readiness is DOWN', 'Execution was submitted as Local instead of Grid'],
          recommendedRemediation: [
            'Inspect Control Plane logs for enqueueExecution or DB transaction errors',
            'If Control Plane fails readiness, run diag-db-startup-flyway-hibernate',
          ],
          recoveryVerification: ['Re-submit a Grid execution and confirm execution_dispatch_queue row is created'],
        },
      },
      {
        id: 't-no-workers',
        kind: 'terminal',
        title: 'No Eligible Online Workers',
        questionOrObservation: 'No unfenced ONLINE workers with active heartbeats.',
        responsibleComponent: 'WorkerLifecycleManager',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'WorkerLifecycleManager', 1, 80),
        ],
        outcome: {
          likelyFailureLocation: 'Grid Worker fleet availability or Worker-to-Control-Plane connectivity',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['hasAvailableWorkers requires unfenced ONLINE/BUSY worker with heartbeat within 30s'],
          possibleCauses: ['Worker containers stopped or restarting', 'Worker bootstrap token/TLS failure preventing registration'],
          recommendedRemediation: [
            'Inspect worker container status and logs',
            'Follow diag-worker-online-no-work if workers are running but failing registration',
          ],
          recoveryVerification: ['Verify openautomate_worker_available >= 1 and queued job is claimed'],
        },
      },
      {
        id: 't-poll-mismatch',
        kind: 'terminal',
        title: 'Engine Capability Mismatch or Poll Rejection',
        questionOrObservation: 'Polling worker cannot claim the queued task.',
        responsibleComponent: 'GridAssignmentController',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/controller/GridAssignmentController.java', 'pollAssignments', 87, 115, 'controller'),
        ],
        outcome: {
          likelyFailureLocation: 'Worker browser capability filter or poll authentication',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['GridAssignmentController validates worker identity & incarnationId before pollAndClaimAssignment'],
          possibleCauses: ['Queued test requests a BrowserEngine not enabled on active workers', 'workerIncarnationId mismatch'],
          recommendedRemediation: [
            'Compare required_browser_engine in execution_dispatch_queue against worker capabilities',
            'Check Worker logs for HTTP 401/403 on /assignments/poll',
          ],
          recoveryVerification: ['Confirm /assignments/poll returns status ASSIGNED'],
        },
      },
      {
        id: 't-ack-handoff',
        kind: 'terminal',
        title: 'Post-Claim /ack Handoff Failure',
        questionOrObservation: 'Assignment claimed on /poll but never acknowledged.',
        responsibleComponent: 'WorkerControlPlaneClient',
        evidenceStatus: 'inferred-conceptual',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'acknowledgeAssignment', 370, 410),
        ],
        outcome: {
          likelyFailureLocation: 'Worker /ack HTTPS call or lease expiry before start',
          evidenceStatus: 'inferred-conceptual',
          supportingEvidence: ['pollAndClaimAssignment transitions task before Worker sends /ack'],
          possibleCauses: ['Worker crashed or timed out between /poll and /ack', 'Control Plane /ack rejected stale claimGeneration'],
          recommendedRemediation: [
            'Inspect Worker logs for /ack HTTP errors',
            'Wait for GridExecutionRecoveryService lease sweep or inspect diag-exec-stuck-running-fenced',
          ],
          recoveryVerification: ['Execution transitions to RUNNING and steps stream to UI'],
        },
      },
    ],
  },

  // =========================================================================
  // 2. diag-worker-online-no-work
  // =========================================================================
  {
    id: 'diag-worker-online-no-work',
    title: '2. Worker Online or Running But Not Receiving Work',
    shortDescription:
      'Diagnose why a Grid Worker process is up but fails handshake, authentication, or assignment polling.',
    symptoms: [
      'Worker container is running, but Grid Workers page shows OFFLINE or FENCED',
      'Worker logs 401/403 or connection errors during /handshake, /register, or /assignments/poll',
    ],
    category: 'worker',
    severity: 'HIGH',
    priority: 'tier-1',
    rootNodeId: 'w-handshake',
    affectedComponents: [
      'GridHandshakeController',
      'GridBootstrapAuthenticationFilter',
      'WorkerLifecycleManager',
      'WorkerControlPlaneClient',
    ],
    prerequisites: ['Worker container logs and Control Plane security logs'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/security/GridBootstrapAuthenticationFilter.java', 'GridBootstrapAuthenticationFilter', 1, 90, 'security'),
      sref('worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java', 'WorkerControlPlaneClient', 120, 170),
    ],
    crossStageReferences: {
      stage7Ids: ['sec-worker', 'auth-owk', 'auth-bootstrap-secret'],
      configIds: ['cfg-worker-control-plane-url', 'cfg-worker-bootstrap-token', 'cfg-worker-poll-interval'],
      observabilityIds: ['metric-worker-available'],
      stage9ScenarioIds: ['ts-10-worker-not-executing', 'ts-11-worker-heartbeat-stale'],
      glossaryIds: ['term-worker-polling'],
    },
    relatedScenarioIds: ['diag-exec-stuck-queued', 'diag-sec-auth-csrf-401-403'],
    evidenceSummary: {
      summary:
        'Workers authenticate via GridBootstrapAuthenticationFilter and poll Control Plane over HTTPS using WorkerControlPlaneClient.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Confirm Worker logs successful registration and periodic /assignments/poll 200 OK'],
    limitations: ['Token values must never be printed in logs or diagnostic commands.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'w-handshake',
        kind: 'decision',
        title: 'Worker Control Plane Reachability & Handshake',
        questionOrObservation: 'Does the Worker reach Control Plane /api/v1/grid/handshake without TLS or DNS errors?',
        contextAndInstructions:
          'Check Worker startup logs for UnknownHostException, ConnectException, or SSLHandshakeException against openautomate.worker.control-plane-url.',
        responsibleComponent: 'WorkerControlPlaneClient',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/net/WorkerControlPlaneClient.java', 'handshake', 120, 165),
        ],
        branches: [
          { id: 'b-hs-no', label: 'No — DNS/TLS/connection error', nextNodeId: 't-w-network' },
          { id: 'b-hs-yes', label: 'Yes — reaches Control Plane', nextNodeId: 'w-auth' },
        ],
      },
      {
        id: 'w-auth',
        kind: 'decision',
        title: 'Bootstrap & Session Token Authentication',
        questionOrObservation: 'Do /register and /assignments/poll return 200 OK (not 401/403)?',
        contextAndInstructions:
          'GridBootstrapAuthenticationFilter enforces bootstrap secret and worker session token / incarnation binding.',
        responsibleComponent: 'GridBootstrapAuthenticationFilter',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/security/GridBootstrapAuthenticationFilter.java', 'doFilterInternal', 60, 160, 'security'),
        ],
        branches: [
          { id: 'b-wa-no', label: 'No — 401 or 403 returned', nextNodeId: 't-w-auth-fail' },
          { id: 'b-wa-yes', label: 'Yes — 200 OK but worker is FENCED or BUSY', nextNodeId: 't-w-fenced' },
        ],
      },
      {
        id: 't-w-network',
        kind: 'terminal',
        title: 'Worker Network or TLS Configuration Mismatch',
        questionOrObservation: 'Worker cannot establish HTTPS/HTTP connection to Control Plane.',
        responsibleComponent: 'WorkerControlPlaneClient',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'execution-net', 34, 40, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'Docker execution-net DNS or WorkerProperties controlPlaneUrl / truststore',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['Workers communicate with Control Plane over internal execution-net'],
          possibleCauses: ['Worker attached to wrong Docker network', 'Self-signed TLS certificate not trusted by Worker JVM'],
          recommendedRemediation: [
            'Verify Worker container is attached to execution-net and worker-egress-net',
            'Confirm OPENAUTOMATE_WORKER_CONTROL_PLANE_URL matches Control Plane internal service address',
          ],
          recoveryVerification: ['Worker logs successful /api/v1/grid/handshake'],
        },
      },
      {
        id: 't-w-auth-fail',
        kind: 'terminal',
        title: 'Worker Bootstrap or Session Token Rejected',
        questionOrObservation: 'Control Plane rejected Worker credentials.',
        responsibleComponent: 'GridBootstrapAuthenticationFilter',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/security/GridBootstrapAuthenticationFilter.java', 'doFilterInternal', 60, 160, 'security'),
        ],
        outcome: {
          likelyFailureLocation: 'Bootstrap token mismatch or expired worker session token',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['GridBootstrapAuthenticationFilter rejects missing/invalid bootstrap or worker tokens'],
          possibleCauses: ['Control Plane and Worker bootstrap token env vars differ', 'Worker incarnation superseded'],
          recommendedRemediation: [
            'Verify bootstrap token parity between Control Plane and Worker configuration without printing secret values',
            'Restart the Worker to obtain a fresh incarnation and session token',
          ],
          recoveryVerification: ['Worker registration succeeds and status becomes ONLINE'],
        },
      },
      {
        id: 't-w-fenced',
        kind: 'terminal',
        title: 'Worker Fenced or Max Concurrency Saturated',
        questionOrObservation: 'Authenticated worker is ineligible to claim new work.',
        responsibleComponent: 'WorkerLifecycleManager',
        evidenceStatus: 'documented-architecture',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/WorkerLifecycleManager.java', 'pollOnce', 450, 520),
        ],
        outcome: {
          likelyFailureLocation: 'Worker fenced state or max-concurrency slot saturation',
          evidenceStatus: 'documented-architecture',
          supportingEvidence: ['Fenced workers are excluded from hasAvailableWorkers and claimNextEligibleTask'],
          possibleCauses: ['Worker was previously fenced after missed heartbeats', 'All concurrency slots are occupied by stuck assignments'],
          recommendedRemediation: [
            'Inspect Worker state in Admin Grid Workers view',
            'Check active assignments via diag-exec-stuck-running-fenced',
          ],
          recoveryVerification: ['Worker status is ONLINE and unfenced, and poll claims queued tasks'],
        },
      },
    ],
  },

  // =========================================================================
  // 3. diag-exec-stuck-running-fenced
  // =========================================================================
  {
    id: 'diag-exec-stuck-running-fenced',
    title: '3. Execution Stuck in RUNNING or Rejected by Fencing',
    shortDescription:
      'Diagnose executions that hang in RUNNING, expire leases, or fail with StaleWorkerFencedException / LeaseExpiredFencedException.',
    symptoms: [
      'Execution remains RUNNING past expected test duration',
      'Worker or Control Plane logs StaleWorkerFencedException or LeaseExpiredFencedException',
      'Late worker progress or completion is rejected after recovery',
    ],
    category: 'execution',
    severity: 'CRITICAL',
    priority: 'tier-1',
    rootNodeId: 'r-heartbeat',
    affectedComponents: [
      'ExecutionDispatchService',
      'GridExecutionRecoveryService',
      'GlobalExceptionHandler',
      'RemoteExecutionRunner',
    ],
    prerequisites: ['Execution ID, Assignment ID, Control Plane logs, Worker logs'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 'GridExecutionRecoveryService', 130, 195),
      sref('backend/src/main/java/com/openautomate/exception/GlobalExceptionHandler.java', 'GlobalExceptionHandler', 1, 90),
    ],
    crossStageReferences: {
      stage6Ids: ['tbl-executions', 'tbl-execution_worker_assignments'],
      observabilityIds: ['metric-grid-recovery-sweeps', 'metric-exec-terminal-outcomes'],
      stage9ScenarioIds: ['ts-12-execution-stuck-running', 'ts-11-worker-heartbeat-stale'],
      glossaryIds: ['term-claim-generation', 'term-worker-incarnation'],
    },
    relatedScenarioIds: ['diag-exec-stuck-queued', 'diag-fe-websocket-stale-ui'],
    evidenceSummary: {
      summary:
        'GridExecutionRecoveryService sweeps expired leases/heartbeats in PostgreSQL, while claimGeneration fencing rejects late progress/completion with StaleWorkerFencedException or LeaseExpiredFencedException.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Verify execution reaches a terminal status (PASSED/FAILED/ERROR/CANCELLED) without duplicate results'],
    limitations: ['Not every stuck RUNNING execution is caused by fencing; browser hangs or lost completion requests can also keep state RUNNING until recovery sweeps run.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'r-heartbeat',
        kind: 'decision',
        title: 'Worker Lease & Fencing Exception Check',
        questionOrObservation: 'Do logs show StaleWorkerFencedException or LeaseExpiredFencedException?',
        contextAndInstructions:
          'Check Control Plane and Worker logs for fencing exceptions during /heartbeat, /progress, or /complete.',
        responsibleComponent: 'ExecutionDispatchService',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'completeAssignment', 890, 960),
        ],
        branches: [
          { id: 'b-rf-yes', label: 'Yes — fencing exception logged', nextNodeId: 't-rf-fenced' },
          { id: 'b-rf-no', label: 'No — no fencing exception; execution still RUNNING', nextNodeId: 'r-worker-alive' },
        ],
      },
      {
        id: 'r-worker-alive',
        kind: 'decision',
        title: 'Worker Process & Browser Activity',
        questionOrObservation: 'Is the assigned Worker still alive and executing steps?',
        contextAndInstructions:
          'Inspect Worker logs using executionId / trace_id (populated by RemoteExecutionRunner MDC) to see if Playwright is blocked or crashed.',
        responsibleComponent: 'RemoteExecutionRunner',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java', 'executeAssignment', 164, 196),
        ],
        branches: [
          { id: 'b-ra-crashed', label: 'No — Worker crashed or stopped', nextNodeId: 't-rf-recovery' },
          { id: 'b-ra-hung', label: 'Yes — Worker alive but Playwright step hung', nextNodeId: 't-rf-step-hang' },
        ],
      },
      {
        id: 't-rf-fenced',
        kind: 'terminal',
        title: 'Stale Worker or Expired Lease Fenced Out',
        questionOrObservation: 'Control Plane rejected late worker report due to claimGeneration or lease expiry.',
        responsibleComponent: 'ExecutionDispatchService',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 'GridExecutionRecoveryService', 130, 195),
        ],
        outcome: {
          likelyFailureLocation: 'Worker lease/heartbeat renewal lagged behind Control Plane recovery sweep',
          evidenceStatus: 'verified-source',
          supportingEvidence: [
            'StaleWorkerFencedException / LeaseExpiredFencedException prevent split-brain writes from superseded workers',
          ],
          possibleCauses: ['GC pause or host CPU starvation delayed assignment heartbeat', 'Network partition between Worker and Control Plane'],
          recommendedRemediation: [
            'Inspect host CPU/memory and Worker heartbeat intervals',
            'Allow GridExecutionRecoveryService to re-queue or finalize the execution safely',
          ],
          recoveryVerification: ['Confirm current execution reaches terminal state with single authoritative result'],
        },
      },
      {
        id: 't-rf-recovery',
        kind: 'terminal',
        title: 'Worker Crash Pending Recovery Sweep',
        questionOrObservation: 'Worker died mid-execution; Control Plane awaits lease expiration.',
        responsibleComponent: 'GridExecutionRecoveryService',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java', 'GridExecutionRecoveryService', 130, 195),
        ],
        outcome: {
          likelyFailureLocation: 'Worker process crash / OOM kill during browser execution',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['GridExecutionRecoveryService sweeps expired leases on 10s/15s/60s intervals'],
          possibleCauses: ['Container OOM due to Playwright browser memory spike', 'Uncaught fatal error in worker process'],
          recommendedRemediation: [
            'Check Docker container exit code and OOM events for the worker',
            'Verify GridExecutionRecoveryService marks/requeues the orphaned assignment',
          ],
          recoveryVerification: ['Orphaned execution transitions out of RUNNING cleanly'],
        },
      },
      {
        id: 't-rf-step-hang',
        kind: 'terminal',
        title: 'Playwright Step or Completion Reporting Blocked',
        questionOrObservation: 'Worker is alive but step or /complete call is stalled.',
        responsibleComponent: 'RemoteExecutionRunner',
        evidenceStatus: 'inferred-conceptual',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java', 'executeAssignmentInternal', 197, 250),
        ],
        outcome: {
          likelyFailureLocation: 'Long-running Playwright action/timeout or Worker-to-Control-Plane /complete call',
          evidenceStatus: 'inferred-conceptual',
          supportingEvidence: ['RemoteExecutionRunner executes steps synchronously on worker-exec-thread before submitCompletion'],
          possibleCauses: ['Target page never settles or action timeout is very high', 'Cancellation flag not yet polled by current blocking action'],
          recommendedRemediation: [
            'Inspect Worker logs for current step index and Playwright timeout settings',
            'Run diag-pw-browser-launch-locator if a browser/locator action is stuck',
          ],
          recoveryVerification: ['Step completes or times out and submitCompletion updates Control Plane'],
        },
      },
    ],
  },

  // =========================================================================
  // 4. diag-pw-browser-launch-locator
  // =========================================================================
  {
    id: 'diag-pw-browser-launch-locator',
    title: '4. Playwright Browser Launch or Locator Failure',
    shortDescription:
      'Separate Playwright browser binary/OS library launch failures from runtime page navigation, iframe, and locator resolution failures.',
    symptoms: [
      'Execution fails with "Playwright Browser Error" or executable missing',
      'Test step fails with TimeoutError waiting for locator or element not interactable',
    ],
    category: 'browser',
    severity: 'HIGH',
    priority: 'tier-1',
    rootNodeId: 'pw-phase',
    affectedComponents: ['BrowserSessionContext', 'RemoteExecutionRunner', 'Dockerfile.worker'],
    prerequisites: ['Execution error message, step index, and Worker logs'],
    sourceReferences: [
      sref('execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java', 'BrowserSessionContext', 1, 120),
      sref('docker/Dockerfile.worker', 'playwright', 1, 91, 'config'),
    ],
    crossStageReferences: {
      configIds: ['cfg-worker-playwright-path', 'cfg-exec-allow-local-navigation'],
      stage9ScenarioIds: ['ts-09-worker-logs-no-correlation'],
      playbookIds: ['ext-browser-action'],
    },
    relatedScenarioIds: ['diag-exec-stuck-running-fenced'],
    evidenceSummary: {
      summary:
        'BrowserSessionContext manages Playwright browser launch and session lifecycle; RemoteExecutionRunner classifies browser launch failures as ERROR.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Re-run test case and confirm browser launches and target locator resolves within step timeout'],
    limitations: ['Target web application availability from worker-egress-net cannot be verified statically.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'pw-phase',
        kind: 'decision',
        title: 'Launch Failure vs. Step Execution Failure',
        questionOrObservation: 'Did the failure occur during browser launch/context creation or during a test step?',
        contextAndInstructions:
          'Check whether the error mentions executable doesn\'t exist / shared library missing / BrowserSessionContext init vs. step timeout / locator.',
        responsibleComponent: 'BrowserSessionContext',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java', 'BrowserSessionContext', 1, 120),
        ],
        branches: [
          { id: 'b-pw-launch', label: 'Browser launch / executable / OS library error', nextNodeId: 't-pw-launch' },
          { id: 'b-pw-step', label: 'Browser launched; navigation or locator step failed', nextNodeId: 'pw-step-kind' },
        ],
      },
      {
        id: 'pw-step-kind',
        kind: 'decision',
        title: 'Navigation vs. Locator / Frame Resolution',
        questionOrObservation: 'Did page navigation fail (DNS/TLS/blocked local URL) or did a locator/interaction fail?',
        contextAndInstructions:
          'Check step action type and whether TargetScope / frameAncestry is configured for iframe elements.',
        responsibleComponent: 'RemoteExecutionRunner',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java', 'TestObjectResolver', 220, 265),
        ],
        branches: [
          { id: 'b-pw-nav', label: 'Navigation / network / local URL error', nextNodeId: 't-pw-nav' },
          { id: 'b-pw-loc', label: 'Locator not found, iframe mismatch, or not interactable', nextNodeId: 't-pw-locator' },
        ],
      },
      {
        id: 't-pw-launch',
        kind: 'terminal',
        title: 'Playwright Browser Executable or OS Dependency Failure',
        questionOrObservation: 'Playwright could not spawn Chromium, Firefox, or WebKit.',
        responsibleComponent: 'Dockerfile.worker',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/Dockerfile.worker', 'playwright', 1, 91, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'PLAYWRIGHT_BROWSERS_PATH or container OS shared libraries',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['Worker relies on mcr.microsoft.com/playwright/java image and PLAYWRIGHT_BROWSERS_PATH'],
          possibleCauses: ['Missing browser binary for requested engine', 'Container memory/PID limit exhausted during browser spawn'],
          recommendedRemediation: [
            'Verify PLAYWRIGHT_BROWSERS_PATH matches installed Playwright version in Dockerfile.worker',
            'Check worker container memory limits and /dev/shm availability',
          ],
          recoveryVerification: ['BrowserSessionContext initializes cleanly without launch exception'],
        },
      },
      {
        id: 't-pw-nav',
        kind: 'terminal',
        title: 'Target Navigation or Egress Network Failure',
        questionOrObservation: 'Browser could not load target URL.',
        responsibleComponent: 'BrowserSessionContext',
        evidenceStatus: 'documented-architecture',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'worker-egress-net', 22, 32, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'worker-egress-net outbound connectivity or local navigation policy',
          evidenceStatus: 'documented-architecture',
          supportingEvidence: ['Workers use worker-egress-net for outbound browser navigation; local URLs are guarded by allow-local-navigation'],
          possibleCauses: ['Target URL unreachable from worker-egress-net', 'Loopback/private URL blocked by local navigation policy'],
          recommendedRemediation: [
            'Verify target URL is reachable from worker-egress-net',
            'Review openautomate.execution.allow-local-navigation setting in Stage 8 Configuration Explorer',
          ],
          recoveryVerification: ['NAVIGATE step completes with HTTP 2xx/3xx'],
        },
      },
      {
        id: 't-pw-locator',
        kind: 'terminal',
        title: 'Locator Strategy, Iframe Scope, or Interactability Failure',
        questionOrObservation: 'Target element could not be resolved or interacted with.',
        responsibleComponent: 'RemoteExecutionRunner',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java', 'TestObjectResolver', 220, 265),
        ],
        outcome: {
          likelyFailureLocation: 'TestObject locator strategies or TargetScope / frameAncestry definition',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['RemoteExecutionRunner reconstructs TargetScope and frameAncestry from ExecutionAssignmentPackage'],
          possibleCauses: ['DOM changed in target application', 'Element resides inside an iframe without frameAncestry configured'],
          recommendedRemediation: [
            'Inspect captured failure screenshot/trace in Execution History',
            'Update TestObject locators or iframe ancestry using Web Spy',
          ],
          recoveryVerification: ['Target step passes on re-execution'],
        },
      },
    ],
  },

  // =========================================================================
  // 5. diag-infra-nginx-502-504
  // =========================================================================
  {
    id: 'diag-infra-nginx-502-504',
    title: '5. Nginx Returns 502 Bad Gateway or 504 Gateway Timeout',
    shortDescription:
      'Distinguish Control Plane container outage/port mismatch (502) from upstream read timeout (504) behind Nginx.',
    symptoms: [
      'Browser or API client receives HTTP 502 or 504 from Nginx',
      'Nginx error.log reports connect() failed or upstream timed out',
    ],
    category: 'infrastructure',
    severity: 'CRITICAL',
    priority: 'tier-1',
    rootNodeId: 'nx-code',
    affectedComponents: ['openautomate-nginx', 'openautomate-control-plane', 'frontend-net'],
    prerequisites: ['Nginx access/error logs and docker compose ps output'],
    sourceReferences: [
      sref('docker/nginx/conf.d/default.conf', 'error_page', 80, 140, 'config'),
      sref('docker/docker-compose.yml', 'openautomate-control-plane', 240, 290, 'config'),
    ],
    crossStageReferences: {
      deploymentIds: ['svc-nginx', 'svc-control-plane', 'net-frontend'],
      configIds: ['cfg-mgmt-server-port', 'cfg-nginx-client-max-body'],
      stage10FindingIds: ['F10A-07'],
    },
    relatedScenarioIds: ['diag-db-startup-flyway-hibernate', 'diag-fe-websocket-stale-ui'],
    evidenceSummary: {
      summary:
        'Nginx proxies /api/ (proxy_read_timeout 300s) and /ws/ (3600s) to openautomate-control-plane over frontend-net.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Confirm curl -ksS https://localhost/ returns HTTP 200 and /api/auth/me responds cleanly'],
    limitations: ['Host firewall or external load balancer rules outside Docker are host-specific.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'nx-code',
        kind: 'decision',
        title: '502 Bad Gateway vs. 504 Gateway Timeout',
        questionOrObservation: 'Is Nginx returning 502 (upstream unreachable/refused) or 504 (upstream timed out)?',
        contextAndInstructions: 'Check HTTP status code and Nginx error log message (Connection refused / no live upstreams vs. upstream timed out).',
        responsibleComponent: 'openautomate-nginx',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/nginx/conf.d/default.conf', 'proxy_read_timeout', 85, 135, 'config'),
        ],
        branches: [
          { id: 'b-nx-502', label: '502 — Connection refused or upstream down', nextNodeId: 'nx-cp-up' },
          { id: 'b-nx-504', label: '504 — Upstream timed out', nextNodeId: 't-nx-504' },
        ],
      },
      {
        id: 'nx-cp-up',
        kind: 'decision',
        title: 'Control Plane Container & Readiness Status',
        questionOrObservation: 'Is openautomate-control-plane running and reporting healthy?',
        contextAndInstructions: 'Inspect docker compose ps and Control Plane startup logs.',
        responsibleComponent: 'openautomate-control-plane',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'openautomate-control-plane', 240, 290, 'config'),
        ],
        branches: [
          { id: 'b-cp-down', label: 'No — container stopped, starting, or unhealthy', nextNodeId: 't-nx-cp-down' },
          { id: 'b-cp-up', label: 'Yes — container healthy but Nginx still 502s', nextNodeId: 't-nx-dns-net' },
        ],
      },
      {
        id: 't-nx-504',
        kind: 'terminal',
        title: 'Upstream Request Exceeded Nginx Timeout',
        questionOrObservation: 'Control Plane did not respond within proxy_read_timeout.',
        responsibleComponent: 'openautomate-nginx',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/nginx/conf.d/default.conf', 'proxy_read_timeout', 120, 135, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'Slow backend endpoint or DB lock exceeding 300s proxy_read_timeout',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['default.conf configures proxy_read_timeout 300s on /api/'],
          possibleCauses: ['Long-running synchronous backend operation', 'Database lock contention or thread exhaustion'],
          recommendedRemediation: [
            'Identify the slow URI in Nginx access log and correlate trace_id in Tempo/Loki',
            'Inspect Control Plane thread dump / HikariCP pool metrics if widespread',
          ],
          recoveryVerification: ['API request completes well under 300s with HTTP 2xx'],
        },
      },
      {
        id: 't-nx-cp-down',
        kind: 'terminal',
        title: 'Control Plane Unavailable or Failing Startup',
        questionOrObservation: 'Upstream openautomate-control-plane is not listening on port 8080.',
        responsibleComponent: 'openautomate-control-plane',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'openautomate-control-plane', 240, 290, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'Control Plane startup failure (often PostgreSQL/Flyway/Redis)',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['Nginx proxies to openautomate-control-plane:8080'],
          possibleCauses: ['Control Plane crashed on startup', 'Container still warming up after redeploy'],
          recommendedRemediation: [
            'Check Control Plane logs and run diag-db-startup-flyway-hibernate if DB/Flyway failed',
          ],
          recoveryVerification: ['openautomate-control-plane reports healthy and Nginx returns HTTP 200'],
        },
      },
      {
        id: 't-nx-dns-net',
        kind: 'terminal',
        title: 'Docker Network or Upstream Port Mismatch',
        questionOrObservation: 'Control Plane is healthy, yet Nginx cannot reach it.',
        responsibleComponent: 'frontend-net',
        evidenceStatus: 'documented-architecture',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'frontend-net', 14, 20, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'frontend-net attachment or Nginx stale DNS cache after container recreate',
          evidenceStatus: 'documented-architecture',
          supportingEvidence: ['Nginx and Control Plane share frontend-net'],
          possibleCauses: ['Nginx cached old container IP after Control Plane recreate', 'Port mismatch on server.port'],
          recommendedRemediation: [
            'Reload Nginx (docker compose exec -T openautomate-nginx nginx -s reload)',
            'Verify both containers share frontend-net',
          ],
          recoveryVerification: ['Nginx proxies /api/ without 502 errors'],
        },
      },
    ],
  },

  // =========================================================================
  // 6. diag-db-startup-flyway-hibernate
  // =========================================================================
  {
    id: 'diag-db-startup-flyway-hibernate',
    title: '6. Backend Fails Startup Due to PostgreSQL, Flyway, or Hibernate',
    shortDescription:
      'Isolate PostgreSQL connectivity, Flyway migration checksum/SQL failures, and Hibernate ddl-auto=validate mismatches.',
    symptoms: [
      'Control Plane exits during Spring Boot startup',
      'Logs show FlywayException, HikariPool connection failure, or SchemaManagementException',
    ],
    category: 'database',
    severity: 'CRITICAL',
    priority: 'tier-1',
    rootNodeId: 'db-conn',
    affectedComponents: ['openautomate-postgres', 'Flyway', 'Hibernate', 'Control Plane'],
    prerequisites: ['Control Plane startup logs and PostgreSQL container health'],
    sourceReferences: [
      sref('backend/src/main/resources/application.properties', 'spring.jpa.hibernate.ddl-auto', 1, 60, 'config'),
      sref('backend/src/main/resources/application-prod.properties', 'spring.datasource', 1, 40, 'config'),
    ],
    crossStageReferences: {
      stage6Ids: ['sys-postgres'],
      configIds: ['cfg-datasource-url', 'cfg-flyway-enabled', 'cfg-jpa-ddl-auto'],
      deploymentIds: ['svc-postgres', 'net-datastore', 'vol-postgres-data'],
      stage10FindingIds: ['F10A-03'],
      playbookIds: ['ext-flyway-migration'],
    },
    relatedScenarioIds: ['diag-infra-nginx-502-504'],
    evidenceSummary: {
      summary:
        'Control Plane connects to PostgreSQL over datastore-net, runs Flyway migrations, and validates entities with spring.jpa.hibernate.ddl-auto=validate.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Confirm Control Plane starts cleanly and /actuator/health/readiness reports UP'],
    limitations: ['Release rollback does not automatically undo Flyway migrations (see dep-find-03); forward-only fixes are required.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'db-conn',
        kind: 'decision',
        title: 'PostgreSQL Connectivity & Authentication',
        questionOrObservation: 'Can Control Plane connect and authenticate to PostgreSQL on datastore-net?',
        contextAndInstructions: 'Check startup logs for HikariPool-1 connection refused, UnknownHostException, or password authentication failed.',
        responsibleComponent: 'openautomate-postgres',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/resources/application-prod.properties', 'spring.datasource', 1, 40, 'config'),
        ],
        branches: [
          { id: 'b-db-conn-no', label: 'No — connection refused, DNS, or auth error', nextNodeId: 't-db-conn' },
          { id: 'b-db-conn-yes', label: 'Yes — connected; Flyway or Hibernate failed', nextNodeId: 'db-flyway-or-jpa' },
        ],
      },
      {
        id: 'db-flyway-or-jpa',
        kind: 'decision',
        title: 'Flyway Migration vs. Hibernate Schema Validation',
        questionOrObservation: 'Did Flyway fail (checksum/SQL error) or did Hibernate fail schema validation?',
        contextAndInstructions: 'Check whether exception is FlywayValidateException / FlywaySqlException vs. Hibernate SchemaManagementException.',
        responsibleComponent: 'Flyway',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/resources/application.properties', 'spring.flyway', 1, 60, 'config'),
        ],
        branches: [
          { id: 'b-db-flyway', label: 'Flyway migration / checksum error', nextNodeId: 't-db-flyway' },
          { id: 'b-db-jpa', label: 'Hibernate ddl-auto=validate schema mismatch', nextNodeId: 't-db-hibernate' },
        ],
      },
      {
        id: 't-db-conn',
        kind: 'terminal',
        title: 'PostgreSQL Unreachable or Credential Mismatch',
        questionOrObservation: 'Control Plane cannot open JDBC connections.',
        responsibleComponent: 'openautomate-postgres',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'datastore-net', 42, 48, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'openautomate-postgres health, datastore-net, or SPRING_DATASOURCE_* env',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['PostgreSQL is isolated on internal datastore-net'],
          possibleCauses: ['Postgres container unhealthy or still initializing', 'Datasource URL/credential env mismatch'],
          recommendedRemediation: [
            'Verify openautomate-postgres is healthy and on datastore-net',
            'Verify datasource env vars without exposing or logging secret values',
          ],
          recoveryVerification: ['HikariPool initializes without connection exceptions'],
        },
      },
      {
        id: 't-db-flyway',
        kind: 'terminal',
        title: 'Flyway Migration Checksum or Forward-Only Conflict',
        questionOrObservation: 'Flyway rejected or failed a migration.',
        responsibleComponent: 'Flyway',
        evidenceStatus: 'documented-architecture',
        sourceReferences: [
          sref('frontend/src/data/architecture-guide/decisions-extensions/extensionPlaybooksCatalog.ts', 'ext-flyway-entity', 270, 290),
        ],
        outcome: {
          likelyFailureLocation: 'Modified applied migration script or failed SQL migration',
          evidenceStatus: 'documented-architecture',
          supportingEvidence: ['OpenAutomate uses forward-only Flyway migrations; rollback does not undo DDL'],
          possibleCauses: ['An already-applied migration SQL file was edited', 'A new migration SQL failed mid-execution'],
          recommendedRemediation: [
            'Never edit an already-applied Flyway migration or perform destructive DB resets',
            'Author a forward-only corrective migration (V<next>__*.sql) or repair failed schema history carefully',
          ],
          recoveryVerification: ['Flyway reports schema up to date on startup'],
        },
      },
      {
        id: 't-db-hibernate',
        kind: 'terminal',
        title: 'Hibernate Schema Validation Mismatch',
        questionOrObservation: 'JPA entity mappings do not match PostgreSQL schema.',
        responsibleComponent: 'Hibernate',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/resources/application.properties', 'ddl-auto', 1, 60, 'config'),
        ],
        outcome: {
          likelyFailureLocation: '@Entity / @Column definition out of sync with Flyway migrations',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['spring.jpa.hibernate.ddl-auto=validate fails startup on column/type drift'],
          possibleCauses: ['Entity field added without matching Flyway migration', 'Column type/nullability mismatch'],
          recommendedRemediation: [
            'Add a forward-only Flyway migration matching the @Entity/@Column definition',
          ],
          recoveryVerification: ['Hibernate schema validation passes and Control Plane starts'],
        },
      },
    ],
  },

  // =========================================================================
  // 7. diag-redis-state-cache
  // =========================================================================
  {
    id: 'diag-redis-state-cache',
    title: '7. Redis Connectivity, Memory Pressure, or State Divergence',
    shortDescription:
      'Diagnose issues across dual Redis instances (redis-cache vs. redis-state) without confusing cache state with PostgreSQL authority.',
    symptoms: [
      'Control Plane logs RedisConnectionFailureException or OOM command not allowed',
      'Live execution snapshots look stale while PostgreSQL has updated status',
    ],
    category: 'redis',
    severity: 'HIGH',
    priority: 'tier-1',
    rootNodeId: 'rd-instance',
    affectedComponents: ['RedisDualInstanceConfiguration', 'openautomate-redis-cache', 'openautomate-redis-state'],
    prerequisites: ['Control Plane logs, Redis exporter metrics, and PostgreSQL execution state'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/config/redis/RedisDualInstanceConfiguration.java', 'RedisDualInstanceConfiguration', 1, 163),
      sref('docker/docker-compose.yml', 'openautomate-redis-cache', 615, 640, 'config'),
    ],
    crossStageReferences: {
      stage6Ids: ['sys-redis-cache', 'sys-redis-state'],
      configIds: ['cfg-redis-enabled', 'cfg-redis-cache-maxmemory', 'cfg-redis-state-maxmemory'],
      observabilityIds: ['dash-09'],
      deploymentIds: ['svc-redis-cache', 'svc-redis-state'],
      stage9ScenarioIds: ['ts-15-redis-memory-limit'],
    },
    relatedScenarioIds: ['diag-fe-websocket-stale-ui'],
    evidenceSummary: {
      summary:
        'RedisDualInstanceConfiguration separates ephemeral LRU cache (redis-cache) from real-time Pub/Sub & execution snapshots (redis-state); PostgreSQL remains authoritative.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Verify both Redis instances are healthy and memory usage is below container limit'],
    limitations: ['PostgreSQL—not Redis—is the authoritative source of execution state.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'rd-instance',
        kind: 'decision',
        title: 'Connectivity vs. Memory / Stale Snapshot',
        questionOrObservation: 'Are Redis connections failing/auth-rejected, or is Redis reachable with memory/stale-state symptoms?',
        contextAndInstructions: 'Check Control Plane logs for RedisConnectionFailureException / WRONGPASS vs. OOM / stale UI state.',
        responsibleComponent: 'RedisDualInstanceConfiguration',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/config/redis/RedisDualInstanceConfiguration.java', 'RedisDualInstanceConfiguration', 1, 163),
        ],
        branches: [
          { id: 'b-rd-conn', label: 'Connection or auth failure', nextNodeId: 't-rd-conn' },
          { id: 'b-rd-mem', label: 'Connected; memory pressure or stale snapshot', nextNodeId: 'rd-mem-or-stale' },
        ],
      },
      {
        id: 'rd-mem-or-stale',
        kind: 'decision',
        title: 'Memory Ceiling vs. Cache/State Divergence',
        questionOrObservation: 'Is Redis memory approaching container limit (Stage 8A.1) or is snapshot stale vs PostgreSQL?',
        contextAndInstructions: 'Compare Dashboard 09 memory usage against Compose limit (768M on redis-cache vs 2048mb maxmemory).',
        responsibleComponent: 'openautomate-redis-cache',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'openautomate-redis-cache', 615, 640, 'config'),
        ],
        branches: [
          { id: 'b-rd-oom', label: 'Memory approaching container limit', nextNodeId: 't-rd-memory' },
          { id: 'b-rd-stale', label: 'Snapshot stale vs PostgreSQL', nextNodeId: 't-rd-stale' },
        ],
      },
      {
        id: 't-rd-conn',
        kind: 'terminal',
        title: 'Redis Connectivity or Password Mismatch',
        questionOrObservation: 'Control Plane cannot connect/authenticate to redis-cache or redis-state.',
        responsibleComponent: 'RedisDualInstanceConfiguration',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/config/redis/RedisDualInstanceConfiguration.java', 'RedisDualInstanceConfiguration', 1, 163),
        ],
        outcome: {
          likelyFailureLocation: 'datastore-net connectivity or Redis password configuration',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['RedisDualInstanceConfiguration configures distinct connection factories for cache and state'],
          possibleCauses: ['Redis container down', 'Password mismatch on redis-state'],
          recommendedRemediation: [
            'Verify openautomate-redis-cache and openautomate-redis-state container health on datastore-net',
            'Confirm Redis password env configuration matches without printing secrets',
          ],
          recoveryVerification: ['Redis health indicators report UP in Control Plane Actuator'],
        },
      },
      {
        id: 't-rd-memory',
        kind: 'terminal',
        title: 'Redis Memory Ceiling / OOM Risk',
        questionOrObservation: 'Redis memory approaches container limit.',
        responsibleComponent: 'openautomate-redis-cache',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/docker-compose.yml', 'openautomate-redis-cache', 615, 640, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'Container memory limit vs redis-cache.conf maxmemory',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['Stage 8A.1 noted redis-cache container limit 768M vs redis-cache.conf maxmemory 2048mb'],
          possibleCauses: ['Large key accumulation before eviction', 'Container limit lower than Redis maxmemory'],
          recommendedRemediation: [
            'Inspect Dashboard 09 and follow Stage 9 ts-15-redis-memory-limit guidance',
          ],
          recoveryVerification: ['Redis memory stabilizes safely under container limit'],
        },
      },
      {
        id: 't-rd-stale',
        kind: 'terminal',
        title: 'Ephemeral Redis Snapshot Divergence',
        questionOrObservation: 'Redis snapshot disagrees with PostgreSQL.',
        responsibleComponent: 'openautomate-redis-state',
        evidenceStatus: 'documented-architecture',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/websocket/ExecutionPubSubBridge.java', 'publishEvent', 29, 150),
        ],
        outcome: {
          likelyFailureLocation: 'Transient Redis Pub/Sub or snapshot sync lag (PostgreSQL remains authoritative)',
          evidenceStatus: 'documented-architecture',
          supportingEvidence: ['PostgreSQL is the durable system of record for executions'],
          possibleCauses: ['Missed Pub/Sub notification during transient Redis reconnect'],
          recommendedRemediation: [
            'Verify PostgreSQL execution status; refresh client view to reload authoritative DB state',
          ],
          recoveryVerification: ['UI and DB state match after refresh'],
        },
      },
    ],
  },

  // =========================================================================
  // 8. diag-msg-rabbitmq-outbox-dlq
  // =========================================================================
  {
    id: 'diag-msg-rabbitmq-outbox-dlq',
    title: '8. RabbitMQ Outbox Relay, Backlog, or DLQ Accumulation',
    shortDescription:
      'Diagnose durable Control Plane RabbitMQ messaging (Outbox/Inbox/DLQ) without confusing it with Worker HTTP polling.',
    symptoms: [
      'Transactional outbox events remain unpublished or retry count climbs',
      'RabbitMQ queue depth grows or DLQ records appear in Admin DLQ console',
    ],
    category: 'messaging',
    severity: 'HIGH',
    priority: 'tier-1',
    rootNodeId: 'mq-enabled',
    affectedComponents: ['OutboxRelayService', 'ControlPlaneInboxConsumer', 'openautomate-rabbitmq'],
    prerequisites: ['Control Plane logs, RabbitMQ console/metrics, Admin DLQ console'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java', 'publishSingleEvent', 115, 220),
      sref('backend/src/main/java/com/openautomate/service/messaging/ControlPlaneInboxConsumer.java', 'processMessage', 85, 195),
    ],
    crossStageReferences: {
      stage6Ids: ['sys-rabbitmq', 'tbl-transactional_outbox'],
      configIds: ['cfg-messaging-enabled', 'cfg-rabbitmq-publisher-confirm', 'cfg-dlq-encryption-key'],
      observabilityIds: ['dash-05', 'dash-06'],
      stage9ScenarioIds: ['ts-14-rabbitmq-backlog'],
      glossaryIds: ['term-transactional-outbox'],
    },
    relatedScenarioIds: ['diag-exec-stuck-queued'],
    evidenceSummary: {
      summary:
        'RabbitMQ carries Control Plane durable CloudEvents (worker.registration, worker.lifecycle, execution.telemetry, execution.terminal) via OutboxRelayService & ControlPlaneInboxConsumer; Worker job dispatch uses HTTPS polling, not RabbitMQ.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Confirm Outbox relay publishes cleanly and RabbitMQ queue depth drains'],
    limitations: ['Local execution and Worker HTTP assignment polling do not depend on RabbitMQ for job dispatch.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'mq-enabled',
        kind: 'decision',
        title: 'Messaging Enabled & Broker Reachability',
        questionOrObservation: 'Is openautomate.messaging.enabled=true and is openautomate-rabbitmq healthy?',
        contextAndInstructions: 'Check RabbitMQ container health and Control Plane messaging configuration.',
        responsibleComponent: 'openautomate-rabbitmq',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java', 'OutboxRelayService', 38, 70),
        ],
        branches: [
          { id: 'b-mq-down', label: 'No — messaging disabled or RabbitMQ unreachable', nextNodeId: 't-mq-broker' },
          { id: 'b-mq-up', label: 'Yes — broker up; Outbox or Consumer failing', nextNodeId: 'mq-outbox-or-dlq' },
        ],
      },
      {
        id: 'mq-outbox-or-dlq',
        kind: 'decision',
        title: 'Outbox Publisher Confirms vs. Consumer DLQ Rejection',
        questionOrObservation: 'Are events failing in OutboxRelayService (NACK/unroutable) or rejected to DLX by ControlPlaneInboxConsumer?',
        contextAndInstructions: 'Check logs for UNROUTABLE_NO_MATCHING_QUEUE / BROKER_NACK vs. 7-day retention / malformed CloudEvents rejection.',
        responsibleComponent: 'ControlPlaneInboxConsumer',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/messaging/ControlPlaneInboxConsumer.java', 'processMessage', 85, 195),
        ],
        branches: [
          { id: 'b-mq-outbox', label: 'Outbox publisher NACK / unroutable / timeout', nextNodeId: 't-mq-outbox' },
          { id: 'b-mq-dlq', label: 'Consumer rejected or DLQ accumulating', nextNodeId: 't-mq-dlq' },
        ],
      },
      {
        id: 't-mq-broker',
        kind: 'terminal',
        title: 'RabbitMQ Disabled or Broker Unreachable',
        questionOrObservation: 'Durable Control Plane messaging cannot reach broker.',
        responsibleComponent: 'openautomate-rabbitmq',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java', 'OutboxRelayService', 38, 70),
        ],
        outcome: {
          likelyFailureLocation: 'openautomate-rabbitmq health or openautomate.messaging.enabled=false',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['Worker HTTP polling and Local execution continue independently of RabbitMQ dispatch'],
          possibleCauses: ['Messaging intentionally disabled in profile', 'RabbitMQ container down or credential mismatch'],
          recommendedRemediation: [
            'Verify openautomate-rabbitmq health and Dashboard 05',
            'Confirm openautomate.messaging.enabled matches environment intent',
          ],
          recoveryVerification: ['RabbitMQ broker healthy and OutboxRelayService resumes publishing'],
        },
      },
      {
        id: 't-mq-outbox',
        kind: 'terminal',
        title: 'Outbox Publisher Confirm Failure or Exhaustion',
        questionOrObservation: 'OutboxRelayService could not confirm delivery to RabbitMQ.',
        responsibleComponent: 'OutboxRelayService',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/messaging/OutboxRelayService.java', 'handleFailure', 225, 295),
        ],
        outcome: {
          likelyFailureLocation: 'Exchange/routing key binding or RabbitMQ publisher confirm timeout',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['OutboxRelayService retries up to 5 times before AES-256-GCM DLQ archival'],
          possibleCauses: ['Missing queue binding causing basic.return', 'RabbitMQ memory alarm blocking publishers'],
          recommendedRemediation: [
            'Check Dashboard 05 for RabbitMQ memory alarms and Dashboard 06 for outbox retries',
          ],
          recoveryVerification: ['Outbox events transition to PUBLISHED'],
        },
      },
      {
        id: 't-mq-dlq',
        kind: 'terminal',
        title: 'Consumer Rejection or DLQ Archival',
        questionOrObservation: 'ControlPlaneInboxConsumer rejected malformed or expired frames.',
        responsibleComponent: 'ControlPlaneInboxConsumer',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/messaging/ControlPlaneInboxConsumer.java', 'processMessage', 85, 195),
        ],
        outcome: {
          likelyFailureLocation: 'Malformed CloudEvents frame, 7-day retention expiry, or handler exception',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['ControlPlaneInboxConsumer rejects frames missing id/type or older than 7 days to DLX'],
          possibleCauses: ['Clock skew beyond 7-day retention horizon', 'Handler exception causing basicNack requeue'],
          recommendedRemediation: [
            'Inspect DLQ records in Admin DLQ console and Control Plane logs (trace_id)',
          ],
          recoveryVerification: ['DLQ stops growing and consumers ACK messages cleanly'],
        },
      },
    ],
  },

  // =========================================================================
  // 9. diag-fe-websocket-stale-ui
  // =========================================================================
  {
    id: 'diag-fe-websocket-stale-ui',
    title: '9. Frontend WebSocket Disconnects or Stale Execution UI',
    shortDescription:
      'Distinguish WebSocket/STOMP/Nginx transport drops from backend execution state or Redis Pub/Sub delivery.',
    symptoms: [
      'Execution progress freezes in the browser while backend continues running',
      'Browser DevTools shows WebSocket 403/1006 disconnect on /ws/',
    ],
    category: 'frontend',
    severity: 'MEDIUM',
    priority: 'tier-1',
    rootNodeId: 'fe-ws-upgrade',
    affectedComponents: [
      'WebSocketConfig',
      'WebSocketOriginPolicy',
      'StompSecurityChannelInterceptor',
      'ExecutionPubSubBridge',
      'openautomate-nginx',
    ],
    prerequisites: ['Browser DevTools Network/WS tab and Control Plane WebSocket logs'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/config/WebSocketOriginPolicy.java', 'WebSocketOriginPolicy', 1, 103, 'security'),
      sref('backend/src/main/java/com/openautomate/service/websocket/StompSecurityChannelInterceptor.java', 'StompSecurityChannelInterceptor', 1, 120, 'security'),
      sref('docker/nginx/conf.d/default.conf', 'proxy_read_timeout', 85, 110, 'config'),
    ],
    crossStageReferences: {
      stage7Ids: ['sec-nginx', 'sec-backend'],
      configIds: ['cfg-ws-allowed-origins', 'cfg-redis-state-port'],
      stage9ScenarioIds: ['ts-13-progress-not-visible'],
    },
    relatedScenarioIds: ['diag-sec-auth-csrf-401-403', 'diag-redis-state-cache'],
    evidenceSummary: {
      summary:
        'Live UI updates flow Control Plane -> Redis State Pub/Sub (ExecutionPubSubBridge) -> STOMP /ws/ -> Nginx (3600s timeout) -> React UI.',
      kind: 'verified-source',
    },
    verificationGuidance: ['Confirm /ws/ stays connected (101 Switching Protocols) and live step updates appear'],
    limitations: ['A disconnected WebSocket only affects live UI updates; backend execution continues in PostgreSQL.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'fe-ws-upgrade',
        kind: 'decision',
        title: 'WebSocket Handshake & Origin Policy',
        questionOrObservation: 'Does the /ws/ upgrade succeed with HTTP 101, or fail with 403/401?',
        contextAndInstructions: 'Inspect Browser DevTools Network -> WS for /ws/ status code.',
        responsibleComponent: 'WebSocketOriginPolicy',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/config/WebSocketOriginPolicy.java', 'WebSocketOriginPolicy', 1, 103, 'security'),
        ],
        branches: [
          { id: 'b-ws-403', label: 'Fails 401/403 during handshake or STOMP CONNECT', nextNodeId: 't-fe-ws-auth' },
          { id: 'b-ws-101', label: '101 Connected, but updates stop or drop', nextNodeId: 'fe-backend-state' },
        ],
      },
      {
        id: 'fe-backend-state',
        kind: 'decision',
        title: 'Display Lag vs. Backend Execution Stall',
        questionOrObservation: 'After refreshing the page, does the execution show updated steps/status?',
        contextAndInstructions: 'Compare refreshed UI state (fetched from PostgreSQL REST API) with live WebSocket state.',
        responsibleComponent: 'ExecutionPubSubBridge',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/websocket/ExecutionPubSubBridge.java', 'publishEvent', 29, 150),
        ],
        branches: [
          { id: 'b-fe-display', label: 'Yes — refresh shows newer state (UI/PubSub transport issue)', nextNodeId: 't-fe-pubsub' },
          { id: 'b-fe-exec', label: 'No — backend execution itself is not progressing', nextNodeId: 't-fe-backend-stall' },
        ],
      },
      {
        id: 't-fe-ws-auth',
        kind: 'terminal',
        title: 'WebSocket Origin or STOMP Auth Rejection',
        questionOrObservation: 'WebSocket handshake or STOMP CONNECT rejected.',
        responsibleComponent: 'StompSecurityChannelInterceptor',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/websocket/StompSecurityChannelInterceptor.java', 'StompSecurityChannelInterceptor', 1, 120, 'security'),
        ],
        outcome: {
          likelyFailureLocation: 'WebSocketOriginPolicy allowed origins or expired session cookie',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['WebSocketOriginPolicy and StompSecurityChannelInterceptor validate origin and auth'],
          possibleCauses: ['Browser Origin header not in openautomate.websocket.allowed-origins', 'Session cookie expired'],
          recommendedRemediation: [
            'Verify openautomate.websocket.allowed-origins includes the served origin',
            'Re-authenticate if session expired',
          ],
          recoveryVerification: ['/ws/ upgrades with HTTP 101 and STOMP CONNECTED frame arrives'],
        },
      },
      {
        id: 't-fe-pubsub',
        kind: 'terminal',
        title: 'WebSocket Idle Timeout or Redis Pub/Sub Drop',
        questionOrObservation: 'Backend is progressing, but live STOMP events are not reaching the browser.',
        responsibleComponent: 'ExecutionPubSubBridge',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('docker/nginx/conf.d/default.conf', 'proxy_read_timeout', 85, 110, 'config'),
        ],
        outcome: {
          likelyFailureLocation: 'Nginx /ws/ timeout, ActiveExecutionHeartbeatSweeper, or Redis State Pub/Sub',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['ExecutionPubSubBridge relays progress over Redis State Pub/Sub to STOMP subscribers'],
          possibleCauses: ['Transient WS disconnect', 'openautomate-redis-state unavailable'],
          recommendedRemediation: [
            'Check openautomate-redis-state health (diag-redis-state-cache) and Nginx /ws/ proxy headers',
          ],
          recoveryVerification: ['Live step progress resumes without requiring manual page refresh'],
        },
      },
      {
        id: 't-fe-backend-stall',
        kind: 'terminal',
        title: 'Backend Execution Not Progressing (Not a UI Bug)',
        questionOrObservation: 'PostgreSQL execution state itself is unchanged.',
        responsibleComponent: 'ExecutionDispatchService',
        evidenceStatus: 'documented-architecture',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/service/grid/ExecutionDispatchService.java', 'recordAssignmentProgress', 619, 700),
        ],
        outcome: {
          likelyFailureLocation: 'Backend or Worker execution pipeline rather than frontend UI',
          evidenceStatus: 'documented-architecture',
          supportingEvidence: ['REST API reads authoritative PostgreSQL state'],
          possibleCauses: ['Execution is stuck QUEUED or RUNNING on a worker'],
          recommendedRemediation: [
            'Follow diag-exec-stuck-queued or diag-exec-stuck-running-fenced',
          ],
          recoveryVerification: ['Execution advances in PostgreSQL and UI reflects progress'],
        },
      },
    ],
  },

  // =========================================================================
  // 10. diag-sec-auth-csrf-401-403
  // =========================================================================
  {
    id: 'diag-sec-auth-csrf-401-403',
    title: '10. Authentication, CSRF, or Authorization 401 / 403 Failure',
    shortDescription:
      'Separate 401 authentication failures (missing/expired cookie or API token) from 403 CSRF, RBAC role, or project isolation rejections.',
    symptoms: [
      'API requests return HTTP 401 Unauthorized or 403 Forbidden',
      'POST/PUT/DELETE fails with 403 while GET requests succeed',
    ],
    category: 'security',
    severity: 'HIGH',
    priority: 'tier-1',
    rootNodeId: 'sec-status',
    affectedComponents: ['SecurityConfig', 'BrowserCookiePolicy', 'AuthContext', 'client.ts'],
    prerequisites: ['HTTP status code (401 vs 403), request method, and Control Plane security logs'],
    sourceReferences: [
      sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 1, 200, 'security'),
      sref('frontend/src/api/client.ts', 'X-XSRF-TOKEN', 135, 160),
      sref('frontend/src/context/AuthContext.tsx', 'AuthContext', 15, 65),
    ],
    crossStageReferences: {
      stage7Ids: ['auth-session', 'auth-oat', 'sec-backend'],
      configIds: ['cfg-session-cookie-secure', 'cfg-session-cookie-samesite', 'cfg-cors-allowed-origins'],
      adrIds: ['adr-030-dev-admin-role'],
    },
    relatedScenarioIds: ['diag-fe-websocket-stale-ui', 'diag-worker-online-no-work'],
    evidenceSummary: {
      summary:
        'SecurityConfig enforces session/OAT/OWK authentication (401) separately from CSRF X-XSRF-TOKEN, RBAC roles, and project membership checks (403).',
      kind: 'verified-source',
    },
    verificationGuidance: ['Confirm authenticated GET and state-changing POST succeed with 2xx'],
    limitations: ['Never inspect or log raw JWT cookies, API tokens, or XSRF token values in shared logs.'],
    lastVerifiedAgainst: BASELINE,
    nodes: [
      {
        id: 'sec-status',
        kind: 'decision',
        title: 'HTTP 401 vs. HTTP 403 Classification',
        questionOrObservation: 'Did the endpoint return HTTP 401 or HTTP 403?',
        contextAndInstructions: 'Check HTTP response status in Browser DevTools or client logs.',
        responsibleComponent: 'SecurityConfig',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 1, 200, 'security'),
        ],
        branches: [
          { id: 'b-sec-401', label: 'HTTP 401 — Unauthenticated', nextNodeId: 't-sec-401' },
          { id: 'b-sec-403', label: 'HTTP 403 — Forbidden / CSRF / Role / Isolation', nextNodeId: 'sec-403-method' },
        ],
      },
      {
        id: 'sec-403-method',
        kind: 'decision',
        title: 'CSRF Token vs. RBAC / Project Isolation',
        questionOrObservation: 'Do GET requests succeed while state-changing POST/PUT/DELETE requests fail with 403?',
        contextAndInstructions: 'Check if X-XSRF-TOKEN header is present on mutating requests (injected by client.ts after AuthContext CSRF priming).',
        responsibleComponent: 'client.ts',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('frontend/src/api/client.ts', 'X-XSRF-TOKEN', 135, 160),
          sref('frontend/src/context/AuthContext.tsx', 'AuthContext', 15, 65),
        ],
        branches: [
          { id: 'b-sec-csrf', label: 'Only mutating requests fail — missing/stale CSRF cookie', nextNodeId: 't-sec-csrf' },
          { id: 'b-sec-rbac', label: 'GET also fails 403 — Role or Project Isolation', nextNodeId: 't-sec-rbac' },
        ],
      },
      {
        id: 't-sec-401',
        kind: 'terminal',
        title: 'Session Cookie or API Token Authentication Failure',
        questionOrObservation: 'Principal could not be authenticated.',
        responsibleComponent: 'BrowserCookiePolicy',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/security/BrowserCookiePolicy.java', 'BrowserCookiePolicy', 1, 75, 'security'),
        ],
        outcome: {
          likelyFailureLocation: 'Expired session cookie, Secure/SameSite cookie mismatch over HTTP, or invalid OAT token',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['BrowserCookiePolicy controls Secure/SameSite attributes; SecurityConfig requires valid auth'],
          possibleCauses: ['Session expired', 'Secure cookie configured when testing over plain HTTP'],
          recommendedRemediation: [
            'Re-authenticate via /login',
            'Verify session cookie Secure flag matches HTTPS vs HTTP local dev setup',
          ],
          recoveryVerification: ['/api/auth/me returns 200 OK with user identity'],
        },
      },
      {
        id: 't-sec-csrf',
        kind: 'terminal',
        title: 'CSRF Validation Failure (X-XSRF-TOKEN)',
        questionOrObservation: 'State-changing request rejected for missing or mismatched CSRF token.',
        responsibleComponent: 'AuthContext',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('frontend/src/api/client.ts', 'X-XSRF-TOKEN', 135, 160),
        ],
        outcome: {
          likelyFailureLocation: 'Missing XSRF-TOKEN cookie or X-XSRF-TOKEN header on mutating request',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['client.ts reads XSRF-TOKEN cookie and sets X-XSRF-TOKEN header'],
          possibleCauses: ['Custom fetch call bypassed client.ts', 'Cookie blocked by cross-origin/SameSite policy'],
          recommendedRemediation: [
            'Ensure API calls use client.ts and CORS allowed-origins matches the UI origin',
          ],
          recoveryVerification: ['Mutating POST/PUT/DELETE succeeds with 2xx'],
        },
      },
      {
        id: 't-sec-rbac',
        kind: 'terminal',
        title: 'RBAC Role or Project Isolation Denial',
        questionOrObservation: 'Authenticated user lacks required role or project membership.',
        responsibleComponent: 'SecurityConfig',
        evidenceStatus: 'verified-source',
        sourceReferences: [
          sref('backend/src/main/java/com/openautomate/config/SecurityConfig.java', 'SecurityConfig', 140, 210, 'security'),
        ],
        outcome: {
          likelyFailureLocation: 'Missing ADMIN/DEV_ADMIN role or missing ProjectMembership',
          evidenceStatus: 'verified-source',
          supportingEvidence: ['SecurityConfig and project membership guards enforce least-privilege access'],
          possibleCauses: ['User lacks DEV_ADMIN/ADMIN role for admin route', 'User is not a member of the target project'],
          recommendedRemediation: [
            'Verify user role and project membership in Admin User/Project Management',
          ],
          recoveryVerification: ['Authorized user accesses the endpoint with 200 OK'],
        },
      },
    ],
  },
];
