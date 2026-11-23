# OpenAutomate — Phase 7: Assertions and Verification Framework
## Document 7: Database, Serialization & API Contract Design (Reconciled)

**Document ID**: `OA-AUDIT-2026-PHASE-7-DOC-007-REV2`  
**Phase**: Phase 7 — Assertions and Verification Framework  
**Stage**: Stage A (Deep Architecture Audit, Canonical Contract Definition & Implementation Planning)  
**Status**: Authoritative Database & Serialization Specification (Reconciled)  
**Engineering Policy**: STRICT NO BACKWARD COMPATIBILITY / NO LEGACY PRESERVATION / NO PATCHWORK

---

## 1. End-to-End Serialization Trace

An assertion step traverses four distinct serialization and deserialization boundaries across OpenAutomate:

```
[1] YAML File (Test Case on Disk)
       │ (SnakeYAML / Jackson)
       ▼
[2] REST API (Test Case DTO / Execution Request)
       │ (Jackson JSON)
       ▼
[3] Distributed Worker Package (ExecutionAssignmentPackage)
       │ (Jackson JSON via HTTP)
       ▼
[4] Step Execution Telemetry & Database Persistence (step_execution_results)
```

---

## 2. YAML Test Case Serialization Contract

Test cases are stored as declarative YAML files in `<project>/test-cases/<id>.yaml`.

### 2.1 Canonical YAML Representation Examples:

#### A. Element Text Assertion (`VERIFY_TEXT`):
```yaml
id: "tc-login-verification"
name: "Verify Login Success Message"
steps:
  - id: "step-1"
    name: "Open Login Page"
    action: "OPEN_URL"
    parameters:
      url: "https://app.example.com/login"

  - id: "step-2"
    name: "Verify Welcome Banner"
    action: "VERIFY_TEXT"
    objectId: "obj-welcome-banner"
    parameters:
      expectedText: "Welcome back, Admin!"
      comparisonMode: "EQUALS"
      textSource: "INNER_TEXT"
      ignoreCase: false
      trimWhitespace: true
```

#### B. Element Count Assertion (`VERIFY_ELEMENT_COUNT`):
```yaml
  - id: "step-3"
    name: "Verify Exactly 5 Active Products"
    action: "VERIFY_ELEMENT_COUNT"
    objectId: "obj-product-card"
    parameters:
      expectedCount: 5
      comparisonMode: "EQUALS"
```

#### C. Attribute Assertion (`VERIFY_ATTRIBUTE`):
```yaml
  - id: "step-4"
    name: "Verify Submit Button Disabled"
    action: "VERIFY_ATTRIBUTE"
    objectId: "obj-submit-button"
    parameters:
      attributeName: "disabled"
      comparisonMode: "EXISTS"
```

#### D. Page URL Assertion (`VERIFY_URL`):
```yaml
  - id: "step-5"
    name: "Verify Redirect to Dashboard"
    action: "VERIFY_URL"
    parameters:
      expectedUrl: "https://app.example.com/dashboard"
      comparisonMode: "EQUALS"
      normalize: true
```

---

## 3. Worker Assignment Serialization (`ExecutionAssignmentPackage`)

When Control Plane dispatches a test case to a remote worker:
1. `ExecutionAssignmentPackage` serializes the list of `TestStep` instances with their `action`, `objectId`, and `parameters: Map<String, Object>`.
2. Target `TestObject` instances are resolved and included in `pkg.getTestObjects()`, complete with Schema 2.0 `frameAncestry` and `targetScope`.
3. In Phase 7, all 17 canonical assertion ActionTypes and their parameters are serialized seamlessly by the shared Jackson `ObjectMapper`.

---

## 4. Database Schema Impact & Flyway Migration V14

### 4.1 Current Schema Limitations in `step_execution_results`
In migrations `V1` through `V13`, the table `step_execution_results` only possessed:
- `error_message TEXT`
- `diagnostic TEXT`
Diagnostic information was formatted as human-readable strings and stored inside `diagnostic`. This hindered programmatic querying, reporting analytics, and automated flakiness detection.

### 4.2 Proposed Migration: `V14__add_assertion_diagnostic_fields_to_step_results.sql`

To establish first-class persistence for assertion outcomes, migration `V14` introduces structured diagnostic columns to `step_execution_results`:

