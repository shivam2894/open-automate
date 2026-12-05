# Stage 12A — Architecture & UX Blueprint

**Stage:** Stage 12A — Architecture & UX Blueprint  
**Target Section:** Section 14 — Troubleshooting & Diagnostic Trees (`?tab=troubleshooting`)  
**Baseline HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`

---

## 1. Architecture Decision: Branching Directed Acyclic Graph (Tree Model)

We evaluated three candidate representations:
1. **Flat Step List** (like Stage 9 `TROUBLESHOOTING_SCENARIOS`): Too rigid; cannot represent `Yes / No / Alternative` branching.
2. **Unconstrained Arbitrary Graph**: Hard to render cleanly, prone to accidental cycles and orphaned nodes.
3. **Recommended — Validated Rooted Decision DAG (Branching Tree):**
   - Each `DiagnosticScenario` has a `rootStepId`, a map/list of `DiagnosticStepNode`s (`question` or `terminal` outcome), and `DiagnosticBranchOption`s (`label`, `outcomeSummary`, `nextStepId`).
   - Every branch terminates at a typed `DiagnosticOutcome` (`likelyLocation`, `evidenceSummary`, `possibleRootCauses`, `safeRemediation`, `recoveryVerification`, `evidenceStatus`).
   - Validation guarantees: no dead-end non-terminal nodes, no missing `nextStepId` targets, no unreachable steps from `rootStepId`, and no cycles.

---

## 2. TypeScript Metadata Schema (`frontend/src/data/architecture-guide/troubleshooting/`)

```ts
export type DiagnosticCategory =
  | 'execution'
  | 'worker'
  | 'database'
  | 'redis'
  | 'messaging'
  | 'browser'
  | 'frontend'
  | 'security'
  | 'infrastructure';

export type DiagnosticSeverity = 'CRITICAL' | 'HIGH' | 'MEDIUM';

export type DiagnosticEvidenceStatus =
  | 'verified-source'
  | 'documented-architecture'
  | 'inferred-conceptual';

export interface DiagnosticBranchOption {
  id: string;
  label: string;              // e.g. "Yes — worker is ONLINE and not fenced"
  observationHint?: string;   // What to look for to pick this branch
  nextStepId: string;         // Target step or terminal outcome ID
}

export interface DiagnosticOutcome {
  likelyFailureLocation: string;
  evidenceStatus: DiagnosticEvidenceStatus;
  supportingEvidence: readonly string[];
  possibleRootCauses: readonly string[];
  safeRemediation: readonly string[];
  recoveryVerification: readonly string[];
}

export interface DiagnosticStepNode {
  id: string;                 // Unique within scenario
  kind: 'decision' | 'terminal';
  title: string;
  questionOrObservation: string;       // Mandatory
  expectedResult?: string;
  responsibleComponent: string;        // Mandatory
  branches?: readonly DiagnosticBranchOption[]; // Required when kind === 'decision'
  outcome?: DiagnosticOutcome;                  // Required when kind === 'terminal'
  relevantLogs?: readonly string[];
  relevantMetrics?: readonly string[];
  relevantDbRecords?: readonly string[];
  safeDiagnosticCommands?: readonly string[];   // Redacted/placeholder-safe only
  sourceFiles: readonly SourceReference[];      // Mandatory (validated by validate:guide)
  crossStageLinks?: CrossStageLinkGroup;        // Reuses Stage 11 CrossStageLinksBar
}

export interface DiagnosticScenario {
  id: string;                 // e.g. 'diag-exec-stuck-queued'
  title: string;
  symptomSummary: string;     // Entry-point symptom description
  category: DiagnosticCategory;
  severity: DiagnosticSeverity;
  affectedComponents: readonly string[];
  rootStepId: string;
  steps: readonly DiagnosticStepNode[];
  relatedStage9ScenarioIds?: readonly string[]; // Links to ts-01..ts-16 without duplicating
  relatedStage10FindingIds?: readonly string[]; // Links to dep-find-01..08
  evidenceStatus: DiagnosticEvidenceStatus;
  sourceFiles: readonly SourceReference[];
}
```

---

## 3. UX & Learning-Level Integration

- **Tab & Route:** New top-level Architecture Guide tab `troubleshooting` (`?tab=troubleshooting&item=<scenarioId>&step=<stepId>`), registered in `GUIDE_SECTIONS` (`sections.ts`) and `ArchitectureGuidePage.tsx`.
- **Learning Levels:**
  - **Understand:** Symptom cards, affected component summary, and plain-language "What is failing?" overview.
  - **Explore:** Interactive `@xyflow/react` decision-tree graph + step-by-step wizard highlighting the active path (`visitedStepIds`), plus an accessible **Textual Decision Tree Equivalent** toggle.
  - **Engineer:** Full evidence tabs per step (Source References via `SourceRefList`, Metrics/Logs/DB records, Safe Diagnostic Commands, and `CrossStageLinksBar` jumps to Stages 2–11).
- **Navigation & Accessibility:**
  - Search bar (matches symptom, title, component, metric, table, or error class) + Category & Severity filter pills.
  - Step controls: Branch selection buttons, `Back one step`, `Restart tree`, keyboard focus management, and `prefers-reduced-motion` support.
  - URL deep-linking preserves unrelated query params (`?foo=bar`) and supports browser Back/Forward (`popstate`) between scenarios and steps.

---

## 4. Reuse & Validation Architecture

- **Zero Backend Changes:** Purely static TypeScript metadata bundled in `frontend/src/data/architecture-guide/troubleshooting/`.
- **Validation Reuse:** Integrate `validateTroubleshootingCatalog()` directly into `frontend/scripts/validate-architecture-guide.mjs` and `sourceRefValidation.ts` so every `SourceReference` path + `lineRange` is checked against the repository baseline and every `crossStageLinks` ID is checked against canonical Stage 2–11 catalogs.
- **No Secret Leakage:** `audit-production-assets.mjs` continues scanning `frontend/dist` to guarantee zero real tokens, credentials, or private host literals appear in diagnostic command examples.
