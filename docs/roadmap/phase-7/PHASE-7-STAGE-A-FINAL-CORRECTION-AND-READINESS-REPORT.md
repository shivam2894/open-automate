# OpenAutomate — Phase 7 Stage A: Final Four-Issue Correction & Readiness Certification Report

**Document ID**: `OA-REPORT-2026-PHASE-7-STAGE-A-CERTIFICATION-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A Final Four-Issue Correction & Implementation Readiness Certification  
**Baseline Date**: November 19, 2026  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK  

---

## 1. Executive Summary

This report delivers the final architectural resolution and readiness certification for **OpenAutomate Phase 7 Stage A (Assertions & Verification Framework)**. Following the latest architectural review, exactly four targeted issues were identified, analyzed against source code dependencies, and definitively resolved:

1. **Unconditional Valid JSON in `BoundedDiagnosticSerializer`**: Redesigned to guarantee that *every* serialized diagnostic output parses as valid JSON across all supported input types (`null` as `null`, strings quoted/escaped, native numbers/booleans, element-boundary structured array/object truncation, Jackson POJO handling, and safe fallback descriptors), strictly bounded to 4,000 characters with authoritative pre-redaction.
2. **Deep Immutability of `ResolvedStepContext`**: Redesigned from shallow `Map.copyOf` (which rejected nulls and left nested structures mutable) to a recursive defensive copying architecture that safely supports null parameter values, deeply copies nested maps/lists/arrays into unmodifiable wrappers, and guarantees zero cross-iteration or cross-thread contamination in Data Provider runs.
3. **Canonical Sensitivity Metadata Mapping & Lifecycle**: Resolved the ambiguity between source Data Provider columns (e.g. `col_3`) and target action parameters (e.g. `expectedText`). Sensitivity metadata is canonically tracked by **resolved action-parameter names** (`sensitiveParameterKeys: Set<String>`). Defined the complete 8-boundary propagation lifecycle from Data Provider schema through variable interpolation, assignment serialization, worker deserialization, and pre-redacted diagnostic storage.
4. **Reconciled Worker Lease Generation & Asynchronous Trace Topology**: Resolved contradictory descriptions in observability documentation. Established that `claim_generation` is strictly `null` during queueing and is bound to `1` only upon successful worker lease claim via PostgreSQL `SKIP LOCKED`. Unified trace topology on the canonical asynchronous model: `RemoteExecutionRunner` creates an operational root span `worker.execution` with an **asynchronous Span Link** to the Control Plane trace context, with individual step executions as child spans.

All four corrections adhere strictly to the **NO BACKWARD COMPATIBILITY** mandate and were completed strictly within the Stage A boundary: zero application source code, zero tests, zero SQL migrations, and zero runtime configuration settings were modified.

---

## 2. Four-Issue Resolution Matrix

### Issue A: `BoundedDiagnosticSerializer` Unconditional Valid JSON
- **Original Defect**: Serializer returned `<none>` for nulls, unquoted raw text for strings, arbitrary `toString()` for POJOs, and risked producing malformed JSON upon truncation.
- **Root Cause**: Naive string concatenation and manual quote escaping instead of leveraging the managed Jackson tree/generator API.
- **Final Canonical Decision**:
  - Every successful serialization result is a strictly valid JSON document.
  - `null` serializes as JSON `null`.
  - Strings are properly quoted and escaped (`"..."`) with all control characters, backslashes, newlines, and quotes escaped.
  - Integers, Longs, and Decimals serialize as native JSON numbers.
  - Booleans serialize as native JSON booleans (`true`, `false`).
  - Collections and Maps serialize as structured JSON arrays and objects.
  - Supported POJOs serialize via Jackson tree representation.
  - Unsupported objects serialize deterministically as a valid JSON string with class descriptor (`"<unsupported:ClassName>"`).
  - Truncation of collections occurs at complete element/entry boundaries with an omission marker (`"... [N items omitted]"`).
  - Single oversized strings are truncated safely inside the quotes with ` [TRUNCATED]`, never splitting Unicode surrogate pairs or escape sequences.
  - Maximum output is strictly `<= 4,000` characters.
  - Authoritative in-memory pre-redaction to `"\"[REDACTED]\""` occurs *before* any serialization or length computation.
- **Documents Changed**:
  - `docs/roadmap/phase-7/PHASE-7-DATABASE-AND-SERIALIZATION-DESIGN.md` (§4.4)
  - `docs/roadmap/phase-7/PHASE-7-TEST-MATRIX.md` (Category K: `JSON-01..13`)
  - `docs/roadmap/phase-7/PHASE-7-IMPLEMENTATION-PLAN.md` (Task 2, Task 8)
- **Source Evidence Inspected**:
  - `execution-core/pom.xml`: Verified `tools.jackson.core:jackson-databind` is already provided via Spring Boot 4.1.2 BOM. No new dependencies required.
  - `execution-core/src/main/java/com/openautomate/service/data/VariableInterpolator.java`: Confirmed Jackson `ObjectMapper` is already actively utilized in `execution-core`.
- **Required Stage B Tasks**: Implement `BoundedDiagnosticSerializer.java` in `com.openautomate.service.execution.assertion`.
- **Required Stage B Test Scenarios**: `JSON-01` through `JSON-13` verifying parseability via real `ObjectMapper.readTree(...)`.

---

### Issue B: Deep Immutability of `ResolvedStepContext`
- **Original Defect**: Proposed record used shallow `Map.copyOf(resolvedParameters)`, which throws `NullPointerException` on null values, leaves nested lists/maps mutable, and fails to prevent post-construction mutations by callers or accessors.
- **Root Cause**: Reliance on Java standard library shallow unmodifiable map factories without recursive defensive copying.
- **Final Canonical Decision**:
  - Defined `ResolvedStepContext` in `execution-core` with recursive defensive copying.
  - Parameter map keys must be non-null; null values are explicitly supported and preserved as `null`.
  - Nested maps are recursively copied into `Collections.unmodifiableMap(...)`.
  - Nested lists and collections are recursively copied into `Collections.unmodifiableList(...)`.
  - Arrays are defensively cloned into unmodifiable lists.
  - Immutable scalars (String, Number, Boolean, Enum) are retained directly.
  - Mutable POJOs are converted to immutable String representations.
  - Mutating input maps/lists after construction has zero effect on the context.
  - Accessors return unmodifiable views; mutation attempts throw `UnsupportedOperationException`.
  - Every Data Provider iteration receives a distinct, isolated context; zero shared mutable state across iterations or threads.
- **Documents Changed**:
  - `docs/roadmap/phase-7/PHASE-7-SECURITY-AND-REDACTION-CONTRACT.md` (§3.1)
  - `docs/roadmap/phase-7/PHASE-7-TEST-MATRIX.md` (Category M: `IMM-01..08`)
  - `docs/roadmap/phase-7/PHASE-7-IMPLEMENTATION-PLAN.md` (Task 2, Task 6)
- **Source Evidence Inspected**:
  - `execution-core/src/main/java/com/openautomate/service/data/VariableInterpolator.java`: Lines 120–145 inspected to confirm how `interpolateStep` constructs parameters.
- **Required Stage B Tasks**: Implement `ResolvedStepContext.java` in `com.openautomate.service.execution.assertion`.
- **Required Stage B Test Scenarios**: `IMM-01` through `IMM-08` verifying post-construction mutation immunity, accessor immutability, null preservation, and multi-threaded isolation.

---

### Issue C: Canonical Sensitivity Metadata Mapping & End-to-End Lifecycle
- **Original Defect**: Ambiguity between source Data Provider column names (e.g. `col_3`) and target action parameter names (e.g. `expectedText`), risking loss of sensitivity during interpolation and assignment dispatch.
- **Root Cause**: Lack of an explicit association rule mapping source column sensitivity to target parameter keys.
- **Final Canonical Decision**:
  - **Resolved Action-Parameter Association**: Sensitivity metadata is canonically associated with **resolved action-parameter names** (`Set<String> sensitiveParameterKeys`).
  - During variable interpolation, `VariableInterpolator` detects that source column `col_3` is sensitive and registers the **target parameter key** (`expectedText`) into `sensitiveParameterKeys`.
  - Assertion evaluators check whether the parameter being asserted is present in `sensitiveParameterKeys`.
  - **Two-Tier Precedence**:
    - **Tier 1 (Authoritative)**: `sensitiveParameterKeys` mapping, target object `isSensitive = true`, and live DOM password input inspection (`(el) => el instanceof HTMLInputElement && el.type === 'password'`). Authoritative metadata strictly overrides heuristics.
    - **Tier 2 (Heuristic)**: Secret-like naming patterns (`password`, `token`, `secret`). Fallback safety net only; never overrides Tier 1.
  - **Action-Aware Filtering**: Content assertions (`VERIFY_INPUT_VALUE`, `VERIFY_ATTRIBUTE`, `VERIFY_TEXT` on secret parameters) redact values to `"\"[REDACTED]\""`. State/existence assertions (`VERIFY_ELEMENT_VISIBLE`, `VERIFY_ELEMENT_ENABLED`, `VERIFY_ELEMENT_COUNT`) preserve informative state descriptions (e.g. `"\"visible\""`).
  - Pre-redaction occurs *before* exception creation, database storage, logs, traces, worker progress telemetry, or report exports.
- **Documents Changed**:
  - `docs/roadmap/phase-7/PHASE-7-SECURITY-AND-REDACTION-CONTRACT.md` (§3.2, §3.3, §3.4)
  - `docs/roadmap/phase-7/PHASE-7-DATABASE-AND-SERIALIZATION-DESIGN.md` (§4.5)
  - `docs/roadmap/phase-7/PHASE-7-TEST-MATRIX.md` (Category G: `SEC-01..17`, Category L: `PKG-01..03`)
  - `docs/roadmap/phase-7/PHASE-7-IMPLEMENTATION-PLAN.md` (Task 2, Task 6)
- **Source Evidence Inspected**:
  - `execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java`: Inspected lines 201–210 (`TestStepPayloadDto`) confirming field placement.
  - `backend/src/main/java/com/openautomate/service/execution/ExecutionReportExporter.java`: Inspected report masking logic.
- **Required Stage B Tasks**: Wire `VariableInterpolator` target parameter mapping; extend `TestStepPayloadDto.sensitiveParameterKeys`; implement `AssertionSensitivityClassifier.java`.
- **Required Stage B Test Scenarios**: `SEC-01` through `SEC-17` and `PKG-01` through `PKG-03`.

---

### Issue D: Reconciled Worker Lease Generation & Asynchronous Trace Topology
- **Original Defect**: Contradictory sequence diagrams showing `claim_generation=1` at queue creation, and describing worker execution as a synchronous child span instead of an asynchronous Span Link.
- **Root Cause**: Observability sequence diagram was out of sync with the lifecycle table in section 2 and asynchronous tracing specification in section 3.
- **Final Canonical Decision**:
  - **Lease-Generation Lifecycle**:
    1. Execution is created and queued in PostgreSQL `execution_dispatch_queue`: `claim_generation = null`, `worker_id = null`, `executor_type = CONTROL_PLANE` (or pending dispatch).
    2. Remote Worker polls `/api/v1/grid/workers/assignments/poll` via PostgreSQL `SKIP LOCKED`.
    3. The lease claim establishes `worker_id = worker-03` and sets `claim_generation = 1`.
    4. `ExecutionAssignmentPackage` and all subsequent progress telemetry carry `claim_generation = 1`.
    5. Phase 11 worker fencing increments generation on cancellation/timeout; stale worker progress is rejected with HTTP 409 Conflict.
  - **Asynchronous Trace Topology**:
    1. HTTP worker poll request completes with HTTP 200 upon delivering the assignment package.
    2. `RemoteExecutionRunner` creates an operational root span `worker.execution` with an **asynchronous Span Link** to the Control Plane execution trace context.
    3. Individual step execution spans (`test.step.execute`) are **child spans** of `worker.execution`.
    4. DOM actions and assertion evaluations are child spans of `test.step.execute`.
    5. MDC binds `trace_id`, `execution_id`, `step_index`, `action_type`, `executor_type = WORKER`, `worker_id = worker-03`, `claim_generation = 1`.
    6. `client_ip` is completely excluded from universal correlation requirements.
- **Documents Changed**:
  - `docs/roadmap/OPENAUTOMATE-OBSERVABILITY-CORRELATION-CONTRACT.md` (§1 sequence diagram, §2 table, §3.1, §4 MDC schema)
  - `docs/roadmap/OPENAUTOMATE-OBSERVABILITY-INSTRUMENTATION-MATRIX.md` (§2 trace hierarchy)
  - `docs/roadmap/phase-7/PHASE-7-TEST-MATRIX.md` (Category H: `OBS-01..08`)
  - `docs/roadmap/phase-7/PHASE-7-IMPLEMENTATION-PLAN.md` (Task 8)
- **Source Evidence Inspected**:
  - `OPENAUTOMATE-OBSERVABILITY-INSTRUMENTATION-MATRIX.md`: Confirmed tree diagram already specified `worker.execution` linked via Span Link.
- **Required Stage B Tasks**: Wire MDC logging and Span Link context propagation in `RemoteExecutionRunner.java`.
- **Required Stage B Test Scenarios**: `OBS-06`, `OBS-07`, and `OBS-08`.

---

## 3. Canonical Architecture Contracts

### 3.1 Type-Aware Bounded Diagnostic Serializer
```java
package com.openautomate.service.execution.assertion;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

