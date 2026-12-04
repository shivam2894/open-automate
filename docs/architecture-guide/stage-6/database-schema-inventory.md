# Database Schema Inventory

**Source of Truth:** `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql`  
**Engine:** PostgreSQL 18.3  
**Totals Verified:** `40` tables, `601` columns (including `21` net-new `ALTER TABLE ... ADD COLUMN` columns), `75` unique database-enforced foreign keys (`79` `REFERENCES` lines including `4` `DROP+ADD` replacements), `48` explicit indexes, `5` triggers, `0` views, `0` sequences, `0` custom enum types.

## Schema Domains
1. **Identity & Security (`6` tables):** `users`, `projects`, `project_members`, `api_keys`, `refresh_tokens`, `audit_logs` (shared with operational audit).
2. **Projects, Suites & Datasets (`7` tables):** `test_cases`, `test_case_steps`, `test_suites`, `test_suite_items`, `datasets`, `dataset_rows`, `dataset_variable_mappings`.
3. **Execution, Grid & Telemetry (`17` tables):** `executions`, `execution_steps`, `execution_logs`, `suite_executions`, `suite_test_case_executions`, `execution_workers`, `execution_worker_capabilities`, `execution_worker_assignments`, `worker_session_leases`, `concurrency_reservations`, `execution_heartbeats`, `execution_metrics`, `execution_schedules`, `scheduled_runs`, etc.
4. **Artifacts & Traces (`5` tables):** `execution_artifacts`, `artifact_upload_leases`, `artifact_reconciliation_claims`, `artifact_storage_coordination`, `artifact_storage_authority_leadership`.
5. **Cluster, Messaging & Operations:** `transactional_outbox`, `control_plane_inbox`, `dlq_archive_records`, `cluster_nodes`, `cluster_lock_leases`, `system_deployment_configuration`, `infrastructure_incidents`, `audit_logs`, `ip_lockout_records`, `workspace_leases`.

All 40 tables are browsable and searchable column-by-column in `SchemaExplorer.tsx` and visualized via domain-filtered React Flow graphs in `EntityRelationshipExplorer.tsx`.
