# OpenAutomate Local Agent V1 — API Contracts Specification

> **Architecture Reference:** [LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md](file:///Users/shivam/Desktop/open-automate/docs/local-agent/LOCAL-AGENT-ARCHITECTURE-AND-IMPLEMENTATION-PLAN.md) (`Revision 2.6`)  
> **Error Structure:** Follows OpenAutomate JSON error envelope (`{ "errorCode": "...", "message": "...", "correlationId": "...", "timestamp": "..." }`).  
> **Isolation Rule:** All `/api/v1/local-agents/runtime/**` endpoints accept `ROLE_PERSONAL_AGENT` only (never `ROLE_GRID_WORKER` or normal user cookies), isolated from `/api/v1/grid/**`.

---

## 1. User-Authenticated Endpoints (`Session / CSRF`, `isAuthenticated()`)

### 1.1 Generate Pairing Token
- **Method & Path:** `POST /api/v1/local-agents/pairing-tokens`
- **Auth & Authz:** User session (`SecurityUser`, never `ServiceAccountPrincipal`); rate-limited per user.
- **Request DTO (`CreatePairingTokenRequest`):** `{ "suggestedDisplayName"?: string }`
- **Response (`201 Created`, `PairingTokenResponse`):** `{ "pairingCode": "oap_...", "expiresAt": "ISO-8601", "ttlSeconds": 300 }` (raw `oap_...` returned **once**; SHA-256 stored in `local_agent_pairing_tokens`).
- **Errors:** `401` unauthenticated, `429` rate limit.
- **Idempotency / Retry:** Non-idempotent (generates new 5-min single-use token). Safe to retry on network timeout.
- **Audit:** `LOCAL_AGENT_PAIRING_TOKEN_CREATED`.

### 1.2 List Paired Local Agents
- **Method & Path:** `GET /api/v1/local-agents`
- **Auth & Authz:** User session; returns only rows where `owner_user_id = currentUser.id` and `revoked_at IS NULL`.
- **Response (`200 OK`, `List<LocalAgentSummaryDto>`):** `workerId`, `displayName`, `status` (`ONLINE`/`BUSY`/`OFFLINE`/`TERMINATED`), `os`, `arch`, `agentVersion`, `browserCapabilities`, `lastHeartbeatAt`, `pairedAt`.
- **Idempotency / Retry:** Safe, idempotent `GET`.

### 1.3 Rename Paired Local Agent
- **Method & Path:** `PATCH /api/v1/local-agents/{workerId}`
- **Auth & Authz:** User session; verifies `owner_user_id == currentUser.id` (`403`/`404` otherwise).
- **Request DTO:** `{ "displayName": string (required, 1..80 chars) }`
- **Response (`200 OK`):** Updated `LocalAgentSummaryDto`.
- **Idempotency / Retry:** Idempotent.

### 1.4 Revoke Paired Local Agent
- **Method & Path:** `DELETE /api/v1/local-agents/{workerId}`
- **Auth & Authz:** User session; verifies `owner_user_id == currentUser.id`.
- **Behavior (`@Transactional`):** Immediately sets `local_agent_credentials.revoked_at = clock_timestamp()`, clears `execution_workers.session_token_hash`, sets active incarnations `TERMINATED`, cancels `QUEUED`/unstarted `DISPATCHED` runs (`CANCELLED`), and transitions started runs (`RUNNING`/`WAITING_FOR_USER`) to `CANCEL_PENDING` (pinning `cancel_ack_expires_at = recoveryDeadline`).
- **Response (`204 No Content`):** Empty body.
- **Idempotency / Retry:** Idempotent (repeating on already-revoked agent returns `204`).
- **Audit:** `LOCAL_AGENT_REVOKED`.

### 1.5 Release & Trust Artifact Downloads
- `GET /api/v1/downloads/local-agent/{platform}` (`windows-x64`, `macos-arm64`, `macos-x64`, `linux-x64`) -> `200 OK` binary stream + `X-Checksum-Sha256` (`404` invalid platform).
- `GET /api/v1/downloads/local-agent/keyset.json` (+ `.sig`) -> `200 OK` root-signed `keyset.json`.
- `GET /api/v1/downloads/local-agent/manifest.json` (+ `.sig`) -> `200 OK` release-key-signed `manifest.json`.

---

## 2. Agent-Authenticated Endpoints (`ROLE_PERSONAL_AGENT`)

### 2.1 Register / Pair Agent
- **Method & Path:** `POST /api/v1/local-agents/register`
- **Auth:** `pairingCode` (`oap_...`) in request body (no user session or Grid bootstrap token).
- **Request DTO (`LocalAgentRegisterRequest`):**
  - Required: `pairingCode`, `workerId`, `workerIncarnationId`, `agentVersion`, `protocolVersion`, `os`, `arch`.
  - Optional: `displayName`, `capabilities` (`browserEngine`, `browserVersion`).
- **Response (`200 OK`, `LocalAgentRegisterResponse`):**
  - `workerId`, `workerIncarnationId`, `agentCredential` (`oat_pa_...`, returned **once**), `sessionToken` (`owk_sess_...`), `sessionExpiresInSeconds`, `serverKeysetSequence`, `serverKeysetPayloadDigest`, `serverMinKeysetSequence`.
- **Status Codes:** `200 OK`, `400` validation, `401`/`409` invalid/expired/consumed pairing code, `426` outdated agent version.
- **Idempotency / Transaction:** Single `@Transactional` method atomically consuming `local_agent_pairing_tokens` + inserting `local_agent_credentials` + `execution_workers`. Non-idempotent (single-use code).
- **Audit:** `LOCAL_AGENT_PAIRED`.

### 2.2 Establish Runtime Session
- **Method & Path:** `POST /api/v1/local-agents/auth/session`
- **Auth:** `Authorization: Bearer oat_pa_...` (verified against `local_agent_credentials.credential_hash` where `revoked_at IS NULL`).
- **Request DTO (`LocalAgentSessionRequest`):** Required: `workerId`, `workerIncarnationId`, `agentVersion`, `protocolVersion`, `os`, `arch`; Optional: `capabilities`.
- **Behavior:** Marks any prior active incarnation of `workerId` as `TERMINATED` (`WorkerRegistryService:83` pattern) and mints new `owk_sess_...`.
- **Response (`200 OK`):** `sessionToken` (`owk_sess_...`), `sessionExpiresInSeconds`, `serverKeysetSequence`, `serverKeysetPayloadDigest`, `serverMinKeysetSequence`.
- **Status Codes:** `200`, `401` revoked/invalid `oat_pa_`, `426` outdated version.
- **Audit:** `LOCAL_AGENT_SESSION_STARTED`.

### 2.3 Agent Heartbeat
- **Method & Path:** `POST /api/v1/local-agents/runtime/{workerId}/heartbeat`
- **Auth:** `Authorization: Bearer owk_sess_...` (`workerId` & `workerIncarnationId` must match principal; `revoked_at IS NULL`).
- **Request DTO:** `{ "workerIncarnationId": string, "status": "ONLINE"|"BUSY", "activeExecutions": number, "capabilities"?: [...] }`
- **Response (`200 OK`):** `{ "acknowledgedAt": "ISO-8601", "serverKeysetSequence": number, "serverKeysetPayloadDigest": string, "serverMinKeysetSequence": number }`
- **Status Codes:** `200`, `401` revoked/expired/fenced session, `426`.
- **Idempotency / Timeout:** Idempotent; 5s HTTP timeout, 15s cadence.

### 2.4 Report Security Event
- **Method & Path:** `POST /api/v1/local-agents/runtime/{workerId}/security-events`
- **Auth:** `Authorization: Bearer owk_sess_...`
- **Request DTO:** `{ "eventType": "KEYSET_EQUIVOCATION_DETECTED"|"KEYSET_ROLLBACK_DETECTED"|..., "sequence"?: number, "observedDigest"?: string, "details"?: string }`
- **Response (`202 Accepted`):** `{ "recorded": true }`
- **Audit:** Persists in `security_audit_events`.

### 2.5 Graceful Deregister
- **Method & Path:** `POST /api/v1/local-agents/runtime/{workerId}/deregister`
- **Auth:** `Authorization: Bearer owk_sess_...`
- **Request DTO:** `{ "workerIncarnationId": string, "reason"?: string }`
- **Behavior:** Sets incarnation `TERMINATED`, stops poll eligibility, triggers pinned-suite disconnect handling if active.
- **Response (`200 OK`):** `{ "terminated": true }`

### 2.6 Poll & Claim Assignment
- **Method & Path:** `POST /api/v1/local-agents/runtime/{workerId}/assignments/poll`
- **Auth:** `Authorization: Bearer owk_sess_...` (`ROLE_PERSONAL_AGENT`; enforces `target_scope='PERSONAL_AGENT' AND target_owner_user_id = principal.ownerUserId AND (target_worker_id IS NULL OR target_worker_id = principal.workerId)` via `SKIP LOCKED`).
- **Request DTO:** `{ "workerIncarnationId": string, "supportedBrowsers": ["CHROMIUM", ...] }`
- **Response:** `200 OK` `AssignmentPackage` (includes `assignmentId`, `executionId`, `claimGeneration`, `leaseDurationSeconds: 90`, `gracePeriodSeconds: 30`, `cancelAckToken`, `artifactUploadToken`, `testCasePayload`) OR `204 No Content`.
- **Status Codes:** `200`, `204`, `401` revoked/fenced.

### 2.7 Assignment Lifecycle Endpoints (`/api/v1/local-agents/runtime/{workerId}/assignments/{assignmentId}/...`)
All lifecycle endpoints validate 5-tuple `(assignmentId, executionId, workerId, workerIncarnationId, claimGeneration)` under `PESSIMISTIC_WRITE` (`executions` first, then `execution_worker_assignments`):

| Sub-Path | Auth | Request Required Fields | Response / Behavior | Fencing & Idempotency |
| :--- | :--- | :--- | :--- | :--- |
| `/ack` | `owk_sess_` | `executionId`, `workerIncarnationId`, `claimGeneration` | `200 OK` sets `acknowledged_at`. | Idempotent if same gen; `409 ASSIGNMENT_FENCED` if stale. |
| `/start` | `owk_sess_` | `executionId`, `workerIncarnationId`, `claimGeneration` | `200 OK` sets `started_at`, `status=RUNNING`, `last_heartbeat_at=now`. | `409 ASSIGNMENT_FENCED` if terminal/stale. |
| `/heartbeat` | `owk_sess_` | `executionId`, `workerIncarnationId`, `claimGeneration` | `200 OK` `{ "cancelled": boolean, "claimExpiresAt": "..." }`; advances `last_heartbeat_at` + `claim_expires_at (+90s)`. | `409 ASSIGNMENT_FENCED` if fenced/terminal; `401` if revoked. |
| `/progress` | `owk_sess_` | `executionId`, `workerIncarnationId`, `claimGeneration`, `revision`, `stepResults` | `200 OK` publishes to `ExecutionPubSubBridge` (`/topic/executions/{id}`). | Ignores out-of-order `revision` (`ExecutionDispatchService:874`). |
| `/cancel-ack` | `owk_sess_` **OR** `X-Cancel-Ack-Token` | `executionId`, `workerIncarnationId`, `claimGeneration` | Requires `executions.status == CANCEL_PENDING` & `now < recoveryDeadline`. Consumes `cancel_ack_token_hash`, sets `CANCELLED`. | `409 INVALID_STATE_FOR_CANCEL_ACK` if not `CANCEL_PENDING`; `409 ASSIGNMENT_FENCED` if past deadline/terminal (audited as `LATE_AGENT_TERMINATION_ACKNOWLEDGED`). |
| `/complete` | `owk_sess_` | `executionId`, `workerIncarnationId`, `claimGeneration`, `finalStatus` (`PASSED`\|`FAILED`\|`ERROR`), `failureCategory`? | `200 OK` finalizes terminal status (first-commit wins). | `409 ASSIGNMENT_FENCED` if already terminal/fenced. |
| `/reject` | `owk_sess_` | `executionId`, `workerIncarnationId`, `claimGeneration`, `recoverable`, `reason` | `200 OK` requeues (`started_at IS NULL && recoverable`) or `DEAD_LETTER`. | `409 ASSIGNMENT_FENCED` if started/fenced. |
| `/pause`, `/artifacts`, `/resources`, `/resume-file` | `owk_sess_` / `X-Artifact-Upload-Token` | `executionId`, `claimGeneration` + payload | Reuses existing `GridArtifactService` & `PauseCheckpointHandler` pipelines. | `409 ASSIGNMENT_FENCED` on stale generation (`GridArtifactService:176`). |

---

## 3. Execution Request Extensions (`ExecutionController` & `TestSuiteController`)

- `POST /api/v1/projects/{projectId}/test-cases/{id}/execute` (`ExecutionRequest`): adds optional `executionTarget` (`LOCAL_ENGINE` | `DISTRIBUTED_GRID` | `PERSONAL_AGENT`) and `targetWorkerId` (`string`). Precedence per Revision 2.6 Sec 3.2 (`400` on conflict; `409` if `PERSONAL_AGENT` offline).
- `POST /api/v1/projects/{projectId}/test-suites/{id}/execute` (`StartSuiteExecutionRequest`): adds optional `executionTarget` and `targetWorkerId`. Rejects `SHARED_SESSION` + `PERSONAL_AGENT` with `400`; pins resolved `targetWorkerId` across all suite child runs.
