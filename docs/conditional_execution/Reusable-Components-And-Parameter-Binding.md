# Reusable Components and Parameter Binding (Phase 7)

OpenAutomate Phase 7 introduces **Parameterized Reusable Components** (`FlowComponent`) and the **`CALL_COMPONENT`** `TestNode` so teams can extract repeated multi-step UI flows (such as login, checkout, or form setup) into version-controlled, strongly typed building blocks.

---

## 1. Component Definition & Storage

Reusable components are stored in the project workspace as YAML files alongside test cases and objects:

- **Path**: `<project>/components/<componentId>.yaml`
- **Model**: `com.openautomate.model.flow.FlowComponent`
  - `id`: unique component identifier
  - `name`: unique human-readable name within the project
  - `description`: optional summary
  - `inputParameters`: list of `ComponentParameterDefinition` (`name`, `type`, `required`, `defaultValue`, `description`)
  - `outputParameters`: list of `ComponentParameterDefinition` (`name`, `type`, `required`, `defaultValue`, `description`)
  - `nodes`: canonical `List<TestNode>` AST (supports `ACTION`, `CONDITIONAL`, `VARIABLE`, `WAIT`, `RETRY`, `TRY_CATCH`, `LOOP`, `LOOP_CONTROL`, and nested `CALL_COMPONENT`)
- **Git Integration**: All component creates, updates, and deletes are committed to the project Git repository via `ProjectChangeService`.

### Parameter Types (`ComponentParameterType`)

| Type | Validation / Coercion Rules |
|---|---|
| `STRING` | Any string value |
| `NUMBER` | Numeric string or number (`Double.parseDouble`) |
| `BOOLEAN` | `true` / `false` (case-insensitive) or boolean |
| `JSON` | Valid JSON object/array/value |
| `SECRET` | String value; automatically marked sensitive (`ExecutionVariableStore.markSensitive`) so runtime logs/telemetry mask the value |

*(Dynamic `${...}` interpolation expressions in `inputBindings` are validated at runtime after interpolation.)*

---

## 2. Invoking a Component (`CALL_COMPONENT`)

A test case (or another component) invokes a component using a `CallComponentNode`:

- `nodeType`: `"CALL_COMPONENT"`
- `componentId`: target `FlowComponent.id`
- `inputBindings`: `Map<String, Object>` mapping component input parameter names to literal values or `${variable}` expressions
- `outputBindings`: `Map<String, String>` mapping component output parameter names to caller variable names

### Parameter Scoping & Isolation Semantics

1. **Isolated `LOCAL` Scope**: `CallComponentNodeExecutor` pushes a fresh `LOCAL` variable scope before executing the component's `nodes`.
2. **Input Resolution**: Caller expressions in `inputBindings` are interpolated against the caller's variable store (`flattenForInterpolation()`), type-checked, and bound into the component's `LOCAL` scope (falling back to `defaultValue` for omitted optional inputs).
3. **Output Propagation**: Only when the component completes with `NORMAL` status are `outputBindings` read from the component's `LOCAL` scope and written into the caller's `FLOW` scope.
4. **Exception / Control Propagation**: `ABORT_FAILED`, `CANCELLED`, `BREAK_LOOP`, and `CONTINUE_LOOP` signals propagate out of the component without committing `outputBindings`.
5. **Telemetry Parentage**: Every child node executed inside `CALL_COMPONENT` records `parentInvocationId` pointing to the `CALL_COMPONENT` invocation ID, enabling drill-down in `ExecutionTreeViewer` and PostgreSQL `execution_node_invocations`.

---

## 3. Safety & Integrity Guards

- **Missing Component**: Referencing a non-existent `componentId` fails validation (`TestCaseValidationService` / `FlowComponentService`).
- **Required & Unknown Parameters**: Missing required `inputParameters` or unknown keys in `inputBindings`/`outputBindings` fail validation and runtime execution.
- **Cycle Detection**: `FlowComponentService` rejects component saves that introduce direct (`A -> A`) or transitive (`A -> B -> A`) component cycles (`400 Bad Request`).
- **Runtime Depth Limit**: `CallComponentNodeExecutor` enforces `MAX_COMPONENT_DEPTH = 10` via `FlowExecutionContext.activeComponentStack`.
- **Object Repository Deletion Guard**: `ObjectRepositoryService.deleteObject` prevents deleting any `TestObject` referenced inside a component's `nodes`.
- **Component Deletion Guard**: `FlowComponentService.deleteComponent` prevents deleting a component referenced by any `TestCase` or another `FlowComponent`.

---

## 4. Local & Distributed Grid Parity

- **Local Execution**: `ExecutionService` wires `FlowComponentService` as the `ComponentResolver` on `FlowExecutionContext`.
- **Grid Execution**: `ExecutionService.buildAssignmentPackage` calls `FlowComponentService.collectTransitiveComponents` to bundle all transitively referenced `FlowComponentPayloadDto` entries into `ExecutionAssignmentPackage.components`, plus all `TestObject`s referenced by those components into `ExecutionAssignmentPackage.testObjects`.
- **Worker Autonomy**: `RemoteExecutionRunner` resolves `CALL_COMPONENT` exclusively from `pkg.getComponents()` in memory with zero backend callbacks during execution.

---

## 5. REST API & Frontend Authoring

- **REST Endpoints (`/api/v1/projects/{projectId}/components`)**:
  - `GET /` — list components (`TEST_CASE_READ`)
  - `GET /{componentId}` — get component (`TEST_CASE_READ`)
  - `POST /` — create component (`TEST_CASE_WRITE`)
  - `PUT /{componentId}` — update component (`TEST_CASE_WRITE`)
  - `DELETE /{componentId}` — delete component (`TEST_CASE_WRITE`)
- **Frontend UI**:
  - **Components Tab** (`ProjectWorkspacePage` -> `ComponentLibrarySection`): create, edit, and delete reusable components and their input/output schemas.
  - **Test Case Editor** (`TestNodeTreeEditor` -> `CallComponentNodeCard`): add `CALL_COMPONENT` steps at root or inside any nested block, select a component, and bind inputs/outputs.
  - **Execution Tree Viewer** (`ExecutionTreeViewer`): expands `CALL_COMPONENT` nodes to display nested child step invocations.
