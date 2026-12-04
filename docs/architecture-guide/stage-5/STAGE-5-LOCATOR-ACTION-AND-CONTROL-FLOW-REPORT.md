# Stage 5 — Locator, Action, and Control Flow Report

**Counts:** `8` locator strategies (`locatorCatalog.ts`), `71` browser actions (`actionCatalog.ts`), `7` control-flow capabilities (`controlFlowCatalog.ts`)

---

## 1. Verified Locator Strategies (`LocatorStrategy.java`)

All 8 enum values are documented: `TEST_ID`, `ROLE`, `LABEL`, `PLACEHOLDER`, `TEXT`, `ALT_TEXT`, `CSS`, `XPATH`. (There is no separate `ID` enum value; IDs use `CSS`/`XPATH`/`TEST_ID`.)
`PlaywrightLocatorResolver` filters enabled locators, sorts ascending by `priority`, computes `perLocatorTimeoutMs = Math.max(1000, Math.min(4000, overallTimeoutMs / enabledCount))`, waits for `WaitForSelectorState.ATTACHED`, and checks `requireUnique && count > 1` across `ROOT_DOCUMENT`, `ACTIVE_FRAME_SCOPE`, or `EXPLICIT_FRAME_ANCESTRY` (max depth 10).

---

## 2. Verified Browser Action Catalog (71 `ActionType`s)

All 71 `ActionType` enum values are categorized and mapped to their actual `StepExecutor` handlers:
- Direct `StepExecutor` methods: 28 actions
- `WaitActionHandler`: 13 actions
- `AssertionActionHandler`: 17 actions
- `AdvancedElementDispatcher` (`ARIA > Native HTML > Semantic DOM > Behavioral`, rejects closed shadow roots): 9 actions
- `NetworkRouteStrategyHandler` & `BrowserPermissionStrategyHandler`: 4 actions

---

## 3. Control Flow, Loops & Data-Driven Execution

- `ConditionalNodeExecutor` (`MAX_NESTING_DEPTH = 5`, `BRANCH_NOT_TAKEN` `SKIPPED` markers, `PlaywrightConditionEvaluator` with `MAX_REGEX_LENGTH = 512` & ReDoS guard).
- `LoopNodeExecutor` (`WHILE`, `REPEAT_UNTIL`, `FOR_COUNT`, `FOR_EACH`; `DEFAULT_MAX_ITERATIONS = 100`, `HARD_MAX_ITERATIONS = 1000`) + `LoopControlNodeExecutor` (`BREAK`/`CONTINUE`).
- `CallComponentNodeExecutor` (`MAX_COMPONENT_DEPTH = 10`, `COMPONENT_CYCLE_DETECTED`, `outputBindings` committed only on `NORMAL`).
- `DataProviderExecutionOrchestrator` (dataset snapshot + 4-tier mapping + parent status precedence `DATASET_EMPTY > ERROR > FAILED > CANCELLED > SKIPPED > PASSED`).
