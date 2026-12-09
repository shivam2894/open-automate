# OpenAutomate — Phase E Guide Coverage Report

## Summary
- **Phase B + C + D Baseline:** 20 guides, 104 steps
- **Phase E Added:** 8 guides, 37 steps
- **Total Feature Explorer Catalog:** **28 guides**, **141 visual steps**, **6 categories**, **23 glossary terms**

## Phase E Guides
| Guide ID | Category | Source Components & Location | Role / Permission | Steps | Visual Preview ID | Tests |
| :--- | :--- | :--- | :--- | :---: | :--- | :--- |
| `test-suites-guide` | `suites-data` | `TestSuiteListSection.tsx`, `TestSuiteEditorModal.tsx`, `SuiteExecutionModal.tsx`, `TestCaseIterationsModal.tsx` (`/workspace/:id?tab=suites`) | `ROLE_USER` (`MAINTAINER`/`OWNER` edit & run; `VIEWER` read) | 5 | `suites-builder-interactive` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `schedules-guide` | `suites-data` | `ScheduleManagementModal.tsx` (`/workspace/:id?tab=suites` → Schedules) | `ROLE_USER` (`MAINTAINER`/`OWNER` manage) | 5 | `schedules-cron-interactive` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `data-manager-guide` | `suites-data` | `DatasetManagementSection.tsx`, `DatasetGridEditor.tsx`, `DatasetMappingModal.tsx`, `DatasetImportModal.tsx` (`/workspace/:id?tab=data`) | `ROLE_USER` (`MAINTAINER`/`OWNER` import/edit/map/delete) | 5 | `data-manager-grid-preview` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `test-resources-guide` | `suites-data` | `ProjectResourcesSection.tsx` (`/workspace/:id?tab=resources`) | `ROLE_USER` (`MAINTAINER`/`OWNER` upload/delete; `VIEWER` download) | 4 | `test-resources-preview` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `analytics-reporting-guide` | `running-results` | `ExecutionAnalyticsSection.tsx`, `DonutChart.tsx`, `TimeSeriesChart.tsx`, `DurationBarChart.tsx` (`/workspace/:id?tab=analytics`) | `ROLE_USER` (`VIEWER`, `MAINTAINER`, `OWNER`) | 5 | `analytics-dashboard-interactive` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `git-collaboration-guide` | `projects` | `GitCollaborationSection.tsx`, `BranchManagementModal.tsx`, `RemoteManagementModal.tsx`, `ConflictResolutionModal.tsx`, `ForcePushConfirmModal.tsx` (`/workspace/:id?tab=git`) | `ROLE_USER` (`MAINTAINER`/`OWNER` commit/sync/restore) | 5 | `git-collaboration-interactive` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `team-collaboration-guide` | `projects` | `ProjectMembersSection.tsx` (`/workspace/:id?tab=members`) | `ROLE_USER` (`OWNER` manages members; all view) | 4 | `team-roles-comparison` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `tokens-and-service-accounts-guide` | `projects` | `PersonalAccessTokensPage.tsx`, `ServiceAccountsSection.tsx` (`/settings/tokens`, `/workspace/:id?tab=service-accounts`) | `ROLE_USER` (own PATs; `OWNER` manages Service Accounts) | 4 | `tokens-service-accounts-preview` | `FeatureExplorer.test.tsx` + Playwright/axe |
