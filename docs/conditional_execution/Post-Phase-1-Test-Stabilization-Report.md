# OpenAutomate — Post-Phase-1 Backend Test Stabilization & Baseline Frontend Cleanup Report

**Date:** 2026-11-25  
**Branch:** `conditional_execution` (`HEAD` `93c6e78` + uncommitted Phase 1, closure, and stabilization changes)  
**Final Disposition:** **`STABILIZATION — PASS WITH QUALIFICATIONS`** *(All 3 targeted backend failures are resolved and the full 999-test backend suite passed `999/999`; the 3 pre-existing frontend baseline test files are diagnosed and documented as a separate follow-up, and host tests ran under OpenJDK 25 compiling `--release 21`.)*

---

## 1. Initial Baseline and Reproduction Evidence

- **Backend Baseline Reproduction (on `openautomate_stabilization_test`):**
  - Command: `JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/openautomate_stabilization_test mvn -pl backend test -Dspring.datasource.url=jdbc:postgresql://localhost:5432/openautomate_stabilization_test -Dtest="ProjectLifecycleSafeDeletionAndImportTest,MultiNodeClusterResilienceTest"`
  - Result: **Tests run: 22, Failures: 3, Errors: 0, Skipped: 0**
    1. `ProjectLifecycleSafeDeletionAndImportTest.test13_invalidPathsAndEscapes_rejected` — `Expecting ProjectValidationException, but was SecurityException: Cannot delete directory outside allowed workspaces`
    2. `ProjectLifecycleSafeDeletionAndImportTest.test14_filesystemDeletionFailure_leavesRegistryIntact` — `Expecting ProjectValidationException, but was SecurityException: Cannot delete directory outside allowed workspaces`
    3. `MultiNodeClusterResilienceTest.testPostgresInterruptionAndReconnection` — `Condition not met within 4000ms: Leader must surrender or PostgreSQL must release advisory lock`
- **Frontend Baseline Verification:**
  - `Execution.test.tsx`, `WebRecorderSection.test.tsx`, and `WebSpySection.test.tsx` (`20` failing tests across `3` files) were previously reproduced identically on detached `HEAD` (`93c6e78`), and reproduced again in `npm test -- --run` (`52/55` files passed, `414/434` tests passed).

---

## 2. Root Cause Analysis

1. **`ProjectLifecycleSafeDeletionAndImportTest` (`test13`, `test14`):**
   - On macOS, `@TempDir` resolves under `/var/folders/...`, which is a symlink to `/private/var/folders/...`.
   - `ProjectFilesystemService.toRealOrNormalized` only called `toRealPath()` when `Files.exists(path)` was `true`, falling back to `toAbsolutePath().normalize()` when the path did not exist.
   - Consequently, existing workspace roots (`defaultWs`, `allowedWorkspaces`) resolved to `/private/var/folders/...`, while non-existent targets (`unauthorized_dir` in `test13`, deleted `FailDeleteProj` in `test14`) stayed `/var/folders/...`, causing `canonicalPath.startsWith(defaultWs)` to return `false` and throw `SecurityException` instead of passing workspace bounds and failing validation.
   - Additionally, `validateProjectDirectoryForDeletion` did not check `!Files.exists(canonicalPath)` after the security guards, which is required so deleting a missing project directory fails with `ProjectValidationException` before `ProjectService.deleteProject` unregisters the project from PostgreSQL.
2. **`MultiNodeClusterResilienceTest.testPostgresInterruptionAndReconnection`:**
   - Line 70 hardcoded `WHERE datname = 'openautomate_test' AND pid <> pg_backend_pid()` in `pg_terminate_backend(...)`. When executed against an isolated test database (`openautomate_stabilization_test`), zero connections were terminated, so the leader legitimately kept its advisory lock.
   - `ClusterTestHarness` also read only `System.getProperty("spring.datasource.url", ...)` without falling back to `SPRING_DATASOURCE_URL`.
3. **Frontend Baseline Failures (Separated Follow-Up):**
   - `Execution.test.tsx` (1 test): asserts legacy `'In progress...'` duration text, whereas `ExecutionResultsModal.tsx` now initializes `liveElapsedSec` immediately on mount for `RUNNING` executions (`0s`).
   - `WebRecorderSection.test.tsx` (13 tests) and `WebSpySection.test.tsx` (6 tests): both components now render `ExtensionSetupGuide` until Chrome Extension pairing (`PONG_EXTENSION` with `status: 'PAIRED'`) is simulated; these two legacy test files were never updated for extension pairing.

---

## 3. Files Changed & Rationale

