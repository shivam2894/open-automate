# OpenAutomate — Phase D Capability Matrix (Recalculated from Live Source)

## 1. Recalculated Source-of-Truth Counts
| Capability Area | Recalculated Count | Source of Truth | Normal-User Access |
| :--- | :---: | :--- | :---: |
| **`ActionType`** | **71** actions across **8** UI categories (`Navigation`: 1, `Interaction`: 9, `Form Controls`: 10, `Advanced Elements`: 9, `Browser Lifecycle`: 8, `Synchronization & Waits`: 13, `Assertion`: 17, `Advanced Browser Capabilities`: 4) | `frontend/src/types/index.ts:155-226`, `TestCaseEditor.tsx:101-186` | Yes |
| **`NodeType`** | **9** (`ACTION`, `CONDITIONAL`, `VARIABLE`, `WAIT`, `RETRY`, `TRY_CATCH`, `LOOP`, `LOOP_CONTROL`, `CALL_COMPONENT`) | `frontend/src/types/index.ts:228-237`, `TestNodeTreeEditor.tsx` | Yes |
| **`ConditionType` (UI Predicates)** | **18** active UI predicates (`PHASE2_CONDITION_PREDICATES`) out of **22** union members (4 legacy union aliases `ELEMENT_HIDDEN`, `TEXT_EQUALS`, `TEXT_CONTAINS`, `ATTRIBUTE_EQUALS` not in UI dropdown) | `frontend/src/utils/testNodeTree.ts:32-51`, `ConditionClauseBuilder.tsx:322` | Yes |
| **`ComparisonOperator`** | **11** (`EQUALS`, `NOT_EQUALS`, `CONTAINS`, `NOT_CONTAINS`, `MATCHES_REGEX`, `GREATER_THAN`, `GREATER_THAN_OR_EQUAL`, `LESS_THAN`, `LESS_THAN_OR_EQUAL`, `IS_EMPTY`, `IS_NOT_EMPTY`) | `frontend/src/types/index.ts:265-276`, `testNodeTree.ts:67-85` | Yes |
| **Condition Groups** | `ALL (AND)`, `ANY (OR)`, `NOT` (group & clause negation), `+ Nest Group` | `ConditionClauseBuilder.tsx:53-270` | Yes |
| **Conditional Nesting Limit** | `MAX_CONDITIONAL_DEPTH = 5` (`Depth 1/5` .. `Depth 5/5`) | `frontend/src/utils/testNodeTree.ts:18`, `ConditionalBlockCard.tsx:235` | Yes |
| **`VariableOperation`** | **5** active UI operations (`SET_VARIABLE`, `CAPTURE_TEXT`, `CAPTURE_ATTRIBUTE`, `CAPTURE_VALUE`, `COUNT_ELEMENTS`) out of **13** union members; Scopes `FLOW` / `LOCAL` / `ITERATION`, `Sensitive` flag, `${varName}` syntax | `frontend/src/utils/testNodeTree.ts:53-65`, `VariableNodeCard.tsx:200-310` | Yes |
| **`LoopNode` & `LoopControlNode`** | **4** loop types (`WHILE`, `REPEAT_UNTIL`, `FOR_COUNT`, `FOR_EACH`), `Max Iterations (1..1000)`, **2** loop controls (`BREAK`, `CONTINUE`) | `LoopNodeCard.tsx:218-315`, `LoopControlNodeCard.tsx:91-101` | Yes |
| **Wait, Retry, Try/Catch** | `WAIT` (`WaitNodeCard`), `RETRY` (`maxAttempts`, `backoffMs`, `exponentialBackoff`), `TRY_CATCH` (`tryNodes`, `catchNodes`, `finallyNodes`, `errorVariableName`) | `WaitNodeCard.tsx`, `RetryNodeCard.tsx`, `TryCatchNodeCard.tsx` | Yes |
| **Reusable Components** | Flow Components (`STRING | NUMBER | BOOLEAN | JSON | SECRET` inputs/outputs) + `CALL_COMPONENT` (`inputBindings`, `outputBindings`) | `ComponentLibrarySection.tsx`, `CallComponentNodeCard.tsx` | Yes |
| **Data-Driven Testing** | `.csv`, `.tsv`, `.json`, `.xls`, `.xlsx`, `.xml`, `.yaml`, `.yml` (max 5 MB) + Data Provider (`Dataset Source`, `Saved Mapping Profile`, `Auto-Match Columns`, `iterationFailurePolicy`, `maxIterations`) | `DatasetImportModal.tsx:14,190,209`, `TestCaseEditor.tsx:1228-1310` | Yes |

## 2. Partial / Legacy Distinctions Verified
- **4 legacy `ConditionType` union members** (`ELEMENT_HIDDEN`, `TEXT_EQUALS`, `TEXT_CONTAINS`, `ATTRIBUTE_EQUALS`) exist in `types/index.ts` for backward compatibility but are superseded in the UI by `ELEMENT_NOT_VISIBLE`, `ELEMENT_TEXT_EQUALS`, `ELEMENT_TEXT_CONTAINS`, and `ELEMENT_ATTRIBUTE_EQUALS`.
- **8 legacy `VariableOperation` union aliases** (`SET`, `EXTRACT_*`, `INCREMENT`, `DECREMENT`, `CLEAR`) exist in `types/index.ts`, while the active UI exposes the 5 canonical `VARIABLE_OPERATIONS`.
