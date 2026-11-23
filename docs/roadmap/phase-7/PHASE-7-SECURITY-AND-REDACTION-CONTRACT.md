# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 4: Security, Credential Safety & Context-Aware Redaction Contract (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-004-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Security & Redaction Contract Specification (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. Threat Model & Leakage Vector Analysis

Assertions present a critical data exposure risk in test automation platforms. When an assertion on a credential or secret fails, both the expected secret (e.g. from an environment variable, dataset, or parameter) and the actual browser value (e.g. from an input field or response DOM) are captured by the test execution engine.

Without systematic in-memory redaction, these plain-text secrets leak through six distinct platform boundaries:

```mermaid
flowchart LR
    A["Assertion Failure (Secret Mismatch)"] --> B["Application Logs (Loki / Console)"]
    A --> C["In-Flight Worker Telemetry (HTTP)"]
    A --> D["Database Persistence (step_execution_results)"]
    A --> E["REST API JSON Payloads"]
    A --> F["Execution Report JSON Exports"]
    A --> G["Standalone HTML Reports"]

    style A fill:#fee2e2,stroke:#ef4444,stroke-width:2px
    style B fill:#fef3c7,stroke:#f59e0b,stroke-width:1px
    style C fill:#fef3c7,stroke:#f59e0b,stroke-width:1px
    style D fill:#fef3c7,stroke:#f59e0b,stroke-width:1px
    style E fill:#fef3c7,stroke:#f59e0b,stroke-width:1px
    style F fill:#fef3c7,stroke:#f59e0b,stroke-width:1px
    style G fill:#fef3c7,stroke:#f59e0b,stroke-width:1px
```

---

## 2. Complete Execution Data Lifecycle & Sensitivity Survival

Sensitivity metadata survives through every transformation of the execution lifecycle without losing its protected status:

```
[1] Data Provider Resolution / Env Secrets
       │ (Tier 1 Metadata: Column marked sensitive / Key matched in VariableInterpolator)
       ▼
[2] Variable Interpolation
       │ (Interpolates value, binds 'sensitive=true' flag to resolved parameter context)
       ▼
[3] Step Parameter Construction
       │ (TestStep carries parameter value + sensitivity flag)
       ▼
[4] Browser Engine Input / DOM Property Extraction
       │ (Playwright inspects DOM; input value or attribute extracted)
       ▼
[5] Assertion Evaluation & Result Construction
       │ (AssertionSensitivityClassifier checks action + target + parameters)
       │ (If sensitive: values masked to "[REDACTED]" IN MEMORY at AssertionResult creation)
       ▼
[6] Telemetry & External Boundaries
       ├── In-Flight Worker Telemetry (POST /assignments/{id}/progress) -> Already masked
       ├── PostgreSQL Persistence (step_execution_results) -> Already masked
       ├── Structured Logs & Traces (Loki & Tempo) -> Already masked
       ├── REST API DTOs (ExecutionResponseDto) -> Already masked
       └── JSON & HTML Report Exports -> Already masked
```

---

## 3. Authoritative Sensitivity Classification Engine & Indiscriminate Masking Protection

To prevent both secret leaks and indiscriminate masking of non-sensitive information, the classifier is **action-aware and attribute-aware**:

### 3.1 Deeply Immutable Execution-Scoped Context (`ResolvedStepContext`)

To guarantee that secrets originating from arbitrarily named Data Provider columns (e.g. `col_3`, `custom_field`) retain their sensitivity even after string interpolation without contaminating concurrent or subsequent executions:

1. **Shared Canonical `TestStep` Immutability**:
   `TestStep` in `execution-core` represents declarative authoring-time intent and MUST NOT be mutated during execution or variable interpolation.