public final class BoundedDiagnosticSerializer {
    public static final int MAX_DIAGNOSTIC_LENGTH = 4000;
    private static final String TRUNCATION_MARKER = " [TRUNCATED]";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private BoundedDiagnosticSerializer() {}

    public static String serialize(Object value, boolean isSensitive) {
        if (isSensitive) return "\"[REDACTED]\"";
        if (value == null) return "null";
        if (value instanceof Number || value instanceof Boolean) return String.valueOf(value);
        if (value instanceof java.util.Collection<?> coll) return serializeCollectionBounded(coll);
        if (value instanceof java.util.Map<?, ?> map) return serializeMapBounded(map);
        if (value instanceof String rawStr) return serializeStringBounded(rawStr);

        try {
            JsonNode node = OBJECT_MAPPER.valueToTree(value);
            return node.isContainerNode() ? boundContainerNode(node) : boundScalarNode(node);
        } catch (Exception e) {
            return serializeStringBounded("<unsupported:" + value.getClass().getName() + ">");
        }
    }
    // Recursive element-boundary truncation guaranteeing <= 4000 valid JSON chars
}
```

### 3.2 Deeply Immutable Execution Context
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

    private static Map<String, Object> deepUnmodifiableCopy(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return Collections.emptyMap();
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : map.entrySet()) {
            if (entry.getKey() != null) {
                copy.put(entry.getKey(), deepCopyValue(entry.getValue()));
            }
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Object deepCopyValue(Object value) {
        if (value == null) return null;
        if (value instanceof Map<?, ?> m) {
            Map<String, Object> nested = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (e.getKey() != null) nested.put(String.valueOf(e.getKey()), deepCopyValue(e.getValue()));
            }
            return Collections.unmodifiableMap(nested);
        }
        if (value instanceof List<?> l) {
            List<Object> nested = new ArrayList<>(l.size());
            for (Object item : l) nested.add(deepCopyValue(item));
            return Collections.unmodifiableList(nested);
        }
        if (value instanceof Set<?> s) {
            Set<Object> nested = new LinkedHashSet<>(s.size());
            for (Object item : s) nested.add(deepCopyValue(item));
            return Collections.unmodifiableSet(nested);
        }
        if (value.getClass().isArray()) {
            int len = java.lang.reflect.Array.getLength(value);
            List<Object> nested = new ArrayList<>(len);
            for (int i = 0; i < len; i++) nested.add(deepCopyValue(java.lang.reflect.Array.get(value, i)));
            return Collections.unmodifiableList(nested);
        }
        if (value instanceof String || value instanceof Number || value instanceof Boolean 
                || value instanceof Character || value instanceof Enum<?>) {
            return value;
        }
        return value.toString();
    }
}
```

