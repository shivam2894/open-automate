import { VisualPreviewId } from '../types';

export interface HighlightBox {
  top: number;
  left: number;
  width: number;
  height: number;
}

export interface TargetHighlight extends HighlightBox {
  /** Optional per-step screenshot override when a step in a guide belongs to a different screen/modal/block. */
  imageSrc?: string;
}

export interface ScreenshotPreviewConfig {
  imageSrc: string;
  title: string;
  defaultBox: HighlightBox;
  targets: Record<string, TargetHighlight>;
}

export const SCREENSHOT_PREVIEW_MANIFEST: Record<VisualPreviewId, ScreenshotPreviewConfig> = {
  'welcome-workspace': {
    imageSrc: '/feature-explorer/screens/projects-shell.png',
    title: 'OpenAutomate Workspace & Browser Extension Pairing',
    defaultBox: { top: 0.5, left: 0.5, width: 17.5, height: 99 },
    targets: {
      'sidebar-projects': { top: 0.5, left: 0.5, width: 17.5, height: 99 },
      'topbar-extension-pill': { top: 1.3, left: 73.6, width: 8.9, height: 3.1 },
      'pair-extension-btn': {
        imageSrc: '/feature-explorer/screens/extension-pairing-modal.png',
        top: 84.8,
        left: 54.4,
        width: 8.5,
        height: 4.5,
      },
      'accept-pairing-btn': {
        imageSrc: '/feature-explorer/screens/extension-pairing-popup.png',
        top: 23.5,
        left: 73.6,
        width: 12.8,
        height: 3.5,
      },
      'paired-active-card': {
        imageSrc: '/feature-explorer/screens/extension-paired-active.png',
        top: 40.5,
        left: 36.8,
        width: 26.2,
        height: 11.2,
      },
      'open-workspace-btn': { top: 54.2, left: 21.7, width: 18.9, height: 3.5 },
    },
  },
  'projects-create': {
    imageSrc: '/feature-explorer/screens/create-project-modal.png',
    title: 'Projects Workspace & Create New Project',
    defaultBox: { top: 19.0, left: 3.7, width: 92.6, height: 5.9 },
    targets: {
      'projects-new-btn': {
        imageSrc: '/feature-explorer/screens/projects-shell.png',
        top: 12.2,
        left: 88.0,
        width: 9.8,
        height: 4.2,
      },
      'projects-name-input': { top: 19.0, left: 3.7, width: 92.6, height: 5.9 },
      'projects-submit-btn': { top: 91.9, left: 74.4, width: 21.9, height: 4.5 },
      'projects-import-btn': {
        imageSrc: '/feature-explorer/screens/projects-shell.png',
        top: 12.2,
        left: 76.8,
        width: 10.5,
        height: 4.2,
      },
      'projects-import-git': {
        imageSrc: '/feature-explorer/screens/import-project-git.png',
        top: 19.3,
        left: 5.2,
        width: 44.1,
        height: 5.3,
      },
      'projects-import-zip': {
        imageSrc: '/feature-explorer/screens/import-project-zip.png',
        top: 18.3,
        left: 50.7,
        width: 44.1,
        height: 5.0,
      },
    },
  },
  'web-spy-inspect': {
    imageSrc: '/feature-explorer/screens/web-spy-1-launch.png',
    title: 'Web Spy / Object Spy — Live Inspection & Staging Workflow',
    defaultBox: { top: 28.8, left: 17.3, width: 69.6, height: 4.2 },
    targets: {
      'spy-url-input': { top: 28.8, left: 17.3, width: 69.6, height: 4.2 },
      'spy-start-btn': { top: 28.8, left: 87.3, width: 9.6, height: 4.2 },
      'spy-hud-spying': {
        imageSrc: '/feature-explorer/screens/web-spy-2-hud.png',
        top: 1.5,
        left: 0.8,
        width: 15.2,
        height: 11.2,
      },
      'spy-captured-element': {
        imageSrc: '/feature-explorer/screens/web-spy-3-captured.png',
        top: 12.0,
        left: 41.5,
        width: 17.0,
        height: 8.0,
      },
      'spy-locator-list': {
        imageSrc: '/feature-explorer/screens/web-spy-4-candidates.png',
        top: 30.8,
        left: 50.5,
        width: 48.0,
        height: 37.5,
      },
      'spy-stage-btn': {
        imageSrc: '/feature-explorer/screens/web-spy-5-staged.png',
        top: 86.5,
        left: 50.5,
        width: 48.0,
        height: 12.0,
      },
      'spy-reinspect-btn': {
        imageSrc: '/feature-explorer/screens/web-spy-6-reinspect.png',
        top: 1.5,
        left: 0.8,
        width: 15.2,
        height: 14.5,
      },
      'spy-save-all-btn': {
        imageSrc: '/feature-explorer/screens/web-spy-7-save-all.png',
        top: 80.5,
        left: 87.6,
        width: 6.8,
        height: 3.6,
      },
      'spy-saved-banner': {
        imageSrc: '/feature-explorer/screens/web-spy-8-saved.png',
        top: 18.0,
        left: 15.1,
        width: 82.8,
        height: 5.0,
      },
    },
  },
  'web-recorder-capture': {
    imageSrc: '/feature-explorer/screens/web-rec-1-launch.png',
    title: 'Web Recorder — Live Browser Recording & Import',
    defaultBox: { top: 39.8, left: 16.0, width: 45.7, height: 4.5 },
    targets: {
      'rec-url-input': { top: 39.8, left: 16.0, width: 45.7, height: 4.5 },
      'rec-start-btn': { top: 46.8, left: 16.0, width: 15.6, height: 4.3 },
      'rec-hud-bar': {
        imageSrc: '/feature-explorer/screens/web-rec-2-hud.png',
        top: 2.0,
        left: 77.8,
        width: 21.5,
        height: 9.0,
      },
      'rec-stop-btn': {
        imageSrc: '/feature-explorer/screens/web-rec-3-review.png',
        top: 41.0,
        left: 15.0,
        width: 55.8,
        height: 41.0,
      },
      'rec-import-btn': {
        imageSrc: '/feature-explorer/screens/web-rec-3-review.png',
        top: 90.0,
        left: 72.2,
        width: 25.0,
        height: 6.5,
      },
      'rec-test-card': {
        imageSrc: '/feature-explorer/screens/web-rec-4-list.png',
        top: 41.0,
        left: 14.5,
        width: 40.5,
        height: 33.5,
      },
      'rec-run-btn': {
        imageSrc: '/feature-explorer/screens/web-rec-5-editor.png',
        top: 8.8,
        left: 94.5,
        width: 4.2,
        height: 4.0,
      },
    },
  },
  'editor-action-step': {
    imageSrc: '/feature-explorer/screens/tce-1-action-dropdown.jpg',
    title: 'Test Case Editor — Adding, Configuring & Validating Steps',
    defaultBox: { top: 17.5, left: 48.2, width: 5.5, height: 3.4 },
    targets: {
      'editor-add-step-btn': { top: 17.5, left: 48.2, width: 5.5, height: 3.4 },
      'editor-action-select': { top: 34.0, left: 15.2, width: 27.0, height: 56.5 },
      'editor-target-select': {
        imageSrc: '/feature-explorer/screens/tce-2-target-dropdown.jpg',
        top: 34.0,
        left: 42.5,
        width: 27.0,
        height: 46.0,
      },
      'editor-validate-btn': {
        imageSrc: '/feature-explorer/screens/tce-3-validate-passed.jpg',
        top: 11.2,
        left: 67.2,
        width: 7.5,
        height: 4.4,
      },
      'editor-save-btn': {
        imageSrc: '/feature-explorer/screens/tce-4-saved-execute.jpg',
        top: 11.2,
        left: 75.0,
        width: 22.4,
        height: 4.4,
      },
    },
  },
  'editor-if-condition': {
    imageSrc: '/feature-explorer/screens/editor-if-block.png',
    title: 'Test Case Editor — Conditional IF / ELSE IF / ELSE Block',
    defaultBox: { top: 1.0, left: 1.0, width: 98.0, height: 98.0 },
    targets: {
      'if-add-block-btn': {
        imageSrc: '/feature-explorer/screens/test-case-editor.png',
        top: 53.5,
        left: 31.8,
        width: 10.2,
        height: 3.6,
      },
      'if-predicate-select': { top: 29.3, left: 3.7, width: 30.3, height: 4.6 },
      'if-logical-op': { top: 16.5, left: 2.7, width: 8.2, height: 3.7 },
      'if-inner-add-step': { top: 61.8, left: 3.9, width: 8.1, height: 3.4 },
      'if-add-else-btn': { top: 93.8, left: 1.5, width: 9.7, height: 3.7 },
    },
  },
  'execution-results': {
    imageSrc: '/feature-explorer/screens/running-results/1.jpg',
    title: 'Running Tests & Reading Results',
    defaultBox: { top: 10.6, left: 69.3, width: 13.8, height: 4.5 },
    targets: {
      // Step 1 (1.jpg): Test Cases page - Execution Settings & Run button
      'res-exec-settings-btn': {
        imageSrc: '/feature-explorer/screens/running-results/1.jpg',
        top: 10.6,
        left: 69.3,
        width: 13.8,
        height: 4.5,
      },
      'res-run-play-btn': {
        imageSrc: '/feature-explorer/screens/running-results/1.jpg',
        top: 42.6,
        left: 48.2,
        width: 2.3,
        height: 4.4,
      },
      // Step 2 (2.jpg): Execution & Evidence Settings modal
      'res-settings-engine-trace': {
        imageSrc: '/feature-explorer/screens/running-results/2.jpg',
        top: 13.0,
        left: 2.5,
        width: 45.0,
        height: 32.0,
      },
      'res-settings-screenshots': {
        imageSrc: '/feature-explorer/screens/running-results/2.jpg',
        top: 46.5,
        left: 2.5,
        width: 45.0,
        height: 35.0,
      },
      'res-settings-video-preview': {
        imageSrc: '/feature-explorer/screens/running-results/2.jpg',
        top: 45.5,
        left: 52.0,
        width: 45.5,
        height: 43.0,
      },
      'res-settings-done-btn': {
        imageSrc: '/feature-explorer/screens/running-results/2.jpg',
        top: 93.0,
        left: 90.8,
        width: 6.5,
        height: 4.2,
      },
      // Step 3 (3.jpg): Queued Execution modal
      'res-queued-badge': {
        imageSrc: '/feature-explorer/screens/running-results/3.jpg',
        top: 4.5,
        left: 32.0,
        width: 7.8,
        height: 4.2,
      },
      'res-queued-settings': {
        imageSrc: '/feature-explorer/screens/running-results/3.jpg',
        top: 39.8,
        left: 3.0,
        width: 94.0,
        height: 11.5,
      },
      'res-queued-fleet-box': {
        imageSrc: '/feature-explorer/screens/running-results/3.jpg',
        top: 53.5,
        left: 3.0,
        width: 94.0,
        height: 33.5,
      },
      // Step 4 (4.jpg): Completed summary, slowest steps, and evidence bar
      'res-step-breakdown': {
        imageSrc: '/feature-explorer/screens/running-results/4.jpg',
        top: 10.5,
        left: 2.5,
        width: 95.0,
        height: 35.0,
      },
      'res-view-trace-btn': {
        imageSrc: '/feature-explorer/screens/running-results/4.jpg',
        top: 58.0,
        left: 2.5,
        width: 95.0,
        height: 16.5,
      },
      // Step 5 (5.jpg): Video recording player & actions
      'res-video-actions': {
        imageSrc: '/feature-explorer/screens/running-results/5.jpg',
        top: 3.0,
        left: 63.0,
        width: 34.5,
        height: 7.0,
      },
      'res-video-local-path': {
        imageSrc: '/feature-explorer/screens/running-results/5.jpg',
        top: 86.5,
        left: 3.0,
        width: 93.5,
        height: 7.5,
      },
      // Step 6 (6.jpg): Saving local storage path reference
      'res-local-ref-saved': {
        imageSrc: '/feature-explorer/screens/running-results/6.jpg',
        top: 86.5,
        left: 3.0,
        width: 94.0,
        height: 7.0,
      },
      // Step 7 (7.jpg): Confirming Delete Server Video
      'res-video-delete-confirm': {
        imageSrc: '/feature-explorer/screens/running-results/7.jpg',
        top: 49.5,
        left: 67.5,
        width: 26.5,
        height: 7.5,
      },
      // Step 8 (8.jpg): Video deleted from server, local reference preserved
      'res-video-deleted-card': {
        imageSrc: '/feature-explorer/screens/running-results/8.jpg',
        top: 48.0,
        left: 3.5,
        width: 93.0,
        height: 34.5,
      },
      // Step 9 (9.jpg): Playwright Trace Viewer modal
      'res-trace-timeline': {
        imageSrc: '/feature-explorer/screens/running-results/9.jpg',
        top: 12.0,
        left: 1.0,
        width: 98.0,
        height: 13.0,
      },
      'res-trace-snapshots': {
        imageSrc: '/feature-explorer/screens/running-results/9.jpg',
        top: 25.5,
        left: 1.0,
        width: 98.0,
        height: 43.0,
      },
      'res-trace-tabs': {
        imageSrc: '/feature-explorer/screens/running-results/9.jpg',
        top: 69.0,
        left: 1.0,
        width: 98.0,
        height: 30.0,
      },
      // Step 10 (10.jpg): Browser Console & Error Telemetry
      'res-console-levels': {
        imageSrc: '/feature-explorer/screens/running-results/10.jpg',
        top: 32.5,
        left: 58.5,
        width: 36.5,
        height: 6.0,
      },
      'res-console-search': {
        imageSrc: '/feature-explorer/screens/running-results/10.jpg',
        top: 40.5,
        left: 4.5,
        width: 91.0,
        height: 6.5,
      },
      'res-console-rows': {
        imageSrc: '/feature-explorer/screens/running-results/10.jpg',
        top: 48.5,
        left: 4.5,
        width: 90.0,
        height: 42.0,
      },
      // Step 11 (11.jpg): Execution History (covering the 3 red boxes completely)
      'res-history-sidebar': {
        imageSrc: '/feature-explorer/screens/running-results/11.jpg',
        top: 91.7,
        left: 0.1,
        width: 12.8,
        height: 5.1,
      },
      'res-status-badge': {
        imageSrc: '/feature-explorer/screens/running-results/11.jpg',
        top: 26.7,
        left: 28.0,
        width: 4.2,
        height: 4.1,
      },
      'res-history-view-report': {
        imageSrc: '/feature-explorer/screens/running-results/11.jpg',
        top: 27.1,
        left: 91.0,
        width: 8.3,
        height: 7.0,
      },
      // Step 12 (12.png): Standalone HTML Report (PASSED)
      'res-html-passed-summary': {
        imageSrc: '/feature-explorer/screens/running-results/12.png',
        top: 7.0,
        left: 16.5,
        width: 67.0,
        height: 22.0,
      },
      'res-html-passed-steps': {
        imageSrc: '/feature-explorer/screens/running-results/12.png',
        top: 59.0,
        left: 16.5,
        width: 67.0,
        height: 36.0,
      },
      // Step 13 (13.png): Standalone HTML Report (FAILED)
      'res-html-failed-banner': {
        imageSrc: '/feature-explorer/screens/running-results/13.png',
        top: 29.0,
        left: 16.5,
        width: 67.0,
        height: 18.0,
      },
      'res-step-row': {
        imageSrc: '/feature-explorer/screens/running-results/13.png',
        top: 58.0,
        left: 16.5,
        width: 67.0,
        height: 38.0,
      },
    },
  },
  'object-repository-manage': {
    imageSrc: '/feature-explorer/screens/object-repository/1.jpg',
    title: 'Object Repository',
    defaultBox: { top: 20.3, left: 14.5, width: 17.7, height: 6.4 },
    targets: {
      // Step 1 (1.jpg): Search, category filter, and card actions (View, Edit, Delete)
      'obj-toolbar': {
        imageSrc: '/feature-explorer/screens/object-repository/1.jpg',
        top: 20.3,
        left: 14.5,
        width: 17.7,
        height: 6.4,
      },
      'obj-category-filter': {
        imageSrc: '/feature-explorer/screens/object-repository/1.jpg',
        top: 21.0,
        left: 32.5,
        width: 8.2,
        height: 4.8,
      },
      'obj-card-actions': {
        imageSrc: '/feature-explorer/screens/object-repository/1.jpg',
        top: 46.2,
        left: 50.2,
        width: 5.5,
        height: 3.5,
      },
      // Step 2 (2.jpg): + New Object button
      'obj-create-btn': {
        imageSrc: '/feature-explorer/screens/object-repository/2.jpg',
        top: 10.0,
        left: 91.4,
        width: 7.5,
        height: 5.8,
      },
      // Step 3 (3.jpg): New Web Object modal
      'obj-new-identity': {
        imageSrc: '/feature-explorer/screens/object-repository/3.jpg',
        top: 11.5,
        left: 4.0,
        width: 92.0,
        height: 26.5,
      },
      'obj-strategy-list': {
        imageSrc: '/feature-explorer/screens/object-repository/3.jpg',
        top: 57.5,
        left: 4.0,
        width: 92.0,
        height: 25.0,
      },
      'obj-create-submit': {
        imageSrc: '/feature-explorer/screens/object-repository/3.jpg',
        top: 88.0,
        left: 72.5,
        width: 22.0,
        height: 6.5,
      },
      // Step 4 (4.jpg): Edit Web Object prioritized fallback locators
      'obj-cascade-badge': {
        imageSrc: '/feature-explorer/screens/object-repository/4.jpg',
        top: 51.0,
        left: 4.0,
        width: 90.0,
        height: 18.0,
      },
      'obj-fallback-locators': {
        imageSrc: '/feature-explorer/screens/object-repository/4.jpg',
        top: 69.5,
        left: 4.0,
        width: 90.0,
        height: 27.0,
      },
      // Step 5 (5.jpg): Target Scope & Explicit Frame Ancestry (covers all 3 red boxes)
      'obj-frame-context': {
        imageSrc: '/feature-explorer/screens/object-repository/5.jpg',
        top: 31.3,
        left: 53.0,
        width: 40.3,
        height: 5.5,
      },
      'obj-add-frame-btn': {
        imageSrc: '/feature-explorer/screens/object-repository/5.jpg',
        top: 42.3,
        left: 72.3,
        width: 20.8,
        height: 5.8,
      },
      'obj-frame-hierarchy': {
        imageSrc: '/feature-explorer/screens/object-repository/5.jpg',
        top: 29.2,
        left: 3.7,
        width: 90.9,
        height: 40.1,
      },
    },
  },
  'web-spy-locators': {
    imageSrc: '/feature-explorer/screens/web-spy.png',
    title: 'Web Spy — Locator Candidates & Staging',
    defaultBox: { top: 23.0, left: 2.5, width: 95.0, height: 42.0 },
    targets: {
      'spyc-url-bar': { top: 1.0, left: 73.0, width: 11.2, height: 3.6 },
      'spyc-inspected-card': { top: 23.0, left: 2.5, width: 95.0, height: 42.0 },
      'spyc-candidates': {
        imageSrc: '/feature-explorer/screens/object-edit-modal.png',
        top: 44.5,
        left: 2.8,
        width: 94.4,
        height: 52.0,
      },
      'spyc-custom-tester': {
        imageSrc: '/feature-explorer/screens/object-edit-modal.png',
        top: 51.0,
        left: 4.0,
        width: 92.0,
        height: 22.0,
      },
      'spyc-stage-save': {
        imageSrc: '/feature-explorer/screens/object-repository.png',
        top: 11.2,
        left: 85.2,
        width: 11.8,
        height: 4.2,
      },
      'spyc-session-controls': { top: 58.0, left: 74.8, width: 19.8, height: 4.2 },
    },
  },
  'web-recorder-workflow': {
    imageSrc: '/feature-explorer/screens/web-recorder.png',
    title: 'Web Recorder — Recording & Import Workflow',
    defaultBox: { top: 23.0, left: 2.5, width: 95.0, height: 42.0 },
    targets: {
      'recc-launcher': { top: 9.5, left: 2.5, width: 95.0, height: 11.0 },
      'recc-timeline': { top: 23.0, left: 2.5, width: 95.0, height: 42.0 },
      'recc-controls': { top: 55.0, left: 74.8, width: 19.8, height: 4.2 },
      'recc-step-inspect': {
        imageSrc: '/feature-explorer/screens/test-case-editor.png',
        top: 66.0,
        left: 2.5,
        width: 95.0,
        height: 16.0,
      },
      'recc-import-form': {
        imageSrc: '/feature-explorer/screens/test-case-editor.png',
        top: 19.0,
        left: 2.5,
        width: 95.0,
        height: 19.0,
      },
      'recc-saved-banner': {
        imageSrc: '/feature-explorer/screens/test-case-editor.png',
        top: 10.2,
        left: 66.5,
        width: 11.8,
        height: 4.0,
      },
    },
  },
  'execution-settings-modal': {
    imageSrc: '/feature-explorer/screens/execution-settings/1.jpg',
    title: 'Execution & Evidence Settings',
    defaultBox: { top: 11.0, left: 6.0, width: 88.0, height: 16.5 },
    targets: {
      // Step 1 (1.jpg): Browser Engine, Tracing Mode, Screenshot Capture Settings
      'set-browser-engine': {
        imageSrc: '/feature-explorer/screens/execution-settings/1.jpg',
        top: 11.0,
        left: 6.0,
        width: 88.0,
        height: 16.5,
      },
      'set-tracing-mode': {
        imageSrc: '/feature-explorer/screens/execution-settings/1.jpg',
        top: 29.0,
        left: 6.0,
        width: 88.0,
        height: 16.5,
      },
      'set-screenshots': {
        imageSrc: '/feature-explorer/screens/execution-settings/1.jpg',
        top: 47.0,
        left: 6.0,
        width: 88.0,
        height: 36.5,
      },
      // Step 2 (2.jpg): Git Revision, Grid Dispatch, Video & Console, Preview & Footer
      'set-git-revision': {
        imageSrc: '/feature-explorer/screens/execution-settings/2.jpg',
        top: 14.5,
        left: 6.0,
        width: 88.0,
        height: 15.0,
      },
      'set-grid-dispatch': {
        imageSrc: '/feature-explorer/screens/execution-settings/2.jpg',
        top: 32.0,
        left: 6.0,
        width: 88.0,
        height: 14.5,
      },
      'set-video-console': {
        imageSrc: '/feature-explorer/screens/execution-settings/2.jpg',
        top: 48.0,
        left: 6.0,
        width: 88.0,
        height: 22.0,
      },
      'set-preview-footer': {
        imageSrc: '/feature-explorer/screens/execution-settings/2.jpg',
        top: 72.0,
        left: 6.0,
        width: 88.0,
        height: 26.0,
      },
    },
  },
  'web-testing-recovery': {
    imageSrc: '/feature-explorer/screens/test-case-editor-validation.png',
    title: 'Validation & Failure Recovery',
    defaultBox: { top: 19.0, left: 2.5, width: 95.0, height: 9.0 },
    targets: {
      'trb-extension': {
        imageSrc: '/feature-explorer/screens/web-spy.png',
        top: 1.0,
        left: 73.0,
        width: 11.2,
        height: 3.6,
      },
      'trb-locator-fix': {
        imageSrc: '/feature-explorer/screens/object-edit-modal.png',
        top: 44.5,
        left: 2.8,
        width: 94.4,
        height: 52.0,
      },
      'trb-object-repair': {
        imageSrc: '/feature-explorer/screens/object-repository.png',
        top: 25.0,
        left: 2.5,
        width: 46.5,
        height: 22.0,
      },
      'trb-recorder-fix': {
        imageSrc: '/feature-explorer/screens/web-recorder.png',
        top: 23.0,
        left: 2.5,
        width: 95.0,
        height: 42.0,
      },
      'trb-settings-fix': {
        imageSrc: '/feature-explorer/screens/execution-settings-modal.png',
        top: 29.5,
        left: 3.5,
        width: 93.0,
        height: 18.0,
      },
    },
  },
  'editor-basics-validation': {
    imageSrc: '/feature-explorer/screens/test-case-editor.png',
    title: 'Test Case Editor — Toolbar, Objects & Validation',
    defaultBox: { top: 10.2, left: 54.0, width: 44.0, height: 4.2 },
    targets: {
      'tceb-hierarchy': { top: 19.0, left: 2.5, width: 95.0, height: 19.0 },
      'tceb-toolbar': { top: 10.2, left: 54.0, width: 44.0, height: 4.2 },
      'tceb-object-picker': { top: 73.0, left: 34.8, width: 30.2, height: 5.0 },
      'tceb-validation-panel': {
        imageSrc: '/feature-explorer/screens/test-case-editor-validation.png',
        top: 19.0,
        left: 2.5,
        width: 95.0,
        height: 9.0,
      },
      'tceb-validation-pass': {
        imageSrc: '/feature-explorer/screens/test-case-editor.png',
        top: 10.2,
        left: 54.5,
        width: 11.6,
        height: 4.0,
      },
      'tceb-save-btn': { top: 10.2, left: 66.5, width: 11.8, height: 4.0 },
    },
  },
  'editor-actions-interactive': {
    imageSrc: '/feature-explorer/screens/browser-actions/1.jpg',
    title: 'Browser Actions — Clicks, Typing, Forms & Widgets',
    defaultBox: { top: 86.0, left: 15.0, width: 27.5, height: 11.0 },
    targets: {
      // Step 1 (1.jpg): Navigation (Open URL)
      'actc-navigation': {
        imageSrc: '/feature-explorer/screens/browser-actions/1.jpg',
        top: 86.0,
        left: 15.0,
        width: 27.5,
        height: 11.0,
      },
      'actc-navigation-url': {
        imageSrc: '/feature-explorer/screens/browser-actions/1.jpg',
        top: 86.0,
        left: 42.5,
        width: 55.0,
        height: 11.0,
      },
      // Step 2 (2.jpg): Interaction (9 actions)
      'actc-interaction': {
        imageSrc: '/feature-explorer/screens/browser-actions/2.jpg',
        top: 23.5,
        left: 1.5,
        width: 97.0,
        height: 32.0,
      },
      'actc-interaction-drag-scroll': {
        imageSrc: '/feature-explorer/screens/browser-actions/2.jpg',
        top: 56.0,
        left: 1.5,
        width: 97.0,
        height: 18.0,
      },
      'actc-interaction-text-key': {
        imageSrc: '/feature-explorer/screens/browser-actions/2.jpg',
        top: 74.5,
        left: 1.5,
        width: 97.0,
        height: 24.5,
      },
      // Step 3 (3.jpg): Form Controls (10 actions)
      'actc-forms': {
        imageSrc: '/feature-explorer/screens/browser-actions/3.jpg',
        top: 23.0,
        left: 1.5,
        width: 97.0,
        height: 22.0,
      },
      'actc-forms-check-radio': {
        imageSrc: '/feature-explorer/screens/browser-actions/3.jpg',
        top: 45.5,
        left: 1.5,
        width: 97.0,
        height: 25.0,
      },
      'actc-forms-range-file': {
        imageSrc: '/feature-explorer/screens/browser-actions/3.jpg',
        top: 71.0,
        left: 1.5,
        width: 97.0,
        height: 28.0,
      },
      // Step 4 (4.jpg): Advanced Elements (9 actions)
      'actc-advanced-elements': {
        imageSrc: '/feature-explorer/screens/browser-actions/4.jpg',
        top: 22.5,
        left: 1.5,
        width: 97.0,
        height: 33.5,
      },
      'actc-advanced-date-table': {
        imageSrc: '/feature-explorer/screens/browser-actions/4.jpg',
        top: 56.5,
        left: 1.5,
        width: 97.0,
        height: 16.5,
      },
      'actc-advanced-tree-virtual': {
        imageSrc: '/feature-explorer/screens/browser-actions/4.jpg',
        top: 73.5,
        left: 1.5,
        width: 97.0,
        height: 25.5,
      },
    },
  },
  'editor-waits-assertions-interactive': {
    imageSrc: '/feature-explorer/screens/waits-assertions/1.jpg',
    title: 'Waits, Assertions, Tabs, Frames & Network Actions',
    defaultBox: { top: 20.0, left: 1.5, width: 97.0, height: 22.0 },
    targets: {
      // Step 1 (1.jpg): Browser Lifecycle (8 actions)
      'actw-lifecycle': {
        imageSrc: '/feature-explorer/screens/waits-assertions/1.jpg',
        top: 20.0,
        left: 1.5,
        width: 97.0,
        height: 22.0,
      },
      'actw-lifecycle-tabs': {
        imageSrc: '/feature-explorer/screens/waits-assertions/1.jpg',
        top: 42.5,
        left: 1.5,
        width: 97.0,
        height: 26.5,
      },
      'actw-lifecycle-frames-dl': {
        imageSrc: '/feature-explorer/screens/waits-assertions/1.jpg',
        top: 69.5,
        left: 1.5,
        width: 97.0,
        height: 29.5,
      },
      // Step 2 (2.jpg): Add Wait -> WAIT_UNTIL condition block
      'actw-wait-until-btn': {
        imageSrc: '/feature-explorer/screens/waits-assertions/2.jpg',
        top: 1.5,
        left: 62.5,
        width: 6.8,
        height: 4.8,
      },
      'actw-wait-until-predicates': {
        imageSrc: '/feature-explorer/screens/waits-assertions/2.jpg',
        top: 36.0,
        left: 2.0,
        width: 32.0,
        height: 62.0,
      },
      // Step 3 (3.jpg): Assertion & Verification (17 actions)
      'actw-assertions': {
        imageSrc: '/feature-explorer/screens/waits-assertions/3.jpg',
        top: 19.0,
        left: 1.0,
        width: 33.0,
        height: 67.0,
      },
      // Step 4 (4.jpg): Synchronization & Waits (13 actions)
      'actw-waits': {
        imageSrc: '/feature-explorer/screens/waits-assertions/4.jpg',
        top: 28.0,
        left: 1.0,
        width: 33.0,
        height: 46.0,
      },
      'actw-waits-params': {
        imageSrc: '/feature-explorer/screens/waits-assertions/4.jpg',
        top: 18.0,
        left: 34.0,
        width: 64.5,
        height: 15.5,
      },
      // Step 5 (5.jpg): Advanced Browser Capabilities (4 actions)
      'actw-capabilities': {
        imageSrc: '/feature-explorer/screens/waits-assertions/5.jpg',
        top: 29.5,
        left: 1.5,
        width: 97.0,
        height: 39.5,
      },
      'actw-capabilities-permissions': {
        imageSrc: '/feature-explorer/screens/waits-assertions/5.jpg',
        top: 69.5,
        left: 1.5,
        width: 97.0,
        height: 29.0,
      },
    },
  },
  'editor-conditional-interactive': {
    imageSrc: '/feature-explorer/screens/editor-if-block.png',
    title: 'Test Case Editor — Conditional IF / ELSE IF / ELSE Block',
    defaultBox: { top: 1.0, left: 1.0, width: 98.0, height: 98.0 },
    targets: {
      'cond-branch-flow': { top: 1.0, left: 1.0, width: 98.0, height: 98.0 },
      'cond-predicates': { top: 29.3, left: 3.7, width: 30.3, height: 4.6 },
      'cond-operators': { top: 16.5, left: 2.7, width: 13.5, height: 3.7 },
      'cond-groups': { top: 16.5, left: 80.0, width: 17.8, height: 3.7 },
      'cond-else-controls': { top: 68.5, left: 1.5, width: 97.0, height: 29.5 },
      'cond-depth-badge': { top: 1.5, left: 31.8, width: 7.2, height: 4.0 },
    },
  },
  'editor-variables-interactive': {
    imageSrc: '/feature-explorer/screens/variables/1.jpg',
    title: 'Variables — Store, Capture & Reuse Values',
    defaultBox: { top: 75.5, left: 1.8, width: 24.0, height: 22.5 },
    targets: {
      // Step 1 (1.jpg): Add Variable & 5 Operations
      'var-step-demo': {
        imageSrc: '/feature-explorer/screens/variables/1.jpg',
        top: 56.5,
        left: 55.0,
        width: 8.2,
        height: 4.5,
      },
      'var-operations': {
        imageSrc: '/feature-explorer/screens/variables/1.jpg',
        top: 75.5,
        left: 1.8,
        width: 24.0,
        height: 22.5,
      },
      'var-name-value': {
        imageSrc: '/feature-explorer/screens/variables/1.jpg',
        top: 75.5,
        left: 26.0,
        width: 48.0,
        height: 6.5,
      },
      // Step 2 (2.jpg): Scope & Mask
      'var-scope-sensitive': {
        imageSrc: '/feature-explorer/screens/variables/2.jpg',
        top: 82.0,
        left: 74.5,
        width: 11.5,
        height: 16.5,
      },
      // Step 3 (3.jpg): Capture Element Text & Reuse in Set Text
      'var-capture-step': {
        imageSrc: '/feature-explorer/screens/variables/3.jpg',
        top: 56.5,
        left: 1.5,
        width: 97.0,
        height: 18.5,
      },
      'var-usage-input': {
        imageSrc: '/feature-explorer/screens/variables/3.jpg',
        top: 84.5,
        left: 65.5,
        width: 31.5,
        height: 9.0,
      },
      // Step 4 (5.jpg): ITERATION scope inside a Loop Block
      'var-iteration-scope': {
        imageSrc: '/feature-explorer/screens/variables/5.jpg',
        top: 45.0,
        left: 73.5,
        width: 10.5,
        height: 5.0,
      },
      'var-loop-reuse': {
        imageSrc: '/feature-explorer/screens/variables/5.jpg',
        top: 82.5,
        left: 1.5,
        width: 97.0,
        height: 16.5,
      },
    },
  },
  'editor-loops-recovery-interactive': {
    imageSrc: '/feature-explorer/screens/loops-recovery/1.jpg',
    title: 'Loops, Waits, Retry & Try/Catch/Finally',
    defaultBox: { top: 44.5, left: 2.5, width: 64.0, height: 6.5 },
    targets: {
      // Step 1 (1.jpg): WHILE (Pre-condition) loop
      'loop-type-select': {
        imageSrc: '/feature-explorer/screens/loops-recovery/1.jpg',
        top: 44.5,
        left: 2.5,
        width: 64.0,
        height: 6.5,
      },
      'loop-while-cond': {
        imageSrc: '/feature-explorer/screens/loops-recovery/1.jpg',
        top: 51.5,
        left: 2.5,
        width: 95.0,
        height: 14.0,
      },
      'loop-controls': {
        imageSrc: '/feature-explorer/screens/loops-recovery/1.jpg',
        top: 71.0,
        left: 58.0,
        width: 14.0,
        height: 4.0,
      },
      // Step 2 (2.jpg): FOR_EACH (Collection) loop
      'loop-foreach-type': {
        imageSrc: '/feature-explorer/screens/loops-recovery/2.jpg',
        top: 68.5,
        left: 1.5,
        width: 65.0,
        height: 8.5,
      },
      'loop-foreach-vars': {
        imageSrc: '/feature-explorer/screens/loops-recovery/2.jpg',
        top: 77.5,
        left: 1.5,
        width: 97.0,
        height: 7.5,
      },
      'loop-foreach-controls': {
        imageSrc: '/feature-explorer/screens/loops-recovery/2.jpg',
        top: 92.5,
        left: 57.5,
        width: 14.5,
        height: 5.0,
      },
      // Step 3 (3.jpg): FOR_COUNT (Fixed Count) loop
      'loop-forcount-fields': {
        imageSrc: '/feature-explorer/screens/loops-recovery/3.jpg',
        top: 64.5,
        left: 15.0,
        width: 83.0,
        height: 7.0,
      },
      'loop-forcount-toolbar': {
        imageSrc: '/feature-explorer/screens/loops-recovery/3.jpg',
        top: 78.5,
        left: 16.0,
        width: 60.0,
        height: 4.0,
      },
      // Step 4 (4.jpg): WAIT_UNTIL block
      'loop-wait-timing': {
        imageSrc: '/feature-explorer/screens/loops-recovery/4.jpg',
        top: 63.0,
        left: 3.0,
        width: 94.0,
        height: 12.5,
      },
      'loop-wait-cond': {
        imageSrc: '/feature-explorer/screens/loops-recovery/4.jpg',
        top: 76.0,
        left: 3.0,
        width: 94.0,
        height: 14.5,
      },
      // Step 5 (5.jpg): RETRY block
      'loop-retry-card': {
        imageSrc: '/feature-explorer/screens/loops-recovery/5.jpg',
        top: 65.5,
        left: 3.5,
        width: 93.0,
        height: 15.0,
      },
      // Step 6 (6.jpg): TRY / CATCH / FINALLY block
      'loop-trycatch-card': {
        imageSrc: '/feature-explorer/screens/loops-recovery/6.jpg',
        top: 48.0,
        left: 4.5,
        width: 91.5,
        height: 4.0,
      },
      'loop-try-branch': {
        imageSrc: '/feature-explorer/screens/loops-recovery/6.jpg',
        top: 52.5,
        left: 4.5,
        width: 91.5,
        height: 17.5,
      },
      'loop-catch-branch': {
        imageSrc: '/feature-explorer/screens/loops-recovery/6.jpg',
        top: 70.5,
        left: 4.5,
        width: 91.5,
        height: 17.5,
      },
      'loop-finally-branch': {
        imageSrc: '/feature-explorer/screens/loops-recovery/6.jpg',
        top: 88.5,
        left: 4.5,
        width: 91.5,
        height: 11.0,
      },
    },
  },
  'editor-components-datadriven': {
    imageSrc: '/feature-explorer/screens/reusable-components/1.jpg',
    title: 'Reusable Components & Data-Driven Testing',
    defaultBox: { top: 12.0, left: 90.8, width: 7.4, height: 4.5 },
    targets: {
      // Step 1 (1.jpg): Components sidebar + New Component button
      'comp-sidebar': {
        imageSrc: '/feature-explorer/screens/reusable-components/1.jpg',
        top: 87.5,
        left: 0.2,
        width: 12.5,
        height: 3.5,
      },
      'comp-library': {
        imageSrc: '/feature-explorer/screens/reusable-components/1.jpg',
        top: 12.0,
        left: 90.8,
        width: 7.4,
        height: 4.5,
      },
      // Step 2 (2.jpg): Component authoring form
      'comp-name-desc': {
        imageSrc: '/feature-explorer/screens/reusable-components/2.jpg',
        top: 14.0,
        left: 15.0,
        width: 84.0,
        height: 15.5,
      },
      'comp-params': {
        imageSrc: '/feature-explorer/screens/reusable-components/2.jpg',
        top: 32.0,
        left: 15.0,
        width: 84.0,
        height: 14.5,
      },
      'comp-steps-builder': {
        imageSrc: '/feature-explorer/screens/reusable-components/2.jpg',
        top: 49.0,
        left: 15.0,
        width: 84.0,
        height: 47.0,
      },
      'comp-save-btn': {
        imageSrc: '/feature-explorer/screens/reusable-components/2.jpg',
        top: 9.0,
        left: 92.2,
        width: 6.8,
        height: 3.8,
      },
      // Step 3 (3.jpg): Saved component card
      'comp-saved-card': {
        imageSrc: '/feature-explorer/screens/reusable-components/3.jpg',
        top: 14.0,
        left: 14.8,
        width: 41.2,
        height: 9.2,
      },
      // Step 4: Call Component in Test Case Editor
      'comp-call-card': {
        imageSrc: '/feature-explorer/screens/test-case-editor.png',
        top: 57.2,
        left: 22.5,
        width: 11.8,
        height: 3.6,
      },
      // Step 5: Data Manager datasets
      'comp-dataset-formats': {
        imageSrc: '/feature-explorer/screens/data-manager.png',
        top: 9.5,
        left: 2.5,
        width: 95.0,
        height: 35.0,
      },
      // Step 6: Data Provider + Results
      'comp-data-provider': {
        imageSrc: '/feature-explorer/screens/test-case-editor-dataprovider.png',
        top: 2.0,
        left: 1.0,
        width: 98.0,
        height: 96.0,
      },
    },
  },
  'editor-e2e-walkthrough': {
    imageSrc: '/feature-explorer/screens/test-case-editor.png',
    title: 'End-to-End Test Case Walkthrough',
    defaultBox: { top: 19.0, left: 2.5, width: 95.0, height: 19.0 },
    targets: {
      'e2e-step-1': { top: 19.0, left: 2.5, width: 95.0, height: 19.0 },
      'e2e-step-2': { top: 63.0, left: 2.5, width: 95.0, height: 36.0 },
      'e2e-step-3': {
        imageSrc: '/feature-explorer/screens/editor-if-block.png',
        top: 1.0,
        left: 1.0,
        width: 98.0,
        height: 98.0,
      },
      'e2e-step-4': { top: 10.2, left: 54.5, width: 24.0, height: 4.0 },
      'e2e-step-5': {
        imageSrc: '/feature-explorer/screens/execution-results.png',
        top: 21.5,
        left: 2.5,
        width: 95.0,
        height: 10.0,
      },
    },
  },
  'suites-builder-interactive': {
    imageSrc: '/feature-explorer/screens/test-suites/1.jpg',
    title: 'Test Suites',
    defaultBox: { top: 10.5, left: 89.5, width: 8.8, height: 4.5 },
    targets: {
      // Step 1 (1.jpg): Test Suites sidebar + New Test Suite / Create First Test Suite
      'suite-sidebar': {
        imageSrc: '/feature-explorer/screens/test-suites/1.jpg',
        top: 67.5,
        left: 0.2,
        width: 12.5,
        height: 3.5,
      },
      'suite-create-header': {
        imageSrc: '/feature-explorer/screens/test-suites/1.jpg',
        top: 10.5,
        left: 89.5,
        width: 8.8,
        height: 4.5,
      },
      'suite-create-empty': {
        imageSrc: '/feature-explorer/screens/test-suites/1.jpg',
        top: 47.5,
        left: 51.0,
        width: 11.2,
        height: 4.5,
      },
      // Step 2 (2.jpg): Suite Name, Failure Policy, Browser Execution Mode, Default Browser Engine
      'suite-identity': {
        imageSrc: '/feature-explorer/screens/test-suites/2.jpg',
        top: 11.5,
        left: 3.5,
        width: 93.0,
        height: 31.5,
      },
      'suite-policies': {
        imageSrc: '/feature-explorer/screens/test-suites/2.jpg',
        top: 44.0,
        left: 3.5,
        width: 93.0,
        height: 30.0,
      },
      'suite-engine': {
        imageSrc: '/feature-explorer/screens/test-suites/2.jpg',
        top: 75.5,
        left: 3.5,
        width: 93.0,
        height: 12.5,
      },
      // Step 3 (3.jpg): Parallel workers, Sequential Test Cases, Validate & Create Suite
      'suite-workers': {
        imageSrc: '/feature-explorer/screens/test-suites/3.jpg',
        top: 29.5,
        left: 3.5,
        width: 93.0,
        height: 17.5,
      },
      'suite-test-list': {
        imageSrc: '/feature-explorer/screens/test-suites/3.jpg',
        top: 49.0,
        left: 3.5,
        width: 93.0,
        height: 39.5,
      },
      'suite-validate-create': {
        imageSrc: '/feature-explorer/screens/test-suites/3.jpg',
        top: 91.5,
        left: 3.5,
        width: 93.0,
        height: 6.0,
      },
      // Step 4 (4.jpg): Data Manager dataset & mappings
      'suite-data-manager': {
        imageSrc: '/feature-explorer/screens/test-suites/4.jpg',
        top: 39.5,
        left: 15.5,
        width: 81.5,
        height: 7.5,
      },
      // Step 5 (5.jpg): Data-Driven Test Configuration inside Edit Test Suite
      'suite-iterations': {
        imageSrc: '/feature-explorer/screens/test-suites/5.jpg',
        top: 50.0,
        left: 3.5,
        width: 91.0,
        height: 33.5,
      },
      // Step 6 (6.jpg): End-to-end Dataset -> Mapping Profile -> Test Step variable mapping
      'suite-map-provider': {
        imageSrc: '/feature-explorer/screens/test-suites/6.jpg',
        top: 14.5,
        left: 2.0,
        width: 42.5,
        height: 6.5,
      },
      'suite-map-rules': {
        imageSrc: '/feature-explorer/screens/test-suites/6.jpg',
        top: 24.5,
        left: 50.5,
        width: 43.0,
        height: 11.5,
      },
      'suite-map-inputs': {
        imageSrc: '/feature-explorer/screens/test-suites/6.jpg',
        top: 82.0,
        left: 64.5,
        width: 33.5,
        height: 16.5,
      },
      // Step 7 (7.jpg): Saved suite card & Run Suite
      'suite-card-badges': {
        imageSrc: '/feature-explorer/screens/test-suites/7.jpg',
        top: 38.0,
        left: 15.0,
        width: 36.0,
        height: 12.0,
      },
      'suite-run-btn': {
        imageSrc: '/feature-explorer/screens/test-suites/7.jpg',
        top: 41.5,
        left: 82.5,
        width: 14.5,
        height: 6.5,
      },
      // Step 8 (8.jpg): Live Suite Execution (Running)
      'suite-live-progress': {
        imageSrc: '/feature-explorer/screens/test-suites/8.jpg',
        top: 17.5,
        left: 3.0,
        width: 94.0,
        height: 33.0,
      },
      'suite-live-breakdown': {
        imageSrc: '/feature-explorer/screens/test-suites/8.jpg',
        top: 62.0,
        left: 3.0,
        width: 94.0,
        height: 25.0,
      },
      // Step 9 (9.jpg): Completed Suite Execution Results
      'suite-results-bar': {
        imageSrc: '/feature-explorer/screens/test-suites/9.jpg',
        top: 17.5,
        left: 3.0,
        width: 94.0,
        height: 33.0,
      },
      'suite-results-rows': {
        imageSrc: '/feature-explorer/screens/test-suites/9.jpg',
        top: 62.0,
        left: 3.0,
        width: 94.0,
        height: 27.5,
      },
      'suite-results-reports': {
        imageSrc: '/feature-explorer/screens/test-suites/9.jpg',
        top: 93.0,
        left: 19.5,
        width: 24.0,
        height: 5.5,
      },
      // Step 10 (10.jpg): Suite History
      'suite-history-toggle': {
        imageSrc: '/feature-explorer/screens/test-suites/10.jpg',
        top: 7.5,
        left: 71.5,
        width: 9.0,
        height: 7.5,
      },
      'suite-history-panel': {
        imageSrc: '/feature-explorer/screens/test-suites/10.jpg',
        top: 52.0,
        left: 90.3,
        width: 6.5,
        height: 10.5,
      },
    },
  },
  'schedules-cron-interactive': {
    imageSrc: '/feature-explorer/screens/schedules/1.jpg',
    title: 'Schedules & Cron Builder',
    defaultBox: { top: 8.8, left: 79.7, width: 8.8, height: 14.8 },
    targets: {
      // Step 1 (1.jpg): Schedules toolbar button & suite card schedule icon (covers both red boxes)
      'sched-header': {
        imageSrc: '/feature-explorer/screens/schedules/1.jpg',
        top: 8.8,
        left: 79.7,
        width: 8.8,
        height: 14.8,
      },
      'sched-suite-icon': {
        imageSrc: '/feature-explorer/screens/schedules/1.jpg',
        top: 68.3,
        left: 88.1,
        width: 2.7,
        height: 9.8,
      },
      // Step 2 (2.jpg): Suite Schedules modal empty state (+ New Schedule / + Create Schedule)
      'sched-new-btn': {
        imageSrc: '/feature-explorer/screens/schedules/2.jpg',
        top: 7.5,
        left: 77.5,
        width: 13.8,
        height: 6.5,
      },
      'sched-create-empty': {
        imageSrc: '/feature-explorer/screens/schedules/2.jpg',
        top: 72.0,
        left: 42.0,
        width: 16.0,
        height: 7.5,
      },
      // Step 3 (3.jpg): Create New Suite Schedule form
      'sched-suite-form': {
        imageSrc: '/feature-explorer/screens/schedules/3.jpg',
        top: 20.5,
        left: 3.0,
        width: 94.0,
        height: 18.0,
      },
      'sched-cron-picker': {
        imageSrc: '/feature-explorer/screens/schedules/3.jpg',
        top: 39.5,
        left: 3.0,
        width: 94.0,
        height: 22.0,
      },
      'sched-execution-policies': {
        imageSrc: '/feature-explorer/screens/schedules/3.jpg',
        top: 62.5,
        left: 3.0,
        width: 94.0,
        height: 34.5,
      },
      // Step 4 (4.jpg): Saved schedule card & actions
      'sched-filter-suite': {
        imageSrc: '/feature-explorer/screens/schedules/4.jpg',
        top: 41.0,
        left: 13.0,
        width: 28.0,
        height: 7.5,
      },
      'sched-history-status': {
        imageSrc: '/feature-explorer/screens/schedules/4.jpg',
        top: 54.0,
        left: 3.5,
        width: 65.0,
        height: 39.5,
      },
      'sched-toggle-actions': {
        imageSrc: '/feature-explorer/screens/schedules/4.jpg',
        top: 69.5,
        left: 75.5,
        width: 19.0,
        height: 7.5,
      },
    },
  },
  'data-manager-grid-preview': {
    imageSrc: '/feature-explorer/screens/data-manager/1.jpg',
    title: 'Centralized Data Manager',
    defaultBox: { top: 12.2, left: 88.2, width: 8.3, height: 4.5 },
    targets: {
      // Step 1 (1.jpg): Data Manager sidebar + Import Dataset buttons
      'data-sidebar': {
        imageSrc: '/feature-explorer/screens/data-manager/1.jpg',
        top: 71.0,
        left: 0.2,
        width: 12.5,
        height: 3.5,
      },
      'data-import-btn': {
        imageSrc: '/feature-explorer/screens/data-manager/1.jpg',
        top: 12.2,
        left: 88.2,
        width: 8.3,
        height: 4.5,
      },
      'data-import-center': {
        imageSrc: '/feature-explorer/screens/data-manager/1.jpg',
        top: 48.0,
        left: 52.3,
        width: 8.3,
        height: 4.5,
      },
      // Step 2 (2.jpg): Import Dataset modal
      'data-upload-dropzone': {
        imageSrc: '/feature-explorer/screens/data-manager/2.jpg',
        top: 21.0,
        left: 6.5,
        width: 87.0,
        height: 31.0,
      },
      'data-upload-options': {
        imageSrc: '/feature-explorer/screens/data-manager/2.jpg',
        top: 56.0,
        left: 6.5,
        width: 65.0,
        height: 22.0,
      },
      'data-upload-submit': {
        imageSrc: '/feature-explorer/screens/data-manager/2.jpg',
        top: 84.5,
        left: 63.5,
        width: 30.0,
        height: 8.5,
      },
      // Step 3 (3.jpg): Imported dataset row actions (Grid, Mappings, Download/Delete)
      'data-row-grid-btn': {
        imageSrc: '/feature-explorer/screens/data-manager/3.jpg',
        top: 82.0,
        left: 80.5,
        width: 4.2,
        height: 5.5,
      },
      'data-mappings-btn': {
        imageSrc: '/feature-explorer/screens/data-manager/3.jpg',
        top: 82.0,
        left: 85.0,
        width: 6.0,
        height: 5.5,
      },
      'data-delete-btn': {
        imageSrc: '/feature-explorer/screens/data-manager/3.jpg',
        top: 82.0,
        left: 91.3,
        width: 4.0,
        height: 5.5,
      },
      // Step 4 (4.jpg): Grid Editor (+ Add Row, Save Changes, editable table)
      'data-grid-actions': {
        imageSrc: '/feature-explorer/screens/data-manager/4.jpg',
        top: 8.5,
        left: 78.5,
        width: 17.5,
        height: 11.5,
      },
      'data-grid-editor': {
        imageSrc: '/feature-explorer/screens/data-manager/4.jpg',
        top: 32.0,
        left: 1.0,
        width: 98.0,
        height: 64.0,
      },
      // Step 5 (5.jpg): Variable Mappings modal
      'data-mapping-profile': {
        imageSrc: '/feature-explorer/screens/data-manager/5.jpg',
        top: 44.0,
        left: 6.0,
        width: 88.0,
        height: 16.0,
      },
      'data-mapping-rules': {
        imageSrc: '/feature-explorer/screens/data-manager/5.jpg',
        top: 63.0,
        left: 6.0,
        width: 88.0,
        height: 19.5,
      },
      'data-mapping-save': {
        imageSrc: '/feature-explorer/screens/data-manager/5.jpg',
        top: 85.5,
        left: 78.0,
        width: 16.0,
        height: 6.0,
      },
    },
  },
  'test-resources-preview': {
    imageSrc: '/feature-explorer/screens/test-resources/1.jpg',
    title: 'Project Test Resources',
    defaultBox: { top: 19.0, left: 15.5, width: 81.0, height: 17.0 },
    targets: {
      // Step 1 (1.jpg): Test Resources sidebar, drag-drop upload zone, optional subfolder
      'tres-overview': {
        imageSrc: '/feature-explorer/screens/test-resources/1.jpg',
        top: 74.0,
        left: 0.2,
        width: 12.5,
        height: 3.5,
      },
      'tres-upload-box': {
        imageSrc: '/feature-explorer/screens/test-resources/1.jpg',
        top: 19.0,
        left: 15.5,
        width: 81.0,
        height: 17.0,
      },
      'tres-subfolder': {
        imageSrc: '/feature-explorer/screens/test-resources/1.jpg',
        top: 37.0,
        left: 15.5,
        width: 32.0,
        height: 3.5,
      },
      // Step 2 (2.jpg): Available Test Files table, search, relative path copy, download/delete
      'tres-search-actions': {
        imageSrc: '/feature-explorer/screens/test-resources/2.jpg',
        top: 47.0,
        left: 82.0,
        width: 16.0,
        height: 4.5,
      },
      'tres-file-row': {
        imageSrc: '/feature-explorer/screens/test-resources/2.jpg',
        top: 57.0,
        left: 26.0,
        width: 10.0,
        height: 36.0,
      },
      'tres-row-actions': {
        imageSrc: '/feature-explorer/screens/test-resources/2.jpg',
        top: 57.0,
        left: 92.5,
        width: 5.0,
        height: 36.0,
      },
      // Step 3 (3.jpg): Single File upload configuration in Test Case Editor
      'tres-editor-action': {
        imageSrc: '/feature-explorer/screens/test-resources/3.jpg',
        top: 84.5,
        left: 2.5,
        width: 62.5,
        height: 11.5,
      },
      'tres-editor-single': {
        imageSrc: '/feature-explorer/screens/test-resources/3.jpg',
        top: 82.0,
        left: 65.5,
        width: 32.0,
        height: 15.5,
      },
      // Step 4 (4.jpg): Multiple Files upload configuration in Test Case Editor
      'tres-editor-multiple': {
        imageSrc: '/feature-explorer/screens/test-resources/4.jpg',
        top: 82.0,
        left: 65.5,
        width: 32.0,
        height: 15.5,
      },
    },
  },
  'analytics-dashboard-interactive': {
    imageSrc: '/feature-explorer/screens/analytics/1.jpg',
    title: 'Execution Analytics',
    defaultBox: { top: 2.0, left: 69.0, width: 29.0, height: 2.8 },
    targets: {
      // Step 1: Time range + Refresh & Summary KPI cards
      'ana-time-range': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 2.0,
        left: 69.0,
        width: 29.0,
        height: 2.8,
      },
      'ana-kpi-cards': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 6.5,
        left: 2.0,
        width: 96.0,
        height: 9.5,
      },
      // Step 2: Outcome Distribution & Execution Activity & Reliability
      'ana-charts': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 16.5,
        left: 2.0,
        width: 31.5,
        height: 28.5,
      },
      'ana-trend-chart': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 16.5,
        left: 34.5,
        width: 63.5,
        height: 28.5,
      },
      // Step 3: Execution Durations, Slowest Test Cases, Most Failure-Prone
      'ana-durations': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 46.0,
        left: 2.0,
        width: 31.5,
        height: 18.0,
      },
      'ana-benchmarks': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 46.0,
        left: 34.5,
        width: 31.5,
        height: 18.0,
      },
      'ana-failure-prone': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 46.0,
        left: 67.0,
        width: 31.0,
        height: 18.0,
      },
      // Step 4: Recent Execution Activity table
      'ana-recent-table': {
        imageSrc: '/feature-explorer/screens/analytics/1.jpg',
        top: 65.0,
        left: 2.0,
        width: 96.0,
        height: 33.5,
      },
    },
  },
  'git-collaboration-interactive': {
    imageSrc: '/feature-explorer/screens/git-collab/1.jpg',
    title: 'Git Collaboration — Workspace & Commit History',
    defaultBox: { top: 2.5, left: 1.5, width: 96.5, height: 11.5 },
    targets: {
      'git-header-bar': { top: 2.5, left: 1.5, width: 96.5, height: 11.5 },
      'git-tabs-bar': { top: 27.0, left: 0.8, width: 40.5, height: 5.5 },
      'git-history-actions': { top: 44.5, left: 1.0, width: 98.0, height: 16.0 },
    },
  },
  'git-collaboration-step-2': {
    imageSrc: '/feature-explorer/screens/git-collab/2.jpg',
    title: 'Git Collaboration — Remote Authentication & Credentials',
    defaultBox: { top: 14.5, left: 72.5, width: 7.7, height: 14.5 },
    targets: {
      'git-credentials-btn': { top: 14.5, left: 72.5, width: 7.7, height: 14.5 },
      'git-auth-form': { top: 32.5, left: 2.5, width: 95.0, height: 37.5 },
    },
  },
  'git-collaboration-step-3': {
    imageSrc: '/feature-explorer/screens/git-collab/3.jpg',
    title: 'Git Collaboration — Saved Credentials & Branches Card',
    defaultBox: { top: 76.5, left: 50.0, width: 8.5, height: 18.0 },
    targets: {
      'git-saved-creds-banner': { top: 39.5, left: 2.8, width: 94.5, height: 7.0 },
      'git-branches-card': { top: 76.5, left: 50.0, width: 8.5, height: 18.0 },
    },
  },
  'git-collaboration-step-4': {
    imageSrc: '/feature-explorer/screens/git-collab/4.jpg',
    title: 'Git Collaboration — Create a New Branch',
    defaultBox: { top: 29.0, left: 5.5, width: 89.5, height: 16.0 },
    targets: {
      'git-create-branch-row': { top: 29.0, left: 5.5, width: 89.5, height: 16.0 },
    },
  },
  'git-collaboration-step-5': {
    imageSrc: '/feature-explorer/screens/git-collab/5.jpg',
    title: 'Git Collaboration — Switch Active Branch',
    defaultBox: { top: 57.0, left: 72.5, width: 16.5, height: 7.5 },
    targets: {
      'git-branch-created-banner': { top: 21.5, left: 5.5, width: 89.0, height: 9.0 },
      'git-switch-branch-btn': { top: 57.0, left: 72.5, width: 16.5, height: 7.5 },
    },
  },
  'git-collaboration-step-6': {
    imageSrc: '/feature-explorer/screens/git-collab/6.jpg',
    title: 'Git Collaboration — Open Remotes Tab & Configure Remotes',
    defaultBox: { top: 68.0, left: 31.8, width: 9.0, height: 8.0 },
    targets: {
      'git-remotes-tab': { top: 68.0, left: 31.8, width: 9.0, height: 8.0 },
      'git-configure-remotes-btn': { top: 77.0, left: 88.5, width: 11.2, height: 7.5 },
    },
  },
  'git-collaboration-step-7': {
    imageSrc: '/feature-explorer/screens/git-collab/7.jpg',
    title: 'Git Collaboration — Add & Verify Remote Repository',
    defaultBox: { top: 37.5, left: 6.0, width: 88.0, height: 32.0 },
    targets: {
      'git-add-remote-form': { top: 37.5, left: 6.0, width: 88.0, height: 32.0 },
      'git-configured-remotes': { top: 74.0, left: 6.0, width: 88.0, height: 21.0 },
    },
  },
  'team-roles-comparison': {
    imageSrc: '/feature-explorer/screens/team-members/1.jpg',
    title: 'Team Members — Project Members & Owner Controls',
    defaultBox: { top: 21.0, left: 14.5, width: 84.0, height: 12.5 },
    targets: {
      'team-sidebar-nav': { top: 90.0, left: 0.5, width: 12.5, height: 3.0 },
      'team-header-buttons': { top: 11.5, left: 79.5, width: 17.7, height: 4.5 },
      'team-members-table': { top: 21.0, left: 14.5, width: 84.0, height: 12.5 },
    },
  },
  'team-roles-step-2': {
    imageSrc: '/feature-explorer/screens/team-members/2.jpg',
    title: 'Team Members — Add Project Member & Select Role',
    defaultBox: { top: 53.5, left: 6.0, width: 88.0, height: 32.0 },
    targets: {
      'team-user-email-input': { top: 27.5, left: 6.0, width: 88.0, height: 17.0 },
      'team-role-dropdown': { top: 53.5, left: 6.0, width: 88.0, height: 32.0 },
      'team-confirm-add-btn': { top: 85.0, left: 60.0, width: 34.0, height: 8.5 },
    },
  },
  'team-roles-step-3': {
    imageSrc: '/feature-explorer/screens/team-members/3.jpg',
    title: 'Team Members — Change Role or Remove Member',
    defaultBox: { top: 81.0, left: 89.5, width: 8.0, height: 7.5 },
    targets: {
      'team-added-banner': { top: 31.5, left: 1.5, width: 97.0, height: 12.5 },
      'team-change-remove-actions': { top: 81.0, left: 89.5, width: 8.0, height: 7.5 },
    },
  },
  'team-roles-step-4': {
    imageSrc: '/feature-explorer/screens/team-members/4.jpg',
    title: 'Team Members — Transfer Project Ownership',
    defaultBox: { top: 53.0, left: 9.5, width: 81.5, height: 18.0 },
    targets: {
      'team-new-owner-input': { top: 53.0, left: 9.5, width: 81.5, height: 18.0 },
      'team-confirm-transfer-btn': { top: 78.0, left: 51.0, width: 40.0, height: 10.5 },
    },
  },
  'team-roles-step-5': {
    imageSrc: '/feature-explorer/screens/team-members/5.jpg',
    title: 'Team Members — Updated Roles & Read-Only View',
    defaultBox: { top: 68.0, left: 92.0, width: 5.8, height: 22.0 },
    targets: {
      'team-transfer-banner': { top: 31.5, left: 1.5, width: 97.0, height: 12.5 },
      'team-demoted-role-actions': { top: 67.5, left: 46.5, width: 6.5, height: 6.5 },
      'team-readonly-actions': { top: 68.0, left: 92.0, width: 5.8, height: 22.0 },
    },
  },
  'tokens-service-accounts-preview': {
    imageSrc: '/feature-explorer/screens/personal-access-tokens.png',
    title: 'Personal Access Tokens & Service Accounts',
    defaultBox: { top: 9.5, left: 2.5, width: 95.0, height: 10.5 },
    targets: {
      'tok-pat-header': { top: 9.5, left: 2.5, width: 95.0, height: 10.5 },
      'tok-one-time': { top: 11.0, left: 82.0, width: 15.5, height: 6.0 },
      'tok-revoke': { top: 45.0, left: 88.8, width: 7.5, height: 3.8 },
      'tok-service-accounts': {
        imageSrc: '/feature-explorer/screens/service-accounts.png',
        top: 9.5,
        left: 2.5,
        width: 95.0,
        height: 41.0,
      },
    },
  },
};
