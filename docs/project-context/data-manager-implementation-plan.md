# OpenAutomate: Centralized Data Manager — Clean-Start Architecture, Deterministic Execution & Concurrency Specification

> **Document Version**: 4.2.0 (Targeted Architecture Clarifications & Concurrency Specification)  
> **Target Release**: Stage 9D+ Enhancement / Stage 10 Foundation  
> **Status**: Completed, Verified & Closed  
> **File Location**: `docs/project-context/data-manager-implementation-plan.md`  

### Document Revision History

| Version | Date | Key Architectural Clarifications & Directives |
| :--- | :--- | :--- |
| **4.0.0** | 2026-10-24 | Clean-start architecture: eliminated legacy Stage 9D backward compatibility, shims, and file fallbacks. |
| **4.1.0** | 2026-10-25 | Per-test-case snapshot reference model (`suite_test_case_executions.dataset_snapshot_id`), frozen mappings JSONB, POI cached formula contract, and execution-history retention cascade. |
| **4.2.0** | 2026-10-25 | Targeted clarifications & completion: atomic snapshot deduplication (`ON CONFLICT ... DO NOTHING` / UPSERT), standalone execution boundary (out-of-scope for snapshots), POI 5.3.0 `IllegalStateException` missing-cache contract, exact file/DB lock sequence & reader isolation, 4-tier exact mapping precedence, 8-format parsers & strict bounds (5 MB, 500 rows, 100 cols, 50k cells, 32k chars), and final verification pass. |

---

## 1. Fresh-Development Scope & Architectural Foundations

### 1.1 Fundamental Development Principle: Fresh Implementation, No Backward Compatibility
OpenAutomate is under active development. The platform is not a legacy production system that must preserve transitional development-era schemas, obsolete configuration files, or temporary exploratory shims.

In accordance with explicit project directives:
1. **Zero Backward Compatibility Requirements**:
   - All requirements to preserve Stage 9D suite YAML formats, `dataProvider.file` configurations, and legacy inline variable mapping tables are **completely removed**.
   - No fallback to direct workspace-file reading when `datasetId` is absent.
   - No automatic matching of old relative filesystem paths (`data/*.csv`) against newly imported managed datasets.
   - No legacy configuration warning banners, dual-mode execution branches, or legacy-to-managed migration shims.
   - No regression tests whose sole purpose is validating discarded development-era formats.
2. **Old Development Artifacts Are Disposable**:
   - Historical test suites, local test datasets, development database records, and prototype configuration formats may be discarded or recreated cleanly.
   - Historical Flyway migrations `V1` through `V7` remain 100% untouched.
   - All new tables and schema enhancements are introduced cleanly in forward-only Flyway migration **`V8__centralized_data_manager.sql`**.

### 1.2 Single Authoritative Managed-Dataset Workflow
The Centralized Data Manager establishes a single, authoritative data-driven automation workflow:
```
[User Imports Dataset via Data Manager UI]
               │
               ▼
[Multi-Format Server Validation (Size ≤ 5 MB, Rows ≤ 500, Cols ≤ 100, POI/ZIP/XXE Defenses)]
               │
               ▼
[Atomic Staging & PostgreSQL Metadata Registration (datasets table)]
               │
               ▼
[Tabular Grid Inspection & Cell-Level Editing with Optimistic Versioning]
               │
               ▼
[Definition / Selection of Reusable Variable-Mapping Profile (dataset_variable_mappings)]
               │
               ▼
[Test Suite Editor Binds Managed Dataset ID & Mapping Profile ID Per Test Case]
               │
               ▼
[Suite Execution Kickoff: Capture/Deduplicate Immutable Snapshots & Freeze Resolved Mappings]
               │
               ▼
[Execution Workers (Sequential/Parallel) Execute Strictly Against Frozen Snapshots & Mappings]
```

### 1.3 Feature Scope Boundaries
- **Project Navigation**: Dedicated `Data Manager` entry in the persistent left sidebar (`/workspace/:projectId?tab=data`).
- **Supported Formats**: 8 formats (**CSV, TSV, JSON, XLS, XLSX, XML, YAML, YML**).
- **Core Capabilities**: Dataset catalog, metadata registry, tabular grid viewer, inline cell editing with optimistic concurrency, reusable mapping profiles, suite integration, and execution snapshots.
- **Enterprise Security**: Mandatory project RBAC (`OWNER`/`MAINTAINER` can write/edit/delete; `VIEWER` is strictly read-only), anti-IDOR project scoping, sensitive value masking, and transactional audit logging.
- **Standalone Execution Boundary**: Standalone single test-case executions (`POST /api/v1/projects/{projectId}/test-cases/{id}/executions`) run non-data-driven single tests without iteration expansion. Data-driven multi-iteration execution and dataset snapshot ownership belong strictly to Test Suites (`suite_executions` and `suite_test_case_executions`). Standalone executions do not own or create dataset snapshots, and the `executions` table is not altered.

---

## 2. Verified Current-State Foundations

Detailed inspection of the active codebase confirmed the following architectural components:

### 2.1 Backend Workspace & Dataset Handling
- **Workspace Root**: Datasets reside in `<configured-workspace-root>/<projectPath>/data/`. Resolved via `ProjectFilesystemService.getProjectDirectoryPath(project)`.
- **Parsing Foundation (`ProjectDataFileReader.java`)**:
  - Jackson `CsvMapper` (with `CsvParser.Feature.TRIM_SPACES`) and Jackson `ObjectMapper`.
  - Canonical path resolution via `.toRealPath()` under project lock (`gitRepositoryService.getProjectLock(projectPath)`).
- **Dataset Service (`ProjectDatasetService.java`)**:
  - Handles multipart uploads, temporary staging, and deletion reference checks across suites.
- **Database Schema State (Flyway V1–V7)**:
  - Migrations V1–V7 are applied.
  - Operational tables `suite_executions`, `executions`, and `suite_test_case_executions` track execution metrics.
  - Currently, no relational tables exist for datasets, mappings, or snapshots.

### 2.2 Security & Project RBAC Model
- **Project Roles (`ProjectRole.java`)**: `OWNER`, `MAINTAINER`, `VIEWER`.
- **Fine-Grained Permissions (`ProjectPermission.java`)**:
  - Line 26: `TEST_EXECUTE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER))`
  - Line 23: `TEST_SUITE_READ(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER, ProjectRole.VIEWER))`
  - Line 24: `TEST_SUITE_WRITE(Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER))`
- **Enforcement (`ProjectSecurityService.java`)**:
  - Centralized checks via `requirePermission(projectId, permission)`.
  - Fails closed with `AccessDeniedException` (HTTP 403 Forbidden).

---

