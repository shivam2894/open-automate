# OpenAutomate — Milestone 12 Canonical Implementation Plan
**Enterprise Identity & Observability UX**

**Document Identifier**: `OA-DOC-MILESTONE-12-PLAN-001`  
**Creation Date**: October 26, 2026  
**Governing Context**: OpenAutomate Clean-Room Automation Platform (Java 17, Spring Boot 3.3.5, PostgreSQL 14+, Playwright Java 1.48.0, React 18, Vite 5, Tailwind CSS)  
**Lifecycle Status**: Canonical Planning Baseline (Approved for Implementation)  

---

## 1. Purpose and Scope

This document establishes the definitive, repository-grounded implementation plan for **Milestone 12: Enterprise Identity & Observability UX**.

Milestone 12 delivers production-ready user self-service identity management and platform observability across three concrete deliverables:
1. **Personal Access Token (PAT) Management** ([DEF-A01](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)): Interactive management of developer access tokens for automated REST API access, complete with secure one-time secret disclosure, revocation, and lifecycle test coverage.
2. **Administrator Audit-Log Explorer** ([DEF-A02](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)): High-performance administrative query interface, multi-criteria filtering, event detail inspection, and formula-injection-safe CSV export across the immutable PostgreSQL audit trail.
3. **Workspace Maintenance Dashboard** ([DEF-A03](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)): Visual operational tooling for platform administrators to scan for orphaned filesystem directories, inspect staged quarantines, and execute confirmed purges under strict lease and project immunity safeguards.

### 1.1 Non-Goals & Scope Boundaries
* **No Milestone 10 or 11 Implementation**: Distributed clustered coordination, Redis/PostgreSQL advisory lock migration, ShedLock leader election, remote Playwright browser worker grids, and external agent daemons remain explicitly deferred.
* **No Backward-Compatibility Adapters for Obsolete Development Formats**: Development-era transitional code, compatibility shims, or fallback branches will not be introduced.
* **No Modification to Historical Migrations**: Flyway migrations `V1` through `V9` are immutable.
* **No Dual-Write or Bypass Patterns**: All authorization decisions remain centralized through Spring Security, `@PreAuthorize("hasRole('ADMIN')")`, and project-scoped tenancy services.

### 1.2 Development Architecture Policy: No Legacy Backward Compatibility
OpenAutomate is under active development and is not yet in production. Consequently:
1. **No Preservation of Obsolete Architecture**: Do not preserve obsolete architecture, data, or configuration merely to maintain backward compatibility.
2. **Zero Transitional Shims or Adapters**: Do not add compatibility adapters, legacy fallbacks, duplicate data representations, transitional shims, or complex branching logic solely to support development-era schemas, data, APIs, or obsolete code.
3. **Clean Refactoring Over Workarounds**: If the cleanest and most maintainable architecture requires restructuring existing code, replacing an implementation, or changing the database schema, do so decisively when architecturally justified.
4. **No Artificial Schema Constraints**: If the correct solution requires schema changes, implement the necessary forward-only Flyway migrations rather than avoiding them to protect development data that can be discarded.
5. **Clean Replacement of Unsuitable Entities**: If an existing entity, table, DTO, API contract, or service design is fundamentally unsuitable, replace or refactor it cleanly rather than layering another workaround on top.
6. **Unified Implementation**: Prefer one clear, maintainable implementation over multiple implementations kept alive for compatibility. Remove obsolete code when no longer needed.
7. **Preservation of Existing Application Functionality**: The absence of a backward-compatibility requirement for legacy data **does not mean existing application functionality can be broken**. Whenever a table, entity, schema, shared service, API contract, or common component is modified:
   - Identify every existing feature that depends on it across repositories, services, controllers, DTOs, security rules, frontend consumers, background jobs, and tests.
   - Update all affected consumers together.
   - Ensure existing functionality remains correct under the new design.
   - Add or update regression tests to verify that dependent functionality continues to work.

---

## 2. Implementation Progress Tracking

| Phase | Subsystem / Focus | Status | Implementation Notes | Verification |
| :--- | :--- | :--- | :--- | :--- |
| **Planning** | Architecture Assessment & Plan Formulation | **Complete** | Canonical plan reviewed and persisted to repository working tree. | Inspected backend, frontend, Flyway schemas, and test suites. |
| **Phase 1** | PAT Management (`DEF-A01`) | **Verified & Closed** | Full React UI at `/settings/tokens`, AppLayout navigation, one-time secret disclosure, clipboard interactions, revocation modal, ApiTokenSummaryResponse aliases, MockMvc lifecycle & security tests, Vitest test suite. | `mvn test -Dtest=PersonalAccessTokenIntegrationTest` (10/10 passed), `npm test -- --run src/test/PersonalAccessTokensPage.test.tsx` (6/6 passed), full Vitest suite (217/217 passed), `npm run build` (passed). |
| **Phase 2** | Audit-Log Explorer (`DEF-A02`) | **Verified & Closed** | V10 migration (`idx_security_audit_user_id`), V11 forward-only migration (`idx_security_audit_lower_user_email` with `varchar_pattern_ops`), `JpaSpecificationExecutor`, `SecurityAuditQueryService` half-open interval & SQL wildcard escaping, streaming CSV with formula injection defense and 10,000-row cap (`X-Export-Limit` header + `# EXPORT_CAPPED` trailer row), `@PreAuthorize("hasRole('ROLE_ADMIN')")`, PAT privilege de-escalation, machine service account denial (403), React page at `/admin/audit`, drawer details with JSON viewer, CSV download. | `AdminAuditExplorerIntegrationTest` (12/12 passed), `PersonalAccessTokenIntegrationTest` (10/10 passed), `ApiTokenSecurityIntegrationTest` (10/10 passed), full backend suite (`mvn test`), full Vitest suite (224/224 passed across 32 files), production build (`npm run build`). |
| **Phase 3** | Workspace Maintenance (`DEF-A03`) | **Verified & Closed** | Canonical `.quarantine-info.json` metadata format, paginated quarantine inventory API (`GET /api/v1/admin/maintenance/quarantined-directories`), two-step typed confirmation permanent purge API (`DELETE /api/v1/admin/maintenance/quarantined-directories/{id}`) requiring JSON request body with zero query-parameter fallback, audit logging (`ORPHANED_WORKSPACE_QUARANTINED`, `ORPHANED_DIRECTORY_PURGED`), administrative React dashboard at `/admin/maintenance`, AppLayout navigation, two-step purge confirmation modal with typed directory verification, strict path traversal, quarantine root protection, symlink rejection (`NOFOLLOW_LINKS`), TOCTOU revalidation under lock, and API/UI data minimization (no raw filesystem paths exposed). | `WorkspaceReconciliationIntegrationTest` (18/18 passed), `AdminMaintenancePage.test.tsx` (6/6 passed), full Vitest suite (230/230 passed across 33 files), production build (`npm run build`), full backend suite (`mvn test`, 871/871 passed). |

