# STAGE-6A-JPA-JDBC-AND-FLYWAY-AUDIT

**Finding ID:** `F6-02`  
**Severity:** Low (Documentation Precision)  
**Classification:** `VERIFIED`  
**Source Files:**
- `backend/src/main/resources/application.properties` (L23–L29)
- `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql`
- `backend/src/main/java/com/openautomate/repository/entity/` (40 files)
- `backend/src/main/java/com/openautomate/repository/` (40 `JpaRepository` files + 40 entities = 80 Java files)

## Verification Findings

1. **Flyway Execution vs. Hibernate Validation (`F6-02`)**
   - `spring.flyway.enabled=true`, `spring.flyway.locations=classpath:db/migration`, `spring.flyway.baseline-on-migrate=true`.
   - On an **uninitialized** database, Flyway executes `V1__init_openautomate_platform.sql` before JPA/Hibernate initializes.
   - On an **initialized** database, Flyway checks `flyway_schema_history` checksums and skips already-applied migrations (if a pre-existing non-Flyway schema exists, `baseline-on-migrate=true` baselines it at `V1`).
   - **What Flyway validates:** migration file naming, version ordering, and checksums in `flyway_schema_history`.
   - **What Hibernate validates (`spring.jpa.hibernate.ddl-auto=validate`):** that every `@Entity` class, `@Table`, `@Column`, and identifier type matches the live database schema at startup without modifying DDL.
   - `spring.jpa.open-in-view=false` prevents lazy-loading queries during HTTP view serialization.
   - No other migration engine (e.g., Liquibase) is present.

2. **JPA, Repositories & Direct JDBC**
   - `40 / 40` tables map 1-to-1 to `@Entity` classes and `JpaRepository` interfaces.
   - `9` backend services use `JdbcTemplate` / `NamedParameterJdbcTemplate` for `FOR UPDATE SKIP LOCKED`, `clock_timestamp()`, `pg_advisory_lock`, and transactional outbox/inbox queries.
   - The deterministic 7-tier lock ordering (`concurrency_reservations` → `suite_executions` → `suite_test_case_executions` → `executions` → `execution_worker_assignments` → `execution_workers` → `worker_session_leases`) is accurately represented.