## 3. Clean Configuration Contract & Architecture

### 3.1 Clean Suite Configuration Contract (`DataProviderConfig`)
The legacy `file` and `type` properties in `DataProviderConfig` are completely replaced with clean, first-class managed dataset references:

```java
public class DataProviderConfig {
    private String datasetId;                                    // Foreign reference to datasets.id
    private String mappingId;                                    // Optional reference to dataset_variable_mappings.id
    private Map<String, String> mappingOverrides = new LinkedHashMap<>(); // Optional test-case specific variable overrides

    public DataProviderConfig() {}

    public DataProviderConfig(String datasetId, String mappingId) {
        this.datasetId = datasetId;
        this.mappingId = mappingId;
    }

    public String getDatasetId() { return datasetId; }
    public void setDatasetId(String datasetId) { this.datasetId = datasetId; }

    public String getMappingId() { return mappingId; }
    public void setMappingId(String mappingId) { this.mappingId = mappingId; }

    public Map<String, String> getMappingOverrides() { return mappingOverrides; }
    public void setMappingOverrides(Map<String, String> mappingOverrides) {
        this.mappingOverrides = mappingOverrides != null ? new LinkedHashMap<>(mappingOverrides) : new LinkedHashMap<>();
    }
}
```

### 3.2 Tabular Domain Model (`TabularDataset`)
```java
public class TabularDataset {
    private String format;                      // CSV, JSON, XLS, XLSX, TSV, XML, YAML, YML
    private String sourceFilePath;              // Relative to project workspace
    private String sha256;                      // Content digest
    private List<String> columns;               // Ordered column headers
    private List<Map<String, String>> rows;     // Ordered list of row maps (colName -> stringValue)
    private Map<String, Object> formatMetadata; // Sheet name, root XML tag, envelope path, etc.
}
```

### 3.3 Freezing Resolved Variable Mappings for Deterministic Execution

#### The Problem of Mutable Mappings
If execution workers evaluate variable mappings by querying live mapping profiles during test execution, any concurrent modification or deletion of a mapping profile in the Data Manager would alter the variable assignments of an already-started execution, breaking execution determinism.

#### Architectural Solution: Freeze Resolved Mappings at Initialization
To guarantee complete reproducibility:
1. **Resolution Point**: During suite execution initialization in `SuiteExecutionService.createSuiteExecution()`, the effective mapping rules are computed for each test case before any workers are dispatched.
2. **Storage Location**: The resolved mapping is persisted as an immutable JSON object directly on **`suite_test_case_executions.resolved_mapping JSONB NULL`**.
3. **Per-Variable Conflict Precedence Hierarchy**:
   When resolving which dataset column supplies the value for each test-case variable $V$, OpenAutomate applies a strict, per-variable top-down evaluation:
   - **Tier 1 (Highest Priority) — Link-Level Overrides**:
     If `link.getDataProvider().getMappingOverrides()` contains variable key $V$, use that column: $C = \text{mappingOverrides}[V]$. Overrides take absolute precedence over any mapping profile or dataset default.
   - **Tier 2 — Selected Named Mapping Profile**:
     If not assigned in Tier 1, and `link.getDataProvider().getMappingId()` is specified:
     Load profile $P = \text{datasetVariableMappings}[mappingId]$. If $P.\text{mappingRules}$ contains key $V$, use $C = P.\text{mappingRules}[V]$.
   - **Tier 3 — Dataset Default Mapping Profile**:
     If not assigned in Tier 1 or Tier 2, and the dataset has a default profile ($P_{\text{default}}$ where `is_default = true`):
     If $P_{\text{default}}.\text{mappingRules}$ contains key $V$, use $C = P_{\text{default}}.\text{mappingRules}[V]$.
   - **Tier 4 (Fallback) — Direct Column Match**:
     If not assigned in Tiers 1–3, check if the dataset's column headers contain a column whose name matches $V$ (exact case-sensitive match): use $C = V$.
4. **Pre-Worker Validation & Fail-Fast Abort**:
   Before any browser worker task is scheduled or dispatched, `SuiteExecutionService` validates:
   - *Mapping Profile Reference*: If `mappingId` is specified, verify it exists in `dataset_variable_mappings` for the selected `dataset_id`. If invalid or belonging to a different dataset/project, abort immediately.
   - *Column Existence*: Every column $C$ assigned by Tiers 1–4 MUST exist in the captured dataset snapshot's `columns` array.
   - *Variable Coverage*: Every required parameterized variable in the test case must resolve to an existing dataset column.
   - **Abort Guarantee**: If any validation check fails, the suite execution aborts immediately in the `INITIALIZING` phase, marks status `FAILED`, and records `stop_reason = "Dataset mapping validation failed: <details>"`.
   - **Zero browser workers are launched on mapping validation failure.**
5. **Worker Independence**:
   - Workers read normalized rows from `dataset_execution_snapshots` and map variables exclusively using `suite_test_case_executions.resolved_mapping`.
   - Workers **never reread mutable mapping tables** after initialization.
   - Subsequent editing or deletion of mapping profiles in the Data Manager has zero effect on active or historical executions.

---

## 4. Database & Filesystem Consistency During Dataset Edits

Because PostgreSQL transactions and filesystem modifications cannot participate in a single atomic two-phase commit (XA), we establish an explicit, recoverable concurrency protocol with reader-writer lock isolation and deterministic crash recovery:

### 4.1 Edit & Replacement Protocol Sequence

