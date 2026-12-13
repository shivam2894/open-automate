# OpenAutomate Local Agent V1 — Phase Dependency Matrix & Vertical Slice

> **Architecture Reference:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`)

---

## 1. Phase Dependency Graph

```mermaid
flowchart TD
    P0["Phase 0: Baseline & Compat Audit"] --> P1["Phase 1: DB Schema (V4+V5) & Backend Foundation"]
    P1 --> P2["Phase 2: Pairing, Auth, Revocation & OS Keyrings"]
    P1 --> P3["Phase 3: Control Plane Dispatch, Lease (120s), Cancel & Suite Pinning"]
    P2 --> P4["Phase 4: Local Agent Executable (worker/ Adaptation + Keyset)"]
    P3 --> P4
    P3 --> P5["Phase 5: Frontend UX (3-Target Selector, Pairing Modal, Results)"]
    P4 --> P6["Phase 6: Packaging, Signing & Distribution"]
    P3 --> P7["Phase 7: Observability & Operational Readiness"]
    P4 --> P7
    P4 --> P8["Phase 8: Full Integration, Regression & Release Verification"]
    P5 --> P8
    P6 --> P8
    P7 --> P8
```

---

## 2. Minimum Vertical Slice (Milestone M1)

Before expanding to Suites, Packaging, or Keyset Auto-Updates, **Milestone M1** proves the end-to-end architecture across Phases 1–4 (+ minimal Phase 5 UI hook):
1. Apply `V4` + `V5` migrations (verified via Testcontainers).
2. Generate pairing code (`POST /api/v1/local-agents/pairing-tokens`) and pair one CLI Local Agent (`POST /api/v1/local-agents/register`).
3. Establish runtime session (`POST /auth/session`) and send 15s heartbeats (`POST /heartbeat`).
4. Dispatch one single-Test-Case execution (`executionTarget = PERSONAL_AGENT`) to that `targetWorkerId`.
5. Agent polls (`SKIP LOCKED`), claims (`cancelAckToken` minted), `/start`s, runs Playwright locally (headless or `headless=false`), streams `/progress` to STOMP `/topic/executions/{id}`, uploads artifacts, and reports `/complete (PASSED)`.
6. Web App displays live progress and final `PASSED` result with `Local PC` badge.

**Expansion Sequence Post-M1:**
- **M2 (Reliability & Security):** `30s`/`120s` recovery deadline, `cancelAckToken` + administrative revocation, new-incarnation fencing, and `WAITING_FOR_USER` pause/resume.
- **M3 (Suites & UX):** Single-agent pinned Test Suites (`STOP_ON_FAILURE` / `CONTINUE_ON_FAILURE` / `NOT_RUN` guard) + full Phase 5 Frontend modals.
- **M4 (Release):** Keyset 10-case validator, `jpackage`/`jlink` cross-platform bundles, OS code signing/notarization, observability, and Phase 8 full regression.

---

## 3. Phase Summary Matrix

| Phase | Complexity | Hard Dependencies | Primary Exit Gate |
| :--- | :--- | :--- | :--- |
| **Phase 0** | `S` | None | Baseline tests green; `worker/` AMQP isolation verified. |
| **Phase 1** | `M` | Phase 0 | `PersonalAgentFlywayMigrationIT` (`V4`+`V5` `.sql.conf`) + `ExecutionTargetResolverTest` pass. |
| **Phase 2** | `M` | Phase 1 | Atomic pairing concurrency test + OS keyring / headless Linux + revocation auth tests pass. |
| **Phase 3** | `L` | Phase 1 | `30s`/`120s` boundary tests, `cancelAckToken` race tests, suite disconnect & `NOT_RUN` guard tests pass. |
| **Phase 4** | `L` | Phase 2, 3 | Local Agent CLI boots without AMQP/DB/Redis, passes M1 vertical slice & 10-case keyset tests. |
| **Phase 5** | `M` | Phase 3 | Vitest + `ExecutionSettings` backward compat + UI skills compliance verified. |
| **Phase 6** | `L` | Phase 4 | `jpackage` bundles pass smoke tests on Win/macOS/Linux; Playwright license check signed off. |
| **Phase 7** | `S` | Phase 3, 4 | Micrometer metrics, `security_audit_events`, and operator diagnostic states verified. |
| **Phase 8** | `L` | Phase 4–7 | Full backend (`232+`), frontend (`93+`), E2E, security, and `LOCAL_ENGINE`/`DISTRIBUTED_GRID` regression pass. |