2. **Deeply Immutable `ResolvedStepContext`**:
   During execution, `VariableInterpolator` and Data Provider evaluation produce an execution-scoped immutable snapshot using recursive defensive copying. Unlike shallow copying (which fails on nulls and leaves nested collections mutable), `ResolvedStepContext` provides recursive immutability:

   ```java
   package com.openautomate.service.execution.assertion;

   import com.openautomate.model.ActionType;
   import java.util.*;

   public record ResolvedStepContext(
       String stepId,
       int stepIndex,
       String name,
       ActionType action,
       String targetObjectId,
       Map<String, Object> resolvedParameters,
       Set<String> sensitiveParameterKeys,
       int dataIterationIndex
   ) {
       public ResolvedStepContext {
           resolvedParameters = deepUnmodifiableCopy(resolvedParameters);
           sensitiveParameterKeys = sensitiveParameterKeys != null
               ? Collections.unmodifiableSet(new LinkedHashSet<>(sensitiveParameterKeys))
               : Collections.emptySet();
       }

       /**
        * Recursively creates a deeply unmodifiable defensive copy of the parameter map.
        * Safely preserves null parameter values while skipping null keys.
        */
       private static Map<String, Object> deepUnmodifiableCopy(Map<String, Object> map) {
           if (map == null || map.isEmpty()) {
               return Collections.emptyMap();
           }
           Map<String, Object> copy = new LinkedHashMap<>();
           for (Map.Entry<String, Object> entry : map.entrySet()) {
               if (entry.getKey() != null) {
                   copy.put(entry.getKey(), deepCopyValue(entry.getValue()));
               }
           }
           return Collections.unmodifiableMap(copy);
       }

       private static Object deepCopyValue(Object value) {
           if (value == null) {
               return null;
           }
           if (value instanceof Map<?, ?> m) {
               Map<String, Object> nested = new LinkedHashMap<>();
               for (Map.Entry<?, ?> e : m.entrySet()) {
                   if (e.getKey() != null) {
                       nested.put(String.valueOf(e.getKey()), deepCopyValue(e.getValue()));
                   }
               }
               return Collections.unmodifiableMap(nested);
           }
           if (value instanceof List<?> l) {
               List<Object> nested = new ArrayList<>(l.size());
               for (Object item : l) {
                   nested.add(deepCopyValue(item));
               }
               return Collections.unmodifiableList(nested);
           }
           if (value instanceof Set<?> s) {
               Set<Object> nested = new LinkedHashSet<>(s.size());
               for (Object item : s) {
                   nested.add(deepCopyValue(item));
               }
               return Collections.unmodifiableSet(nested);
           }
           if (value.getClass().isArray()) {
               int length = java.lang.reflect.Array.getLength(value);
               List<Object> nested = new ArrayList<>(length);
               for (int i = 0; i < length; i++) {
                   nested.add(deepCopyValue(java.lang.reflect.Array.get(value, i)));
               }
               return Collections.unmodifiableList(nested);
           }
           // Supported immutable scalar types
           if (value instanceof String || value instanceof Number || value instanceof Boolean 
                   || value instanceof Character || value instanceof Enum<?>) {
               return value;
           }
           // Deterministic fallback for arbitrary mutable objects: immutable String representation
           return value.toString();
       }
   }
   ```
   - **Deep Immutability Guarantees**:
     1. Mutating the caller's input map after context construction has zero effect on `ResolvedStepContext`.
     2. Mutating an original nested list or map after construction has zero effect.
     3. Mutation attempts through accessors (e.g. `resolvedParameters().get("nested")`) throw `UnsupportedOperationException`.
     4. Null parameter values are safely preserved as `null`.
     5. Every Data Provider iteration creates a fresh, isolated `ResolvedStepContext`; sensitive values in Iteration 1 cannot leave residual metadata in Iteration 2.
     6. Parallel execution threads and concurrent workers cannot race through shared mutable collections.

---

### 3.2 Canonical Sensitivity Metadata Representation & End-to-End Lifecycle

To resolve the ambiguity between source dataset column names (e.g. `col_3`) and target action parameter names (e.g. `expectedText`), OpenAutomate establishes a canonical metadata association contract:

> [!IMPORTANT]
> **Resolved Action-Parameter Association Contract**:
> Sensitivity metadata is canonically tracked by **resolved action-parameter names** (`Set<String> sensitiveParameterKeys`).
> When `VariableInterpolator` interpolates a sensitive source column `${col_3}` into a step parameter `expectedText`, it detects that the source variable is sensitive and registers the **target parameter name** (`expectedText`) into `sensitiveParameterKeys`.
> Assertion evaluators and redaction filters check whether the parameter being asserted is marked in `sensitiveParameterKeys`, ensuring secrets retain sensitivity regardless of arbitrary column naming (`col_3`, `custom_field`).

