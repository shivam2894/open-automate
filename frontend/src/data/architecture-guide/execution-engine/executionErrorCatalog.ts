import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type { ExecutionErrorCategory, RetryPolicyInfo } from './executionEngineTypes';

export const RETRY_POLICIES: readonly RetryPolicyInfo[] = [
  {
    id: 'retry-locator-browser',
    layer: 'Browser Action / Locator',
    title: 'Locator Candidate Fallback & Playwright Action Timeout',
    mechanism: 'PlaywrightLocatorResolver tries enabled TestObjectLocators in priority order using waitFor(ATTACHED); Playwright actions wait up to timeoutMs for actionability.',
    limitsAndBackoff: 'perLocatorTimeoutMs = Math.max(1000, Math.min(4000, overallTimeoutMs / enabledCount)).',
    bypassOrFatalConditions: 'NO_ENABLED_LOCATORS, AMBIGUOUS (count > 1 with requireUnique), or Playwright Target closed.',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java',
        symbol: 'PlaywrightLocatorResolver.resolveInDocumentRoot',
        lineRange: { start: 167, end: 238 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'retry-step-block',
    layer: 'Step / Block (RetryNode)',
    title: 'AST RetryNodeExecutor (In-Flow Block Retry)',
    mechanism: 'Wraps a child TestNode sequence and re-executes on ABORT_FAILED while saving/restoring FlowExecutionContext abort state.',
    limitsAndBackoff: 'MAX_ATTEMPTS_LIMIT = 10; exponential or fixed backoff capped at MAX_BACKOFF_MS = 30,000ms and remainingDeadlineMs.',
    bypassOrFatalConditions: 'FatalFailureClassifier.isFatal() (USER_CANCELLED, WORKER_FENCED, LEASE_FENCED, DEADLINE_EXCEEDED, BROWSER_CRASHED) or retryOnReasons mismatch.',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/flow/RetryNodeExecutor.java',
        symbol: 'RetryNodeExecutor.execute',
        lineRange: { start: 17, end: 261 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'retry-local-execution',
    layer: 'Execution (Local)',
    title: 'Local Execution (No Automatic Execution-Level Retry)',
    mechanism: 'ExecutionService does not auto-retry failed local executions; ExecutionRecoveryService transitions expired local runs to ERROR (UNCONFIRMED_TIMEOUT).',
    limitsAndBackoff: '0 automatic execution retries.',
    bypassOrFatalConditions: 'Skips distributed Grid executions (delegated to Grid recovery).',
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionRecoveryService.java',
        symbol: 'ExecutionRecoveryService.recoverExpiredExecutions',
        lineRange: { start: 235, end: 265 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
  },
  {
    id: 'retry-grid-assignment',
    layer: 'Grid Assignment',
    title: 'Grid Assignment Reject & Lease-Expiry Requeue',
    mechanism: 'ExecutionDispatchService.rejectAssignment() and GridExecutionRecoveryService requeue unstarted/retryable Grid assignments with claimGeneration fencing.',
    limitsAndBackoff: 'Max attempts = 3; delay = 5 * 3^(attempts - 1) seconds (5s, 15s, 45s); then DEAD_LETTER + ERROR.',
    bypassOrFatalConditions: 'Started RUNNING runs silent >30s transition to ERROR (OUTCOME_UNKNOWN) with zero blind redispatch.',
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/service/grid/GridExecutionRecoveryService.java',
        symbol: 'GridExecutionRecoveryService',
        lineRange: { start: 327, end: 460 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
  },
];

export const EXECUTION_ERROR_CATEGORIES: readonly ExecutionErrorCategory[] = [
  {
    id: 'err-locator-failure',
    category: 'Locator Resolution Failure / Timeout',
    detectionPoint: 'PlaywrightLocatorResolver.resolve() -> StepExecutor.executeStep()',
    exceptionHandling: 'Throws LocatorResolutionException with LocatorAttempt list; mapped to StepExecutionStatus.FAILED.',
    retryEligible: true,
    retryPolicyId: 'retry-locator-browser',
    resultRecording: 'StepExecutionResult (FAILED) with diagnostic + LocatorAttempts; rev=2 emitted to FlowTelemetrySink.',
    artifactBehavior: 'Captures FAILURE screenshot (Local & Grid) and retains trace.zip on failure.',
    finalStatus: 'FAILED (unless caught by TryCatchNode or retried by RetryNode)',
    relatedStage4SequenceId: 'seq-playwright-telemetry',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/PlaywrightLocatorResolver.java',
        symbol: 'PlaywrightLocatorResolver.resolve',
        lineRange: { start: 54, end: 238 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/execution/PlaywrightLocatorResolverTest.java',
        suiteName: 'PlaywrightLocatorResolverTest',
        scope: 'backend',
        verifies: 'Locator timeout and attempt diagnostics',
      },
    ],
  },
  {
    id: 'err-in-flight-uncertain',
    category: 'In-Flight PlaywrightException (Uncertain Action)',
    detectionPoint: 'StepExecutor.executeStep() when currentPhase == DISPATCHED_IN_FLIGHT',
    exceptionHandling: 'PlaywrightErrorClassifier classifies exception; isNonIdempotent(step) sets StepExecutionResult.uncertain = true.',
    retryEligible: true,
    retryPolicyId: 'retry-step-block',
    resultRecording: 'StepExecutionResult marked uncertain=true so operators know a side-effect (e.g. CLICK) may have occurred.',
    artifactBehavior: 'Captures failure screenshot + consoleErrors.',
    finalStatus: 'FAILED or ERROR',
    relatedStage4SequenceId: 'seq-playwright-telemetry',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/StepExecutor.java',
        symbol: 'StepExecutor.executeStep',
        lineRange: { start: 798, end: 843 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/PlaywrightErrorClassifier.java',
        symbol: 'PlaywrightErrorClassifier.classify',
        lineRange: { start: 21, end: 72 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [],
  },
  {
    id: 'err-fatal-cancel-fence',
    category: 'Cancellation, Lease Fencing & Deadline Exceeded',
    detectionPoint: 'ExecutionGuard.isCancelled() / isFenced() / isDeadlineExceeded()',
    exceptionHandling: 'FatalFailureClassifier.isFatal() returns true — bypasses both RetryNode and TryCatchNode catch blocks.',
    retryEligible: false,
    resultRecording: 'Remaining sibling nodes emitted as SKIPPED (EXECUTION_CANCELLED or LEASE_FENCED).',
    artifactBehavior: 'Grid skips /complete if fenced; uploads artifacts only if not fenced.',
    finalStatus: 'CANCELLED (or ERROR on UNCONFIRMED_TIMEOUT)',
    relatedStage4SequenceId: 'seq-execution-cancellation',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/flow/FatalFailureClassifier.java',
        symbol: 'FatalFailureClassifier.isFatal',
        lineRange: { start: 13, end: 55 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'worker/src/test/java/com/openautomate/worker/execution/RemoteExecutionCancellationHardeningTest.java',
        suiteName: 'RemoteExecutionCancellationHardeningTest',
        scope: 'worker',
        verifies: 'Fatal bypass and clean cancellation teardown',
      },
    ],
  },
  {
    id: 'err-video-finalization',
    category: 'Video Artifact Finalization Failure',
    detectionPoint: 'BrowserVideoManager.finalizeVideos() after BrowserContext.close()',
    exceptionHandling: 'Rule 1: if steps already failed (hadFailure), step failure wins. Rule 2: if all steps passed, flips execution to FAILED (ARTIFACT_FINALIZATION_FAILURE).',
    retryEligible: false,
    resultRecording: 'Updates last StepExecutionResult or appends synthetic "Video Finalization" step.',
    artifactBehavior: 'Missing or 0-byte video.webm triggers failure.',
    finalStatus: 'FAILED (ARTIFACT_FINALIZATION_FAILURE)',
    relatedStage4SequenceId: 'seq-execution-finalization',
    sourceRefs: [
      {
        path: 'worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java',
        symbol: 'RemoteExecutionRunner.executeAssignmentInternal',
        lineRange: { start: 1091, end: 1129 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/execution/VideoArtifactLifecycleTest.java',
        suiteName: 'VideoArtifactLifecycleTest',
        scope: 'backend',
        verifies: 'Video failure precedence rules',
      },
    ],
  },
  {
    id: 'err-grid-worker-loss',
    category: 'Grid Start Timeout & Worker Crash Recovery',
    detectionPoint: 'RemoteExecutionRunner (/start timeout) or StaleExecutionAssignmentSweeperTask (>30s silent)',
    exceptionHandling: 'Unstarted DISPATCHED -> requeued (5s/15s/45s up to 3 attempts). Started RUNNING >30s silent -> ERROR (OUTCOME_UNKNOWN).',
    retryEligible: true,
    retryPolicyId: 'retry-grid-assignment',
    resultRecording: 'claimGeneration incremented to fence any late zombie worker.',
    artifactBehavior: 'Stale staging directories cleaned on worker restart.',
    finalStatus: 'QUEUED (reassigned) or ERROR (DEAD_LETTER / OUTCOME_UNKNOWN)',
    relatedStage4SequenceId: 'seq-worker-crash-recovery',
    sourceRefs: [
      {
        path: 'backend/src/main/java/com/openautomate/service/grid/StaleExecutionAssignmentSweeperTask.java',
        symbol: 'StaleExecutionAssignmentSweeperTask',
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/controller/GridRecoveryConcurrencyIntegrationTest.java',
        suiteName: 'GridRecoveryConcurrencyIntegrationTest',
        scope: 'backend',
        verifies: 'Unstarted reclaim vs interrupted ERROR',
      },
    ],
  },
];