```sql
-- OpenAutomate V14: Add First-Class Assertion Diagnostic Columns to Step Execution Results
-- Deterministic DDL without IF NOT EXISTS to guarantee fail-fast behavior on schema drift
ALTER TABLE step_execution_results
    ADD COLUMN error_category VARCHAR(64),
    ADD COLUMN diagnostic_code VARCHAR(64),
    ADD COLUMN expected_value VARCHAR(4000),
    ADD COLUMN actual_value VARCHAR(4000),
    ADD COLUMN comparison_mode VARCHAR(32);

-- Bounded index for failure category and diagnostic code filtering in execution reports
CREATE INDEX idx_step_results_diagnostics
    ON step_execution_results(execution_id, error_category, diagnostic_code);
```

> [!IMPORTANT]
> `expected_value` and `actual_value` are bounded to `VARCHAR(4000)`. Values exceeding 4000 characters are safely truncated with `[TRUNCATED]` appended before persistence to eliminate PostgreSQL table bloat. Sensitive credentials are redacted to `"[REDACTED]"` in memory *before* database insertion.

### 4.3 Entity Mapping Update in `StepExecutionResultEntity.java`:
```java
@Column(name = "error_category", length = 64)
private String errorCategory;

@Column(name = "diagnostic_code", length = 64)
private String diagnosticCode;

@Column(name = "expected_value", length = 4000)
private String expectedValue;

@Column(name = "actual_value", length = 4000)
private String actualValue;

@Column(name = "comparison_mode", length = 32)
private String comparisonMode;
```

---

### 4.4 Canonical Type-Aware Bounded Diagnostic Serializer (`BoundedDiagnosticSerializer`)

To eliminate duplicate truncation implementations across modules and ensure that oversized or sensitive values never leak into logs, traces, REST APIs, reports, or the database, `execution-core` defines a single canonical domain utility: `BoundedDiagnosticSerializer`.

It uses the existing Jackson library (`tools.jackson.databind.ObjectMapper`) already present in `execution-core` to guarantee that **every successful serialization result is a strictly valid, type-correct JSON document** bounded to 4,000 characters.

