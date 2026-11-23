# OpenAutomate — Phase 8 Canonical Data Provider Contract

**Milestone:** Phase 8 — Data Provider Full Integration Testing  
**Document Type:** Canonical Architectural & Data Contract Specification  
**Status:** CANONICAL SPECIFICATION (RECONCILED)  
**Scope:** Defines universal data structures, DTOs, domain models, YAML contracts, parameter mappings, validation rules, and action parameter reconciliation across all OpenAutomate components.

---

## 1. Domain Models & Schema Definitions

### 1.1 DataProviderConfig (Canonical Model)

```java
package com.openautomate.model.data;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DataProviderConfig {

    private String datasetId;
    private String mappingId;
    private Map<String, String> mappingOverrides = new LinkedHashMap<>();
    private IterationFailurePolicy iterationFailurePolicy = IterationFailurePolicy.CONTINUE_ON_FAILURE;
    private Integer maxIterations; // Bounded iteration ceiling (optional)

    public enum IterationFailurePolicy {
        CONTINUE_ON_FAILURE,
        STOP_ON_FAILURE
    }

    public DataProviderConfig() {}

    public DataProviderConfig(String datasetId) {
        this.datasetId = datasetId;
    }

    public DataProviderConfig(String datasetId, String mappingId) {
        this.datasetId = datasetId;
        this.mappingId = mappingId;
    }

    public DataProviderConfig(String datasetId, String mappingId, Map<String, String> mappingOverrides) {
        this.datasetId = datasetId;
        this.mappingId = mappingId;
        if (mappingOverrides != null) {
            this.mappingOverrides = new LinkedHashMap<>(mappingOverrides);
        }
    }

    // Getters and Setters
    public String getDatasetId() { return datasetId; }
    public void setDatasetId(String datasetId) { this.datasetId = datasetId; }

    public String getMappingId() { return mappingId; }
    public void setMappingId(String mappingId) { this.mappingId = mappingId; }

    public Map<String, String> getMappingOverrides() { return mappingOverrides; }
    public void setMappingOverrides(Map<String, String> mappingOverrides) {
        this.mappingOverrides = mappingOverrides != null ? new LinkedHashMap<>(mappingOverrides) : new LinkedHashMap<>();
    }

    public IterationFailurePolicy getIterationFailurePolicy() {
        return iterationFailurePolicy != null ? iterationFailurePolicy : IterationFailurePolicy.CONTINUE_ON_FAILURE;
    }
    public void setIterationFailurePolicy(IterationFailurePolicy iterationFailurePolicy) {
        this.iterationFailurePolicy = iterationFailurePolicy;
    }

    public Integer getMaxIterations() { return maxIterations; }
    public void setMaxIterations(Integer maxIterations) { this.maxIterations = maxIterations; }
}
```

### 1.2 Canonical Action Parameter Contract (Phase 7 Reconciled)

Data Provider token interpolation evaluates variables against **existing canonical Phase 7 action parameters**. It does not introduce competing parameter names.

| Action Type | Canonical Target Parameter Key | Value Type | Description |
| :--- | :--- | :--- | :--- |
| `VERIFY_TEXT` | **`expectedText`** | `String` | Target text to assert against element innerText/textContent |
| `VERIFY_INPUT_VALUE` | **`expectedValue`** | `String` | Target value to assert against `<input>` or `<textarea>` |
| `VERIFY_ATTRIBUTE` | **`attributeName`**, **`expectedValue`** | `String` | Target HTML attribute and its expected value |
| `VERIFY_ELEMENT_COUNT` | **`expectedCount`** | `Integer` | Expected matching element count |
| `VERIFY_PAGE_TITLE` | **`expectedTitle`** | `String` | Expected page title |
| `VERIFY_URL` | **`expectedUrl`** | `String` | Expected current page URL |
| `VERIFY_SELECTED_OPTION` | **`expectedValue`**, **`expectedLabel`** | `String` | Expected option value or visible label |
| `SET_TEXT` | **`text`** | `String` | Text to enter into editable target element |
| `OPEN_URL` | **`url`** | `String` | Target navigation URL |

### 1.3 Canonical Test Case YAML Specification