```mermaid
sequenceDiagram
    autonumber
    actor User as User / Client
    participant Ctrl as DatasetController
    participant Svc as DatasetEditorService
    participant Lock as ProjectConcurrencyLock
    participant Disk as Workspace Filesystem
    participant DB as PostgreSQL Database

    User->>Ctrl: PUT /api/v1/projects/{pId}/datasets/{id}/save { expectedVersion: 3, edits: [...] }
    Ctrl->>Svc: saveDatasetEdits(projectId, datasetId, expectedVersion, edits)
    Note over Svc,Lock: Step 1: Acquire Project Write Lock
    Svc->>Lock: writeLock().lock()

    rect rgb(30, 41, 59)
        Note over Svc: Step 2: Stage & Validate In-Memory
        Svc->>Svc: Apply edits to current dataset in-memory
        Svc->>Svc: Validate bounds (≤ 500 rows, ≤ 100 cols, ≤ 5 MB)
        Svc->>Disk: Write updated content to .tmp/edit_<uuid>.tmp
        Svc->>Svc: Compute new SHA-256 hash & columns
    end

    rect rgb(15, 23, 42)
        Note over Svc: Step 3: Optimistic Version Check (DB Transaction)
        Svc->>DB: BEGIN @Transactional
        Svc->>DB: SELECT version FROM datasets WHERE id = :id FOR UPDATE
        alt Version Mismatch (currentVersion != expectedVersion)
            Svc->>DB: ROLLBACK Transaction
            Svc->>Disk: Delete .tmp/edit_<uuid>.tmp
            Svc->>Lock: writeLock().unlock()
            Svc-->>User: HTTP 409 Conflict (Concurrent Edit Detected)
        end
    end

    rect rgb(30, 41, 59)
        Note over Svc: Step 4: Backup Pre-Edit Target File
        Svc->>Disk: Copy targetFile -> .tmp/backup_<id>_v3.bak
        Note over Svc: Step 5: Atomic File Promotion
        Svc->>Disk: Files.move(.tmp/edit_<uuid>.tmp -> targetFile, ATOMIC_MOVE, REPLACE_EXISTING)
    end

    rect rgb(15, 23, 42)
        Note over Svc: Step 6: Commit DB Transaction & Update Metadata
        Svc->>DB: UPDATE datasets SET version = 4, sha256_hash = :newSha, row_count = :newRows ... WHERE id = :id
        Svc->>DB: COMMIT Transaction
    end

    rect rgb(30, 41, 59)
        Note over Svc: Step 7: Post-Commit Cleanup & Release
        Svc->>Disk: Delete .tmp/backup_<id>_v3.bak
        Svc->>Lock: writeLock().unlock()
    end

    Svc-->>User: HTTP 200 OK (Updated Dataset Metadata)
```

### 4.2 Reader Isolation Guarantee
- **Read-Write Mutual Exclusion**: Any operation that reads a dataset file on disk or captures an execution snapshot must acquire `gitRepositoryService.getProjectLock(projectPath).readLock()`.
- **Zero Inconsistent Reads**: Because the dataset editor holds `writeLock()` across file staging, target backup, atomic move, DB update, and DB commit, no concurrent reader can observe metadata and file contents from different committed versions. Readers are guaranteed to read either the committed pre-edit version or the committed post-edit version.

### 4.3 Failure Recovery Matrix at Each Transition

| Failure Point | System State | Recovery Protocol & Guarantee |
| :--- | :--- | :--- |
| **Failure during Staging / Validation** | Edit file incomplete or invalid; DB not touched. | Delete `.tmp/edit_<uuid>.tmp`. Release `writeLock`. Target file and DB remain in previous state. Return HTTP 400. |
| **Version Mismatch (Optimistic Lock)** | DB `version != expectedVersion` on `SELECT ... FOR UPDATE`. | Delete `.tmp/edit_<uuid>.tmp`. Rollback DB transaction. Release `writeLock`. Return **HTTP 409 Conflict**. Target file remains untouched. |
| **Failure of Atomic File Move (Step 5)** | Move failed (e.g., disk full, OS permission error); DB transaction pending. | Catch block rolls back DB transaction. Delete `.tmp/edit_<uuid>.tmp`. Pre-edit target file remains intact. Release `writeLock`. Return HTTP 500. |
| **Commit Failure after Atomic Move (Step 6)** | Target file moved to V4 on disk, but DB commit failed or was aborted. | In catch/rollback hook: Service restores target file from `.tmp/backup_<id>_v3.bak` (`ATOMIC_MOVE`). Delete `.bak`. Release `writeLock`. Disk and DB both remain at Version 3. Return HTTP 500. |
| **Process Crash between Atomic Move and Commit** | Target file promoted to V4; DB transaction aborted on process crash (remains at V3); `.bak` file remains in `.tmp/`. | **Startup Reconciler**: Compares `datasets.sha256_hash` in DB with target file and `.bak`. Detecting that DB is at V3 while target file is at V4, reconciler restores `.bak` $\rightarrow$ `targetFile`, resetting disk to committed V3 DB state, then deletes `.bak`. |
| **Process Crash after Commit before Cleanup** | DB committed at V4; target file at V4; `.bak` file remains in `.tmp/`. | **Startup Reconciler**: Detects DB SHA-256 matches target file SHA-256. Backup is obsolete. Reconciler deletes `.tmp/backup_<id>_v3.bak`. System remains consistent at V4. |

### 4.4 Staging Cleanup & Restart Reconciliation Decision Tree
1. **Startup Reconciler Decision Rules (`ProjectDatasetService.init()`)**:
   - Runs automatically on application boot before accepting incoming requests.
   - Scans `<workspace>/data/.tmp/` for `.bak` files:
     - For each `backup_<datasetId>_v<ver>.bak`:
       - Query `datasets` table for `<datasetId>`.
       - If dataset does not exist in DB: delete target file if present, delete `.bak`.
       - If `datasets.sha256_hash == sha256(targetFile)`: DB commit succeeded; delete `.bak`.
       - If `datasets.sha256_hash == sha256(.bak)` and `!= sha256(targetFile)`: Crash occurred between file promotion and DB commit. Reconciler moves `.bak` $\rightarrow$ `targetFile` (restoring committed disk state), ensuring disk strictly reflects committed DB state.
   - Deletes abandoned `.part` and `.tmp` files older than 15 minutes.
   - Identifies any dataset records in `validation_status = 'PENDING'` older than 15 minutes and transitions them to `FAILED`.
2. **Periodic Sweeper**:
   - Scheduled task running every 30 minutes to clean up orphaned scratch files older than 15 minutes without interfering with active imports.

---

## 5. Per-Test-Case Snapshot Identity, Multi-Dataset Suites & Retention

### 5.1 Authoritative Snapshot Reference Model
In OpenAutomate, a test suite execution contains an ordered collection of test cases (`suite_test_case_executions`). Different test cases within the same suite execution may reference **different datasets**, the **same dataset**, or **no dataset at all**.

#### Definitive Schema & Relationship Decisions:
1. **Per-Test-Case Snapshot Pointer**:
   - **`suite_test_case_executions.dataset_snapshot_id`** is the **sole authoritative reference** linking a test case execution to its immutable dataset snapshot.
   - **Removal of Parent-Level Snapshot Pointer**: `suite_executions.dataset_snapshot_id` and `suite_executions.dataset_id` are **completely removed** from the schema. A parent suite execution cannot be constrained to a single snapshot ID when its child test cases can execute against multiple distinct datasets.
   - **Standalone Execution Boundary**: Standalone test-case executions (`executions`) do not create or own dataset snapshots. Standalone runs are non-data-driven single executions.