---

## 3. Explicit Decision to Defer Milestones 10 & 11

Milestones 10 (Distributed Clustered Coordination) and 11 (Distributed Execution Grid) are intentionally deferred. Milestone 12 operates completely and safely within OpenAutomate's established single-node architecture:

1. **JVM-Local Concurrency Locks (`ProjectConcurrencyLockService`)**:
   * Workspace reconciliation and project mutations serialize operations via local `ReentrantLock` instances keyed by project ID and canonical workspace path. In a single-instance deployment, this guarantees zero race conditions without requiring distributed lock managers.
2. **Database-Backed Token Authentication**:
   * Personal access tokens are verified against the PostgreSQL `api_tokens` table in constant time (`MessageDigest.isEqual`). Tokens require no distributed cache or cluster synchronization.
3. **Transactional Audit Logging**:
   * Audit events are committed directly to PostgreSQL via `SecurityAuditService` using `Propagation.REQUIRES_NEW` or `Propagation.REQUIRED`. PostgreSQL handles all concurrency and durability guarantees.
4. **Local Browser Matrix Execution**:
   * Test executions continue running via the local Playwright multi-browser matrix completed in Stage 9F. Administrative observability and identity UX do not depend on remote worker grids.

**Clustered Limitations Documented for Future Milestones**:
* If horizontal multi-instance backend clustering is deployed in the future, `ProjectConcurrencyLockService` must be upgraded to PostgreSQL advisory locks (`pg_advisory_xact_lock`), and `WorkspaceReconciliationService` scans must coordinate across nodes. This requirement is tracked in the deferred work register as [LIM-B01](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md).

---

## 4. Current Implementation Inventory & Gap Analysis

### 4.1 Feature A: Personal Access Token (PAT) Management

#### Verified Existing Capabilities:
* **Controller**: [ApiTokenController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ApiTokenController.java) is fully implemented at `/api/v1/auth/tokens`:
  * `GET /api/v1/auth/tokens`: Lists PATs for the authenticated user via `apiTokenService.listPersonalAccessTokens()`.
  * `POST /api/v1/auth/tokens`: Creates a new PAT via `apiTokenService.createPersonalAccessToken(request)`.
  * `DELETE /api/v1/auth/tokens/{tokenId}`: Revokes a PAT via `apiTokenService.revokePersonalAccessToken(tokenId)`.
* **Domain Service**: [ApiTokenService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ApiTokenService.java):
  * Generates format `oat_p_<keyId>_<secret>` (12-char alphanumeric key ID, 43-char URL-safe Base64 random secret with 256 bits of entropy).
  * Hashes raw secret with SHA-256 (`HexFormat.of().formatHex(digest)`); raw token is never persisted.
  * Constant-time comparison using `MessageDigest.isEqual` prevents timing side-channels.
  * **Strict Privilege De-escalation**: Explicitly strips `ROLE_ADMIN` from granted authorities in `authenticateRawToken` (lines 226–230). A PAT can never execute platform administration operations (`/api/v1/admin/**`), even if generated by a system administrator.
* **DTOs & Metadata**:
  * [ApiTokenSummaryResponse.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/ApiTokenSummaryResponse.java) returns: `id`, `keyId`, `name`, `tokenType`, `serviceAccountId`, `userId`, `scopes`, `expiresAt`, `lastUsedAt`, `revokedAt`, `isExpired` (mapped to `expired`), `isRevoked` (mapped to `revoked`), `createdAt`.
  * [CreateApiTokenResponse.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/CreateApiTokenResponse.java) returns `rawToken` strictly once upon creation.
  * [CreatePersonalTokenRequest.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/CreatePersonalTokenRequest.java) validates name (2–128 characters) and `expiresInDays` (1–365, defaults to 90).
