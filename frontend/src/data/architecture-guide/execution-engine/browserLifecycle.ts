import { STAGE_0_BASELINE_SHA } from '../sourceLinks';
import type { BrowserLifecycleEvent } from './executionEngineTypes';

export const BROWSER_LIFECYCLE_EVENTS: readonly BrowserLifecycleEvent[] = [
  {
    id: 'bl-1-playwright-create',
    order: 1,
    title: 'Playwright Initialization & Browser Type Resolution',
    owner: 'ExecutionService (Local)',
    description: 'Caller (ExecutionService L1683 or RemoteExecutionRunner L326) invokes Playwright.create() and resolves CHROMIUM, FIREFOX, or WEBKIT via BrowserEngine.resolveBrowserType(playwright).',
    cleanupResponsibility: 'Caller owns playwright.close() in finally.',
    failurePath: 'Throws PlaywrightException -> transitions execution to ERROR before BrowserSessionContext is created.',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/model/execution/BrowserEngine.java',
        symbol: 'BrowserEngine.resolveBrowserType',
        lineRange: { start: 33, end: 42 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'entity',
      },
      {
        path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionService.java',
        symbol: 'ExecutionService.runExecution',
        lineRange: { start: 1683, end: 1690 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'worker/src/test/java/com/openautomate/worker/execution/BrowserEngineVerificationTest.java',
        suiteName: 'BrowserEngineVerificationTest',
        scope: 'worker',
        verifies: 'Chromium, Firefox, and WebKit browser engine resolution',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'bl-2-browser-context',
    order: 2,
    title: 'Browser Launch, BrowserContext & Tracing Start',
    owner: 'RemoteExecutionRunner (Grid)',
    description: 'Caller launches Browser (headless, slowMoMs), creates isolated BrowserContext (with 1280x720 recordVideoDir if recordVideo=true), sets defaultTimeout(timeoutMs), and starts Playwright Tracing if enabled.',
    cleanupResponsibility: 'Caller stops tracing and closes BrowserContext before video finalization.',
    failurePath: 'Browser launch or context creation failure -> jumps to finally cleanup and marks execution ERROR.',
    sourceRefs: [
      {
        path: 'worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java',
        symbol: 'RemoteExecutionRunner.executeAssignmentInternal',
        lineRange: { start: 314, end: 355 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/execution/PlaywrightBrowserMatrixIntegrationTest.java',
        suiteName: 'PlaywrightBrowserMatrixIntegrationTest',
        scope: 'backend',
        verifies: 'Cross-browser context creation and isolation',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'bl-3-session-context',
    order: 3,
    title: 'Initial Page & BrowserSessionContext Registration',
    owner: 'BrowserSessionContext (Shared)',
    description: 'Caller creates initialPage = context.newPage() and wraps it in BrowserSessionContext, which initializes BrowserTabManager ("main"), BrowserDialogManager, BrowserFrameManager, DownloadArtifactSink, BrowserVideoManager (injecting synthetic DOM cursor #__oa_video_cursor__ + click ripple when recordVideo=true), and ConsoleMessageCollector.',
    cleanupResponsibility: 'BrowserSessionContext.close() disarms dialogs, clears frame stack, clears route registry, and detaches console listeners.',
    failurePath: 'Unexpected page closure triggers BrowserTabManager.onPageClosed() deterministic active-tab reversion.',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java',
        symbol: 'BrowserSessionContext',
        lineRange: { start: 46, end: 95 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/ConsoleMessageCollectorTest.java',
        suiteName: 'ConsoleMessageCollectorTest',
        scope: 'execution-core',
        verifies: 'Context/page console listener attachment and preferential error retention',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'bl-4-tabs-frames-dialogs',
    order: 4,
    title: 'Multi-Tab, Frame Stack & Dialog Lifecycle During Steps',
    owner: 'BrowserSessionContext (Shared)',
    description: 'Popups automatically register as tab-N + video-popup-N.webm; BrowserFrameManager clears/truncates frame stacks on navigation/detach; BrowserDialogManager handles armed expectations or auto-accepts alerts / auto-dismisses confirms.',
    cleanupResponsibility: 'Per-tab listeners detach on page.onClose and BrowserSessionContext.close().',
    failurePath: 'AMBIGUOUS_TAB_SELECTION, TAB_NOT_FOUND, or DIALOG_TYPE_MISMATCH fails the active step cleanly.',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/BrowserTabManager.java',
        symbol: 'BrowserTabManager.onPageClosed',
        lineRange: { start: 85, end: 128 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/BrowserFrameManager.java',
        symbol: 'BrowserFrameManager.executeFrameSwitch',
        lineRange: { start: 293, end: 428 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'execution-core/src/test/java/com/openautomate/service/execution/BrowserFrameManagerTest.java',
        suiteName: 'BrowserFrameManagerTest',
        scope: 'execution-core',
        verifies: 'Frame stack navigation epoch safety',
      },
    ],
    evidenceStatus: 'verified',
  },
  {
    id: 'bl-5-teardown-video',
    order: 5,
    title: 'Trace Export, Context Closure & Video Finalization',
    owner: 'Playwright Runtime',
    description: 'In finally: stop/save trace.zip, close Page and BrowserContext (required before Playwright flushes .webm), then call BrowserVideoManager.finalizeVideos() to copy video.webm & video-popup-N.webm.',
    cleanupResponsibility: 'Caller closes Browser and Playwright after video finalization, then deletes staging temp directories.',
    failurePath: 'If recordVideo=true and video.webm is missing/0-byte or upload fails, execution marks FAILED (ARTIFACT_FINALIZATION_FAILURE) unless a step already failed. Local cancellation watchdog marks UNCONFIRMED_TIMEOUT if cleanup hangs.',
    sourceRefs: [
      {
        path: 'execution-core/src/main/java/com/openautomate/service/execution/BrowserVideoManager.java',
        symbol: 'BrowserVideoManager.finalizeVideos',
        lineRange: { start: 172, end: 254 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
      {
        path: 'backend/src/main/java/com/openautomate/service/execution/ExecutionService.java',
        symbol: 'ExecutionService.runExecution',
        lineRange: { start: 1849, end: 1978 },
        commitSha: STAGE_0_BASELINE_SHA,
        referenceType: 'service',
      },
    ],
    testRefs: [
      {
        path: 'backend/src/test/java/com/openautomate/service/execution/VideoArtifactLifecycleTest.java',
        suiteName: 'VideoArtifactLifecycleTest',
        scope: 'backend',
        verifies: 'Context close -> video finalization order and failure precedence',
      },
    ],
    evidenceStatus: 'verified',
  },
];