2. **Concurrent Snapshot Deduplication & Atomic Insert-or-Reuse**:
   - `dataset_execution_snapshots` has natural unique key: `CONSTRAINT uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256)`.
   - Primary Key: `id VARCHAR(64) PRIMARY KEY` (UUID).
   - **Concurrency-Safe Insert-or-Reuse Strategy**:
     When initializing test cases that reference a dataset, `SuiteExecutionService` uses an atomic PostgreSQL `ON CONFLICT` query:
     ```sql
     INSERT INTO dataset_execution_snapshots (
         id, suite_execution_id, dataset_id, dataset_name, dataset_version,
         dataset_sha256, format, row_count, columns, normalized_rows, captured_at
     ) VALUES (
         :id, :suiteExecutionId, :datasetId, :datasetName, :datasetVersion,
         :datasetSha256, :format, :rowCount, :columns, :normalizedRows, CURRENT_TIMESTAMP
     )
     ON CONFLICT (suite_execution_id, dataset_sha256) DO UPDATE
     SET captured_at = dataset_execution_snapshots.captured_at
     RETURNING id;
     ```
   - **Deduplication Behavior**:
     - If Test Case A and Test Case B in the same suite execution reference the same dataset version (same content SHA-256), the atomic query guarantees that exactly one snapshot row is created and both test cases receive and store the **same snapshot ID**.
     - If Test Case C references a different dataset, a separate snapshot record is captured under the same `suite_execution_id`, and Test Case C points to its own `dataset_snapshot_id`.
     - If Test Case D does not use a data provider, its `dataset_snapshot_id` and `resolved_mapping` are set to `NULL`, and it executes as a standard single-iteration test case.
   - **Zero Dangling References & Rollback Behavior**:
     - Snapshot creation and mapping resolution are phase-gated: they occur strictly within the synchronous `INITIALIZING` phase of suite execution setup.
     - If any test case in the suite encounters a snapshot capture failure (file missing, parse error, bounds exceeded) or mapping resolution failure, the initialization transaction is rolled back.
     - The suite execution record is updated to terminal `FAILED` status with an actionable `stop_reason`.
     - **Workers are NEVER dispatched** unless all test cases complete snapshot linking and mapping resolution successfully.

### 5.2 Precise Snapshot Retention & Lifecycle Guarantees
To reconcile snapshot preservation with execution history cleanup:
1. **Snapshots Survive Live Dataset Mutations**:
   - Deleting, renaming, editing, or replacing a live dataset in the Data Manager has **zero effect on existing snapshots**.
   - `dataset_execution_snapshots.dataset_id` has `ON DELETE SET NULL`. If the live dataset is deleted, `dataset_id` becomes `NULL`, but the snapshot record (`id`, `suite_execution_id`, `dataset_name`, `dataset_version`, `dataset_sha256`, `normalized_rows`) remains 100% intact.
   - Attempting to delete a dataset that is referenced by an actively running suite execution (`status = 'RUNNING'`) is blocked with **HTTP 409 Conflict**.
2. **Snapshot Retention Bound to Parent Suite Execution**:
   - `dataset_execution_snapshots` has foreign key: `suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE`.
   - **Retention Guarantee**: Snapshots are retained for the **exact duration that their parent `suite_execution` is retained**.
   - When an administrator or retention pruning task deletes a `suite_execution`, PostgreSQL automatically cleans up its associated snapshots and test case executions via `ON DELETE CASCADE`.
   - Snapshots are **not permanent independent records**; they are strictly bound to the execution history they explain.

### 5.3 Snapshot Lifecycle & Execution Flow

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant SuiteExecSvc as SuiteExecutionService
    participant SnapshotRepo as SnapshotJpaRepository
    participant Worker as Parallel Execution Workers

    User->>SuiteExecSvc: Trigger Suite Execution
    Note over SuiteExecSvc: Step 1: Synchronous INITIALIZING Phase (Phase-Gated)
    loop For each Test Case Link in Suite
        alt Test Case has Data Provider (datasetId)
            SuiteExecSvc->>SuiteExecSvc: Resolve Dataset & Verify SHA-256
            SuiteExecSvc->>SnapshotRepo: Atomic ON CONFLICT Insert-or-Reuse Snapshot
            SnapshotRepo-->>SuiteExecSvc: Returns snapshotId
            SuiteExecSvc->>SuiteExecSvc: Resolve per-variable mapping (Tiers 1-4) & validate columns
            SuiteExecSvc->>SuiteExecSvc: Populate TestCaseExecution (snapshotId, frozen resolvedMapping JSONB)
        else Test Case has NO Data Provider
            SuiteExecSvc->>SuiteExecSvc: Set snapshotId = NULL, resolvedMapping = NULL (Single Run)
        end
    end

    alt Any Snapshot Capture or Mapping Validation Fails
        SuiteExecSvc->>SuiteExecSvc: Abort Suite (Status: FAILED, stop_reason recorded)
        Note over SuiteExecSvc: Zero workers launched. No partial execution.
    else All Snapshots & Mappings Valid
        SuiteExecSvc->>SuiteExecSvc: Commit Suite Initialization (Status: RUNNING)
        SuiteExecSvc->>Worker: Dispatch tasks to workers with frozen snapshot rows & frozen mappings
        Worker->>Worker: Execute iterations deterministically
    end