### 3.3 End-to-End Sensitivity Metadata Lifecycle Path
```
1. Data Provider Column Schema (PostgreSQL)
   col_3.isSensitive = true
   │
2. Variable Interpolation (VariableInterpolator)
   Resolves ${col_3} for parameter "expectedText" -> adds "expectedText" to sensitiveParameterKeys
   │
3. ResolvedStepContext (execution-core)
   Deeply immutable record: resolvedParameters, sensitiveParameterKeys = ["expectedText"]
   │
4. ExecutionAssignmentPackage (Control Plane Grid Dispatch)
   TestStepPayloadDto.sensitiveParameterKeys = ["expectedText"]
   │
5. HTTP Wire Transport (/api/v1/grid/workers/assignments/poll)
   Jackson serializes Set<String> sensitiveParameterKeys over wire
   │
6. Remote Worker Deserialization (RemoteExecutionRunner)
   Instantiates worker-local ResolvedStepContext with deserialized metadata
   │
7. Assertion Evaluation & Sensitivity Classification (AssertionSensitivityClassifier)
   Tier 1 Authoritative: stepContext.sensitiveParameterKeys().contains("expectedText") == true
   │
8. In-Memory Pre-Redaction (BoundedDiagnosticSerializer)
   Returns "\" [REDACTED] \"" before serialization
   │
9. Diagnostic Persistence & Observability
   PostgreSQL step_execution_results, MDC logs, Tempo spans, progress DTOs store pre-redacted string
```

