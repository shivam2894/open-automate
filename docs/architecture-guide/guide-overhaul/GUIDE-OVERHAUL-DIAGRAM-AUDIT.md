# Architecture & Engineering Guide Overhaul — Diagram Audit & Remediation

**Scope:** All `14` `@xyflow/react` interactive diagrams and `6` HTML/CSS step-by-step flow/sequence players across Stages 0–15.

---

## 1. Interactive Diagrams Reviewed & Remediated

| # | Component | Previous Layout | Remediation Applied |
|---|---|---|---|
| 1 | `ArchitectureFlowCanvas.tsx` (`ArchitectureExplorerSection.tsx`) | Squeezed (`xl:col-span-8` vs `xl:col-span-4` details panel) | Full-width canvas (`w-full`), `ArchitectureDetailsPanel` moved below graph (`space-y-5`); reduced-motion respected; Fit/Reset/Clear + Textual Equivalent |
| 2 | `DataFlowExplorer.tsx` | Squeezed (`lg:col-span-7` vs `lg:col-span-5`, `h-[360px]`) | Full-width (`w-full`, `h-[460px]`), inspector moved below graph; Textual Equivalent & keyboard buttons preserved |
| 3 | `ExecutionLifecycleExplorer.tsx` | Squeezed (`lg:col-span-7` vs `lg:col-span-5`, `h-[360px]`) | Full-width (`w-full`, `h-[440px]`), state/transition inspector moved below graph |
| 4 | `MessagingExplorer.tsx` | Squeezed (`lg:col-span-7` vs `lg:col-span-5`, `h-[360px]`) | Full-width (`w-full`, `h-[440px]`), endpoint/event inspector moved below graph |
| 5 | `ApiArchitectureGraph.tsx` | Full-width (`h-[390px] w-full`) | Verified full-width with Fit/Reset + Textual Equivalent toggle |
| 6 | `ConfigDependencyGraphExplorer.tsx` | Full-width (`h-[360px]`) | Verified full-width with Textual Dependency Equivalent toggle |
| 7 | `EntityRelationshipExplorer.tsx` | Full-width (`h-[460px]`), missing edge `labelBgStyle` | Added dark `labelBgStyle` (`#0f172a`), `labelBgPadding`, `labelBgBorderRadius`, and crisp `labelStyle` |
| 8 | `ExtensionImpactGraph.tsx` | Full-width (`h-[360px] w-full`) | Verified full-width with Fit/Reset, reduced-motion, and Textual Equivalent toggle |
| 9 | `DeploymentTopologyGraph.tsx` (in `DeploymentNetworkExplorer` & `DeploymentStorageExplorer`) | Squeezed (`lg:col-span-8` vs `lg:col-span-4`) in Network & Storage views | Moved `LazyTopologyGraph` outside the `lg:grid-cols-12` split to full-width (`w-full`) |
| 10 | `ExecutionEngineArchitectureExplorer.tsx` | Squeezed (`lg:col-span-7` vs `lg:col-span-5`, `h-[340px]`) | Full-width (`w-full`, `h-[420px]`), component inspector moved below graph |
| 11 | `PerformanceArchitectureGraph.tsx` | Squeezed (`lg:col-span-7` vs `lg:col-span-5`, `h-[480px]`) | Full-width (`w-full`, `h-[500px]`), selected component aside moved below graph |
| 12 | `SecurityOverviewExplorer.tsx` | Full-width (`h-[400px]`), missing edge `labelBgStyle` | Added dark `labelBgStyle` (`#0f172a`), `labelBgPadding`, `labelBgBorderRadius`, and crisp `labelStyle` |
| 13 | `TestArchitectureGraph.tsx` | Squeezed (`lg:col-span-2` vs 1-col aside) | Full-width (`w-full`, `h-[520px]`), inspector moved below graph |
| 14 | `DiagnosticTreeGraph.tsx` (`TroubleshootingSection.tsx`) | Heavily squeezed (`lg:col-span-6` between two `lg:col-span-3` sidebars, `h-[340px]`) | Restructured to `lg:col-span-12` full-width (`h-[460px]`), with Path Breadcrumb and Node Evidence in a 50/50 row above/below |

## 2. Interactive Flow Players Reviewed

- `SequenceDiagramExplorer.tsx` and `FeatureTraceFlow.tsx`: converted from `lg:col-span-7` vs `lg:col-span-5` side splits to full-width (`w-full`) with details panels below.
- `RealtimeExplorer.tsx`, `WorkerApiExplorer.tsx`, `DeploymentFlowPlayer.tsx`, `StepExecutionPipelineExplorer.tsx`: verified deterministic Play/Pause/Prev/Next/Restart and reduced-motion behavior.
- Also created reusable `FullWidthDiagramContainer.tsx` (`data-diagram-layout="full-width"`) with standardized Fit, Reset, Textual Equivalent, and Expand (Fullscreen) controls.
