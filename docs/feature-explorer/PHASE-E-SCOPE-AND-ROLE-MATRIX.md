# OpenAutomate — Phase E Scope & Role-Access Matrix

## 1. Baseline
- **Branch:** `conditional_execution`
- **HEAD:** `a51daa23d331a4be246f5d1e43198a775777cf41`
- **Pre-existing working tree preserved:** `M docker/nginx/conf.d/default.conf`, `M frontend/src/components/execution/TraceViewerModal.tsx`, `?? frontend/test-results/`

## 2. Normal-User Feature Access Matrix

| Feature Area | Route / Workspace Location | Source Components | Role / Permission | Phase E Disposition | Notes |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Test Suites** | `/workspace/:id?tab=suites` | `TestSuiteListSection.tsx`, `TestSuiteEditorModal.tsx`, `SuiteExecutionModal.tsx`, `TestCaseIterationsModal.tsx` | `ROLE_USER` (`VIEWER` read; `MAINTAINER`/`OWNER` edit & run) | **Included** (`test-suites-guide`) | Complements Phase B/D |
| **Schedules** | `/workspace/:id?tab=suites` → **Schedules** modal | `ScheduleManagementModal.tsx` | `ROLE_USER` (`MAINTAINER`/`OWNER` manage) | **Included** (`schedules-guide`) | Uses 6-field Spring cron (`sec min hour day month dow`) |
| **Data Manager (Grid & Mappings)** | `/workspace/:id?tab=data` | `DatasetManagementSection.tsx`, `DatasetGridEditor.tsx`, `DatasetMappingModal.tsx`, `DatasetImportModal.tsx` | `ROLE_USER` (`VIEWER` read; `MAINTAINER`/`OWNER` import/edit/map/delete) | **Included** (`data-manager-guide`) | Complements Phase D's Data Provider guide without duplication |
| **Test Resources** | `/workspace/:id?tab=resources` | `ProjectResourcesSection.tsx` | `ROLE_USER` (`MAINTAINER`/`OWNER` upload/delete; `VIEWER` download) | **Included** (`test-resources-guide`) | Files stored in `resources/` for worker file-upload steps |
| **Analytics & Reporting** | `/workspace/:id?tab=analytics` | `ExecutionAnalyticsSection.tsx`, `DonutChart.tsx`, `TimeSeriesChart.tsx`, `DurationBarChart.tsx` | `ROLE_USER` (`VIEWER`, `MAINTAINER`, `OWNER`) | **Included** (`analytics-reporting-guide`) | Project-level test analytics only; excludes Grafana/Prometheus/Tempo |
| **Git Collaboration** | `/workspace/:id?tab=git` | `GitCollaborationSection.tsx`, `BranchManagementModal.tsx`, `RemoteManagementModal.tsx`, `ConflictResolutionModal.tsx`, `ForcePushConfirmModal.tsx` | `ROLE_USER` (`VIEWER` read; `MAINTAINER`/`OWNER` commit/branch/sync/revert/restore) | **Included** (`git-collaboration-guide`) | Covers actual supported Git workflows & conflict resolution |
| **Team Members & Project Roles** | `/workspace/:id?tab=members` | `ProjectMembersSection.tsx` | `ROLE_USER` (`VIEWER`/`MAINTAINER` view members; `OWNER` add/role/remove/transfer) | **Included** (`team-collaboration-guide`) | Clearly distinguishes `OWNER`, `MAINTAINER`, `VIEWER` |
| **Personal Access Tokens & Service Accounts** | `/settings/tokens` & `/workspace/:id?tab=service-accounts` | `PersonalAccessTokensPage.tsx`, `ServiceAccountsSection.tsx` | `ROLE_USER` (own PATs in `/settings/tokens`; project `OWNER` manages Service Accounts, `MAINTAINER` reads) | **Included** (`tokens-and-service-accounts-guide`) | Verified in `App.tsx` (`ProtectedRoute`), `AppLayout.tsx`, `ServiceAccountController.java` |
| **Admin Console** | `/admin/users`, `/admin/projects`, `/admin/grid/*`, `/admin/audit`, `/admin/maintenance` | `AdminRoute` | `ROLE_ADMIN` / `ROLE_DEV_ADMIN` only | **Excluded** | Privileged administration |
| **Dev Admin Console & Architecture** | `/admin/workers`, `/admin/queues`, `/admin/logs`, `/admin/metrics`, `/admin/incidents`, `/admin/dlq`, `/admin/grafana`, `/admin/rabbitmq`, `/admin/portainer`, `/admin/architecture` | `DevAdminRoute` | `ROLE_DEV_ADMIN` only | **Excluded** | Engineering / infrastructure diagnostics |
