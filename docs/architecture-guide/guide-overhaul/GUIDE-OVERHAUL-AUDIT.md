# Architecture & Engineering Guide Overhaul — Phase A Audit

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution` | **HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  
**Scope:** Stages 0–15 (`17` content sections + `home` = `18` `GUIDE_TABS`)

---

## 1. Existing Guide Inventory

- **Shell & Routing:** `frontend/src/pages/admin/ArchitectureGuidePage.tsx` (`18` `GUIDE_TABS`, URL-driven `?tab=`, `?sub=`, `?item=`, `?feature=`, `?term=`, `?step=`, `?scenario=`, `?node=`).
- **Home Cards:** `frontend/src/data/architecture-guide/sections.ts` (`16` `GUIDE_SECTIONS` cards; `overview` and `onboarding` share `system-overview`).
- **Home Shell Components:** `GuideHero.tsx`, `LearningLevels.tsx`, `GuideSectionGrid.tsx`, `GuideSectionCard.tsx`, `CrossStageLinksBar.tsx`.

### Stale Shell Strings Discovered
1. `LearningLevels.tsx:44` hardcodes `"Show all 13 sections"` despite `16` `GUIDE_SECTIONS` (`17` content tabs).
2. `GuideSectionGrid.tsx:32` hardcodes `"Stage 2 Active"`.
3. `GuideHero.tsx:32` hardcodes `"Stage 3 · Feature-to-Code Catalog"`.
4. `ArchitectureGuidePage.tsx:188-194` includes `'precedence-secrets'` in `VALID_STAGE8_SUBS`, which has no matching tab in `ConfigurationExplorerSection.tsx`.

---

## 2. Navigation & UX Findings

1. **Flat Top-Level Nav:** `ArchitectureGuidePage.tsx:708-728` renders all `18` tabs as a single flat wrapping pill row with no visual grouping or hierarchy.
2. **Inconsistent Subsection Nav:** Four distinct visual patterns exist across sections:
   - Stages 4–5: standalone pill row below header card.
   - Stages 6–9: hardcoded dark `bg-slate-900/70`, `border-slate-800`, `bg-sky-500/20` pills instead of semantic design tokens.
   - Stages 10, 11, 13: nested inside header card with `border-t`.
   - Stages 14–15: standalone `font-mono text-xs` pill row with `ring-emerald/70`.
3. **No Guide-Wide Search:** Only 8 sections have local search; there is no unified search across all 17 sections and the glossary.

---

## 3. Interactive Diagram Findings (14 ReactFlow + 6 Flow Players)

### Squeezed Diagrams (9 of 14 ReactFlow graphs share horizontal space with side panels)
1. `ArchitectureFlowCanvas.tsx` (`xl:col-span-8` vs `xl:col-span-4` details panel)
2. `DataFlowExplorer.tsx` (`lg:col-span-7` vs `lg:col-span-5` inspector, `h-[360px]`)
3. `ExecutionLifecycleExplorer.tsx` (`lg:col-span-7` vs `lg:col-span-5` inspector, `h-[360px]`)
4. `MessagingExplorer.tsx` (`lg:col-span-7` vs `lg:col-span-5` inspector, `h-[360px]`)
5. `DeploymentTopologyGraph.tsx` in `DeploymentNetworkExplorer` and `DeploymentStorageExplorer` (`lg:col-span-8` vs `lg:col-span-4`)
6. `ExecutionEngineArchitectureExplorer.tsx` (`lg:col-span-7` vs `lg:col-span-5`, `h-[340px]`)
7. `PerformanceArchitectureGraph.tsx` (`lg:col-span-7` vs `lg:col-span-5`)
8. `TestArchitectureGraph.tsx` (`lg:col-span-2` vs 1-col aside)
9. `DiagnosticTreeGraph.tsx` (`lg:col-span-6` between `lg:col-span-3` list and `lg:col-span-3` aside, `h-[340px]`)

### Node, Edge & Control Defects
- **Missing edge label backgrounds:** `EntityRelationshipExplorer.tsx` and `SecurityOverviewExplorer.tsx` omit `labelBgStyle`, causing edge labels to collide with lines.
- **Dense / overlapping edge routing:** `ApiArchitectureGraph.tsx` (`rabbitmq` 4x4 crossing edges), `ExtensionImpactGraph.tsx` (bipartite crossing), `DataFlowExplorer.tsx`, `MessagingExplorer.tsx`, `ExecutionLifecycleExplorer.tsx`.
- **Inconsistent controls:** `DataFlowExplorer`, `ExecutionLifecycleExplorer`, `MessagingExplorer`, `ConfigDependencyGraphExplorer`, `EntityRelationshipExplorer`, `ExecutionEngineArchitectureExplorer`, `SecurityOverviewExplorer`, and `TestArchitectureGraph` lack custom Fit/Reset/Expand controls.
- **Squeezed HTML/CSS Flow Players:** `SequenceDiagramExplorer.tsx` (`lg:col-span-7` vs `5`), `FeatureTraceFlow.tsx` (`lg:col-span-7` vs `5`), `StepExecutionPipelineExplorer.tsx` (`lg:col-span-5` vs `7`).

---

## 4. Markdown Dependencies & Readability Findings

1. **Direct `.md` references in Guide UI/Data:**
   - `GuideHero.tsx:9`: external link to `docs/architecture-guide/stage-0/STAGE-0-EXIT-REPORT.md`.
   - `adrCatalog.ts:23-24, 51, 84-316`: `EVOLVE_ADR_DOC` (`docs/evolve/application-wide-infrastructure-architecture-decisions.md`) and `STAGE0_DECISIONS_DOC` (`docs/architecture-guide/stage-0/STAGE-0-OPEN-QUESTIONS-AND-DECISIONS.md`) used as `sourceDocument` and `sourceFiles` across all 43 ADRs.
   - `extensionPlaybooksCatalog.ts:105`: text reference to `README.md`.
2. **Development Docs Corpus:** `554` `.md` files under `docs/` (`architecture-guide`: 273, `roadmap`: 109, `project-context`: 72, `security`: 26, `conditional_execution`: 25, `evolve`: 25, `deployment`: 15, `integrations`: 3, `ui-modernization`: 2, `recorder_capeabilities`: 1) containing rich design rationale, conditional execution architecture, security hardening, and deployment context not yet surfaced in plain language inside the guide.
3. **Terminology & Readability:**
   - `glossaryCatalog.ts` contains only `18` terms and omits `'frontend'` from `GlossaryExplorer.tsx`.
   - Zero inline glossary tooltips (`tooltip` = 0 matches) across the guide.
   - Many sections jump straight into jargon (`SKIP LOCKED`, `fencing token`, `STOMP`, `HikariCP`, `OTLP`, `AST`, `JWT`, `RBAC`, `Flyway`, `Outbox`, `Shadow DOM`) without beginner-first plain-language framing.

---

## 5. Prioritized Remediation Plan

1. **P0 — Content & Terminology Foundation (Phase B):** Expand centralized glossary with beginner-friendly definitions & acronym expansions; build reusable `GlossaryTermBadge` (hover/click inline definition), `PlainLanguageExplainer` (`Understand -> Explore -> Engineer` / `What / Why / When / How / Code / Failure / Modify`), and `MarkdownKnowledgePanel` components.
2. **P0 — Navigation & Shell Redesign (Phase C):** Distinct two-tier navigation (`GuideTopNav` + `GuideSubNav`) with subtle visual separation, unified semantic tokens, global guide search (`Cmd/Ctrl+K`), and fixed dynamic section counts.
3. **P0 — Full-Width Diagram & Control Standardization (Phase D):** Create a shared `FullWidthDiagramContainer` (100% width, toolbar with Fit/Reset/Fullscreen/Textual Toggle, details panel *below* the graph), remediate all 14 ReactFlow diagrams + squeezed flow players, fix node/edge spacing and `labelBgStyle`, and standardize deterministic step animations + reduced-motion support.
4. **P1 — Section-by-Section Content & Markdown Migration (Phase E):** Rewrite/enrich all 17 sections with plain-language introductions, inline glossary terms, progressive disclosure, and migrated knowledge from `docs/` verified against live code.
5. **P1 — Verification & Visual Audit (Phases F–G):** Run `tsc`, `validate:guide`, full Vitest + new regression tests, Vite build, `audit-production-assets.mjs`, and inspect Playwright screenshots across desktop, tablet, and mobile.