### 3.4 Lease-Generation and Asynchronous Trace Topology
```
Control Plane Ingress
    │ [trace_id: 4bf92f..., execution_id: exec-8f2e...]
    ├── Span: "execution.lifecycle" (Root)
    └── DB: Save ExecutionEntity (status=QUEUED, claim_generation=null, worker_id=null)
             │
             ▼ (Async HTTP Poll via PostgreSQL SKIP LOCKED)
Worker Lease Claim
    ├── DB: Lease granted: sets worker_id=worker-03, claim_generation=1
    └── HTTP 200: Returns ExecutionAssignmentPackage (carries traceparent, generation=1)
             │
             ▼ (Worker Execution Loop)
Remote Grid Worker Process
    ├── Span: "worker.execution" (Operational Root) [ASYNCHRONOUS SPAN LINK to CP traceparent]
    ├── MDC Binds: trace_id, execution_id, executor_type=WORKER, worker_id=worker-03, claim_generation=1
    └── Child Span: "test.step.execute: 4 (VERIFY_TEXT)"
             ├── Child Span: "locator.resolve"
             └── Child Span: "assertion.evaluate: TEXT"
```

---

## 4. Architecture Preservation Assessment

| Architectural Domain | Existing Baseline Functionality | Preservation Assessment |
|---|---|---|
| **PostgreSQL Dispatch Queue** | Leases assignments to workers using `SKIP LOCKED` concurrency | **Preserved**. Queue creation leaves generation null; lease establishes generation 1. |
| **RabbitMQ Outbox Relay** | Transactional outbox pattern for lifecycle events with Span Links | **Preserved**. Table schema, relay worker, and event schemas unchanged. |
| **Redis Cache / State** | Ephemeral distributed cache; separate pub/sub progress bridge | **Preserved**. Pub/sub channels and keyspaces completely untouched. |
| **`execution-core` Domain Isolation** | Zero dependencies on Spring, PostgreSQL, Redis, RMQ, or OTel SDK | **Preserved**. Uses only managed `tools.jackson.core:jackson-databind`. |
| **Phase 5 Frame Resolution** | `buildScopedLocator` procedural frame scoping | **Preserved**. Assertions resolve scoped locators point-in-time without auto-waiting. |
| **Phase 6 Waits & Cancellation** | Monotonic deadline polling; cooperative pre-step cancellation | **Preserved**. Waits handle timing; assertions execute instantaneous zero-timeout checks. |
| **Phase 11 Worker Fencing** | Optimistic rejection of stale worker progress | **Preserved**. `claim_generation` fence incremented on cancellation/timeout. |

