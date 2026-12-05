# Stage 12C — UI Verification Matrix

**Branch:** `conditional_execution`  
**HEAD SHA:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

| Acceptance Criterion | Implementation Location | Verification Method | Result |
| --- | --- | --- | --- |
| Section 14 integrated under `DevAdminRoute` | `ArchitectureGuidePage.tsx`, `sections.ts` | `ArchitectureGuidePage.test.tsx`, `Stage12TroubleshootingUI.test.tsx` | PASS |
| All 10 Stage 12B scenarios discoverable & consumed from catalog | `TroubleshootingSection.tsx` | `Stage12TroubleshootingUI.test.tsx`, `01-troubleshooting-landing.png` | PASS |
| Search & category/severity filters + empty state | `TroubleshootingSection.tsx` | `Stage12TroubleshootingUI.test.tsx`, `06-search-filter-state.png` | PASS |
| Interactive `@xyflow/react` DAG generated from metadata | `DiagnosticTreeGraph.tsx` | `Stage12TroubleshootingUI.test.tsx`, `05-complex-diagnostic-graph.png` | PASS |
| Guided diagnostic player, branch selection, Back, Restart | `TroubleshootingSection.tsx` | `Stage12TroubleshootingUI.test.tsx`, `03-scenario1-mid-branch.png` | PASS |
| Terminal outcomes & evidence classifications (`verified-source`, `documented-architecture`, `inferred-conceptual`) | `TroubleshootingSection.tsx` | `Stage12TroubleshootingUI.test.tsx`, `04-terminal-outcome.png` | PASS |
| Source references & cross-stage links resolve cleanly | `TroubleshootingSection.tsx`, `CrossStageLinksBar.tsx` | `Stage12TroubleshootingUI.test.tsx`, `04-terminal-outcome.png` | PASS |
| URL deep-linking (`?tab=troubleshooting&scenario=&node=`), `?foo=bar` preservation, Back/Forward | `ArchitectureGuidePage.tsx`, `TroubleshootingSection.tsx` | `Stage12TroubleshootingUI.test.tsx` | PASS |
| Keyboard navigation, `aria-live`, reduced-motion, textual tree equivalent | `DiagnosticTreeGraph.tsx`, `TroubleshootingSection.tsx` | `Stage12TroubleshootingUI.test.tsx`, `08-textual-accessibility.png` | PASS |
| TypeScript, `validate:guide`, full test suite, build, asset audit | `frontend/` | `tsc`, `validate:guide`, `vitest` (`77/77`, `574/574`), `vite build`, `audit-production-assets.mjs` | PASS |
