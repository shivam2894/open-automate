# OpenAutomate — Phase 8 Database & Persistence Design

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Database Architecture, Entity Model & Schema Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the relational database schemas, active Flyway migrations (V1–V14), V15 migration specification, JPA entities, indices, foreign keys, uniqueness constraints, and lifecycle persistence for Data Provider execution.

---

## 1. Relational Entity Relationship Diagram

```mermaid
erDiagram
    PROJECTS ||--o{ DATASETS : contains
    DATASETS ||--o{ DATASET_VARIABLE_MAPPINGS : defines
    DATASETS ||--o{ DATASET_EXECUTION_SNAPSHOTS : snapshots
    PROJECTS ||--o{ EXECUTIONS : owns
    EXECUTIONS ||--o{ STEP_EXECUTION_RESULTS : records
    EXECUTIONS ||--o{ EXECUTION_ARTIFACTS : captures
    SUITE_EXECUTIONS ||--o{ SUITE_TEST_CASE_EXECUTIONS : orchestrates
    SUITE_EXECUTIONS ||--o{ DATASET_EXECUTION_SNAPSHOTS : snapshots
    DATASET_EXECUTION_SNAPSHOTS ||--o{ SUITE_TEST_CASE_EXECUTIONS : references

    DATASETS {
        string id PK
        string project_id FK
        string name
        string format
        string storage_path
        string sha256_hash
        int row_count
        int column_count
        jsonb columns
        int version
    }

    DATASET_VARIABLE_MAPPINGS {
        string id PK
        string project_id FK
        string dataset_id FK
        string name
        boolean is_default
        jsonb mapping_rules
    }

    DATASET_EXECUTION_SNAPSHOTS {
        string id PK
        string suite_execution_id FK "Nullable: Set for Suite runs"
        string execution_id FK "Nullable: Set for Standalone runs"
        string dataset_id FK
        string dataset_name
        int dataset_version
        string dataset_sha256
        int row_count
        jsonb columns
        jsonb normalized_rows
        timestamp captured_at
    }

    STEP_EXECUTION_RESULTS {
        string id PK
        string execution_id FK
        bigint claim_generation
        int data_iteration_index
        int step_index
        string step_name
        string status
        bigint duration_ms
        text expected_value
        text actual_value
        string diagnostic_code
        string comparison_mode
    }
```

---

## 2. Current Schema Inspection (Migrations V1–V14)

Inspection of the active database migrations confirms the current state of `dataset_execution_snapshots`:

1. **V1 Migration (`V1__init_openautomate_platform.sql`)**:
   - Initialized table with `execution_id`, `dataset_id`, `iteration_index`, and `row_data_json`.
   - Created constraint `uq_dataset_snapshots_iteration UNIQUE (execution_id, iteration_index)`.
2. **V10 Migration (`V10__audit_fk_and_recovery_indexes.sql`)**:
   - Expanded table to store full dataset captures: added `suite_execution_id`, `dataset_name`, `dataset_version`, `dataset_sha256`, `format`, `row_count`, `columns`, `normalized_rows`, `captured_at`.
   - Made `execution_id` nullable.
   - Added foreign key `REFERENCES suite_executions(id) ON DELETE CASCADE`.
   - Added constraint `uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256)`.
   - Defaulted `iteration_index` to 0 and `row_data_json` to `'{}'::jsonb`.

### The Existing Architectural Gaps:
- `uq_dataset_snapshots_iteration UNIQUE (execution_id, iteration_index)` is an obsolete relic from when snapshots stored individual rows rather than the entire tabular dataset. When inserting a snapshot for a standalone execution with default `iteration_index = 0`, it prevents multiple datasets from being snapshotted under that execution.
- `uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256)` covers suite executions, but standalone executions have `suite_execution_id = NULL` and lack a deterministic uniqueness constraint.
- Neither constraint cleanly models the rule that **within an execution owner (suite or standalone test), exactly one snapshot must exist per logical dataset**.

