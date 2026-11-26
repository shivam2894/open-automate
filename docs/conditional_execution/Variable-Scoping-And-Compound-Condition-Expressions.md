# Variable Scoping & Compound Condition Expressions

**Platform:** OpenAutomate (Phase 4 Conditional Execution)  
**Scope:** Structured Execution Variable Scope, Runtime Capture Actions, Compound `AND` / `OR` / `NOT` Condition Groups, Regex & Numeric Safeguards, and Data-Driven Row Isolation.

---

## 1. Execution Variable Scope & Precedence

Every test execution (and each Data Provider dataset row) initializes an isolated `ExecutionVariableStack` with four layers ordered from lowest to highest precedence:

1. **Project / Environment Layer** (`environmentScope`, immutable): Inherited environment defaults.
2. **Data Provider Row Layer** (`immutableRowScope`, immutable): Column values belonging to the current dataset row. Runtime variable operations never mutate this layer.
3. **Runtime Iteration / Flow Layer** (`runtimeIterationScope` & `flowScope`, mutable): Variables set or captured during the current test execution (`VariableScope.FLOW` or `VariableScope.ITERATION`).
4. **Nested Block / Local Layer** (`localScopes`, mutable LIFO): Variables scoped to a conditional branch (`VariableScope.LOCAL`), automatically pushed when entering a selected branch and popped when exiting (including on failure, error, or cancellation).

### Lookup & Interpolation Syntax
- `${varName}` or `varName` in `VARIABLE_COMPARE`: Resolves `LOCAL -> FLOW -> ITERATION -> immutableRow -> environment`.
- `${data.varName}` or `data.varName` in `VARIABLE_COMPARE`: Always reads directly from the **immutable Data Provider row**, even if a runtime variable of the same name shadows `varName`.
- Runtime values are interpolated dynamically at node execution time (never frozen upfront by the Control Plane).

---

## 2. Runtime Variable & Capture Actions (`VariableNode`)

| Operation | Legacy Alias | Required Inputs | Behavior |
| --- | --- | --- | --- |
| `SET_VARIABLE` | `SET` | `variableName`, `value` | Interpolates `value` dynamically and stores in `scope` (`FLOW`, `LOCAL`, or `ITERATION`). |
| `CAPTURE_TEXT` | `EXTRACT_TEXT` | `variableName`, `objectId` | Captures `innerText()` (falling back to `textContent()`) of a unique matched element. |
| `CAPTURE_ATTRIBUTE` | `EXTRACT_ATTRIBUTE` | `variableName`, `objectId`, `attributeName` | Captures the specified HTML attribute value (`""` if absent on element). |
| `CAPTURE_VALUE` | `EXTRACT_VALUE` | `variableName`, `objectId` | Captures `inputValue()` of a unique matched form control. |
| `COUNT_ELEMENTS` | `EXTRACT_COUNT` | `variableName`, `objectId` | Stores the count of matching elements (`"0"` when absent). |
| `INCREMENT` / `DECREMENT` | — | `variableName`, optional `value` (delta, default `1`) | Adds/subtracts a numeric delta using `BigDecimal`. |
| `CLEAR` | — | `variableName` | Removes the variable from the specified mutable runtime `scope`. |

### Sensitive Variable Masking
- Any variable whose name matches `VariableInterpolator.isSensitiveKey(...)` (`password`, `passwd`, `pwd`, `secret`, `token`) or has `sensitive: true` on its `VariableNode` is tracked as sensitive.
- Sensitive values are replaced with `[PROTECTED]` in `StepExecutionResult.diagnostic`, `conditionSummary`, worker telemetry, and persisted PostgreSQL rows before leaving the execution engine.

---

## 3. Compound Condition Groups (`AND` / `OR` / `NOT`)

`ConditionGroup` supports recursive nesting (`clauses` + `nestedGroups`) with strict short-circuiting and Phase 2 tri-state semantics (`TRUE`, `FALSE`, `EVALUATION_ERROR`):

- **`ALL` (`LogicalOperator.AND`):** Evaluates clauses then nested groups left-to-right; stops immediately at the first `FALSE` (`[short-circuit]`).
- **`ANY` (`LogicalOperator.OR`):** Evaluates clauses then nested groups left-to-right; stops immediately at the first `TRUE` (`[short-circuit]`).
- **`NOT` (`negated: true`):** Flips `TRUE <-> FALSE` on a clause or completed group.
- **Tri-State Error Propagation:** `EVALUATION_ERROR` is never converted to `FALSE`, never swallowed by `NOT`, and never enters an `ELSE` branch.

---

## 4. Variable, Numeric & Regex Predicates & Safeguards

- **`VARIABLE_COMPARE`:** Supports `EQUALS`, `NOT_EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `MATCHES_REGEX`, `GREATER_THAN`, `GREATER_THAN_OR_EQUAL`, `LESS_THAN`, `LESS_THAN_OR_EQUAL`, `IS_EMPTY`, `IS_NOT_EMPTY`.
- **`COUNT_COMPARE`:** Compares matched DOM element count against a numeric `expectedValue`.
- **`URL_MATCHES_REGEX` / `TEXT_MATCHES_REGEX`:** Regex matching against page URL or element text.
- **`TITLE_CONTAINS`:** Substring check against `page.title()`.
- **Regex & Numeric Safeguards:**
  - Maximum regex length: `512` characters.
  - Nested-quantifier ReDoS patterns (e.g., `(a+)+`) and invalid regex syntax are rejected at both validation time and runtime with `INVALID_REGEX_PATTERN` (`EVALUATION_ERROR`).
  - Numeric comparisons use `BigDecimal`; non-numeric or undefined operands return `INVALID_NUMERIC_COMPARISON` (`EVALUATION_ERROR`).
  - Arbitrary JavaScript `eval()` is not supported.

---

## 5. Data-Driven Row Isolation

- `DataProviderExecutionOrchestrator` discovers dataset dependencies recursively across `ActionNode`, `VariableNode`, `ConditionalNode`, and nested `ConditionGroup`s via `VariableInterpolator.extractRequiredDatasetVariableNamesFromNodes(...)`, automatically excluding runtime-assigned variables unless explicitly referenced as `${data.<name>}`.
- Each dataset row executes with its own `ExecutionVariableStack` (locally and across parallel Grid Workers), ensuring zero cross-row runtime variable contamination.