#### Complete End-to-End Metadata Propagation Path

```
Data Provider Definition
    │ (Column metadata: col_3.isSensitive = true)
    ▼
Variable Interpolation (VariableInterpolator)
    │ (Interpolates ${col_3} into parameter "expectedText" -> adds "expectedText" to sensitiveParameterKeys)
    ▼
ResolvedStepContext Construction
    │ (Deeply immutable snapshot: resolvedParameters, sensitiveParameterKeys = ["expectedText"])
    ▼
ExecutionAssignmentPackage Creation
    │ (TestStepPayloadDto.sensitiveParameterKeys = ["expectedText"])
    ▼
HTTP Assignment Serialization (/poll)
    │ (Jackson serialization carries Set<String> sensitiveParameterKeys over wire)
    ▼
Worker Deserialization (RemoteExecutionRunner)
    │ (Deserializes DTO and instantiates worker-local ResolvedStepContext)
    ▼
Assertion Evaluation (AssertionActionHandler)
    │ (Evaluates point-in-time state; on mismatch, invokes AssertionSensitivityClassifier)
    ▼
AssertionSensitivityClassifier
    │ (Tier 1 Check: stepContext.sensitiveParameterKeys().contains("expectedText") == true -> SENSITIVE)
    ▼
BoundedDiagnosticSerializer
    │ (In-memory pre-redaction: returns "\"[REDACTED]\"" before serialization)
    ▼
Persistence, Telemetry & Reporting
    ├── PostgreSQL: step_execution_results (expected_value = "\"[REDACTED]\"", actual_value = "\"[REDACTED]\"")
    ├── Structured Logs & Traces: MDC and span attributes pre-redacted
    ├── Worker Progress Telemetry: POST /progress DTO carries pre-redacted values
    └── Standalone Reports & React Frontend: Displays [REDACTED]
```

#### Detailed Boundary Specifications:

| Boundary | Metadata Field | Source | Immutability | Association & Transformation | Failure / Malformed Behavior |
|---|---|---|:---:|---|---|
| **1. Data Provider** | `DataProviderColumn.isSensitive` | PostgreSQL DB / Secret Store | Immutable schema | Associated with source column name `col_3` | If missing, defaults to non-sensitive |
| **2. Variable Interpolation** | `targetParamKey` | `VariableInterpolator` | Scoped set | When resolving token `${col_3}` for parameter `expectedText`, maps `col_3.isSensitive -> expectedText` | Non-sensitive tokens do not add parameter key |
| **3. `ResolvedStepContext`** | `sensitiveParameterKeys` | `ResolvedStepContext` | Deep unmodifiable `Set<String>` | Contains resolved parameter names (`expectedText`, `expectedValue`, `value`) | Null inputs convert to `Collections.emptySet()` |
| **4. Assignment DTO** | `TestStepPayloadDto.sensitiveParameterKeys` | Control Plane builder | Serialized DTO | Preserves set of sensitive parameter keys for remote worker dispatch | Missing set deserializes as empty set |
| **5. Network Transport** | JSON payload over HTTP | HTTP POST `/poll` | Wire payload | Serialized via Jackson | Malformed JSON fails worker poll |
| **6. Worker Deserialization** | `ResolvedStepContext` | `RemoteExecutionRunner` | Deep unmodifiable record | Reconstructs canonical context on worker node | Zero external database queries required |
| **7. Assertion Classifier** | Sensitivity classification | `AssertionSensitivityClassifier` | Pure function | Evaluates Tier 1 metadata and live DOM password input; determines redaction | Fallback to Tier 2 heuristics if Tier 1 absent |
| **8. Diagnostics & Storage** | Bounded JSON | `BoundedDiagnosticSerializer` | Immutable string | Authoritative pre-redaction to `"\"[REDACTED]\""` | Raw secret NEVER enters DB, logs, or traces |

---

### 3.3 Two-Tier Classification Model & Password Element Detection