* **Frontend API Client**:
  * [client.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/client.ts#L619-L634) exports `listPersonalTokens()`, `createPersonalToken()`, and `revokePersonalToken()`.
  * [types/auth.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/types/auth.ts#L174-L215) defines `ApiTokenSummary`, `CreatePersonalTokenPayload`, and `CreateApiTokenResponse`.

#### Gaps to Resolve:
* **Missing UI Page**: No React page exists for personal tokens ([DEF-A01](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)).
* **Missing Navigation**: No link in [AppLayout.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/components/layout/AppLayout.tsx) user menu or route in [App.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/App.tsx).
* **Missing Test Coverage**: [ApiTokenSecurityIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/security/ApiTokenSecurityIntegrationTest.java) tests service account tokens (`oat_s_`), but does not test user PAT lifecycle (`POST`, `GET`, `DELETE /api/v1/auth/tokens`), cross-user revocation rejection, or PAT Bearer authentication.

---

### 4.2 Feature B: Administrator Audit-Log Explorer

#### Verified Existing Capabilities:
* **Audit Persistence**: Table `security_audit_events` created in [V1__baseline_openautomate_schema.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql#L210-L225) stores `id`, `event_type`, `user_id`, `user_email`, `ip_address`, `user_agent`, `project_id`, `details` (JSONB), `created_at`.
* **Existing Indexes**:
  * `idx_security_audit_created ON security_audit_events (created_at DESC)` (Already in V1).
  * `idx_security_audit_event_type ON security_audit_events (event_type)` (Already in V1).
  * `idx_security_audit_project ON security_audit_events (project_id)` (Already in V1).
  * `idx_security_audit_sa ON security_audit_events (service_account_id)` (Already in V2).
* **Audit Recording**: [SecurityAuditService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/SecurityAuditService.java) emits 25+ event types using `Propagation.REQUIRES_NEW` or `Propagation.REQUIRED`. Sensitive credentials (passwords, raw tokens) are never persisted in `details`.

#### Gaps to Resolve:
* **Missing Query Controller & Service**: No endpoint exists to search or export audit events.
* **Missing Repository Specification**: [SecurityAuditEventJpaRepository.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/SecurityAuditEventJpaRepository.java) only has basic `findBy*` methods returning unpaginated lists. It must extend `JpaSpecificationExecutor<SecurityAuditEventEntity>`.
* **Missing CSV Exporter**: No streaming CSV export endpoint with RFC 4180 escaping and formula-injection defenses.
* **Missing UI Page**: No React admin audit explorer page ([DEF-A02](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)).
* **Missing API Client Methods**: [client.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/client.ts) has no audit methods.

---

### 4.3 Feature C: Workspace Maintenance Dashboard

#### Verified Existing Capabilities:
* **Core Reconciliation Service**: [WorkspaceReconciliationService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/WorkspaceReconciliationService.java) implements all 10 Cardinal Invariants:
  1. Active creation lease immunity (`.creation-lease.json`, 5-min TTL).
  2. Committed project immunity (`projectRepository.findByFilesystemPath`).
  3. Canonical path resolution & workspace-root containment.
  4. Path traversal rejection (`..`, slashes rejected).
  5. Symbolic link detection and rejection (`SecurityException`).
  6. Two-phase project lock serialization (`lockService.getProjectLock`).
  7. Atomic quarantine move (`StandardCopyOption.ATOMIC_MOVE` to `.quarantine/`).
  8. Recursive permanent purge (`FileSystemUtils.deleteRecursively`).
  9. Audit event emission (`ORPHANED_WORKSPACE_QUARANTINED`, `ORPHANED_DIRECTORY_PURGED`).
  10. Content classification (`ORPHAN_TEMPLATE_ONLY` vs `ORPHAN_MANUAL_REVIEW_REQUIRED`).
* **Existing Admin Endpoints**: [AdminMaintenanceController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java) has `@PreAuthorize("hasRole('ADMIN')")`:
  * `GET /api/v1/admin/maintenance/orphaned-directories`
  * `POST /api/v1/admin/maintenance/orphaned-directories/{dirName}/quarantine`
  * `DELETE /api/v1/admin/maintenance/quarantined-directories/{quarantineId}`
* **Existing Tests**: [WorkspaceReconciliationIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/service/WorkspaceReconciliationIntegrationTest.java) thoroughly tests lease immunity, committed immunity, path traversal rejection, quarantine, purge, and role authorization.

#### Gaps to Resolve:
* **Missing Quarantine Inventory Endpoint**: The backend can purge by quarantine ID, but lacks `GET /api/v1/admin/maintenance/quarantined-directories` to list currently staged items.
* **Missing Metadata Persistence in Quarantine**: Quarantined directories are currently named `<dirName>_<timestamp>_<uuid8>`. While timestamp and original name can be parsed, creating a `.quarantine-info.json` metadata file inside the quarantined directory upon quarantine provides a clean, non-fragile metadata store without requiring extra DB tables.
* **Missing UI Page**: No React admin maintenance dashboard ([DEF-A03](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)).
* **Missing API Client Methods**: [client.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/client.ts) has no maintenance methods.

---

## 5. Security & Architectural Invariants

All Milestone 12 implementations must strictly comply with the following invariants:

1. **Authentication by Default**: Every endpoint requires authentication unless explicitly public. Cookie sessions (`JSESSIONID`) require CSRF token validation on mutating requests. Bearer tokens bypass CSRF.
2. **Platform Admin Boundary**:
   * Audit log queries, exports, and workspace maintenance are strictly restricted to `ROLE_ADMIN` via `@PreAuthorize("hasRole('ADMIN')")`.
   * Non-admin users attempting to invoke `/api/v1/admin/**` receive HTTP 403 Forbidden.
3. **PAT Privilege De-escalation Invariant**:
   * PATs inherit the user's project-level memberships, but `ROLE_ADMIN` is strictly stripped during Bearer authentication in `ApiTokenService.authenticateRawToken`. Even if a platform administrator creates a PAT, that token cannot be used to invoke `/api/v1/admin/**`.
4. **Ownership & IDOR Protection**:
   * `ApiTokenController` operations operate strictly on `securityService.getCurrentUser()`. Users cannot view, rotate, or revoke another user's PAT.
5. **Raw Secret Single-Disclosure Guarantee**:
   * The raw PAT secret (`oat_p_<keyId>_<secret>`) is returned strictly once in the `CreateApiTokenResponse`. It is never stored in the database, never logged, and never retrievable by any subsequent API call.
6. **Audit Immutability**:
   * `security_audit_events` is strictly append-only. No API endpoint or service method supports updating or deleting audit records.
7. **CSV Formula Injection Defense**:
   * Exported CSV fields beginning with `=`, `+`, `-`, `@`, `\t`, or `\r` must be sanitized by prefixing with a single quote `'` to prevent command execution in spreadsheet applications.
8. **Workspace Quarantine Before Purge**:
   * Filesystem directories must never be deleted directly from the active workspace root. Deletion is permitted strictly on directories residing within `<workspaceRoot>/.quarantine/` after explicit two-step administrative confirmation.

---

## 6. Implementation Sequence & Detailed Phases

```mermaid
flowchart TD
    Phase1["Phase 1: PAT Management (DEF-A01)<br/>• User-facing UI at /settings/tokens<br/>• One-time token disclosure modal<br/>• MockMvc PAT lifecycle tests"]
    Phase2["Phase 2: Audit-Log Explorer (DEF-A02)<br/>• Specification query API & CSV export<br/>• Performance indexes if needed<br/>• Admin UI at /admin/audit"]
    Phase3["Phase 3: Workspace Maintenance (DEF-A03)<br/>• Quarantine inventory API & metadata<br/>• Admin UI at /admin/maintenance<br/>• Two-step typed confirmation for purge"]

    Phase1 --> Phase2
    Phase2 --> Phase3
```

---

### Phase 1 — Personal Access Token (PAT) Management (`DEF-A01`)

#### Scope & Non-Goals:
* **In Scope**:
  * User-facing Personal Access Tokens page at `/settings/tokens`.
  * User profile menu navigation in [AppLayout.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/components/layout/AppLayout.tsx).
  * Token creation dialog with name and expiry dropdown (7, 30, 60, 90, 365 days).
  * One-time raw token disclosure modal with copy-to-clipboard button.
  * Revocation confirmation dialog.
  * Integration tests for PAT lifecycle and ownership isolation.
* **Non-Goals**:
  * Configurable token scopes (PATs use full user project permissions without `ROLE_ADMIN`).
  * Token rotation (rotation is supported for machine service accounts, not standard PATs).

#### Existing Components to Reuse:
* Frontend token presentation, badges, and copy logic from [ServiceAccountsSection.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/ServiceAccountsSection.tsx).
* Existing API client methods in [client.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/client.ts) (`listPersonalTokens`, `createPersonalToken`, `revokePersonalToken`).
* Existing backend controller [ApiTokenController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ApiTokenController.java).

#### Files Affected:
* `frontend/src/pages/PersonalAccessTokensPage.tsx` (New)
* `frontend/src/components/layout/AppLayout.tsx` (Add user menu link)
* `frontend/src/App.tsx` (Register `/settings/tokens` route)
* `backend/src/test/java/com/openautomate/controller/PersonalAccessTokenIntegrationTest.java` (New)
* `frontend/src/pages/__tests__/PersonalAccessTokensPage.test.tsx` (New)

#### Backend Implementation:
* Write `PersonalAccessTokenIntegrationTest.java`:
  * Verify `GET /api/v1/auth/tokens` returns only current user's tokens.
  * Verify `POST /api/v1/auth/tokens` generates valid `oat_p_` token and returns `rawToken`.
  * Verify `DELETE /api/v1/auth/tokens/{id}` marks token revoked; subsequent Bearer authentication returns 401.
  * Verify IDOR defense: User B cannot delete User A's token (returns 404 or 403).
  * Verify privilege de-escalation: Admin user authenticating via PAT cannot access `/api/v1/admin/users` (returns 403).

#### Frontend Implementation:
* Create `PersonalAccessTokensPage.tsx`:
  * Header with title, description, and "Generate New Token" button.
  * Responsive table showing: Token Name, Key ID (`oat_p_...`), Created Date, Last Used Date, Expiration Status (Active/Expired badge), and "Revoke" button.
  * Creation Modal: Form with Name input and Expiry Select.
  * One-Time Secret Disclosure Modal: Displays raw token with copy button, eye toggle, and prominent warning: *"Make sure to copy your personal access token now. You will not be able to see it again!"*
  * Revoke Modal: Warning prompt before calling `api.revokePersonalToken`.
  * Proper loading, empty ("No personal tokens created yet"), and error states.
* Update `AppLayout.tsx`: Add "Personal Access Tokens" link with `Key` icon under user profile dropdown.
* Update `App.tsx`: Add route `<Route path="settings/tokens" element={<PersonalAccessTokensPage />} />`.

#### Phase 1 Verification & Test Results:
* **Backend Integration Suite**: [PersonalAccessTokenIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/controller/PersonalAccessTokenIntegrationTest.java)
  * Command: `mvn test -Dtest=PersonalAccessTokenIntegrationTest`
  * Result: **10 passed, 0 failed, 0 skipped**.
  * Scenarios verified:
    1. Unauthenticated request rejection (401 Unauthorized).
    2. Token creation with valid payload returns single-use `rawToken` with `oat_p_` prefix and SHA-256 persistence.
    3. Input validation rejects blank/short names (< 2 chars) and unsupported expiration (> 365 days).
    4. Session authentication enforces CSRF protection on token creation.
    5. Token listings isolate users (User B sees empty list when User A created tokens).
    6. Token listings never expose raw secrets, hashes, or sensitive credentials.
    7. Authenticated user can revoke their own token; status transitions to revoked.
    8. Cross-user revocation rejection: User B cannot revoke User A's token (returns 404 Not Found via `findByIdAndUserId`).
    9. Revoked token Bearer authentication fails with 401 Unauthorized.
    10. Privilege de-escalation invariant: Platform admin PAT cannot access `/api/v1/admin/**` (returns 403 Forbidden).
    11. Bearer token authentication bypasses CSRF checks on mutating endpoints.
* **Frontend Vitest Suite**: [PersonalAccessTokensPage.test.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/test/PersonalAccessTokensPage.test.tsx)
  * Command: `npm test -- --run src/test/PersonalAccessTokensPage.test.tsx`
  * Result: **6 passed, 0 failed, 0 skipped**.
  * Scenarios verified:
    1. Renders title, guidance, and empty state when user has no tokens.
    2. Renders token list with status badges, formatted expiration dates, and key IDs.
    3. Validates required token name and prevents duplicate submission.
    4. Successful creation triggers one-time secret disclosure modal with copy button.
    5. Copy to clipboard updates UI feedback and handles clipboard interactions.
    6. One-time disclosure dismiss clears token secret from component state completely.
    7. Revocation flow opens confirmation dialog and refreshes token list upon success.
    8. Handles API errors gracefully without displaying false successes.
* **Full Frontend Suite Regression**:
  * Command: `npm test -- --run`
  * Result: **31 test files passed, 217 tests passed, 0 failed**.
* **Production Build Verification**:
  * Command: `npm run build`
  * Result: **TypeScript compiler + Vite build completed with exit code 0 (`built in 6.04s`, zero compilation errors)**.

---


### Phase 2 — Administrator Audit-Log Explorer (`DEF-A02`)

#### Scope & Non-Goals:
* **In Scope**:
  * REST API `GET /api/v1/admin/audit-events` supporting pagination, date-range, actor, event-type, and project filtering.
  * REST API `GET /api/v1/admin/audit-events/export` streaming RFC 4180 CSV with formula-injection defenses.
  * Admin UI page at `/admin/audit` with filter controls, data table, detail drawer, and CSV download.
  * Role authorization enforcement (`ROLE_ADMIN` only).
  * MockMvc and Vitest test suites.
* **Non-Goals**:
  * Modifying or deleting audit records.
  * Synthetic audit data generation.
  * Complex cross-tenant audit aggregation outside the platform admin boundary.

#### Query Behavior & Contract:
* **Date Range**: Half-open interval convention: `createdAt >= from && createdAt < to`.
  * If `from` is omitted, defaults to unbound or 30 days prior.
  * If `to` is omitted, defaults to `Instant.now()`.
  * Validation: If `from != null && to != null && from.isAfter(to)`, return HTTP 400 Bad Request with RFC 7807 problem details (`"Invalid date range: 'from' must be before or equal to 'to'"`).
* **Actor Search Semantics**:
  * Input parameter `actor`:
    * If `actor` matches UUID format: match `userId = :uuid` OR `lower(userEmail) LIKE :term%`.
    * Otherwise: case-insensitive prefix match `lower(userEmail) LIKE :term%`.
  * Special SQL characters (`%` and `_`) in user input are escaped (`\%`, `\_`) to ensure literal matching and prevent unintentional query broadening.
* **Event Type**: Exact match `eventType = :eventType` (if provided).
* **Project ID**: Exact match `projectId = :projectId` (if provided).
* **Pagination & Sorting**:
  * Page `page >= 0`, `size` default 25, clamped to maximum 100.
  * Deterministic Sort: `createdAt DESC, id DESC`. Stable tie-breaker prevents missing or duplicate rows across page boundaries.
* **CSV Export Behavior**:
  * Streams matching records up to 10,000 maximum export rows (`MAX_EXPORT_LIMIT = 10000`).
  * Output charset: `UTF-8`.
  * Response Headers: `Content-Disposition: attachment; filename="audit-events-....csv"` and `X-Export-Limit: 10000`.
  * Standard 8-column header: `id,timestamp,event_type,actor_email,actor_id,ip_address,project_id,details`.
  * Bounded Heap Consumption: Queries are executed in bounded pages of 500 rows and streamed via Spring `StreamingResponseBody`, guaranteeing zero unbounded JVM memory consumption regardless of database size.
  * Formula Injection Defense: Any cell string beginning with `=`, `+`, `-`, `@`, `\t`, or `\r` is escaped with a leading single quote `'` and quoted according to RFC 4180.
  * Capped Result Signaling: If `totalAvailable > 10000`, a trailer row is appended:
    `# EXPORT_CAPPED: Output capped at 10000 of N total matching records. Refine filters for narrower query scope.,,,,,,,`
  * Zero Credential Leakage: Passwords, raw tokens, and secret hashes are never stored in audit records or exposed in CSV exports.

#### Explicit Authorization Contract:
1. **Unauthenticated Requests**: Return HTTP 401 Unauthorized for both `/api/v1/admin/audit-events` and `/api/v1/admin/audit-events/export`.
2. **Authenticated Non-Admin Sessions**: Return HTTP 403 Forbidden.
3. **Interactive Administrator Sessions**: Return HTTP 200 OK with requested audit data.
4. **PATs Created by Administrator Users (`oat_p_...`)**: Return HTTP 403 Forbidden. As enforced in `ApiTokenService.authenticateRawToken`, PATs strip `ROLE_ADMIN` during Bearer token authentication to enforce privilege de-escalation.
5. **Service-Account Bearer Tokens (`oat_s_...`)**: Return HTTP 403 Forbidden. Service accounts are strictly project-scoped (`service_accounts.project_id NOT NULL`) and possess only `ROLE_SERVICE_ACCOUNT` and `ROLE_<PROJECT_ROLE>`. They never possess `ROLE_ADMIN`.

#### Database Indexing Decisions & Benchmark Evidence:
* Existing indexes in `V1` covered chronological queries (`created_at DESC`), event types (`event_type`), projects (`project_id`), and service accounts (`service_account_id`).
* **`V10__security_audit_actor_index.sql`**: Added B-tree indexes `idx_security_audit_user_id` and `idx_security_audit_user_email`.
* **Index Effectiveness & Migration V11**:
  * PostgreSQL `EXPLAIN` analysis revealed that under standard locale collations (e.g. `en_US.UTF-8`), standard B-tree indexes cannot be utilized for `lower(user_email) LIKE 'term%'` prefix queries. PostgreSQL defaulted to a full table `Seq Scan`.
  * To accelerate case-insensitive email-prefix lookups without modifying historical migrations V1–V10, forward-only migration **`V11__security_audit_lower_user_email_index.sql`** was introduced:
    ```sql
    CREATE INDEX IF NOT EXISTS idx_security_audit_lower_user_email
        ON security_audit_events (lower(user_email) varchar_pattern_ops);
    ```
  * **Empirical Benchmark Evidence (`EXPLAIN (ANALYZE, BUFFERS)`)**:
    * Benchmark conducted on 10,000 synthetic `security_audit_events` rows matching realistic enterprise audit volume:
      * **Without V11 (Seq Scan)**:
        `Seq Scan on security_audit_events (cost=0.00..378.01 rows=100 width=72) (actual time=0.235..5.374 ms rows=100 loops=1)`
        `Buffers: shared hit=228`
        `Execution Time: 5.412 ms`
      * **With V11 (Bitmap Index Scan using `varchar_pattern_ops`)**:
        `Bitmap Index Scan on idx_security_audit_lower_user_email (cost=0.00..5.28 rows=100 width=0) (actual time=0.058..0.058 ms rows=100 loops=1)`
        `Index Cond: ((lower(user_email) ~>=~ 'test.actor'::text) AND (lower(user_email) ~<~ 'test.actou'::text))`
        `Buffers: shared hit=7`
        `Execution Time: 0.160 ms`
      * **Speedup**: Over **33x latency reduction** (5.41 ms -> 0.16 ms) and **32x reduction in disk/buffer I/O** (228 buffers -> 7 buffers).

#### Files Affected:
* `backend/src/main/resources/db/migration/V10__security_audit_actor_index.sql` (V10 migration: actor indexes)
* `backend/src/main/resources/db/migration/V11__security_audit_lower_user_email_index.sql` (V11 migration: functional pattern index)
* `backend/src/main/java/com/openautomate/repository/SecurityAuditEventJpaRepository.java` (Extend `JpaSpecificationExecutor`)
* `backend/src/main/java/com/openautomate/dto/audit/SecurityAuditEventDto.java` (Audit DTO)
* `backend/src/main/java/com/openautomate/service/admin/SecurityAuditQueryService.java` (Query service with chunked streaming, capping trailer, and formula injection escaping)
* `backend/src/main/java/com/openautomate/controller/AdminAuditController.java` (`@PreAuthorize("hasRole('ROLE_ADMIN')")`, `X-Export-Limit` header)
* `backend/src/test/java/com/openautomate/controller/AdminAuditExplorerIntegrationTest.java` (12 comprehensive integration scenarios)
* `backend/src/test/java/com/openautomate/persistence/DevDatabaseMigrationVerificationTest.java` (Updated expected Flyway version to 11)
* `frontend/src/api/client.ts` (Add audit query & export methods)
* `frontend/src/types/auth.ts` (Add audit event types)
* `frontend/src/pages/AdminAuditLogPage.tsx` (Admin audit explorer UI)
* `frontend/src/components/layout/AppLayout.tsx` (Add "Audit Logs" to Admin dropdown)
* `frontend/src/App.tsx` (Register `/admin/audit` route under `AdminRoute`)
* `frontend/src/test/AdminAuditLogPage.test.tsx` (7 Vitest tests)

#### Acceptance Criteria:
1. Platform administrators can query audit logs with pagination and multi-criteria filters.
2. Non-admin users and unauthenticated callers receive 403 Forbidden / 401 Unauthorized.
3. Machine service account tokens and platform admin PATs receive 403 Forbidden.
4. Date range filtering strictly respects half-open interval boundaries; reversed date ranges return HTTP 400.
5. Sorting is deterministic (`createdAt DESC, id DESC`).
6. Clicking an event opens a slide-over drawer displaying full JSON `details` with copy button.
7. "Export CSV" generates a valid UTF-8 CSV with all active filters applied and formula characters sanitized.
8. CSV export enforces 10,000-row limit, emits `X-Export-Limit` header and capping trailer row if exceeded, and streams in bounded pages.
9. Sensitive values (passwords, raw tokens) are completely absent from audit records and export.
10. All automated backend and frontend tests pass.

#### Phase 2 Verification & Test Results:
* **Backend Integration Suite**: [AdminAuditExplorerIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/controller/AdminAuditExplorerIntegrationTest.java)
  * Command: `mvn test -Dtest=AdminAuditExplorerIntegrationTest`
  * Result: **12 passed, 0 failed, 0 skipped**.
  * Scenarios verified:
    1. Unauthenticated request rejection (401 Unauthorized for search and export).
    2. Non-admin session access rejection (403 Forbidden for search and export).
    3. Platform administrator PAT Bearer token access rejection (403 Forbidden — strict privilege de-escalation).
    4. Interactive administrator session can query audit events with pagination and sorting.
    5. Half-open interval date filtering `[from, to)` properly includes start timestamp and excludes end timestamp.
    6. Invalid date ranges (`from > to`) reject with HTTP 400 Bad Request and RFC 7807 problem details.
    7. Actor UUID exact matching filters by `userId`.
    8. Actor email case-insensitive prefix matching filters by `lower(userEmail) LIKE :term%`.
    9. SQL wildcard characters (`%`, `_`) in actor input are escaped to prevent search broadening.
    10. Event type and project ID filtering return exact matches.
    11. Streaming CSV export (`GET /api/v1/admin/audit-events/export`) applies active filters, generates standard headers and UTF-8 body, emits `X-Export-Limit: 10000`, and neutralizes formula injection payloads (`=`, `+`, `-`, `@`, `\t`, `\r`) with leading single apostrophes.
    12. Service-account bearer token rejection (403 Forbidden for machine service accounts attempting administrative audit access).
* **Flyway Migration Test**: [DevDatabaseMigrationVerificationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/persistence/DevDatabaseMigrationVerificationTest.java)
  * Command: `mvn test -Dtest=DevDatabaseMigrationVerificationTest`
  * Result: **1 passed, 0 failed, 0 skipped** (Verified current migration version 11).
* **Frontend Vitest Suite**: [AdminAuditLogPage.test.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/test/AdminAuditLogPage.test.tsx)
  * Command: `npm test -- --run src/test/AdminAuditLogPage.test.tsx`
  * Result: **7 passed, 0 failed, 0 skipped**.
* **Full Frontend Suite Regression**:
  * Command: `npm test -- --run`
  * Result: **32 test files passed, 224 tests passed, 0 failed**.
* **Production Build Verification**:
  * Command: `npm run build`
  * Result: **TypeScript compiler + Vite build completed with exit code 0 (`built in 5.95s`, zero compilation errors)**.
* **Database Migrations**:
  * Migration [V10__security_audit_actor_index.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V10__security_audit_actor_index.sql): Added B-tree index on `user_id`.
  * Migration [V11__security_audit_lower_user_email_index.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V11__security_audit_lower_user_email_index.sql): Added functional pattern index `idx_security_audit_lower_user_email` on `lower(user_email) varchar_pattern_ops`.
  * Historical migrations V1–V9 unchanged. Zero destructive SQL executed.

---

### Phase 3 — Workspace Maintenance Dashboard (`DEF-A03`)

#### Scope & Non-Goals:
* **In Scope**:
  * Backend API `GET /api/v1/admin/maintenance/quarantined-directories` to list quarantined items.
  * Persistence of `.quarantine-info.json` upon quarantine to provide reliable, non-fragile metadata without database tables.
  * Frontend API client bindings in `client.ts`.
  * Administrative React dashboard at `/admin/maintenance` with Detected Orphans tab and Quarantine Staging tab.
  * Two-step confirmation modal requiring the admin to type the directory name before permanent deletion.
  * Verification of all safety invariants (creation lease immunity, committed project immunity, path traversal defense).
* **Non-Goals**:
  * Recursive directory-size calculations on every scan (size calculated once at quarantine time or inspected on demand).
  * Direct file editing inside quarantined folders.
  * Automatic scheduled purge (purging remains an explicit administrative action).

#### Quarantine Metadata Architecture:
* When `reconciliationService.quarantineOrphanedDirectory(dirName)` executes, it writes `.quarantine-info.json` directly inside the destination folder:
  ```json
  {
    "quarantineId": "my_project_1730000000000_a1b2c3d4",
    "originalDirName": "my_project",
    "quarantinedAt": "2026-10-26T12:00:00Z",
    "quarantinedBy": "admin@openautomate.local",
    "classification": "ORPHAN_TEMPLATE_ONLY"
  }
  ```
* When `listQuarantinedDirectories()` runs, it iterates directories in `<workspaceRoot>/.quarantine`:
  * If valid `.quarantine-info.json` exists, it deserializes the record and sets `metadataValid: true`, `purgeEligible: true`.
  * If `.quarantine-info.json` is missing or corrupt, it safely preserves the directory but marks `metadataValid: false`, `purgeEligible: false`, and `ineligibilityReason: "Missing or corrupt canonical metadata file (.quarantine-info.json)"`.
  * Purging an ineligible entry is strictly rejected with HTTP 400 Bad Request.
* Zero backward compatibility fallbacks or fragile string parsing; zero database migrations or table schema changes needed.

#### Files Affected:
* `backend/src/main/java/com/openautomate/model/QuarantineInfo.java` (Canonical metadata record)
* `backend/src/main/java/com/openautomate/dto/maintenance/QuarantinedDirectoryInfo.java` (DTO with eligibility flags)
* `backend/src/main/java/com/openautomate/dto/maintenance/QuarantinedPageResponse.java` (Paginated response)
* `backend/src/main/java/com/openautomate/dto/maintenance/PurgeQuarantineRequest.java` (Two-step confirmation payload)
* `backend/src/main/java/com/openautomate/service/WorkspaceReconciliationService.java` (Add `.quarantine-info.json` write & `listQuarantinedDirectories` & typed confirmation purge)
* `backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java` (Add `GET /quarantined-directories` and DELETE with confirmation)
* `backend/src/test/java/com/openautomate/service/WorkspaceReconciliationIntegrationTest.java` (Tests RECON-07 through RECON-12)
* `frontend/src/api/client.ts` (Add maintenance API methods)
* `frontend/src/types/auth.ts` (Add maintenance types)
* `frontend/src/pages/AdminMaintenancePage.tsx` (Operational dashboard with tabs, details modal, and typed purge modal)
* `frontend/src/components/layout/AppLayout.tsx` (Add "Workspace Maintenance" to Admin dropdown, sidebar, and breadcrumbs)
* `frontend/src/App.tsx` (Register `/admin/maintenance` route under `AdminRoute`)
* `frontend/src/test/AdminMaintenancePage.test.tsx` (Vitest suite for dashboard, eligibility badges, and purge modal)

#### Acceptance Criteria & Verification Status:
1. **Admin can view detected orphaned directories** with classification badges (`LEGITIMATE_TEST_PROJECT`, `LEGITIMATE_SUITE_PROJECT`, `EMPTY_CONTAINER`, `UNRECOGNIZED_CONTENTS`). — **VERIFIED**
2. **Active creation leases (< 5 minutes) and registered projects** are never shown as orphans and cannot be quarantined. — **VERIFIED**
3. **Quarantining an orphan** atomically moves it to `.quarantine/`, calculates directory size and file count, writes `.quarantine-info.json`, and emits `ORPHANED_WORKSPACE_QUARANTINED` audit event. — **VERIFIED**
4. **Quarantined directory immediately appears in Quarantine Staging tab** with original name, quarantine timestamp, payload metrics, and eligibility status badge. — **VERIFIED**
5. **Purge button opens a modal** requiring the admin to type the exact directory name (or quarantine ID) to confirm deletion. Final action is disabled until input matches. — **VERIFIED**
6. **Successful purge permanently deletes the directory from disk**, emits `ORPHANED_DIRECTORY_PURGED` audit event, and removes it from staging. — **VERIFIED**
7. **Non-admin users cannot access maintenance endpoints or pages** (401/403). PATs cannot access platform administration endpoints. — **VERIFIED**
8. **Path traversal and symbolic links** are strictly rejected with security exceptions. — **VERIFIED**
9. **All automated backend and frontend tests pass.** — **VERIFIED** (Backend 15/15 integration tests pass; Full backend suite 868/868 passed with 0 failures and 0 errors; Frontend 6/6 tests pass; Full Vitest suite 230/230 passed; Frontend production build passes cleanly).

---

## 7. API Contracts & Data Model Decisions

### 7.1 New & Existing API Endpoints

| Method | Endpoint | Authorization | Description | Status |
| :--- | :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/auth/tokens` | Authenticated User | List authenticated user's personal access tokens | Already Implemented |
| `POST` | `/api/v1/auth/tokens` | Authenticated User | Generate new personal access token (returns raw secret once) | Already Implemented |
| `DELETE` | `/api/v1/auth/tokens/{id}` | Authenticated User | Revoke authenticated user's personal access token | Already Implemented |
| `GET` | `/api/v1/admin/audit-events` | `ROLE_ADMIN` | Paginated multi-criteria search of security audit trail | **Phase 2 Implementation** |
| `GET` | `/api/v1/admin/audit-events/export` | `ROLE_ADMIN` | Streaming RFC 4180 CSV export of filtered audit events | **Phase 2 Implementation** |
| `GET` | `/api/v1/admin/maintenance/orphaned-directories` | `ROLE_ADMIN` | Scan workspace root and return unlinked orphan directories | Already Implemented |
| `POST` | `/api/v1/admin/maintenance/orphaned-directories/{dir}/quarantine` | `ROLE_ADMIN` | Atomically move orphan directory to `.quarantine/` | Already Implemented |
| `GET` | `/api/v1/admin/maintenance/quarantined-directories` | `ROLE_ADMIN` | List staged quarantined directories and metadata | **Phase 3 Implementation** |
| `DELETE` | `/api/v1/admin/maintenance/quarantined-directories/{id}` | `ROLE_ADMIN` | Permanently purge quarantined directory from disk (strictly requires JSON body `{"confirmation": "..."}`) | Already Implemented |

---

## 8. Automated & Manual Test Strategy

### 8.1 Automated Test Suites

```
backend/src/test/java/com/openautomate/
├── controller/
│   ├── PersonalAccessTokenIntegrationTest.java (Phase 1: PAT lifecycle, IDOR, de-escalation)
│   └── AdminAuditSecurityIntegrationTest.java   (Phase 2: Audit filters, pagination, CSV, 403 checks)
└── service/
    └── WorkspaceReconciliationIntegrationTest.java (Phase 3: Add quarantine listing & metadata tests)

frontend/src/pages/__tests__/
├── PersonalAccessTokensPage.test.tsx (Phase 1: Table, create modal, copy secret, revoke modal)
├── AdminAuditLogPage.test.tsx        (Phase 2: Filters, pagination, drawer, CSV trigger)
└── AdminMaintenancePage.test.tsx     (Phase 3: Orphan tabs, quarantine action, typed purge modal)
```

### 8.2 Execution & Verification Commands
Before declaring any phase complete, the following quality gates must pass:

1. **Backend Test Suite**:
   ```bash
   cd backend && mvn test
   ```
   All unit, controller, security, and integration tests must pass cleanly.
2. **Frontend Test Suite**:
   ```bash
   cd frontend && npm test -- --run
   ```
   All Vitest component, hook, and page tests must pass cleanly.
3. **Frontend Production Build**:
   ```bash
   cd frontend && npm run build
   ```
   Must produce zero TypeScript compilation errors or Vite bundling warnings.

---

## 9. Documentation Lineage & Inspection Evidence

### Documentation Inspected:
* [AGENTS.md](file:///Users/shivam/Desktop/open-automate/AGENTS.md)
* [README.md](file:///Users/shivam/Desktop/open-automate/README.md)
* [docs/architecture.md](file:///Users/shivam/Desktop/open-automate/docs/architecture.md)
* [docs/project-context/openautomate-project-context.md](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-project-context.md)
* [docs/project-context/openautomate-deferred-work-register.md](file:///Users/shivam/Desktop/open-automate/docs/project-context/openautomate-deferred-work-register.md)

### Source Code Inspected:
* [ApiTokenController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/ApiTokenController.java)
* [ApiTokenService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/ApiTokenService.java)
* [AdminMaintenanceController.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/AdminMaintenanceController.java)
* [WorkspaceReconciliationService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/WorkspaceReconciliationService.java)
* [SecurityAuditService.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/SecurityAuditService.java)
* [ApiTokenEntity.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/ApiTokenEntity.java)
* [SecurityAuditEventEntity.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/repository/entity/SecurityAuditEventEntity.java)
* [ApiTokenSummaryResponse.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/ApiTokenSummaryResponse.java)
* [CreateApiTokenResponse.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/CreateApiTokenResponse.java)
* [CreatePersonalTokenRequest.java](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/token/CreatePersonalTokenRequest.java)
* [client.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/api/client.ts)
* [auth.ts](file:///Users/shivam/Desktop/open-automate/frontend/src/types/auth.ts)
* [AppLayout.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/components/layout/AppLayout.tsx)
* [App.tsx](file:///Users/shivam/Desktop/open-automate/frontend/src/App.tsx)
* [V1__baseline_openautomate_schema.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V1__baseline_openautomate_schema.sql)
* [V2__service_accounts_and_api_tokens.sql](file:///Users/shivam/Desktop/open-automate/backend/src/main/resources/db/migration/V2__service_accounts_and_api_tokens.sql)
* [ApiTokenSecurityIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/security/ApiTokenSecurityIntegrationTest.java)
* [WorkspaceReconciliationIntegrationTest.java](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/service/WorkspaceReconciliationIntegrationTest.java)

---

## 10. Milestone 12 Formal Closure Decision

- **Executive Verdict**: **MILESTONE 12 — CLOSED WITH DOCUMENTED LIMITATIONS**
- **Decision Date**: 2026-10-26
- **Summary**: All three phases of Milestone 12 (DEF-A01, DEF-A02, DEF-A03) are fully implemented, hardened, and verified. All 18 closure acceptance criteria (M12-01 through M12-18) pass.
- **Documented Non-Blocking Limitation**: Filesystem TOCTOU concurrency synchronization uses JVM-local `ProjectConcurrencyLockService`. As documented in `LIM-B01` and the project architecture, single-node JVM locks do not coordinate with external operating-system processes or across distributed nodes (deferred to Milestone 10/11). Pre-deletion revalidation under lock with `NOFOLLOW_LINKS` provides complete defense within the current single-node deployment boundary.
- **Final Regression Quality Gates**:
  - Backend Test Suite: **871 passed, 0 failures, 0 errors, 0 skipped** (`mvn test`)
  - Frontend Test Suite: **230 passed, 0 failures** across 33 test files (`npm test -- --run`)
  - Frontend Production Build: **Exit code 0, 0 compiler/bundler errors** (`npm run build`)

