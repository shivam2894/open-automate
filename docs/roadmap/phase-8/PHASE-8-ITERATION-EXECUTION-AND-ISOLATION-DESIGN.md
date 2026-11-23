# OpenAutomate — Phase 8 Iteration Execution and Isolation Design

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Core Execution Architecture & Isolation Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the iteration execution lifecycle, persistent worker daemon model, browser context isolation guarantees, `ResolvedStepContext` integration, memory safety, and boundary enforcement.

---

## 1. Core Isolation Guarantees

When running a test case across $N$ dataset rows, each row represents an independent execution iteration. OpenAutomate guarantees **Absolute Iteration Isolation** without requiring expensive operating-system process recycles.

### 1.1 The Persistent Worker Daemon & Browser Context Isolation
- **Persistent Worker Daemon Architecture**: Workers run as long-running OS services. **A new OS process is NOT spawned per iteration**.
- **Per-Iteration Browser Context Recycles**:
  Each iteration executes within a fresh, isolated Playwright `BrowserContext` and `Page`:
  ```java
  // Reusing existing worker Playwright Browser instance
  BrowserContext context = browser.newContext(contextOptions);
  Page page = context.newPage();
  try {
      // Execute steps 1..M for this iteration
  } finally {
      page.close();
      context.close(); // Cleanly wipes cookies, storage, caches
  }
  ```
- **Zero Cross-Iteration Contamination**:
  Cookies, local storage, session storage, IndexedDB, HTTP caches, and service workers are wiped completely between iterations.

---

## 2. Iteration Lifecycle Model

```
                    ┌─────────────────────────┐
                    │ Data Provider Ingestion │
                    │ (Dataset Snapshot Ready)│
                    └───────────┬─────────────┘
                                │
                                ▼
                    ┌─────────────────────────┐
                    │ Pre-Execution Validation │
                    │ - Check 0-row dataset   │
                    │ - Validate maxIterations│
                    │ - Verify required vars  │
                    └───────────┬─────────────┘
                                │
                                ▼
            ┌─────────────────────────────────────────┐
            │ Loop: For row r = 0 to (totalRows - 1)  │
            └───────────────────┬─────────────────────┘
                                │
                                ▼
                    ┌─────────────────────────┐
                    │ 1. Extract Row Data     │
                    │ 2. Apply Mapping Rules  │
                    │ 3. Build Masked Summary │
                    └───────────┬─────────────┘
                                │
                                ▼
                    ┌─────────────────────────┐
                    │ Initialize Isolation    │
                    │ - New BrowserContext    │
                    │ - New ActivePage        │
                    │ - Reset Network Monitor │
                    └───────────┬─────────────┘
                                │
                                ▼
                    ┌─────────────────────────┐
                    │ Execute Steps (1..M)    │
                    │ - Interpolate Step      │
                    │ - Build ResolvedContext │
                    │ - Execute & Evaluate    │
                    │ - Stream Telemetry      │
                    └───────────┬─────────────┘
                                │
                                ▼
                    ┌─────────────────────────┐
                    │ Finalize Iteration      │
                    │ - Capture Diagnostics   │
                    │ - Save Iteration Trace  │
                    │ - Close BrowserContext  │
                    │ - Check Failure Policy  │
                    └───────────┬─────────────┘
                                │
                ┌───────────────┴───────────────┐
                │                               │
       (Policy: CONTINUE)              (Policy: STOP & Failed)
                │                               │
                ▼                               ▼
       Advance to r + 1                Mark Remaining SKIPPED
                                       & Break Loop
```

---

## 3. Integration with ResolvedStepContext

In Phase 7, OpenAutomate introduced `ResolvedStepContext` in `execution-core`. In Phase 8, this context ensures parameter immutability and sensitivity isolation per iteration:

```java
ResolvedStepContext stepContext = new ResolvedStepContext(
    step.getId(),
    stepIndex,
    step.getName(),
    step.getAction(),
    step.getObjectId(),
    clonedInterpolatedParams,
    sensitiveKeys,
    parameterSensitivities,
    currentIterationIndex // 1-based index
);
```

### 3.1 Defensive Immutability & Collision Guarantees
1. **Case-Normalized Key Collision Rejection**: If parameter keys differ only in lettercase (e.g. `expectedText` and `EXPECTEDTEXT`), `ResolvedStepContext` immediately throws `IllegalArgumentException`.
2. **Deep Immutability**: All nested collections are recursively wrapped in unmodifiable structures, preventing mutation by assertion evaluators.
3. **Dynamic Sensitivity Propagation**: Any parameter resolved from a sensitive dataset column (e.g. `col_password`) automatically receives `ParameterSensitivity.SENSITIVE`.

---

## 4. Boundary & Edge Case Handling

### 4.1 Zero-Row Datasets (Empty Dataset)
- If `dataset.getRowCount() == 0`:
  - Execution terminates **immediately** with status **`ERROR`** and diagnostic code **`DATASET_EMPTY`**.
  - Zero browser contexts or worker assignments are created.

### 4.2 Single-Row Datasets (1 Row)
- Executes as iteration 1 of 1 (`dataIterationIndex = 1`, `totalIterations = 1`).
- All summaries, reports, and database records populate standard iteration metadata.

### 4.3 Null vs Empty String Values
- `null`: Cell value is null $\implies$ Interpolates as `null`. Fails step execution if action requires non-null argument (e.g. `OPEN_URL`).
- `""` (Empty string): Cell is empty $\implies$ Interpolates as empty string `""`. Valid for `SET_TEXT` (clears field).

### 4.4 maxIterations Ceiling
- Evaluates $\min(\text{maxIterations}, \text{rowCount}, 500)$.
- If $\le 0$, rejected at pre-validation with `TestCaseValidationException`.

### 4.5 Missing Required Variables
- If test steps reference `${varName}` and neither Tier 1 overrides, Tier 2/3 profiles, nor Tier 4 direct headers satisfy it:
  - Fails pre-execution validation with `TestCaseValidationException`. Execution does not begin.