```

---

## 6. Multi-Format Parser Specifications & Strict Resource Bounds

All 8 formats normalize into `TabularDataset` and enforce strict security bounds:

### 6.1 Universal Processing Limits
- **Max Upload / File Size**: **5 MB** (`5,242,880` bytes) checked before parsing.
- **Max Total Rows**: **500 rows** (`MAX_DATASET_ROWS`).
- **Max Total Columns**: **100 columns** (`MAX_DATASET_COLUMNS`).
- **Max Total Cells**: **50,000 cells** (500 rows $\times$ 100 columns).
- **Max Cell Length**: **32,768 characters** per cell string.

### 6.2 Format-Specific Parsers & Security Controls

| Format | Library & Parser | Normalization Strategy | Specific Security Controls & Resource Bounds |
| :--- | :--- | :--- | :--- |
| **CSV** | Jackson `CsvMapper` (`2.17.2`) | Row 0 = headers; subsequent rows = data. | RFC 4180 parsing. Strips null bytes (`\0`). Max 500 rows, 100 cols. |
| **TSV** | Jackson `CsvMapper` (`2.17.2`) | Row 0 = headers; tab-delimited values. | Tab delimiter (`\t`). Strips null bytes (`\0`). Max 500 rows, 100 cols. |
| **JSON** | Jackson `ObjectMapper` (`2.17.2`) | Array `[{ "col": "val" }]` or envelope `data`/`rows`/`records`. | Max nesting depth: 5. Deep nested objects stringified to JSON. Max 500 rows. |
| **XLS** | Apache POI `HSSFWorkbook` (`5.3.0`) | First sheet with data rows; Row 0 = headers. Sheet name recorded in metadata. | Max 5 MB checked before POI. Max 500 rows, 100 cols. Pre-calculated cached formula values extracted. Macro execution disabled. Rejects encrypted workbooks. |
| **XLSX** | Apache POI `XSSFWorkbook` (`5.3.0`) | First sheet with data rows; Row 0 = headers. Sheet name recorded in metadata. | **ZIP Bomb Defenses**: `ZipSecureFile.setMinInflateRatio(0.01)` (rejects inflation ratio > 100:1), `setMaxEntrySize(10MB)`. Max 10 worksheets. Rejects `.xlsm` and encrypted files. |
| **XML** | Java 17 Secure `DocumentBuilder` | Root element containing repeated record tags (`<dataset><record>...</record></dataset>`). | **XXE Defenses**: `disallow-doctype-decl = true`, `external-general-entities = false`, `external-parameter-entities = false`, `expandEntityReferences = false`. Max depth: 10. |
| **YAML / YML** | Jackson `YAMLMapper` (`2.17.2`) | Sequence of mappings or envelope with sequence. | Strictly untyped tree parser (`readTree`). Disallow custom type tags (`!<!tag>`, `!!org...`). Max 500 rows. |

### 6.3 Technically Correct Apache POI Formula Handling (XLS & XLSX)
To ensure deterministic, safe data extraction without executing untrusted spreadsheet code, OpenAutomate defines an explicit Apache POI 5.3.0 implementation contract for both `HSSFWorkbook` (XLS) and `XSSFWorkbook` (XLSX):

1. **Detecting Cached Result Type & Handling POI API Limitations**:
   - For cells where `cell.getCellType() == CellType.FORMULA`:
   - In Apache POI 5.3.0, calling `cell.getCachedFormulaResultType()` on an OOXML cell where the `<c>` element contains a formula `<f>` but lacks the pre-calculated value `<v>` tag (common in workbooks created by non-Excel tools or uncalculated spreadsheet exports) throws an `IllegalStateException` (`"Cannot get a cached formula result from an empty formula cell"`).
   - The parser wraps the call safely:
     ```java
     CellType cachedType;
     try {
         cachedType = cell.getCachedFormulaResultType();
     } catch (IllegalStateException ex) {
         // POI throws when cached value <v> tag is omitted in OOXML
         cachedType = null;
     }
     ```
2. **Cached Formula Result Unavailable**:
   - If `cachedType == null` or `cachedType == CellType.BLANK` or `cachedType == CellType.NONE`:
   - The cell is reliably identified as lacking a cached calculation result.
   - **Deterministic Safe Policy**: Reject the dataset with a sanitized HTTP 400 validation error:
     `"Row X, Column Y: Formula cell has no cached evaluation result. Please calculate and save the workbook in Excel before importing, or supply literal values."`
   - **No Arbitrary Formula Evaluation**: OpenAutomate will NOT invoke POI's `FormulaEvaluator` or attempt workbook calculation as a general fallback, avoiding slow evaluations, external link resolution, and potential security vectors.
3. **Spreadsheet Error Results**:
   - If `cachedType == CellType.ERROR`:
   - The cell was evaluated by Excel but resulted in a formula error (e.g. `#VALUE!`, `#REF!`, `#DIV/0!`, `#N/A`, `#NAME?`, `#NUM!`, `#NULL!`).
   - The error code is retrieved safely via `FormulaError.forInt(cell.getErrorCellValue()).getString()`.
   - **Deterministic Safe Policy**: Reject the dataset with an actionable HTTP 400 validation error:
     `"Row X, Column Y: Formula evaluated to spreadsheet error '<errorCode>' in workbook. Resolve formula errors before importing."`
4. **Supported Cached Result Types**:
   - If `cachedType == CellType.NUMERIC`:
     - Inspect `DateUtil.isCellDateFormatted(cell)`. If true, format as ISO date/datetime string or formatted string via `DataFormatter.formatCellValue(cell)`.
     - Otherwise, format numeric value cleanly using `DataFormatter.formatCellValue(cell)` without scientific notation.
   - If `cachedType == CellType.STRING`:
     - Extract clean string value via `cell.getStringCellValue()` or `DataFormatter.formatCellValue(cell)`.
   - If `cachedType == CellType.BOOLEAN`:
     - Extract as `"true"` or `"false"` via `String.valueOf(cell.getBooleanCellValue())`.
5. **External Workbook References & Macro Blocking**:
   - External workbook links (`[Budget.xlsx]Sheet1!A1`) are never evaluated or resolved.
   - Macro-enabled `.xlsm` workbooks are rejected upon upload before parsing.
6. **Data Manager Cell Editing & Formula Injection Defense**:
   - All cell values edited in the Data Manager grid are persisted as **typed literal values** (strings or numbers).
   - If a user inputs text starting with `=` (e.g. `=SUM(A1:B1)`), it is escaped or stored strictly as a text cell (`CellType.STRING`), preventing CSV/Excel formula injection upon export.
7. **Serialization of Formula Cells**:
   - In the managed-dataset model, exported/re-serialized tabular datasets serialize literal data values for all cells, guaranteeing deterministic, standalone tabular portability without reliance on Excel recalculation engines.

---

## 7. Role-Based Access Control (RBAC) Matrix

Enforced via [ProjectSecurityService](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/service/auth/ProjectSecurityService.java):

