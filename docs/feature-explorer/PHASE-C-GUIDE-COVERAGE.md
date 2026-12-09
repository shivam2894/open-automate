# OpenAutomate — Phase C Guide Coverage Report

## Summary
- **Phase B Baseline:** 7 guides, 32 steps
- **Phase C Added:** 5 comprehensive guides, 29 steps
- **Total Feature Explorer Catalog:** **12 guides**, **61 visual steps**, **6 categories**, **8 glossary terms**

## Phase C Guides

| Guide ID | Category | Application Feature & Source Files | Steps | Visual Preview ID | Tests Covering Guide | Known Coverage Gaps |
| :--- | :--- | :--- | :---: | :--- | :--- | :--- |
| `object-repository-complete` | `capturing-elements` (Finding & Recording Elements) | Object Repository (`ObjectRepositorySection.tsx`, `ObjectModal.tsx`, `ObjectDetailModal.tsx`) — Search, category filter, 8 locator strategies, prioritized fallback cascade, view/edit/delete, iframe context | 6 | `object-repository-manage` | `FeatureExplorer.test.tsx` (metadata, 6 preview targets, search `"save a button"`) + Playwright/axe | None for Object Repository CRUD |
| `web-spy-complete` | `capturing-elements` (Finding & Recording Elements) | Web Spy (`WebSpySection.tsx`) — Extension pairing check, Start Object Spy, Inspected Element card, 8 locator candidates & live match counts, Test Custom Locator Expression, Stage Object Locally, Save All Staged, Pause/Resume/Re-Inspect/Close | 6 | `web-spy-locators` | `FeatureExplorer.test.tsx` (metadata, 6 preview targets) + Playwright/axe | Legacy server-side Spy fallback (removed/superseded by Extension Spy) |
| `web-recorder-complete` | `capturing-elements` (Finding & Recording Elements) | Web Recorder (`WebRecorderSection.tsx`) — Web Recorder vs Web Spy comparison, Launch & Record, Pause/Resume/Stop/Discard, `Valid` vs `Review Needed` badges, Inspect Locators, password masking, `UPLOAD_FILE` warning, Import Test Case naming rules | 6 | `web-recorder-workflow` | `FeatureExplorer.test.tsx` (metadata, 6 preview targets, search `"review needed"`) + Playwright/axe | Full Test Case Editor step-editing covered in Phase D |
| `execution-settings-guide` | `running-results` (Running Tests & Results) | Execution & Evidence Settings (`ExecutionSettingsModal.tsx`, `executionSettings.ts`) — Browser Engine (`Chromium`, `Firefox`, `WebKit`), Playwright Tracing Mode (`ON_FAILURE`, `ALL`, `OFF`), Screenshot toggles, Video Recording, Console & JS Errors, Distributed Grid vs Local, Git Revision, Effective Configuration Preview, Reset to Defaults | 6 | `execution-settings-modal` | `FeatureExplorer.test.tsx` (metadata, 6 preview targets, search `"firefox"`, deep-link completion/restart) + Playwright/axe | None |
| `web-testing-troubleshooting` | `running-results` (Running Tests & Results) | Cross-workflow Recovery (`WebSpySection.tsx`, `WebRecorderSection.tsx`, `ObjectRepositorySection.tsx`, `ExecutionSettingsModal.tsx`) — Extension pairing, `0`/`2+` matches & iframe fix, updating broken objects, Recorder import/upload fixes, missing traces/videos & slow runs | 5 | `web-testing-recovery` | `FeatureExplorer.test.tsx` (metadata, 5 preview targets, search `"0 matches"`) + Playwright/axe | Execution error/timeout troubleshooting for suites covered in Phase E |