---

## 5. Verification Boundaries

To prevent any ambiguity regarding current platform status:

- **Verified Baseline**: **1,823 passing tests** across all 5 projects (`execution-core`, `worker`, `backend`, `extension`, `frontend`) establishing full stability of Phases 1–6 and Phase 11.
- **Phase 7 Stage A Status**: **100% Complete**. All architectural audits, canonical contracts, failure models, observability contracts, and test matrices are fully reconciled.
- **Phase 7 Stage B Status**: **Pending Authorization**. Zero Stage B code, tests, or SQL migrations have been executed.
- **Test Scenarios**: All test cases in Categories A through N (including `JSON-01..13`, `IMM-01..08`, `SEC-01..17`, and `OBS-01..08`) are **specifications** to be implemented and executed during Stage B.

---

## 6. Stage A Scope Confirmation

It is explicitly confirmed that:
- No application source code (Java or TypeScript) was implemented or modified.
- No unit or integration tests were added, modified, or disabled.
- No Flyway SQL migrations were created or executed.
- No runtime configuration or database records were altered.
- All actions were strictly confined to architectural specification documents.

---

## 7. Final Verdict

All four issues have been definitively resolved and reconciled across all affected specifications with zero legacy compromises.

# **FINAL VERDICT: READY FOR STAGE B**

*(Phase 7 Stage A is certified complete. Awaiting user authorization to begin Stage B implementation.)*