| File | Change & Rationale |
| :--- | :--- |
| [ProjectFilesystemService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ProjectFilesystemService.java) | Updated `toRealOrNormalized(Path)` to canonicalize via the nearest existing ancestor's `toRealPath()` + missing path segments (symlink-safe for non-existent paths on macOS/Linux). Preserved all security guards (`/` root, `user.home`, workspace root, `allowedWorkspaces`) **first**, then threw `ProjectValidationException` when `!Files.exists(canonicalPath)` or `!Files.isDirectory(canonicalPath)`. |
| [MultiNodeClusterResilienceTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/integration/cluster/MultiNodeClusterResilienceTest.java) | Replaced `WHERE datname = 'openautomate_test'` with `WHERE datname = current_database()` so connection severance targets the active isolated test database. |
| [ClusterTestHarness.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/integration/cluster/ClusterTestHarness.java) | Added `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, and `SPRING_DATASOURCE_PASSWORD` environment fallbacks before defaulting to `openautomate_test`. |

---

## 4. Tests Added or Corrected & Exact Commands Executed

- `JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/openautomate_stabilization_test mvn -pl backend test -Dtest="ProjectLifecycleSafeDeletionAndImportTest,MultiNodeClusterRegistrationTest,MultiNodeClusterResilienceTest,MultiNodeDistributedLockTest,MultiNodeExecutionLeaseAndFencingTest,MultiNodeExecutionRecoveryTest,MultiNodeScheduleIdempotencyTest,MultiNodeSchedulerLeaderElectionTest"` -> **30 / 30 passed** (`ProjectLifecycleSafeDeletionAndImportTest`: 20/20; `MultiNode*`: 10/10).
- `MultiNodeClusterResilienceTest` executed **3 consecutive times** in a loop (`RUN 1`, `RUN 2`, `RUN 3`) -> **3 / 3 runs passed** (zero flakiness).
- `JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/openautomate_stabilization_test mvn -pl backend test` -> **Tests run: 999, Failures: 0, Errors: 0, Skipped: 0** (`BUILD SUCCESS`, `03:40 min`).

---

## 5. Final Verification Matrix

| Area | Evidence & Result |
| :--- | :--- |
| **Project lifecycle** | `ProjectLifecycleSafeDeletionAndImportTest`: **20 / 20 passed** (`test13` and `test14` fixed and verified). |
| **MultiNode recovery** | `MultiNodeClusterResilienceTest` passed **3 consecutive runs**; all 7 `MultiNode*` classes passed (**10 / 10**). |
| **Distributed resilience** | Included in both the `MultiNode*` run (**10/10**) and full backend suite (**999/999**): leader election, advisory locks, lease fencing, and PostgreSQL severance/reconnection all passed. |
| **Frontend affected files** | **Unresolved (Pre-existing Baseline, Separated Follow-Up):** `Execution.test.tsx` (1 failure), `WebRecorderSection.test.tsx` (13 failures), `WebSpySection.test.tsx` (6 failures) — reproduced identically on `HEAD` `93c6e78`; root-caused to live elapsed timer (`'0s'` vs `'In progress...'`) and Chrome Extension pairing gate (`ExtensionSetupGuide`). |
| **Full backend** | `mvn -pl backend test`: **Tests run: 999, Failures: 0, Errors: 0, Skipped: 0** (`BUILD SUCCESS`). |
| **Full frontend** | `npm run build` (`tsc && vite build`): **Passed** (2,226 modules); `npm test -- --run`: **52 / 55 files passed, 414 / 434 tests passed** (`3` pre-existing baseline files / `20` tests failed). |
| **JDK** | Searched host (`/Library/Java`, `/usr/local`, `/opt/homebrew`, `/Users/shivam`, `mdfind`): only OpenJDK `17.0.16` and OpenJDK `25` exist on macOS host (`openautomate-jenkins:lts-jdk21` is a Docker image). Compilation targeted `--release 21` (`pom.xml`) and test runtime used OpenJDK `25` via Maven `3.9.11`. Production runtime target remains Java `21`. |
| **Infrastructure** | Provisioned `oa-stab-redis-cache` (`6379:6379`), `oa-stab-redis-state` (`6380:6379`), `oa-stab-rabbitmq` (`5672:5672`), and `openautomate_stabilization_test` (PostgreSQL `18.3`); verified health checks (`PONG`, `Ping succeeded`); removed all 3 temporary containers and dropped `openautomate_stabilization_test`; verified `openautomate`, `openautomate_p03`, `openautomate_p03_test`, `openautomate_test`, and `jenkins` remain untouched. |
| **Git** | Stabilization changes strictly limited to `ProjectFilesystemService.java`, `MultiNodeClusterResilienceTest.java`, `ClusterTestHarness.java`, and this report (`git status --short`: 127 entries — `93 M`, `24 D`, `10 ??`). All prior Phase 1 and unrelated uncommitted work preserved. |

---

## 6. Architecture & Scope Confirmation

- Phase 1 Conditional Execution architecture (`TestNode` AST, `schemaVersion = 2.0`, `FlowExecutionEngine`, fenced invocation telemetry, `V1` schema) was **not** reopened or modified.
- Zero Phase 2 features were implemented.
- Frontend baseline cleanup (`Execution.test.tsx`, `WebRecorderSection.test.tsx`, `WebSpySection.test.tsx`) is scoped as an independent follow-up so backend stabilization remains cleanly isolated.