| Operation | Endpoint / Action | OWNER | MAINTAINER | VIEWER |
| :--- | :--- | :--- | :--- | :--- |
| **Open Data Manager** | UI Navigation (`?tab=data`) | **Allow** | **Allow** | **Allow** |
| **List Datasets** | `GET /api/v1/projects/{projectId}/datasets` | **Allow** | **Allow** | **Allow** |
| **View Dataset Metadata** | `GET /api/v1/projects/{projectId}/datasets/{id}` | **Allow** | **Allow** | **Allow** |
| **View Tabular Grid** | `GET /api/v1/projects/{projectId}/datasets/{id}/grid` | **Allow** | **Allow** | **Allow** |
| **Download Dataset File** | `GET /api/v1/projects/{projectId}/datasets/{id}/download` | **Allow** | **Allow** | **Allow** |
| **List Mappings** | `GET /api/v1/projects/{projectId}/datasets/{id}/mappings` | **Allow** | **Allow** | **Allow** |
| **Import / Upload Dataset** | `POST /api/v1/projects/{projectId}/datasets/import` | **Allow** | **Allow** | **Deny (403)** |
| **Edit Table Cells** | `PUT /api/v1/projects/{projectId}/datasets/{id}/cells` | **Allow** | **Allow** | **Deny (403)** |
| **Save Dataset Edits** | `PUT /api/v1/projects/{projectId}/datasets/{id}/save` | **Allow** | **Allow** | **Deny (403)** |
| **Rename / Edit Metadata** | `PATCH /api/v1/projects/{projectId}/datasets/{id}` | **Allow** | **Allow** | **Deny (403)** |
| **Replace Dataset File** | `POST /api/v1/projects/{projectId}/datasets/{id}/replace` | **Allow** | **Allow** | **Deny (403)** |
| **Delete Dataset** | `DELETE /api/v1/projects/{projectId}/datasets/{id}` | **Allow** | **Allow** | **Deny (403)** |
| **Create Mapping Profile** | `POST /api/v1/projects/{projectId}/datasets/{id}/mappings` | **Allow** | **Allow** | **Deny (403)** |
| **Update Mapping Profile** | `PUT /api/v1/projects/{projectId}/datasets/{id}/mappings/{mId}` | **Allow** | **Allow** | **Deny (403)** |
| **Delete Mapping Profile** | `DELETE /api/v1/projects/{projectId}/datasets/{id}/mappings/{mId}`| **Allow** | **Allow** | **Deny (403)** |
| **Configure Suite Dataset**| `PUT /api/v1/projects/{projectId}/suites/{suiteId}` | **Allow** | **Allow** | **Deny (403)** |
| **Execute Test Suite** | `POST /api/v1/projects/{projectId}/suites/{id}/execute` | **Allow** (`TEST_EXECUTE`) | **Allow** (`TEST_EXECUTE`) | **Deny (403)** (`TEST_EXECUTE`) |
| **View Execution Results** | `GET /api/v1/projects/{projectId}/suite-executions/{id}` | **Allow** (`EXECUTION_READ`) | **Allow** (`EXECUTION_READ`) | **Allow** (`EXECUTION_READ`) |

### 7.1 Separation of Dataset Write and Execution Permissions
- In OpenAutomate's verified security model (`ProjectPermission.java:26`), `TEST_EXECUTE` is assigned to `Set.of(ProjectRole.OWNER, ProjectRole.MAINTAINER)`, while `VIEWER` is denied execution privileges across the entire platform.
- **Decoupling Principle**: Triggering a test suite that references a dataset requires **`TEST_EXECUTE`**, NOT `DATASET_WRITE`. An authorized execution user reads the frozen snapshot without requiring write access to the dataset catalog.

---

## 8. Database Schema & Flyway Migration Specification

### 8.1 Schema Design
Forward-only migration **`V8__centralized_data_manager.sql`** in `backend/src/main/resources/db/migration/`:

```sql
-- ============================================================================
-- OpenAutomate: Centralized Data Manager
-- File: V8__centralized_data_manager.sql
-- ============================================================================

-- 1. Create datasets table
CREATE TABLE IF NOT EXISTS datasets (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    original_filename VARCHAR(255) NOT NULL,
    storage_path VARCHAR(1024) NOT NULL,
    format VARCHAR(32) NOT NULL,
    size_bytes BIGINT NOT NULL DEFAULT 0,
    row_count INT NOT NULL DEFAULT 0,
    column_count INT NOT NULL DEFAULT 0,
    columns JSONB NOT NULL DEFAULT '[]'::jsonb,
    validation_status VARCHAR(32) NOT NULL DEFAULT 'VALID',
    error_message TEXT,
    sha256_hash VARCHAR(64) NOT NULL,
    version INT NOT NULL DEFAULT 1,
    format_metadata JSONB DEFAULT '{}'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    updated_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_datasets_project_name UNIQUE (project_id, name),
    CONSTRAINT uq_datasets_project_storage UNIQUE (project_id, storage_path)
);

CREATE INDEX IF NOT EXISTS idx_datasets_project_updated ON datasets (project_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_datasets_sha256 ON datasets (project_id, sha256_hash);

-- 2. Create dataset_variable_mappings table
CREATE TABLE IF NOT EXISTS dataset_variable_mappings (
    id VARCHAR(64) PRIMARY KEY,
    project_id VARCHAR(64) NOT NULL REFERENCES projects(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) NOT NULL REFERENCES datasets(id) ON DELETE CASCADE,
    name VARCHAR(255) NOT NULL,
    description TEXT,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    mapping_rules JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    CONSTRAINT uq_dataset_mapping_name UNIQUE (dataset_id, name)
);

CREATE INDEX IF NOT EXISTS idx_dataset_mappings_dataset ON dataset_variable_mappings (dataset_id);
CREATE INDEX IF NOT EXISTS idx_dataset_mappings_project ON dataset_variable_mappings (project_id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_dataset_default_mapping 
    ON dataset_variable_mappings (dataset_id) WHERE is_default = TRUE;

-- 3. Create dataset_execution_snapshots table (Identified by unique SHA-256 content within suite execution)
CREATE TABLE IF NOT EXISTS dataset_execution_snapshots (
    id VARCHAR(64) PRIMARY KEY,
    suite_execution_id VARCHAR(64) NOT NULL REFERENCES suite_executions(id) ON DELETE CASCADE,
    dataset_id VARCHAR(64) REFERENCES datasets(id) ON DELETE SET NULL,
    dataset_name VARCHAR(255) NOT NULL,
    dataset_version INT NOT NULL,
    dataset_sha256 VARCHAR(64) NOT NULL,
    format VARCHAR(32) NOT NULL,
    row_count INT NOT NULL,
    columns JSONB NOT NULL,
    normalized_rows JSONB NOT NULL,
    captured_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_snapshot_suite_sha UNIQUE (suite_execution_id, dataset_sha256)
);

CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_suite_exec ON dataset_execution_snapshots (suite_execution_id);
CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_dataset ON dataset_execution_snapshots (dataset_id);
CREATE INDEX IF NOT EXISTS idx_dataset_snapshots_sha ON dataset_execution_snapshots (dataset_sha256);

-- 4. Alter suite_test_case_executions table (Authoritative per-test-case snapshot and mapping reference)
ALTER TABLE suite_test_case_executions
    ADD COLUMN IF NOT EXISTS dataset_id VARCHAR(64) REFERENCES datasets(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS dataset_snapshot_id VARCHAR(64) REFERENCES dataset_execution_snapshots(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS mapping_id VARCHAR(64) REFERENCES dataset_variable_mappings(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS resolved_mapping JSONB NULL;

CREATE INDEX IF NOT EXISTS idx_suite_tc_exec_dataset ON suite_test_case_executions (dataset_id);
CREATE INDEX IF NOT EXISTS idx_suite_tc_exec_snapshot ON suite_test_case_executions (dataset_snapshot_id);

-- Note: The 'executions' table is deliberately NOT altered. Standalone test-case executions
-- are non-data-driven single executions and do not own dataset snapshots.
```

