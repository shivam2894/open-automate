# STAGE-6A-SCHEMA-COUNT-RECONCILIATION

**Finding ID:** `F6-01`  
**Severity:** Medium (Documentation & Catalog Completeness)  
**Classification:** `VERIFIED` (after Stage 6A catalog reconciliation)  
**Source File:** `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql`

## Reconciliation Table

| Object | Initial parser result | Final verified result | Reason for difference | Source evidence |
|---|---:|---:|---|---|
| PostgreSQL Tables | 35 | **40** | Initial regex missed 5 `CREATE TABLE IF NOT EXISTS public.<name>` declarations (`artifact_storage_authority_leadership`, `artifact_storage_coordination`, `artifact_upload_leases`, `artifact_reconciliation_claims`, `system_deployment_configuration`). Note `ip_lockout_records` also uses `CREATE TABLE IF NOT EXISTS` without `public.`. | `V1__init_openautomate_platform.sql` L1357, L1394, L1406, L1418, L1438, L1828 |
| Columns (`CREATE TABLE` bodies) | 575 (est.) | **580** (`543` + `37`) | The 35 non-`public.` tables contain `543` columns and the 5 `public.*` tables contain `37` columns (`6 + 7 + 12 + 7 + 5`). | `V1__init_openautomate_platform.sql` L1–L1841 |
| Columns (`ALTER TABLE ADD COLUMN` net-new) | 0 | **+21** (**601** total) | `V1__init_openautomate_platform.sql` contains `25` `ALTER TABLE ... ADD COLUMN IF NOT EXISTS` clauses (`21` net-new columns across `users`, `execution_workers`, `infrastructure_incidents`, `dataset_execution_snapshots`). Stage 6A updated `schemaCatalog.ts` from `580` to `601` columns. | `V1__init_openautomate_platform.sql` L1354, L1388–1391, L1857–1911, L2264–2272, L2518 |
| SQL Foreign Keys (`REFERENCES`) | 68 | **75** unique (**79** `REFERENCES` lines) | `7` net-new FKs (`executions` L756 & L2518, `transactional_outbox` L1137, `infrastructure_incidents` L1862 & L1911, `dataset_execution_snapshots` L2264, `projects` L2324) were omitted in initial catalog; `4` additional `ALTER TABLE` lines (`L2538`, `L2545`, `L2563`, `L2572`) are `DROP CONSTRAINT + ADD CONSTRAINT` replacements of existing FKs (`75 + 4 = 79` `REFERENCES` lines). | `V1__init_openautomate_platform.sql` L756, L1137, L1862, L1911, L2264, L2324, L2518, L2538–L2572 |
| Indexes | 48 | **48** | Exact match (`CREATE [UNIQUE] INDEX`). | `V1__init_openautomate_platform.sql` |
| Triggers | 5 | **5** | Exact match (`trg_serialize_dev_admin_roles`, `trg_serialize_user_status_mutations`, `trg_prevent_audit_tampering`, `trg_protect_dlq_original_evidence`, `trg_prevent_dlq_deletion`). | `V1__init_openautomate_platform.sql` |
| Views / Sequences / Custom Types | 0 / 0 / 0 | **0 / 0 / 0** | Exact match. | `V1__init_openautomate_platform.sql` |

## Remediation Applied
- Updated `frontend/src/data/architecture-guide/database-storage/schemaCatalog.ts` to include all `601` columns and `75` unique database-enforced foreign keys.
- Updated `docs/architecture-guide/stage-6/database-schema-inventory.md` to replace misnamed table references (`outbox_events` → `transactional_outbox`, `inbox_events` → `control_plane_inbox`, `dlq_evidence_records` → `dlq_archive_records`).