```yaml
schemaVersion: "1.0"
id: "tc-checkout-validation"
name: "Checkout Credit Card Validation"
description: "Parametric checkout verification across multiple card types and currencies"
tags:
  - "regression"
  - "billing"
dataProvider:
  datasetId: "ds-payment-cards"
  mappingId: "map-standard-billing"
  mappingOverrides:
    cvv: "secure_security_code"
  iterationFailurePolicy: "CONTINUE_ON_FAILURE"
  maxIterations: 50
steps:
  - id: "step-1"
    name: "Open Checkout Page"
    action: "OPEN_URL"
    parameters:
      url: "https://shop.example.internal/checkout"
  - id: "step-2"
    name: "Fill Cardholder Name"
    action: "SET_TEXT"
    objectId: "input-cardholder"
    parameters:
      text: "${cardholderName}"
  - id: "step-3"
    name: "Fill Card Number"
    action: "SET_TEXT"
    objectId: "input-card-number"
    parameters:
      text: "${cardNumber}"
  - id: "step-4"
    name: "Verify Currency Header"
    action: "VERIFY_TEXT"
    objectId: "header-currency-label"
    parameters:
      expectedText: "${currencySymbol}"
      comparisonMode: "EXACT"
      textSource: "INNER_TEXT"
```

---

## 2. Parameter Mapping & 4-Tier Resolution Hierarchy

### 2.1 Resolution Hierarchy Contract
When evaluating a step parameter token `${variableName}`:

$$\text{Resolved Column} = \text{Tier 1} \succ \text{Tier 2} \succ \text{Tier 3} \succ \text{Tier 4}$$

1. **Tier 1 — Explicit Test-Case / Link Overrides**:
   - Matches key in `DataProviderConfig.getMappingOverrides()`.
2. **Tier 2 — Named Mapping Profile**:
   - Matches rule in `DatasetVariableMappingEntity` identified by `DataProviderConfig.getMappingId()`.
3. **Tier 3 — Default Mapping Profile**:
   - Matches rule in `DatasetVariableMappingEntity` where `isDefault = true` for the dataset.
4. **Tier 4 — Exact Direct Header Match**:
   - Matches case-sensitive column header in `dataset.getColumns()`.

### 2.2 Strict Resolution Validation
- If any required variable extracted from test steps cannot be resolved through Tiers 1–4, execution is rejected before starting any browser session with `TestCaseValidationException` or `TestSuiteValidationException`.

---

## 3. Detailed Data Value & Boundary Semantics

### 3.1 Null vs Empty Dataset Values
OpenAutomate distinguishes between nulls, empty strings, and missing definitions:

| Value State | Dataset Source State | Interpolated Value | Action-Level Validation Behavior |
| :--- | :--- | :--- | :--- |
| **Null Value** | JSON/DB null, empty Excel cell | `null` | Evaluates as null. Fails if action strictly requires non-null (e.g. `OPEN_URL`). |
| **Empty String** | CSV `""`, whitespace trimmed cell | `""` | Evaluates as empty string `""`. Valid for `SET_TEXT` (clears input), invalid for `OPEN_URL`. |
| **Missing Column** | Header absent from dataset | Validation Error | Throws `TestCaseValidationException` at pre-execution validation. |
| **Missing Mapping** | Token absent from mapping profile | Tier 4 Fallback | Falls back to exact column match; if not found, throws validation error. |
| **Unresolved Token** | Token has no mapping or column match | Validation Error | Pre-execution validation fails; zero browser sessions initialized. |

### 3.2 maxIterations Validation
- `maxIterations == null`: Executes all available rows ($N = \text{rowCount}$).
- `maxIterations <= 0`: Throws `TestCaseValidationException("maxIterations must be a positive integer >= 1")`.
- `maxIterations > rowCount`: Clamped to `rowCount` ($N = \text{rowCount}$); logged at `INFO`.
- `maxIterations > 500`: Clamped to 500 platform hard limit (`MAX_DATASET_ROWS`).

### 3.3 Zero-Row Datasets
- **Deterministic Outcome**: Parent execution terminates **immediately** with status **`ERROR`** and diagnostic code **`DATASET_EMPTY`**.
- Zero browser sessions are launched; zero worker assignments are enqueued.

---

## 4. Stable Iteration & Attempt Identity

To prevent ambiguous state during retries or lease recovery, OpenAutomate enforces distinct identity layers:

| Identity Layer | Type | Scope | Example |
| :--- | :--- | :--- | :--- |
| **Parent Execution** | UUID | Entire test case execution run | `exec-9a8b7c6d-0001` |
| **Data Iteration Index** | Integer | 1-based index ($1 \dots N$) | `2` |
| **Logical Iteration ID** | String | Logical iteration instance | `exec-9a8b7c6d-0001-iter-2` |
| **Worker Assignment ID** | UUID | Single dispatch task lease attempt | `assign-4455-6677` |
| **Claim Generation** | Long | Fencing counter for lease renewals | `1` |
| **Step Result Identity** | Quadruple | Authoritative step outcome in DB | `(execId, claimGen, iterIdx, stepIdx)` |