### 8.2 Existing Table Dependency Matrix
- `projects`: Cascades cleanly on deletion to remove project datasets and mappings.
- `users`: User deactivation sets `created_by_user_id` to NULL without breaking datasets.
- `suite_executions`: Parent execution session; cascades on deletion to purge associated snapshots cleanly.
- `suite_test_case_executions`: Points directly to `dataset_snapshot_id` and stores frozen `resolved_mapping JSONB`.
- `executions`: Untouched. Standalone single executions are non-data-driven and do not participate in snapshot retention.

---

## 9. Frontend Architecture & Suite Editor Modernization

### 9.1 Sidebar Navigation (`AppLayout.tsx`)
- Add `{ id: 'data', label: 'Data Manager', icon: Database }` to `PROJECT_NAV_ITEMS`.
- Route: `/workspace/:projectId?tab=data`.

### 9.2 Data Manager Components (`frontend/src/components/data/`)
1. **`DataManagerSection.tsx`**: Top-level container managing view state (`catalog`, `grid`, `mappings`).
2. **`DatasetCatalog.tsx`**: Searchable catalog displaying format badges, row/col counts, status, and actions (`Import`, `Edit Data`, `Mappings`, `Delete`).
3. **`DatasetGridEditor.tsx`**:
   - Tabular data grid with pagination (25, 50, 100 rows).
   - Double-click inline cell editing.
   - Dirty cell indicators (amber highlight).
   - "Discard Changes" and "Save Changes" with optimistic concurrency conflict dialog.
   - For `VIEWER` role: cells are read-only; save button hidden.
4. **`DatasetMappingModal.tsx`**:
   - Interface for managing reusable named mapping profiles.
   - Two-column variable-to-column selector with "Auto-Match Columns" action.
5. **`DatasetImportModal.tsx`**:
   - Drag-and-drop file upload zone for all 8 formats.
   - Pre-validation report (detected format, row/col count, preview table).

### 9.3 Modernized Suite Editor (`TestSuiteEditorModal.tsx`)
- **Complete Replacement of Old Controls**:
  - Direct file upload dropzone, raw filesystem path inputs, and inline column mapping tables are **completely removed**.
- **Clean New Controls**:
  1. **Dataset Selector Dropdown**: Queries `GET /api/v1/projects/{projectId}/datasets`.
  2. **Mapping Profile Selector Dropdown**: Shows named profiles for the selected dataset.
  3. **Metadata Summary Card**: Displays format badge, total rows, column count, validation status, and last updated timestamp.
  4. **"Open in Data Manager" Action**: Quick navigation link to inspect/edit the dataset.
  5. **Clean Empty State**: If no datasets exist, displays an alert with a direct button to import a dataset in the Data Manager.

---

## 10. Implementation Readiness & Phased Execution

```mermaid
graph TD
    Phase1["Phase 1: DB Migration V8 & JPA Entities"]
    Phase2["Phase 2: Multi-Format Handlers & Apache POI Integration"]
    Phase3["Phase 3: Backend Security & RBAC Enforcement"]
    Phase4["Phase 4: Service Layer, Concurrency Protocol & Snapshot Engine"]
    Phase5["Phase 5: REST API Endpoints & Audit Logging"]
    Phase6["Phase 6: Suite Engine Snapshot Execution Integration"]
    Phase7["Phase 7: Frontend Data Manager UI (Catalog, Grid, Mappings)"]
    Phase8["Phase 8: Frontend Suite Editor Modernization"]
    Phase9["Phase 9: Automated Regression & End-to-End Verification"]
    Phase10["Phase 10: Documentation Updates"]

    Phase1 --> Phase2
    Phase1 --> Phase3
    Phase2 --> Phase4
    Phase3 --> Phase4
    Phase4 --> Phase5
    Phase4 --> Phase6
    Phase5 --> Phase7
    Phase6 --> Phase8
    Phase7 --> Phase9
    Phase8 --> Phase9
    Phase9 --> Phase10
```

### Phase Details & Deliverables:
1. **Phase 1: Database Migration V8 & JPA Entities**:
   - Write `V8__centralized_data_manager.sql`.
   - Create `DatasetEntity`, `DatasetVariableMappingEntity`, `DatasetExecutionSnapshotEntity`.
   - Update `SuiteTestCaseExecutionEntity` (adding `dataset_id`, `dataset_snapshot_id`, `mapping_id`, `resolved_mapping`).
   - Leave `ExecutionEntity` untouched (standalone executions do not own dataset snapshots).
2. **Phase 2: Multi-Format Handlers & Apache POI Integration**:
   - Add `org.apache.poi:poi:5.3.0` and `org.apache.poi:poi-ooxml:5.3.0` to `backend/pom.xml`.
   - Implement `DatasetFormatHandler` strategies for CSV, TSV, JSON, XLS, XLSX, XML, YAML.
   - Implement ZIP bomb safeguards (`ZipSecureFile`), XXE defenses, and cached formula handling.
3. **Phase 3: Backend Security & RBAC Enforcement**:
   - Add `DATASET_READ`, `DATASET_WRITE`, `DATASET_DELETE` to `ProjectPermission.java`.
   - Enforce RBAC in `ProjectSecurityService` (VIEWER denied mutating actions).
4. **Phase 4: Service Layer, Concurrency Protocol & Snapshot Engine**:
   - Implement `ProjectDatasetService` with two-phase staging and startup reconciliation.
   - Implement `DatasetEditorService` with optimistic locking and `.bak` file recovery.
   - Implement `DatasetMappingService` and snapshot creation logic.
5. **Phase 5: REST API Endpoints & Audit Logging**:
   - Implement `DatasetController` endpoints (`/import`, `/grid`, `/save`, `/mappings`, `/download`).
   - Emit transactional security audit events (`DATASET_IMPORTED`, `DATASET_UPDATED`, etc.).
6. **Phase 6: Suite Engine Snapshot Execution Integration**:
   - Update `DataProviderConfig` and `TestSuiteTestCaseLink` to clean contract.
   - Update `SuiteExecutionService` to freeze execution snapshots and resolved mappings on `suite_test_case_executions`.
7. **Phase 7: Frontend Data Manager UI**:
   - Add sidebar tab in `AppLayout.tsx` and render in `ProjectWorkspacePage.tsx`.
   - Implement `DataManagerSection`, `DatasetCatalog`, `DatasetGridEditor`, `DatasetMappingModal`, `DatasetImportModal`.
8. **Phase 8: Frontend Suite Editor Modernization**:
   - Modernize `TestSuiteEditorModal.tsx` with clean dataset selector and mapping profile dropdown.
