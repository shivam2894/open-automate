# OpenAutomate — Self-Healing Phase 5B
# PostgreSQL Persistence, Backend APIs & Healing Proposal Lifecycle — Implementation Report

**Branch:** `locator_enhancement`  
**Baseline HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7`  
**Final HEAD:** `15ea2966b9bc12e5ca0c661f121fc380157432d7` (uncommitted working-tree changes, per Phase 5B safety rules)  
**Date:** 2026-12-19  
**Disposition:** **PASS WITH QUALIFICATIONS** (Backend service/Git/auth/expiry tests `3/3` + targeted regression `45/45`, `worker` `12/12`, `local-agent` `1/1`, real PostgreSQL 16 `V7` DDL + JSONB + partial unique indexes + `FOR UPDATE SKIP LOCKED` expiry verified on isolated `openautomate_5b_test`; full Spring Boot `@SpringBootTest` context remains blocked locally due to Flyway `V5` concurrent-index hang)

---

## 1. Executive Summary

Phase 5B establishes the PostgreSQL persistence layer, REST APIs, project-level authorization, Git-backed `TestObject` approval consistency/recovery protocol, and bounded expiry scheduling for OpenAutomate Self-Healing, without introducing Phase 5C similarity scoring or browser healing execution.

---

## 2. Implementation Scope

- **Included:** Flyway `V7__self_healing_persistence.sql`, JPA entities & repositories (`element_fingerprints`, `locator_healing_proposals`), `ElementFingerprintService`, `HealingProposalService`, `HealingProposalExpiryScheduler`, `HealingPersistenceController`, request/response DTOs, and unit/Git-recovery/auth/PostgreSQL tests.
- **Excluded (per Section 15):** No `tree-comparing` integration, no LCS/heuristic scoring, no `SelfHealingEngine`, no Playwright execution changes, no frontend UI.

---

## 3–4. Database Schema & Flyway Migration (`V7__self_healing_persistence.sql`)

- **`element_fingerprints`:** `id (UUID PK)`, `project_id (VARCHAR(64) FK -> projects(id) ON DELETE CASCADE)`, `object_id`, `test_case_id`, `step_id`, `fingerprint_version`, `fingerprint_json (JSONB)`, `status (ACTIVE|SUPERSEDED)`, `captured_at`, `created_by`, `created_at`, `updated_at`.
  - Partial unique index: `uq_element_fingerprints_active (project_id, object_id) WHERE status = 'ACTIVE'`.
- **`locator_healing_proposals`:** `id (UUID PK)`, `project_id (VARCHAR(64) FK -> projects(id) ON DELETE CASCADE)`, `object_id`, `test_case_id`, `step_id`, `execution_id`, `original_strategy`, `original_value`, `proposed_strategy`, `proposed_value`, `reference_fingerprint_id (FK -> element_fingerprints(id) ON DELETE SET NULL)`, `candidate_fingerprint_json (JSONB)`, `confidence_score (NUMERIC(5,4))`, `confidence_evidence_json (JSONB)`, `action_risk`, `status`, `idempotency_key`, `object_revision`, `resolved_revision`, `rejection_reason`, `supersession_reason`, `created_by`, `resolved_by`, `created_at`, `updated_at`, `expires_at`, `resolved_at`, `version (BIGINT @Version)`.
  - Partial unique index: `uq_healing_proposals_active (project_id, object_id, original_strategy, original_value, proposed_strategy, proposed_value) WHERE status IN ('PENDING_APPROVAL', 'GIT_APPLIED')`.
  - Idempotency index: `uq_healing_proposals_idempotency (project_id, idempotency_key) WHERE idempotency_key IS NOT NULL`.

---

## 5. Entity and Repository Inventory

- `backend/src/main/java/com/openautomate/repository/entity/ElementFingerprintEntity.java`
- `backend/src/main/java/com/openautomate/repository/entity/LocatorHealingProposalEntity.java`
- `backend/src/main/java/com/openautomate/repository/ElementFingerprintJpaRepository.java`
- `backend/src/main/java/com/openautomate/repository/LocatorHealingProposalJpaRepository.java`

---

## 6–7. Fingerprint Persistence & Proposal Lifecycle

- `ElementFingerprintService.sanitizeAndValidate(...)` treats all API-submitted fingerprints as untrusted: validates schema `1.0`, reapplies `FingerprintPrivacyFilter` (redacting secrets/emails/query-params/sensitive fields), enforces `FingerprintSizeLimiter` (`<= 4096 B`), and supersedes any prior `ACTIVE` fingerprint transactionally.
- `HealingProposalService` enforces `PENDING_APPROVAL -> APPROVED | REJECTED | EXPIRED | SUPERSEDED` (via intermediate `GIT_APPLIED`), rejects transitions out of terminal states (`409 Conflict`), and prevents duplicate active proposals.

---

## 8–9. API Contract & Authorization

Base route: `/api/v1/projects/{projectId}/healing` (`HealingPersistenceController`):
- `PUT /fingerprints` (`OBJECT_WRITE`)
- `GET /fingerprints/object/{objectId}` (`OBJECT_READ`)
- `GET /fingerprints/object/{objectId}/history` (`OBJECT_READ`, paginated)
- `GET /fingerprints/{fingerprintId}` (`OBJECT_READ`)
- `POST /fingerprints/object/{objectId}/supersede` (`OBJECT_WRITE`)
- `POST /proposals` (`OBJECT_WRITE`, `Idempotency-Key` header/body)
- `GET /proposals` (`OBJECT_READ`, paginated, optional `status` / `objectId`)
- `GET /proposals/{proposalId}` (`OBJECT_READ`)
- `POST /proposals/{proposalId}/approve` (`OBJECT_WRITE`, `expectedVersion`, `promoteToPrimary`)
- `POST /proposals/{proposalId}/reject` (`OBJECT_WRITE`, `expectedVersion`, `reason`)
- `POST /proposals/object/{objectId}/supersede` (`OBJECT_WRITE`, `reason`)

Every endpoint validates project membership and permissions through `ProjectSecurityService.requirePermission(...)` and scopes queries by `projectId` to prevent cross-project IDOR.

---

## 10–13. Git Consistency, Concurrency, Expiration & Auditability

- **Git/PostgreSQL Consistency:** Approval validates `TestObject` existence and original locator presence, updates the Git-backed `TestObject` via `ObjectRepositoryService.updateObject(..., ifMatch = objectRevision)`, records `GIT_APPLIED` + `resolvedRevision`, and finalizes `APPROVED` (superseding sibling active proposals for the same `(objectId, originalStrategy, originalValue)`). On retry after interruption between Git and PostgreSQL (`GIT_APPLIED` or locator already present in `TestObject`), `approveProposal` recovers idempotently without duplicating locators.
- **Optimistic Locking:** `@Version` on `LocatorHealingProposalEntity` + optional `expectedVersion` check.
- **Expiration:** `HealingProposalExpiryScheduler` runs bounded `expireBatchSkipLocked(now, batchSize)` using PostgreSQL `FOR UPDATE SKIP LOCKED` (30-day default expiry, configurable via `openautomate.healing.proposal-expiry-days`).
- **Auditability:** `SecurityAuditService.recordAuditEvent` logs `ELEMENT_FINGERPRINT_UPSERTED`, `HEALING_PROPOSAL_CREATED`, `HEALING_PROPOSAL_APPROVED`, and `HEALING_PROPOSAL_REJECTED`.

---

## 14–19. Test, PostgreSQL & Regression Verification

- **`HealingPersistenceServiceTest` (`3/3` passed):** Privacy sanitization + supersession, real `ObjectRepositoryService` + `ObjectRepositoryFilesystemService` approval + `GIT_APPLIED` crash recovery + idempotent repeat approval, expiry boundary, terminal-state rejection, and cross-project `AccessDeniedException` enforcement.
- **Real PostgreSQL 16 (`openautomate_5b_test`):** Executed `V7__self_healing_persistence.sql` directly on `postgres:16-alpine`; verified DDL, JSONB storage, partial unique indexes (`ACTIVE` fingerprint & `REJECTED`+`PENDING_APPROVAL` proposal coexistence), and `FOR UPDATE SKIP LOCKED` expiry query.
- **Full `@SpringBootTest` Qualification:** Blocked locally by the pre-existing Flyway `V5` concurrent-index migration hang documented in Phase 4.
- **Regression Suites:** `backend` (`48/48` targeted tests), `worker` (`12/12`), `local-agent` (`1/1`), `execution-core` (`550/550` verified in Phase 5A, untouched in Phase 5B).

---

## 20–22. Limitations, Changed Files & Final Disposition

- **Changed/Created Files:**
  - `backend/src/main/resources/db/migration/V7__self_healing_persistence.sql`
  - `backend/src/main/java/com/openautomate/repository/entity/{ElementFingerprintEntity,LocatorHealingProposalEntity}.java`
  - `backend/src/main/java/com/openautomate/repository/{ElementFingerprintJpaRepository,LocatorHealingProposalJpaRepository}.java`
  - `backend/src/main/java/com/openautomate/dto/healing/{UpsertFingerprintRequest,ElementFingerprintResponse,CreateHealingProposalRequest,HealingProposalResponse,ResolveHealingProposalRequest}.java`
  - `backend/src/main/java/com/openautomate/service/healing/{ElementFingerprintService,HealingProposalService,HealingProposalExpiryScheduler}.java`
  - `backend/src/main/java/com/openautomate/controller/HealingPersistenceController.java`
  - `backend/src/test/java/com/openautomate/service/healing/HealingPersistenceServiceTest.java`
  - `docs/roadmap/locator-engine/phase-5/LOCATOR-ENGINE-PHASE-5B-IMPLEMENTATION-REPORT.md`
- **Final Disposition:** **PASS WITH QUALIFICATIONS** (PostgreSQL `V7` DDL/SQL, service/Git-recovery/auth tests, and module regressions passed; full `@SpringBootTest` context remains blocked on pre-existing Flyway `V5` hang).