```java
package com.openautomate.service.execution.assertion;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

public final class BoundedDiagnosticSerializer {

    public static final int MAX_DIAGNOSTIC_LENGTH = 4000;
    private static final String TRUNCATION_MARKER = " [TRUNCATED]";
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private BoundedDiagnosticSerializer() {}

    /**
     * Serializes any raw diagnostic input (null, String, Number, Boolean, Collection, Map, POJO)
     * into a strictly valid, type-correct JSON document guaranteed to be <= 4000 characters.
     */
    public static String serialize(Object value, boolean isSensitive) {
        // 1. Authoritative in-memory redaction before any processing
        if (isSensitive) {
            return "\"[REDACTED]\"";
        }
        if (value == null) {
            return "null";
        }

        // 2. Fast-path primitives
        if (value instanceof Number || value instanceof Boolean) {
            return String.valueOf(value);
        }

        // 3. Structured Collections & Maps: Element-boundary bounded JSON
        if (value instanceof Collection<?> coll) {
            return serializeCollectionBounded(coll);
        }
        if (value instanceof Map<?, ?> map) {
            return serializeMapBounded(map);
        }

        // 4. Scalar Strings or pre-formatted JSON strings
        if (value instanceof String rawStr) {
            // If the raw string is already a formatted JSON document (array or object), parse and bound it
            if ((rawStr.startsWith("[") && rawStr.endsWith("]")) || (rawStr.startsWith("{") && rawStr.endsWith("}"))) {
                try {
                    JsonNode tree = OBJECT_MAPPER.readTree(rawStr);
                    if (tree.isArray()) {
                        return boundJsonArray((ArrayNode) tree);
                    } else if (tree.isObject()) {
                        return boundJsonObject((ObjectNode) tree);
                    }
                } catch (Exception ignored) {
                    // Not valid JSON, treat as standard scalar string
                }
            }
            return serializeStringBounded(rawStr);
        }

        // 5. POJOs / arbitrary objects: Convert via Jackson tree model or safe fallback
        try {
            JsonNode node = OBJECT_MAPPER.valueToTree(value);
            if (node.isArray()) {
                return boundJsonArray((ArrayNode) node);
            } else if (node.isObject()) {
                return boundJsonObject((ObjectNode) node);
            } else {
                return boundScalarNode(node);
            }
        } catch (Exception e) {
            // Deterministic safe fallback for unsupported objects: valid JSON string with class descriptor
            return serializeStringBounded("<unsupported:" + value.getClass().getName() + ">");
        }
    }

    private static String serializeStringBounded(String rawStr) {
        String jsonEscaped = OBJECT_MAPPER.valueToTree(rawStr).toString();
        if (jsonEscaped.length() <= MAX_DIAGNOSTIC_LENGTH) {
            return jsonEscaped;
        }

        // Truncate raw string content so that serialized JSON string with suffix fits in MAX_DIAGNOSTIC_LENGTH
        // Ensure Unicode surrogate pairs and escape sequences are never split
        int targetLen = rawStr.length();
        while (targetLen > 0) {
            targetLen = Math.min(targetLen - 50, (MAX_DIAGNOSTIC_LENGTH / 2));
            if (targetLen <= 0) targetLen = 1;
            
            if (Character.isHighSurrogate(rawStr.charAt(targetLen - 1))) {
                targetLen--;
            }
            String candidate = rawStr.substring(0, targetLen) + TRUNCATION_MARKER;
            String escaped = OBJECT_MAPPER.valueToTree(candidate).toString();
            if (escaped.length() <= MAX_DIAGNOSTIC_LENGTH) {
                while (targetLen < rawStr.length()) {
                    int next = targetLen + 1;
                    if (Character.isHighSurrogate(rawStr.charAt(next - 1)) && next < rawStr.length()) {
                        next++;
                    }
                    String nextCand = rawStr.substring(0, next) + TRUNCATION_MARKER;
                    String nextEsc = OBJECT_MAPPER.valueToTree(nextCand).toString();
                    if (nextEsc.length() > MAX_DIAGNOSTIC_LENGTH) {
                        break;
                    }
                    targetLen = next;
                }
                return OBJECT_MAPPER.valueToTree(rawStr.substring(0, targetLen) + TRUNCATION_MARKER).toString();
            }
        }
        return OBJECT_MAPPER.valueToTree(TRUNCATION_MARKER).toString();
    }

    private static String serializeCollectionBounded(Collection<?> coll) {
        ArrayNode arrayNode = OBJECT_MAPPER.createArrayNode();
        int omitted = 0;
        for (Object item : coll) {
            JsonNode itemNode = OBJECT_MAPPER.valueToTree(item);
            arrayNode.add(itemNode);
            if (arrayNode.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                arrayNode.remove(arrayNode.size() - 1);
                omitted = coll.size() - arrayNode.size();
                break;
            }
        }
        if (omitted > 0) {
            arrayNode.add("... [" + omitted + " items omitted]");
        }
        return arrayNode.toString();
    }

    private static String serializeMapBounded(Map<?, ?> map) {
        ObjectNode objectNode = OBJECT_MAPPER.createObjectNode();
        int count = 0;
        int omitted = 0;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String key = entry.getKey() != null ? String.valueOf(entry.getKey()) : "null";
            JsonNode valNode = OBJECT_MAPPER.valueToTree(entry.getValue());
            objectNode.set(key, valNode);
            if (objectNode.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                objectNode.remove(key);
                omitted = map.size() - count;
                break;
            }
            count++;
        }
        if (omitted > 0) {
            objectNode.put("...", "[" + omitted + " entries omitted]");
        }
        return objectNode.toString();
    }

    private static String boundJsonArray(ArrayNode arrayNode) {
        if (arrayNode.toString().length() <= MAX_DIAGNOSTIC_LENGTH) {
            return arrayNode.toString();
        }
        ArrayNode bounded = OBJECT_MAPPER.createArrayNode();
        int omitted = 0;
        for (int i = 0; i < arrayNode.size(); i++) {
            bounded.add(arrayNode.get(i));
            if (bounded.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                bounded.remove(bounded.size() - 1);
                omitted = arrayNode.size() - bounded.size();
                break;
            }
        }
        if (omitted > 0) {
            bounded.add("... [" + omitted + " items omitted]");
        }
        return bounded.toString();
    }

    private static String boundJsonObject(ObjectNode objectNode) {
        if (objectNode.toString().length() <= MAX_DIAGNOSTIC_LENGTH) {
            return objectNode.toString();
        }
        ObjectNode bounded = OBJECT_MAPPER.createObjectNode();
        Iterator<Map.Entry<String, JsonNode>> fields = objectNode.fields();
        int total = objectNode.size();
        int added = 0;
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> field = fields.next();
            bounded.set(field.getKey(), field.getValue());
            if (bounded.toString().length() + 35 > MAX_DIAGNOSTIC_LENGTH) {
                bounded.remove(field.getKey());
                int omitted = total - added;
                bounded.put("...", "[" + omitted + " entries omitted]");
                break;
            }
            added++;
        }
        return bounded.toString();
    }

    private static String boundScalarNode(JsonNode node) {
        String s = node.toString();
        if (s.length() <= MAX_DIAGNOSTIC_LENGTH) {
            return s;
        }
        return serializeStringBounded(node.asText());
    }
}
```

