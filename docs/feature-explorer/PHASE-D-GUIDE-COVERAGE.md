# OpenAutomate — Phase D Guide Coverage Report

## Summary
- **Phase B + C Baseline:** 12 guides, 61 steps
- **Phase D Added:** 8 guides, 43 steps
- **Total Feature Explorer Catalog:** **20 guides**, **104 visual steps**, **6 categories**, **18 glossary terms**

## Phase D Guides
| Guide ID | Category | Learning Objective & Covered Capabilities | Steps | Visual Preview ID | Source Files | Tests |
| :--- | :--- | :--- | :---: | :--- | :--- | :--- |
| `test-case-editor-basics` | `test-case-editor` | Project/Suite/Test/Step hierarchy, Editor toolbar, Target Web Objects, `Validate Steps` (errors vs warnings, validation vs execution failure), Save & unsaved changes | 6 | `editor-basics-validation` | `TestCaseEditor.tsx`, `TestNodeTreeEditor.tsx`, `ValidationResultsPanel.tsx` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `browser-actions-core` | `test-case-editor` | 29 core actions: Navigation (`1`), Interaction (`9`), Form Controls (`10`), Advanced Elements (`9`) | 5 | `editor-actions-interactive` | `types/index.ts`, `TestCaseEditor.tsx` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `browser-actions-waits-assertions` | `test-case-editor` | 42 actions: Browser Lifecycle (`8`), Synchronization & Waits (`13`), Assertion (`17`), Advanced Browser Capabilities (`4`) | 5 | `editor-waits-assertions-interactive` | `types/index.ts`, `TestCaseEditor.tsx` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `conditional-execution-complete` | `test-case-editor` | `IF` / `ELSE IF` / `ELSE`, `ALL (AND)` / `ANY (OR)` / `NOT` & nested groups, 18 UI predicates, 11 operators, `MAX_CONDITIONAL_DEPTH = 5` | 6 | `editor-conditional-interactive` | `ConditionalBlockCard.tsx`, `ConditionClauseBuilder.tsx`, `testNodeTree.ts` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `variables-and-data-operations` | `test-case-editor` | `${varName}`, 5 UI operations (`SET_VARIABLE`, `CAPTURE_TEXT`, `CAPTURE_ATTRIBUTE`, `CAPTURE_VALUE`, `COUNT_ELEMENTS`), Scopes (`FLOW`, `LOCAL`, `ITERATION`), `Sensitive`, `VARIABLE_COMPARE` | 5 | `editor-variables-interactive` | `VariableNodeCard.tsx`, `testNodeTree.ts` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `loops-and-error-handling` | `test-case-editor` | `WHILE`, `REPEAT_UNTIL`, `FOR_COUNT`, `FOR_EACH` (`Max Iterations 1..1000`), `BREAK`/`CONTINUE`, `WAIT`, `RETRY`, `TRY_CATCH` (`TRY`/`CATCH`/`FINALLY`), Retry vs Catch vs Fail | 6 | `editor-loops-recovery-interactive` | `LoopNodeCard.tsx`, `LoopControlNodeCard.tsx`, `WaitNodeCard.tsx`, `RetryNodeCard.tsx`, `TryCatchNodeCard.tsx` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `reusable-components-and-data-driven` | `test-case-editor` | Component Library (`STRING`/`NUMBER`/`BOOLEAN`/`JSON`/`SECRET`), `CALL_COMPONENT`, Data Manager formats (`.csv`, `.tsv`, `.json`, `.xls`, `.xlsx`, `.xml`, `.yaml`, `.yml`, max 5 MB), Data Provider & `Auto-Match` | 5 | `editor-components-datadriven` | `ComponentLibrarySection.tsx`, `CallComponentNodeCard.tsx`, `DatasetImportModal.tsx`, `TestCaseEditor.tsx` | `FeatureExplorer.test.tsx` + Playwright/axe |
| `end-to-end-test-walkthrough` | `test-case-editor` | Full workflow: Project → Test Case → Actions → IF + Verify → Validate & Save → Execute & Results | 5 | `editor-e2e-walkthrough` | `TestCaseEditor.tsx`, `TestNodeTreeEditor.tsx`, `ExecutionResultsModal.tsx` | `FeatureExplorer.test.tsx` + Playwright/axe |
