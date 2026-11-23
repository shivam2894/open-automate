# OpenAutomate — Phase 8 Test Matrix & Verification Strategy

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Test Strategy & Verification Matrix Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the comprehensive scenario-based verification matrix across unit, integration, distributed grid, security, database concurrency, and frontend testing tiers.

---

## 1. Test Architecture Overview

Phase 8 verification ensures complete, regression-free, and deterministic Data Provider execution across all supported formats, runtime environments, and distributed topologies.

```
┌────────────────────────────────────────────────────────────────────────┐
│                      Phase 8 Verification Pyramid                      │
│                                                                        │
│  [Tier 5: Distributed Worker Grid & Fencing Tests]                     │
│  - HTTP polling via FOR UPDATE SKIP LOCKED                             │
│  - STOP_ON_FAILURE race resolution & in-flight heartbeat cancellation  │
│  - Worker heartbeat expiration & claim_generation fencing             │
│                                                                        │
│  [Tier 4: Security, Trace Sanitization & Masking Tests]                │
│  - Live DOM password detection and override                            │
│  - Playwright trace suppression/restriction for sensitive iterations   │
│  - Zero cleartext secret leakage in reports/DB                         │
│                                                                        │
│  [Tier 3: Database & Snapshot Concurrency Tests]                       │
│  - V15 Flyway migration verification & constraint enforcement          │
│  - Concurrent dataset editing during execution (Snapshot Isolation)    │
│  - Standalone execution vs Suite execution snapshot deduplication     │
│                                                                        │
│  [Tier 2: Core Execution & Aggregation Integration Tests]              │
│  - 4-Tier parameter mapping resolution hierarchy                       │
│  - Canonical Parent Aggregation Function (All 12 Scenarios)            │
│  - Direct Test Case & Suite iteration orchestration                    │
│                                                                        │
│  [Tier 1: Unit, Ingestion & Parameter Contract Tests]                  │
│  - CSV, Excel (XLS/XLSX), JSON, YAML, XML handlers                     │
│  - Bounded size, row, and cell limits enforcement                      │
│  - Canonical assertion parameters (expectedText, expectedValue, etc.)  │
│  - Single-pass VariableInterpolator regex token tests                  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Exhaustive Scenario Test Matrix

### 2.1 Tier 1: Ingestion, Parameter Contracts & Hard Limits Tests

| Test ID | Module | Target Component | Scenario & Preconditions | Expected Outcome |
| :--- | :--- | :--- | :--- | :--- |
| `P8-T1-01` | `backend` | `CsvDatasetFormatHandler` | Parse valid standard CSV with header and comma delimiter | `TabularDataset` with matching columns and rows parsed accurately. |
| `P8-T1-02` | `backend` | `ExcelDatasetFormatHandler` | Parse multi-sheet XLSX file | First sheet parsed into `TabularDataset`, sheet name recorded in metadata. |
| `P8-T1-03` | `backend` | `JsonDatasetFormatHandler` | Parse JSON array of objects | Normalized tabular structure produced; null keys handled gracefully. |
| `P8-T1-04` | `backend` | `YamlDatasetFormatHandler` | Parse valid YAML list of mappings | Correct tabular rows extracted. |
| `P8-T1-05` | `backend` | `XmlDatasetFormatHandler` | Parse repetitive XML record tags | Tabular extraction matching element tag attributes and text. |
| `P8-T1-06` | `backend` | `ProjectDatasetService` | Upload file exceeding 5 MB limit ($> 5,242,880\text{ bytes}$) | Throws `DatasetValidationException` before staging or saving. |
| `P8-T1-07` | `backend` | `DatasetEditorService` | Save dataset edits with $> 500\text{ rows}$ | Throws `DatasetValidationException` enforcing 500-row ceiling. |
| `P8-T1-08` | `backend` | `ProjectDataFileReader` | Attempt path traversal via `../../etc/passwd` filename | Throws `SecurityException` / `IllegalArgumentException`; path rejected. |
| `P8-T1-09` | `execution-core` | `AssertionActionHandler` | Step uses canonical parameter `expectedText` for `VERIFY_TEXT` | Step executes and validates element text correctly against DOM. |
| `P8-T1-10` | `execution-core` | `AssertionActionHandler` | Step uses canonical parameter `expectedValue` for `VERIFY_INPUT_VALUE` | Step executes and validates input value correctly against DOM. |

### 2.2 Tier 2: Mapping, Interpolation & Context Isolation Tests

| Test ID | Module | Target Component | Scenario & Preconditions | Expected Outcome |
| :--- | :--- | :--- | :--- | :--- |
| `P8-T2-01` | `execution-core` | `VariableInterpolator` | Interpolate `${user}` and `${data.user}` in step parameters | Tokens substituted cleanly in single pass without recursion. |
| `P8-T2-02` | `backend` | `DatasetMappingService` | Resolve parameters using Tier 1 (link override) over Tier 2 (profile) | Tier 1 override takes strict precedence over profile and column names. |
| `P8-T2-03` | `backend` | `DatasetMappingService` | Resolve parameters using Tier 4 (direct header match) | Case-sensitive direct column match succeeds when no profiles exist. |
| `P8-T2-04` | `backend` | `TestSuiteService` | Step references required variable missing from dataset | Execution aborts at pre-validation with `TestSuiteValidationException`. |
| `P8-T2-05` | `execution-core` | `ResolvedStepContext` | Step parameters contain duplicate case-insensitive keys | Throws `IllegalArgumentException` enforcing key collision rejection. |
| `P8-T2-06` | `execution-core` | `ResolvedStepContext` | Attempt post-construction modification of parameter map | Throws `UnsupportedOperationException`; context is deeply immutable. |
| `P8-T2-07` | `execution-core` | `VariableInterpolator` | Dataset cell contains `null` vs empty string `""` | `null` preserved as null; `""` preserved as empty string without crashing. |

### 2.3 Tier 3: Database & Snapshot Concurrency Tests

| Test ID | Module | Target Component | Scenario & Preconditions | Expected Outcome |
| :--- | :--- | :--- | :--- | :--- |
| `P8-T3-01` | `backend` | Flyway V15 Migration | Apply `V15__phase_08_standalone_test_case_data_provider.sql` | Obsolete constraints dropped cleanly; partial unique indexes created. |
| `P8-T3-02` | `backend` | Snapshot Repository | Insert duplicate snapshot for same `(execution_id, dataset_id)` | Constraint violation or ON CONFLICT reuse cleanly triggered. |
| `P8-T3-03` | `backend` | Snapshot Repository | Attempt to insert snapshot with both `suite_execution_id` and `execution_id` set | Rejected by `ck_dataset_snapshot_owner` check constraint. |
| `P8-T3-04` | `backend` | Snapshot Repository | Attempt to insert snapshot with neither owner set | Rejected by `ck_dataset_snapshot_owner` check constraint. |
| `P8-T3-05` | `backend` | `DatasetEditorService` | Edit dataset in Grid Editor while execution is actively running | Active execution reads from immutable snapshot; edits do not affect run. |

### 2.4 Tier 4: Security, Trace Sanitization & Masking Tests

| Test ID | Module | Target Component | Scenario & Preconditions | Expected Outcome |
| :--- | :--- | :--- | :--- | :--- |
| `P8-T4-01` | `execution-core` | `VariableInterpolator` | Row variables contain `password` or `token` columns | Parameter marked sensitive; `buildMaskedIterationSummary` emits `[MASKED]`. |
| `P8-T4-02` | `execution-core` | `AssertionSensitivityClassifier` | Step author marks parameter `NON_SENSITIVE`, but DOM is `<input type="password">` | Classifier overrides author flag; returns `isSensitive = true`. |
| `P8-T4-03` | `execution-core` | `BoundedDiagnosticSerializer` | Assertion fails on sensitive password parameter | `expectedValue` and `actualValue` serialized as `[REDACTED]`. |
| `P8-T4-04` | `worker` | `RemoteExecutionRunner` | Iteration contains sensitive password parameter | Playwright trace capture is automatically suppressed (`traceMode = OFF`). |
| `P8-T4-05` | `backend` | `ExecutionReportExporter` | Export HTML report for data-driven test with credentials | Zero plaintext secrets found anywhere in the generated HTML source. |

### 2.5 Tier 5: Distributed Worker Grid & Fencing Tests

| Test ID | Module | Target Component | Scenario & Preconditions | Expected Outcome |
| :--- | :--- | :--- | :--- | :--- |
| `P8-T5-01` | `backend` | `ExecutionDispatchService` | Worker polls assignments via HTTP `POST /poll` | Task claimed atomically via PostgreSQL `FOR UPDATE SKIP LOCKED`. |
| `P8-T5-02` | `backend` | `ExecutionDispatchService` | Iteration 1 fails under `STOP_ON_FAILURE` while Iteration 2 is running | Unclaimed iterations marked `SKIPPED`; Iteration 2 receives cancel on heartbeat. |
| `P8-T5-03` | `worker` | `RemoteExecutionRunner` | Worker receives `cancellationRequested: true` during heartbeat | Worker aborts active step, closes `BrowserContext`, and reports `CANCELLED`. |
| `P8-T5-04` | `backend` | `GridRecoveryService` | Worker heartbeats expire during iteration 2 execution | Lease expires, iteration re-queued with `claim_generation + 1`, recovered cleanly. |
| `P8-T5-05` | `backend` | `ExecutionDispatchService` | Stale fenced worker attempts to post telemetry | Rejected with HTTP 409 `WORKER_FENCED_OUT`; worker terminates browser context. |

### 2.6 Tier 6: Parent Aggregation Matrix Tests

| Test ID | Module | Scenario & Preconditions | Expected Parent Status |
| :--- | :--- | :--- | :--- |
| `P8-T6-01` | `backend` | Dataset contains 0 rows ($N=0$) | **`ERROR`** (`DATASET_EMPTY`, before queuing) |
| `P8-T6-02` | `backend` | Iteration 1 `PASSED`, Iteration 2 `FAILED`, Iteration 3 `PASSED` (`CONTINUE_ON_FAILURE`) | **`FAILED`** |
| `P8-T6-03` | `backend` | Iteration 1 `PASSED`, Iteration 2 `FAILED`, Iteration 3 `SKIPPED` (`STOP_ON_FAILURE`) | **`FAILED`** |
| `P8-T6-04` | `backend` | Iteration 1 `PASSED`, Iteration 2 `ERROR`, Iteration 3 `SKIPPED` (`STOP_ON_FAILURE`) | **`ERROR`** |
| `P8-T6-05` | `backend` | Iteration 1 `FAILED`, Iteration 2 `ERROR` (`CONTINUE_ON_FAILURE`) | **`ERROR`** (`ERROR` takes precedence) |
| `P8-T6-06` | `backend` | User cancels while Iteration 1 is running; all cancelled | **`CANCELLED`** |
| `P8-T6-07` | `backend` | Iteration 1 `FAILED`, user then cancels in-flight Iteration 2 | **`FAILED`** (Initial failure authoritative) |
| `P8-T6-08` | `backend` | All iterations $1 \dots N$ complete with `PASSED` | **`PASSED`** |

---

## 3. Automated Test Execution Commands

```bash
# Set Java 25 Environment
export JAVA_HOME=/usr/local/Cellar/openjdk/25/libexec/openjdk.jdk/Contents/Home
export PATH=$JAVA_HOME/bin:$PATH

# Run execution-core Data Provider & Interpolation tests
mvn clean test -pl execution-core -Dtest="VariableInterpolatorTest,ResolvedStepContextTest,AssertionSensitivityClassifierTest"

# Run backend Data Provider integration tests
mvn test -pl backend -Dtest="Dataset*Test,DataDrivenSuiteExecutionIntegrationTest,GridRemoteExecutionEndToEndIntegrationTest"

# Run worker remote iteration execution tests
mvn test -pl worker -Dtest="RemoteExecutionRunnerTest,Phase06ExecutionStartHandshakeTest"

# Run frontend test suite
npm run test:run --prefix frontend
```