9. **Phase 9: Automated Regression & End-to-End Verification**:
   - Run full test suites: `mvn test`, `npm test -- --run`, `npm run build`.
10. **Phase 10: Documentation Updates**:
    - Update `docs/architecture.md`, `README.md`, and project context registers.

---

## 11. Comprehensive Test Matrix

### 11.1 Backend Unit & Integration Tests
- **RBAC & Authorization (`DatasetSecurityTest`)**:
  - `OWNER` / `MAINTAINER` can import, edit cells, delete, and manage mappings.
  - `VIEWER` can list, view metadata, view grid, and download; receives `403 Forbidden` on import, cell edit, save, delete, or mapping edit.
  - Suite execution requires `TEST_EXECUTE` (decoupled from dataset write).
  - Cross-project IDOR access is rejected with `403 Forbidden`.
- **Concurrency & Failure Recovery (`DatasetConcurrencyAndRecoveryTest`)**:
  - Edit submission with matching version succeeds and increments version.
  - Stale version submission returns HTTP 409 Conflict with current version.
  - Atomic move failure leaves database and committed target file untouched.
  - Startup reconciler cleans up stale `.part` and `.tmp` files.
  - Reader isolation: concurrent readers holding `readLock` observe consistent committed metadata and file contents, never partial/skewed states.
  - Reconciler crash recovery: crash between file move and DB commit restores pre-edit `.bak` file; crash after DB commit deletes `.bak`.
- **Format Parsers & Security Bounds (`DatasetFormatHandlerTest`)**:
  - Parses and serializes all 8 formats.
  - Enforces 5 MB file limit, 500 rows limit, 100 columns limit.
  - Rejects XLSX files with excessive compression ratio (ZIP bomb defense).
  - Rejects XML files containing external DTDs or entities (XXE defense).
  - Rejects YAML files with custom type tags.
  - Rejects password-protected workbooks and macro-enabled `.xlsm` files.
  - POI formula handling extracts cached numeric, string, and boolean values without recalculation.
  - Handles missing `<v>` tags in OOXML formula cells safely (catching `IllegalStateException`) and rejects with HTTP 400.
  - Rejects formula cells evaluating to spreadsheet errors (`#VALUE!`, `#REF!`, `#DIV/0!`).
  - Rejects external workbook links and escapes formula inputs starting with `=`.
- **Snapshot Retention, Multi-Dataset & Mapping Freeze (`DatasetSnapshotExecutionTest`)**:
  - Concurrent snapshot creation: multiple threads initializing test cases referencing the same dataset version produce exactly one snapshot row via atomic `ON CONFLICT` query.
  - Two test cases in a suite using different datasets point to different snapshots under the same `suite_execution_id`.
  - Non-data-driven test cases in the same suite execute cleanly with `dataset_snapshot_id = NULL` and `resolved_mapping = NULL`.
  - Standalone test-case executions run non-data-driven and do not alter or create snapshots.
  - Per-variable mapping conflict precedence strictly resolves Tiers 1-4.
  - Missing mapped columns or invalid mapping IDs fail suite initialization fast (status `FAILED`, `stop_reason` set, zero workers dispatched).
  - Subsequent deletion or editing of a mapping profile in the Data Manager does NOT alter running workers or historical execution records.
  - Deleting a live dataset leaves historical snapshots and resolved mappings 100% intact.
  - Deleting parent `suite_execution` cascades to delete associated snapshots.

### 11.2 Frontend Tests
- **Navigation (`AppLayout.test.tsx`)**: Data Manager item renders in sidebar and routes to `?tab=data`.
- **Role-Based UI (`DataManagerSecurity.test.tsx`)**:
  - `VIEWER`: Import, Edit, Delete, and Save controls are hidden or disabled.
  - `OWNER` / `MAINTAINER`: Full editing controls enabled.
- **Grid Editor (`DatasetGridEditor.test.tsx`)**: Table rendering, double-click cell editing, dirty cell indicator, conflict modal on 409.
- **Suite Editor (`TestSuite.test.tsx`)**: Dataset selector dropdown, mapping dropdown, removal of old file path/upload fields.

---

## 12. Final Decisions Before Implementation

Below is the definitive summary of architectural decisions resolved for clean implementation:

1. **Per-Test-Case Snapshot Reference**: Removed `suite_executions.dataset_snapshot_id` and `suite_executions.dataset_id`. The authoritative reference is **`suite_test_case_executions.dataset_snapshot_id`**, supporting suites with multiple distinct datasets, shared datasets, or mixed data-driven and non-data-driven test cases.
2. **Atomic Concurrent Snapshot Deduplication**: Concurrent test-case initializations use atomic PostgreSQL query `INSERT INTO dataset_execution_snapshots (...) ON CONFLICT (suite_execution_id, dataset_sha256) DO UPDATE ... RETURNING id`, guaranteeing thread safety, zero duplicates, and zero dangling references. Suite initialization is phase-gated; failures abort with zero workers launched.
3. **Standalone Execution Boundary**: Standalone single test-case executions are non-data-driven single runs and do not own dataset snapshots. The `executions` table is left completely untouched, preserving relational integrity.
4. **Frozen Resolved Mappings**: Resolved variable mappings are frozen per-variable across 4 strict precedence tiers at suite execution initialization as **`suite_test_case_executions.resolved_mapping JSONB`**. Workers never reread mutable mapping tables, guaranteeing complete execution determinism.
5. **Deterministic POI 5.3.0 Formula Handling**: Formula cells are handled via an explicit contract: cached results are read via `DataFormatter.formatCellValue()`; missing cached values (including POI's `IllegalStateException` on missing OOXML `<v>` tags) and formula errors (`#VALUE!`, `#REF!`) fail validation fast with HTTP 400; external workbook links and macros are strictly blocked; cell edits are saved as literal values.
6. **File/DB Consistency & Crash Recovery**: Explicit lock acquisition (`writeLock` vs `readLock`), in-memory validation, staging, pessimistic `SELECT ... FOR UPDATE` optimistic version check, pre-edit backup, atomic move, DB update, commit, and cleanup. Startup reconciler guarantees disk matches committed DB state upon restart after crashes.
7. **Snapshot Retention Bound to Execution History**: Snapshots survive live dataset modifications/deletions (`dataset_id ON DELETE SET NULL`), but are owned by `suite_executions` (`suite_execution_id ON DELETE CASCADE`). Snapshots are retained for the exact duration of the parent execution history.
8. **Clean-Start Principle**: All legacy Stage 9D backward-compatibility branches, shims, direct-path fallbacks, and inline mapping tables are discarded.
9. **No Implementation Actions Taken**: Zero application code, migration files, or database objects have been modified during this planning phase.
