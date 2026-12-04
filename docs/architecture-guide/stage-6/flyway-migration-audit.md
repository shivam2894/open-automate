# Flyway Migration Audit

## Active Migrations
- **Version:** `V1`
- **File:** `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql`
- **Type:** Consolidated Baseline SQL Migration
- **Objects Created:** `40` tables, `48` indexes, `68` foreign-key constraints, `5` triggers (`updated_at` / integrity triggers), `0` views.

## Safety & Operational Notes
- `spring.flyway.enabled: true` executes baseline schema verification before HikariCP serves application traffic.
- `hibernate.ddl-auto: validate` ensures entity mappings cannot silently drift from Flyway SQL.
- 5 coordination/deployment tables use `CREATE TABLE IF NOT EXISTS public.<name>` (`artifact_storage_authority_leadership`, `artifact_storage_coordination`, `artifact_upload_leases`, `artifact_reconciliation_claims`, `system_deployment_configuration`).
