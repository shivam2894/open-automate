# OpenAutomate — Phase 10 Canonical Contract
## Advanced Browser Capabilities: Network Mocking, Telemetry, Video & Permissions

**Document Version:** 1.0.0  
**Status:** ACCEPTED & RATIFIED  
**Stage:** 10-A Architectural Contracts & Schema Definition  
**Target Runtimes:** OpenJDK 21 LTS / Playwright Java 1.48.0 (Chromium 130, Firefox 131, WebKit 18)

---

## 1. Executive Summary & Architectural Scope

Phase 10 introduces advanced browser-level and context-level capabilities into OpenAutomate without compromising the established declarative execution model or introducing backward-compatibility technical debt:
1. **Network Interception & Static Mocking:** Deterministic URL routing and static response fulfillment at the `BrowserContext` level.
2. **Context-Level Permission Management:** Granular granting and clearing of browser permissions across engines.
3. **Console Telemetry Collection:** Structured capture of browser console output and uncaught JavaScript exceptions into a bounded circular buffer with preferential error retention.
4. **Context Video Recording:** End-to-end WebM video capture for primary pages and sequential popups with artifact finalization and streaming upload.

---

## 2. Canonical Action Types & Schema Specification

The canonical `ActionType` enum in `com.openautomate.model.ActionType` has been extended with four context-level actions:

```java
public enum ActionType {
    // ... Existing Core (28), Wait (13), Assertion (17), Advanced Element (9) Actions ...

    // Phase 10: Advanced Browser Capabilities (4 Actions)
    MOCK_NETWORK_RESPONSE,
    CLEAR_NETWORK_MOCKS,
    GRANT_PERMISSIONS,
    CLEAR_PERMISSIONS;
}
```

### 2.1 Action Schemas

| ActionType | Parameter Key | Type | Default | Constraints & Canonical Rules |
| :--- | :--- | :--- | :--- | :--- |
| `MOCK_NETWORK_RESPONSE` | `urlPattern` | `String` | *(Required)* | Glob pattern (`**/api/**`) or Regex pattern (`regex:^https://...$`). ReDoS check enforced. Metadata IP destinations strictly prohibited. |
| | `httpMethod` | `String` | `"*"` | Case-insensitive normalized to uppercase enum: `GET`, `POST`, `PUT`, `DELETE`, `PATCH`, `HEAD`, `OPTIONS`, `*`. |
| | `statusCode` | `Integer` | `200` | HTTP status code integer in range `100` to `599`. |
| | `contentType` | `String` | `"application/json"` | Valid MIME type string (e.g., `application/json`, `text/html; charset=utf-8`). |
| | `responseBody` | `String` | `""` | Static body string. Supports runtime variable interpolation (`${var}`). |
| | `responseHeaders` | `Map<String, String>` | `{}` | Optional HTTP headers to inject into mock response. |
| `CLEAR_NETWORK_MOCKS` | `urlPattern` | `String` | `null` | Optional. If provided, unroutes OpenAutomate-managed mocks for that pattern. If omitted/null/empty, clears all OpenAutomate-managed mocks. |
| `GRANT_PERMISSIONS` | `permissions` | `List<String>` | *(Required)* | Non-empty list of canonical permission tokens (`geolocation`, `notifications`, `camera`, `microphone`, `clipboard-read`, `clipboard-write`, `midi`). |
| | `origin` | `String` | `null` | Optional origin URL. If provided, must be valid `http` or `https` URI. If omitted, applies context-wide. |
| `CLEAR_PERMISSIONS` | *(none)* | `-` | `-` | Clears all context permissions across the active browser context. |

### 2.2 Strict Target Object Prohibitions

Phase 10 actions are **BrowserContext-level configuration actions**, not DOM element actions:
- `step.objectId` is **strictly prohibited**. Non-null or non-empty `objectId` results in a validation error.
- `step.parameters.targetLocator` is **strictly prohibited**. Presence results in a validation error.
- `ActionType.requiresObject()` returns `false` for all four Phase 10 actions.
- `ActionType.isAdvancedBrowserCapability()` returns `true` for all four Phase 10 actions.

---

## 3. Canonical Parameter DTOs

Placed under `execution-core` in `com.openautomate.dto.browser`:

### 3.1 `MockNetworkResponseParamsDto`
```java
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MockNetworkResponseParamsDto {
    private String urlPattern;
    private String httpMethod = "*";
    private Integer statusCode = 200;
    private String contentType = "application/json";
    private String responseBody = "";
    private Map<String, String> responseHeaders = new LinkedHashMap<>();
    // Constructors, Getters, and Setters (NO timeoutMs, NO artificial delay)
}
```

### 3.2 `GrantPermissionsParamsDto`
```java
@JsonInclude(JsonInclude.Include.NON_NULL)
public class GrantPermissionsParamsDto {
    private List<String> permissions = new ArrayList<>();
    private String origin;
    // Constructors, Getters, and Setters
}
```