---

## 3. Canonical Snapshot Ownership & Deduplication Model

### 3.1 Strict Ownership Invariant
Every dataset execution snapshot must belong to **exactly one logical execution owner**:
- For **Suite Executions**: `suite_execution_id` is set; `execution_id` is `NULL`.
- For **Standalone Test Case Executions**: `execution_id` is set; `suite_execution_id` is `NULL`.

This is enforced at the database level via a `CHECK` constraint:
```sql
CONSTRAINT ck_snapshot_owner CHECK (
    (suite_execution_id IS NOT NULL AND execution_id IS NULL) OR
    (suite_execution_id IS NULL AND execution_id IS NOT NULL)
)
```

### 3.2 Deduplication Rules
1. **Suite Execution**:
   - Captured once at suite initialization.
   - If multiple test cases in the suite reference the same `dataset_id`, they all reuse the same snapshot.
   - If test cases reference different datasets, each dataset gets its own snapshot under that `suite_execution_id`.
   - Uniqueness: Exactly one snapshot per `(suite_execution_id, dataset_id)`.
2. **Standalone Test Case Execution**:
   - Captured once at execution start prior to iteration expansion.
   - Uniqueness: Exactly one snapshot per `(execution_id, dataset_id)`.

---

## 4. Flyway Migration Plan: `V15__phase_08_standalone_test_case_data_provider.sql`

In accordance with platform policy:
- **No `IF NOT EXISTS` or `DROP ... IF EXISTS`** in the migration script. The migration must execute deterministically and fail fast on schema drift.
- Explicit `DROP CONSTRAINT` and index replacements.

```sql
-- ==============================================================================
-- OpenAutomate Flyway Migration V15
-- Milestone: Phase 8 — Data Provider Full Integration Testing
-- Scope: Reconcile dataset_execution_snapshots ownership, constraints, and indexes
-- ==============================================================================

-- 1. Drop obsolete legacy constraints
ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT uq_dataset_snapshots_iteration;

ALTER TABLE public.dataset_execution_snapshots
    DROP CONSTRAINT uq_snapshot_suite_sha;

-- 2. Enforce exclusive ownership invariant (suite_execution_id XOR execution_id)
ALTER TABLE public.dataset_execution_snapshots
    ADD CONSTRAINT ck_dataset_snapshot_owner CHECK (
        (suite_execution_id IS NOT NULL AND execution_id IS NULL) OR
        (suite_execution_id IS NULL AND execution_id IS NOT NULL)
    );

-- 3. Create partial unique indexes for deterministic deduplication
CREATE UNIQUE INDEX uq_snapshot_suite_dataset
    ON public.dataset_execution_snapshots (suite_execution_id, dataset_id)
    WHERE suite_execution_id IS NOT NULL;

CREATE UNIQUE INDEX uq_snapshot_execution_dataset
    ON public.dataset_execution_snapshots (execution_id, dataset_id)
    WHERE execution_id IS NOT NULL;

-- 4. Create lookup and foreign-key performance indexes
CREATE INDEX idx_dataset_snapshots_exec
    ON public.dataset_execution_snapshots (execution_id)
    WHERE execution_id IS NOT NULL;

CREATE INDEX idx_executions_parent_iteration
    ON public.executions (suite_execution_id, data_iteration_index);
```

### 4.1 Fresh-Database Verification Procedure
To verify this migration cleanly during Stage B:
1. `mvn flyway:clean -Dflyway.cleanDisabled=false` (in test/dev environment).
2. `mvn flyway:migrate`.
3. Inspect `\d dataset_execution_snapshots` to confirm constraints and partial unique indexes.
4. Execute `DatasetSnapshotDatabaseIntegrationTest` to verify both suite and standalone snapshot insertion and deduplication.

---

## 5. JPA Entity & Repository Contracts

