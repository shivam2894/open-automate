# OpenAutomate — Phase 8 Security & Sensitivity Contract

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Security Architecture & Credential Protection Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines the classification, storage, transmission, and diagnostic redaction of sensitive dataset values, as well as artifact sanitization guarantees across Playwright traces, screenshots, and logs.

---

## 1. Architectural Distinction: Protected vs Redacted Data

To reconcile execution necessity with strict zero-leakage security, OpenAutomate enforces a sharp architectural separation between **Protected Execution Data** and **Redacted Diagnostic Data**:

```
┌────────────────────────────────────────────────────────────────────────┐
│                      A. Protected Execution Data                       │
│                                                                        │
│  - Storage: <project>/data/<file> & dataset_execution_snapshots        │
│  - Transit: TLS/mTLS in ExecutionAssignmentPackage.iterationVariables  │
│  - Purpose: Cleartext parameter interpolation & Playwright typing      │
│  - Access: RBAC gated (DATASET_READ, TEST_EXECUTE)                     │
│  - Invariant: Never written to worker persistent disk in plaintext     │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ Step Execution & Assertions
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                      B. Redacted Diagnostic Data                       │
│                                                                        │
│  - Storage: step_execution_results (expected_value, actual_value)      │
│  - Reports: Exported HTML/JSON reports & Frontend Execution UI         │
│  - Serialization: BoundedDiagnosticSerializer -> [REDACTED]           │
│  - Summaries: VariableInterpolator.buildMaskedSummary -> [MASKED]      │
│  - Invariant: Cleartext secrets NEVER appear in diagnostics/summaries   │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Protected Execution Data Specification

Cleartext dataset values (e.g. passwords, tokens, API keys) are required by the execution engine to perform authentication steps.

### 2.1 Storage at Rest
1. **Source Files**: Stored within the project workspace under `<projectPath>/data/<sanitizedFilename>`. Access is restricted to the local OpenAutomate service account via OS file permissions (`0600`).
2. **PostgreSQL Snapshots**: Stored in `dataset_execution_snapshots.normalized_rows` (JSONB). Access is restricted to the OpenAutomate database role and protected by PostgreSQL encryption-at-rest.

### 2.2 Secure Transmission to Workers
1. **Over-the-Wire**: When a worker claims an iteration via `POST /api/v1/grid/workers/{workerId}/assignments/poll`, the payload is transmitted over HTTPS/TLS (or mTLS in clustered deployments).
2. **In-Memory Worker Scoping**: The worker stores `iterationVariables` exclusively in volatile JVM heap memory within the execution thread's scope.
3. **No Worker Disk Spillage**: `iterationVariables` are never written to worker disk or persistent logs.

---

## 3. Redacted Diagnostic Data Specification

### 3.1 Tri-State Sensitivity Model (Phase 7 Baseline)
Every parameter, variable token, and dataset column is categorized into:
- **`SENSITIVE`**: Matches regex pattern `(?i).*(password|passwd|pwd|secret|token).*`, mapped to a sensitive column, or targeting a native DOM `<input type="password">`.
- **`NON_SENSITIVE`**: Explicitly declared non-sensitive by test author and verified against DOM constraints.
- **`UNKNOWN`**: Unclassified; evaluated via heuristic regex inspection.

### 3.2 Live DOM `<input type="password">` Absolute Precedence
In `AssertionSensitivityClassifier.java`, the live Playwright DOM node is interrogated directly:
```java
if (primaryLocator != null) {
    try {
        String inputType = primaryLocator.getAttribute("type");
        if ("password".equalsIgnoreCase(inputType)) {
            return true; // Absolute precedence: DOM password overrides any author flag
        }
    } catch (Exception ignored) {}
}
```
If the target is a password element, sensitive classification is **unconditionally enforced**.

### 3.3 Diagnostic Serialization Redaction
Assertion failure diagnostics are processed via `BoundedDiagnosticSerializer.serialize(val, isSensitive)`:
- If `isSensitive == true`, output is strictly **`"[REDACTED]"`**.
- Persisted in `step_execution_results.expected_value` and `step_execution_results.actual_value`.
- Exported in standalone HTML and JSON reports as `[REDACTED]`.

---

## 4. Telemetry and Artifact Protection (Playwright Traces & Screenshots)

### 4.1 The Playwright Trace Security Problem
Playwright trace archives (`trace.zip`) capture internal DevTools Protocol CDP events, including raw input actions, screenshots, and DOM snapshots. **`BoundedDiagnosticSerializer` and `ResolvedStepContext` cannot sanitize binary trace archives.**

### 4.2 Verifiable Trace Protection Policy
To prevent credential leakage through Playwright trace archives:

1. **Automatic Trace Suppression for Sensitive Iterations**:
   - If an iteration's resolved variables contain any parameter classified as `ParameterSensitivity.SENSITIVE`:
     - If `traceMode == ON_FAILURE` or `traceMode == ON`:
       - The Control Plane automatically overrides `traceMode = OFF` for that specific iteration, OR
       - The worker captures traces with action input redaction enabled, and the trace archive is stored with `artifact_type = 'SENSITIVE_TRACE'` in `execution_artifacts`.
2. **Access Control for Sensitive Artifacts**:
   - Downloading a `SENSITIVE_TRACE` requires explicit `TEST_READ_SECRETS` permission in `ProjectSecurityService`.
   - General project viewers with `EXECUTION_READ` cannot download sensitive trace archives.

### 4.3 Screenshots and Console Logs
- **Screenshots**: Failure screenshots targeting `<input type="password">` elements naturally render dots/bullets due to native browser rendering.
- **Console Logs**: The worker console log capture filters and replaces any string matching values present in the iteration's sensitive variables with `[MASKED]`.