### 3.3 `ConsoleMessageDto`
```java
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConsoleMessageDto {
    private Instant timestamp;
    private String level;    // DEBUG, INFO, WARN, ERROR
    private String text;
    private String location; // nullable
    private Integer stepIndex; // nullable; canonical null for out-of-step events
    // Constructors, Getters, and Setters
}
```

---

## 4. Execution & Dispatch Configuration Contracts

Execution telemetry and recording flags are integrated directly into execution requests and remote worker assignment packages without redundant database columns:

### 4.1 `ExecutionRequest` (`backend`)
```java
private Boolean recordVideo = false;
private Boolean captureConsoleLogs = false;

public Boolean getRecordVideo() { return recordVideo != null ? recordVideo : false; }
public void setRecordVideo(Boolean recordVideo) { this.recordVideo = recordVideo; }

public Boolean getCaptureConsoleLogs() { return captureConsoleLogs != null ? captureConsoleLogs : false; }
public void setCaptureConsoleLogs(Boolean captureConsoleLogs) { this.captureConsoleLogs = captureConsoleLogs; }
```

### 4.2 `ExecutionAssignmentPackage.ExecutionConfigurationDto` (`execution-core`)
```java
private boolean recordVideo = false;
private boolean captureConsoleLogs = false;

public boolean isRecordVideo() { return recordVideo; }
public void setRecordVideo(boolean recordVideo) { this.recordVideo = recordVideo; }

public boolean isCaptureConsoleLogs() { return captureConsoleLogs; }
public void setCaptureConsoleLogs(boolean captureConsoleLogs) { this.captureConsoleLogs = captureConsoleLogs; }
```

### 4.3 `ExecutionService` Mapping
`ExecutionService.enqueueDistributedExecution` maps `execRequest.getRecordVideo()` and `execRequest.getCaptureConsoleLogs()` directly to `configDto`.

---

## 5. Security & Validation Contract

`TestCaseValidationService` enforces Layer-1 defense at test case authoring and ingestion time:
1. **Metadata IP Denial:** Any pattern containing cloud metadata IPs or hosts (`169.254.169.254`, `metadata.google.internal`, `100.100.100.200`, `169.254.`) is unconditionally rejected.
2. **ReDoS Complexity Checker:** Regex patterns prefixed with `regex:` are validated syntactically and evaluated for catastrophic backtracking (nested quantifiers like `(a+)+`, `([a-z]+)*`, etc.).
3. **HTTP Method Whitelist:** Validates against `GET`, `POST`, `PUT`, `DELETE`, `PATCH`, `HEAD`, `OPTIONS`, `*`.
4. **HTTP Status Code Range:** Integers strictly bounded to `100`–`599`.
5. **MIME Type Syntax:** Validates against standard MIME formats (`type/subtype`).
6. **Permission Token Whitelist:** Non-empty list restricted to canonical tokens (`geolocation`, `notifications`, `camera`, `microphone`, `clipboard-read`, `clipboard-write`, `midi`).
7. **Origin Protocol Check:** Optional origin URL must strictly use `http` or `https`.

---

## 6. Tri-Engine Permission Matrix

Engine compatibility is pinned to Playwright Java 1.48.0:

| Permission Token | Chromium 130 | Firefox 131 | WebKit 18 | Playwright Native Behavior |
| :--- | :--- | :--- | :--- | :--- |
| `geolocation` | **SUPPORTED** | **SUPPORTED** | **SUPPORTED** | Granted on `BrowserContext` |
| `notifications` | **SUPPORTED** | **SUPPORTED** | **UNSUPPORTED** | WebKit throws error |
| `camera` | **SUPPORTED** | **SUPPORTED** | **UNSUPPORTED** | WebKit throws error |
| `microphone` | **SUPPORTED** | **SUPPORTED** | **UNSUPPORTED** | WebKit throws error |
| `clipboard-read` | **SUPPORTED** | **UNSUPPORTED** | **UNSUPPORTED** | Non-Chromium throws error |
| `clipboard-write` | **SUPPORTED** | **SUPPORTED** | **UNSUPPORTED** | WebKit throws error |
| `midi` | **SUPPORTED** | **UNSUPPORTED** | **UNSUPPORTED** | Non-Chromium throws error |

Unsupported permission grants fail cleanly with `StepExecutionStatus.FAILED` and failureType `"UNSUPPORTED_BROWSER_CAPABILITY"`.

---

## 7. Zero Database & Extension Impact

1. **Zero Database Migrations (No Flyway V16):**
   - The PostgreSQL `execution_artifacts` table already contains `CHECK (artifact_type IN ('SCREENSHOT', 'VIDEO', 'TRACE', 'LOG', 'DOWNLOAD', 'CONSOLE_LOG'))` from migration `V12`.
   - Video and console log artifacts are persisted directly in `execution_artifacts`. No new table columns or migrations are needed.
2. **Zero Chrome Extension Changes:**
   - The Chrome Extension (`extension/`) is an element spy HUD and DOM interaction recorder. Context-level mocking and permissions are authored declaratively in the WebApp Test Case Editor or API. `extension/` is untouched.