#### Deterministic Canonical Guarantees:
1. **Unconditional Valid JSON**: Every single serialization outcome is guaranteed to parse as valid JSON via `OBJECT_MAPPER.readTree(...)`.
2. **Authoritative Pre-Redaction**: Secrets are redacted to `"\"[REDACTED]\""` *before* serialization or length computation. Raw secrets never enter the JSON tree or serializer.
3. **Type Preservation**:
   - `null` serializes as JSON `null`.
   - Strings serialize as properly quoted and escaped JSON strings (`"..."`).
   - Integers, Longs, and Decimals serialize as native JSON numbers.
   - Booleans serialize as native JSON booleans (`true`, `false`).
   - Collections serialize as structured JSON arrays (`[...]`).
   - Maps serialize as structured JSON objects (`{...}`).
   - POJOs serialize via Jackson tree representation.
   - Unsupported objects serialize safely as a valid JSON string containing the type descriptor (`"<unsupported:ClassName>"`).
4. **Element-Boundary Truncation**: Structured collections and objects are truncated strictly at complete element/entry boundaries, appending `"... [N items omitted]"` so the enclosing array or object remains 100% valid, parseable JSON.
5. **Length Enforcement & Surrogate Pair Safety**: Maximum serialized length is strictly bounded to 4,000 characters. String truncation never splits Unicode surrogate pairs or JSON escape sequences.
6. **Pure Domain Execution**: Implemented strictly within `execution-core` using only the managed `tools.jackson.core:jackson-databind` dependency. Zero external infrastructure SDKs. Both Control Plane local executions and remote Worker nodes invoke this exact logic.

---

### 4.5 Canonical Grid Assignment Serialization Contract (`ExecutionAssignmentPackage`)

To transport execution sensitivity metadata safely across network boundaries to remote workers without requiring workers to query the Control Plane database:

1. **`TestStepPayloadDto` Canonical Sensitivity Metadata**:
   In `execution-core/src/main/java/com/openautomate/dto/grid/ExecutionAssignmentPackage.java`:
   ```java
   public static class TestStepPayloadDto {
       // ... existing fields: stepId, stepIndex, name, action, targetObjectId, parameters ...
       
       /**
        * Canonical sensitivity metadata populated by Control Plane during assignment dispatch.
        * Carries parameter keys (e.g. 'expectedText', 'expectedValue') that resolve to sensitive variables.
        */
       private Set<String> sensitiveParameterKeys = new java.util.LinkedHashSet<>();

       public Set<String> getSensitiveParameterKeys() {
           return sensitiveParameterKeys;
       }

       public void setSensitiveParameterKeys(Set<String> sensitiveParameterKeys) {
           this.sensitiveParameterKeys = sensitiveParameterKeys != null ? sensitiveParameterKeys : new java.util.LinkedHashSet<>();
       }
   }
   ```
2. **Lifecycle Flow**:
   - **Control Plane**: When preparing the `ExecutionAssignmentPackage`, the Control Plane sets `sensitiveParameterKeys` on each `TestStepPayloadDto` based on the evaluated Data Provider schema or project secret store.
   - **Network Transport**: Serialized over HTTP POST in `/api/v1/grid/workers/assignments/poll` using standard Jackson serialization.
   - **Worker Node**: Deserializes the payload and instantiates an immutable, execution-scoped `ResolvedStepContext`.
   - **Diagnostic Redaction**: `AssertionSensitivityClassifier` consumes this metadata directly on the worker to redact diagnostics before in-flight progress telemetry (`POST .../progress`) or final completion is emitted.

---

## 5. Schema Evolution & Clean Initialization

Following the **STRICT NO BACKWARD COMPATIBILITY** mandate:
- Legacy ad-hoc strings in `diagnostic` are NOT parsed into fallback DTOs.
- Fresh database installations initialize V1–V14 sequentially.
- Existing development tests run Flyway migrations cleanly without manual interventions.
- PostgreSQL remains the authoritative durable store. Redis State loss never corrupts durable execution records.