OpenAutomate defines two distinct classification tiers with strict precedence:

#### Tier 1 — Authoritative Sensitivity Metadata (Highest Precedence)
- **Authoritative Sensitivity Markers**:
  - `resolvedContext.sensitiveParameterKeys().contains(paramKey)`: Target parameter populated from a sensitive Data Provider column or secret store.
  - Target object explicitly marked with `isSensitive = true`.
- **Native DOM Password Inspection**:
  - Native password controls are evaluated directly against the live DOM element properties using Playwright locator evaluation:
    ```javascript
    (el) => el instanceof HTMLInputElement && el.type === 'password'
    ```
  - Prohibits inventing invalid ARIA roles (`role="password"`) or relying on brittle selector-string pattern matching.
- **Precedence**: Tier 1 metadata is authoritative. If Tier 1 confirms sensitivity, the value is masked even if its name is innocuous (e.g. `col_3`). Conversely, if Tier 1 authoritative metadata explicitly marks an element as non-sensitive, heuristics cannot override it.

#### Tier 2 — Heuristic Detection (Secondary Fallback Safety Net)
- **Fallback Heuristics**:
  - Parameter key or target object name matching canonical secret patterns: `password`, `passwd`, `pwd`, `secret`, `token`, `apikey`, `credential`.
  - Regex pattern matching on unresolved expressions: `${...password...}`.
- **Precedence**: Tier 2 serves strictly as a safety net when Tier 1 metadata is not explicitly present; Tier 2 NEVER overrides Tier 1 authoritative metadata.

---

### 3.4 Action-Aware Sensitivity Filtering (No Indiscriminate Masking)
- **Content & Property Assertions** (`VERIFY_INPUT_VALUE`, `VERIFY_ATTRIBUTE(attributeName="value")`, `VERIFY_TEXT` on secret tokens):
  - These assertions evaluate the actual secret content.
  - **Policy**: `expectedValue` and `actualValue` MUST be redacted to `"\"[REDACTED]\""` in memory before serialization or logging.
