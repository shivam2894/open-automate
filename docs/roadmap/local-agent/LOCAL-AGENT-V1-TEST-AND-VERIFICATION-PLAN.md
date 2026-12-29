# OpenAutomate Local Agent V1 — Test & Verification Plan

> **Architecture Reference:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`)  
> **Note:** All test counts below represent **planned** test cases for implementation; zero V1 Local Agent tests have been implemented or executed yet.

---

## 1. Unit Tests (`mvn test` / `vitest run`)

| Area | Planned Test Class / Suite | Required Assertions |
| :--- | :--- | :--- |
| **Target Resolution** | `ExecutionTargetResolverTest` | Legacy `distributed=true/false/null`; explicit `executionTarget`; `400` on `LOCAL_ENGINE`+`distributed=true` / `PERSONAL_AGENT`+`distributed=false`; all 6 creation paths (`startExecution`, `executeMultiIteration` incl. `SKIPPED`, `executeWithSession` -> `LOCAL_ENGINE` only, `SuiteExecutionService`, `SuiteScheduleService`, UI re-run). |
| **Keyset 10-Case Validator** | `KeysetTrustValidatorTest` | All 10 cases from R2.6 Sec 12.3: `candidate < cached` (`KEYSET_ROLLBACK_DETECTED`); `candidate == cached` (same digest no-op, different digest `KEYSET_EQUIVOCATION_DETECTED`); `candidate > cached` vs `serverKeysetSequence`; `serverMinKeysetSequence < cachedKeysetSequence` does **not** falsely reject; same seq+digest not treated as synced when `serverKeysetSequence` is higher; fresh install & lost-cache bootstrap; stale Control Plane metadata; 7-day `expiresAt` grace vs zero-grace updates. |
| **Timeout Boundaries** | `PersonalAgentRecoveryDeadlineTest` | `elapsed = 29.999s` (stays `ONLINE`), `30.000s` (not yet `OFFLINE` under strict `<`), `30.001s` (`OFFLINE`, no recovery), `119.999s` (reconnect/heartbeat/cancel-ack allowed), `120.000s` & `120.001s` (`recoveryDeadline` reached -> `ERROR/WORKER_CRASH_OR_TIMEOUT` or `CANCELLED`), `SHARED_GRID` 30s sweeper unchanged. |
| **Suite Finalization** | `SuiteExecutionPersonalAgentTest` | `STOP_ON_FAILURE` vs `CONTINUE_ON_FAILURE` on ordinary test failure vs pinned-agent disconnect (stops under both); all 7 child states (`QUEUED`/`DISPATCHED`->`CANCELLED`, `RUNNING`/`WAITING_FOR_USER`/`CANCEL_PENDING`->`ERROR/WORKER_CRASH_OR_TIMEOUT` or `CANCELLED` on valid `/cancel-ack`, terminal/`SKIPPED` unchanged); `NOT_RUN` guard on `SuiteExecutionService:1265` prevents `PASSED`. |
| **OS Keyring & Headless** | `CredentialStoreProviderTest` | Ephemeral in-memory default when `DBUS_SESSION_BUS_ADDRESS` unset; explicit opt-in flags; never silent plaintext or encrypted-beside-key. |
| **Frontend Settings & UI** | `ExecutionSettings.test.tsx` (extend), `LocalAgentsModal.test.tsx` | `openautomate_execution_settings_v1` migration (`distributed:false` -> `LOCAL_ENGINE`); 3-way selector; `Local PC` badge; `headless` toggle only for `PERSONAL_AGENT`. |

---

## 2. Integration & Database Tests (Testcontainers PostgreSQL 16+)

| Area | Planned Test Class | Required Assertions |
| :--- | :--- | :--- |
| **Flyway `12.4.0` `V4` + `V5`** | `PersonalAgentFlywayMigrationIT` | Proves `V4` transactional schema + `V5__personal_agent_concurrent_indexes.sql.conf` (`executeInTransaction=false`) discovery, `CREATE INDEX CONCURRENTLY` succeeds, `pg_index` shows `indisvalid = true AND indisready = true`, and simulated invalid-index recovery (`DROP INDEX CONCURRENTLY` + `flyway repair` + re-migrate) succeeds. |
| **Atomic Pairing** | `LocalAgentPairingConcurrencyIT` | 10 concurrent threads redeem same `oap_...` code -> **exactly 1** `200 OK`, 9 get `401/409`; rollback on worker insert failure leaves `consumed_at IS NULL`. |
| **Revocation & `cancelAckToken`** | `LocalAgentRevocationAndCancelAckIT` | Revoking active agent immediately returns `401` on `/poll`, `/heartbeat`, `/complete`, `/auth/session`; `/cancel-ack` with `cancelAckToken` returns `409 INVALID_STATE_FOR_CANCEL_ACK` when `RUNNING`, succeeds (`CANCELLED`) when `CANCEL_PENDING` before `120s`, rejects replay (`409`), and returns `409 ASSIGNMENT_FENCED` after `120s` timeout (`ERROR/WORKER_CRASH_OR_TIMEOUT` immutable). |
| **Multi-User Isolation** | `PersonalAgentQueueIsolationIT` | User B's agent polling `SKIP LOCKED` never receives User A's `PERSONAL_AGENT` job or `SHARED_GRID` jobs; `SHARED_GRID` worker never receives `PERSONAL_AGENT` jobs. |
| **Cancel vs Complete Race** | `PersonalAgentRaceConditionIT` | Concurrent `/complete` and `/cancel` or recovery sweeper serialized by `PESSIMISTIC_WRITE` (`executions` then `assignments`); first commit wins; loser gets `409 ASSIGNMENT_FENCED`. |
| **Query Plans** | `PersonalAgentQueryPlanIT` | `EXPLAIN` verifies `V5` partial index usage on `execution_dispatch_queue` `PERSONAL_AGENT` poll query. |

---

## 3. End-to-End & Regression Verification

| Suite | Scope | Pass Criteria |
| :--- | :--- | :--- |
| **Vertical Slice E2E** | Pair agent -> `POST /execute (PERSONAL_AGENT)` -> local Playwright run -> STOMP `/topic/executions/{id}` -> `PASSED` in UI. | Full flow completes without AMQP/Redis/DB access from agent. |
| **Suite Disconnect E2E** | 4-test suite pinned to 1 agent; kill agent mid-test #2. | Test #1 `PASSED`, Test #2 `ERROR (WORKER_CRASH_OR_TIMEOUT)`, Tests #3–4 `NOT_RUN`, Suite `ERROR` (under both `STOP_ON_FAILURE` and `CONTINUE_ON_FAILURE`). |
| **Regression Suite** | Existing `232` backend tests + `93` frontend tests (`LOCAL_ENGINE` + `DISTRIBUTED_GRID` + `SHARED_SESSION`). | Zero regressions; `LOCAL_ENGINE` & `DISTRIBUTED_GRID` behavior 100% preserved. |
| **Packaging Smoke Tests** | `jpackage` bundles on Windows x64, macOS Intel/ARM, Linux x64 (desktop + headless). | Clean install, `--pair`, Playwright first-run browser download, test execution, and clean uninstall. |