### 5.1 DatasetExecutionSnapshotEntity
```java
@Entity
@Table(name = "dataset_execution_snapshots")
public class DatasetExecutionSnapshotEntity {
    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "suite_execution_id", length = 64)
    private String suiteExecutionId;

    @Column(name = "execution_id", length = 64)
    private String executionId;

    @Column(name = "dataset_id", length = 64)
    private String datasetId;

    @Column(name = "dataset_name", length = 255)
    private String datasetName;

    @Column(name = "dataset_version", nullable = false)
    private int datasetVersion = 1;

    @Column(name = "dataset_sha256", length = 64)
    private String datasetSha256;

    @Column(name = "format", length = 32)
    private String format;

    @Column(name = "row_count", nullable = false)
    private int rowCount = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "columns", columnDefinition = "jsonb", nullable = false)
    private String columns = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "normalized_rows", columnDefinition = "jsonb", nullable = false)
    private String normalizedRows = "[]";

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt = Instant.now();
    // ...
}
```

### 5.2 DatasetExecutionSnapshotJpaRepository
```java
@Repository
public interface DatasetExecutionSnapshotJpaRepository extends JpaRepository<DatasetExecutionSnapshotEntity, String> {

    List<DatasetExecutionSnapshotEntity> findBySuiteExecutionId(String suiteExecutionId);

    Optional<DatasetExecutionSnapshotEntity> findBySuiteExecutionIdAndDatasetId(String suiteExecutionId, String datasetId);

    Optional<DatasetExecutionSnapshotEntity> findByExecutionIdAndDatasetId(String executionId, String datasetId);

    @Query(value = """
        INSERT INTO dataset_execution_snapshots (
            id, suite_execution_id, execution_id, dataset_id, dataset_name, dataset_version,
            dataset_sha256, format, row_count, columns, normalized_rows, captured_at
        ) VALUES (
            :id, :suiteExecutionId, :executionId, :datasetId, :datasetName, :datasetVersion,
            :datasetSha256, :format, :rowCount, CAST(:columns AS jsonb), CAST(:normalizedRows AS jsonb), clock_timestamp()
        )
        ON CONFLICT (suite_execution_id, dataset_id) WHERE suite_execution_id IS NOT NULL
        DO UPDATE SET captured_at = dataset_execution_snapshots.captured_at
        RETURNING id
        """, nativeQuery = true)
    String insertOrReuseSuiteSnapshot(...);

    @Query(value = """
        INSERT INTO dataset_execution_snapshots (
            id, suite_execution_id, execution_id, dataset_id, dataset_name, dataset_version,
            dataset_sha256, format, row_count, columns, normalized_rows, captured_at
        ) VALUES (
            :id, :suiteExecutionId, :executionId, :datasetId, :datasetName, :datasetVersion,
            :datasetSha256, :format, :rowCount, CAST(:columns AS jsonb), CAST(:normalizedRows AS jsonb), clock_timestamp()
        )
        ON CONFLICT (execution_id, dataset_id) WHERE execution_id IS NOT NULL
        DO UPDATE SET captured_at = dataset_execution_snapshots.captured_at
        RETURNING id
        """, nativeQuery = true)
    String insertOrReuseExecutionSnapshot(...);
}
```

---

## 6. Cascade Semantics & Data Integrity

1. **Suite Deletion**: Cascade-deletes all associated snapshots via `ON DELETE CASCADE`.
2. **Standalone Execution Deletion**: Cascade-deletes all associated snapshots via `ON DELETE CASCADE`.
3. **Dataset Deletion Guard**: If a user attempts to delete a dataset that has active snapshots or is referenced in test cases, deletion is blocked with HTTP 409 Conflict (`DatasetInUseException`) unless `force = true` is explicitly provided. If forced, `dataset_id` in the snapshot is set to `NULL` via `ON DELETE SET NULL`, preserving historical audit integrity.