- **State & Existence Assertions** (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_NOT_VISIBLE`, `VERIFY_ELEMENT_PRESENT`, `VERIFY_ELEMENT_NOT_PRESENT`, `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_DISABLED`, `VERIFY_ELEMENT_COUNT`):
  - These assertions verify whether the element is present, rendered, or enabled. The actual values are boolean or state descriptions (e.g. `"\"visible\""`, `"\"hidden\""`, `"0"`).
  - **Policy**: Non-sensitive state descriptions MUST NOT be masked, ensuring failure diagnostics remain clear and actionable without compromising credential security.

```java
public class AssertionSensitivityClassifier {

    public static boolean isAssertionValueSensitive(
            ResolvedStepContext stepContext, 
            String evaluatedParamKey,
            TestObject targetObject,
            com.microsoft.playwright.Locator targetLocator) {
        if (stepContext == null) return false;

        ActionType action = stepContext.action();

        // State and existence assertions do NOT expose secret content
        if (action == ActionType.VERIFY_ELEMENT_VISIBLE
                || action == ActionType.VERIFY_ELEMENT_NOT_VISIBLE
                || action == ActionType.VERIFY_ELEMENT_PRESENT
                || action == ActionType.VERIFY_ELEMENT_NOT_PRESENT
                || action == ActionType.VERIFY_ELEMENT_ENABLED
                || action == ActionType.VERIFY_ELEMENT_DISABLED
                || action == ActionType.VERIFY_ELEMENT_COUNT) {
            return false;
        }

        // Tier 1: Authoritative Parameter Metadata surviving interpolation
        if (evaluatedParamKey != null && stepContext.sensitiveParameterKeys() != null) {
            if (stepContext.sensitiveParameterKeys().contains(evaluatedParamKey)) {
                return true;
            }
        }

        // Tier 1: Target Object Explicit Sensitivity Flag
        if (targetObject != null && Boolean.TRUE.equals(targetObject.getIsSensitive())) {
            return true;
        }

        // Tier 1: Live DOM Password Inspection on Native Input
        if (targetLocator != null) {
            try {
                Boolean isPassword = (Boolean) targetLocator.evaluate(
                    "(el) => el instanceof HTMLInputElement && el.type === 'password'"
                );
                if (Boolean.TRUE.equals(isPassword)) {
                    return true;
                }
            } catch (Exception ignored) {
                // If element is not in DOM or detached, continue to heuristic check
            }
        }

        // Tier 2 Supplementary Heuristics: Secret-like naming patterns (fallback only)
        if (targetObject != null && targetObject.getName() != null && VariableInterpolator.isSensitiveKey(targetObject.getName())) {
            return true;
        }
        if (stepContext.name() != null && VariableInterpolator.isSensitiveKey(stepContext.name())) {
            return true;
        }
        if (stepContext.targetObjectId() != null && VariableInterpolator.isSensitiveKey(stepContext.targetObjectId())) {
            return true;
        }
        if (evaluatedParamKey != null && VariableInterpolator.isSensitiveKey(evaluatedParamKey)) {
            return true;
        }
        if (stepContext.resolvedParameters() != null) {
            for (Map.Entry<String, Object> entry : stepContext.resolvedParameters().entrySet()) {
                if (VariableInterpolator.isSensitiveKey(entry.getKey())) return true;
                if (entry.getValue() instanceof String val && isSensitiveExpression(val)) return true;
            }
        }

        return false;
    }

    private static boolean isSensitiveExpression(String val) {
        return val.toLowerCase().matches(".*\\$\\{.*(password|passwd|pwd|secret|token|apikey|credential).*\\}.*");
    }
}
```

### 3.5 Exception Masking Protection
To guarantee that exceptions cannot leak unredacted secrets before an `AssertionResult` is constructed:
- `AssertionFailureException` accepts pre-redacted values:
  ```java
  String displayExpected = isSensitive ? "\"[REDACTED]\"" : rawExpected;
  String displayActual = isSensitive ? "\"[REDACTED]\"" : rawActual;
  throw new AssertionFailureException(
      String.format("Assertion failed on '%s': expected %s but found %s", targetName, displayExpected, displayActual),
      displayExpected,
      displayActual
  );
  ```
- This ensures `ex.getMessage()` and `ex.getExpectedValue()` never contain raw plaintext secrets, completely preventing leaks through uncaught exception loggers or servlet error filters.

---

## 3. Strict In-Memory Boundary Redaction Rules

When an assertion is classified as sensitive (`isSensitive == true`), redaction occurs **in memory on the executing node at the moment of failure creation**, prior to any logging, network transmission, or database insertion:

### 3.1 Step Execution Result & Failure Details
- `expectedValue`: Redacted to `"[REDACTED]"`
- `actualValue`: Redacted to `"[REDACTED]"`
- `errorMessage`: Sanitized so that any occurrence of the actual or expected string is replaced with `"[REDACTED]"`
- `diagnostic`: Replaced with `"Assertion Failed: Expected '[REDACTED]' but actual was '[REDACTED]' (Values masked due to credential safety policy)"`
- `technicalDetails`: Masked to exclude bare credentials

### 3.2 Logging (Log4j2 / SLF4J / Loki)
- Plaintext values are never passed to log statements:
  ```java
  if (isSensitive) {
      log.warn("Step {} assertion failed on sensitive target '{}': expected='[REDACTED]', actual='[REDACTED]'",
              stepIndex, targetName);
  } else {
      log.warn("Step {} assertion failed: expected='{}', actual='{}'", stepIndex, expectedVal, actualVal);
  }
  ```

### 3.3 Worker-to-Control-Plane Network Boundary
- Redaction occurs on the worker node prior to serializing `StepExecutionTelemetryDto`. Secrets never traverse the HTTP network in progress reports.

### 3.4 Database Persistence
- In `StepExecutionResultEntity`, columns `expected_value` and `actual_value` store `"[REDACTED]"`.

### 3.5 Non-Corruption Guarantee for Non-Sensitive Assertions
- Ordinary non-sensitive assertions (e.g. verifying text `"Welcome to Dashboard"` or verifying count `5`) MUST NOT be redacted. The classifier evaluates sensitivity dynamically based on metadata, parameter keys, and variable names, preserving full diagnostic fidelity for standard tests.
