# Stage 15D.1 — Validator Baseline Audit

**Stage:** 15D.1 — Final Validator Baseline and Closure Consistency Audit  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Current HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075`  
**Configured `STAGE_0_BASELINE_SHA`:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Mode:** Read-only audit (no application, validator, catalog, or infrastructure changes)

---

## 1. Audit Objective & Scope

This audit resolves the Git-reference ambiguity noted during Stage 15D review, where `npm run validate:guide` printed:
- `baselineSha: '23d14c8727fa0b3611dfa4efe021241befb4f086'`
- `currentHeadSha: 'f2065a6e2a4119fdc85e46c37deca0b03d5ef075'`
- `totalUniquePathsVerified: 499`
- `stage15LineRangesVerified: 131`

---

## 2. Actual Validator Implementation Inspected

- **Validator script:** `frontend/scripts/validate-architecture-guide.mjs` (`1,155` lines)
- **Baseline constant source:** `frontend/src/data/architecture-guide/sourceLinks.ts` (`export const STAGE_0_BASELINE_SHA = '23d14c8727fa0b3611dfa4efe021241befb4f086';`)
- **Line-range helper:** `frontend/src/data/architecture-guide/sourceRefValidation.ts` (`validateSourceReferenceLineRange`)

### Validation Strategy Determination: **D — Mixed / Dual-Reference Strategy**

`validate-architecture-guide.mjs` does **not** validate solely against the historical Stage 0 baseline or solely against `HEAD`:

1. **Path existence (`lines 831–886`):**
   - Resolves `currentHeadSha` dynamically via `git rev-parse HEAD` (`f2065a6e2a4119fdc85e46c37deca0b03d5ef075`).
   - Enumerates untracked working-tree files via `git ls-files --others --exclude-standard`.
   - For each of the `499` unique repository paths (`uniquePaths`), it first checks `git cat-file -e ${currentHeadSha}:${relPath}` (`pathsVerifiedAtCurrentHead`).
   - If absent from `currentHeadSha`, it falls back to `fs.existsSync(path.join(REPO_ROOT, relPath))` (`workingTreeOnlyPaths`, also flagged in `untrackedPaths` if untracked).
   - If absent from both `currentHeadSha` and the working tree, it adds to `missingPaths` and fails the validator.
   - Separately, it checks `git cat-file -e ${STAGE_0_BASELINE_SHA}:${relPath}` (`pathsVerifiedAtStage0Baseline`) as an informational historical baseline check (`// Historical baseline check is informational when file was introduced after Stage 0`).

2. **Line-range bounds (`getEffectiveLineCount`, `lines 889–911` & Stage 15 loop `lines 1068–1091`):**
   - Computes `baseCount` from `git show ${STAGE_0_BASELINE_SHA}:${relPath}` (`0` if the file did not exist at Stage 0).
   - Computes `wtCount` from `fs.readFileSync(path.join(REPO_ROOT, relPath), 'utf8')` on disk in the current working tree.
   - Uses `Math.max(baseCount, wtCount) || undefined` as the line-count bound passed to `validateSourceReferenceLineRange(r, count)`.
   - Note: `getEffectiveLineCount` checks `STAGE_0_BASELINE_SHA` and the working tree on disk rather than `currentHeadSha` directly; for unmodified tracked files, the working tree equals `currentHeadSha`.

---

## 3. Git Reference & Ancestry Evidence

Executed directly against `/Users/shivam/Desktop/open-automate`:
- **Current branch:** `conditional_execution`
- **Current HEAD:** `f2065a6e2a4119fdc85e46c37deca0b03d5ef075` (`2026-12-04 11:04:31 +0530` — `docs(architecture-guide): update Stage 9 tracing and Worker MDC status for W3C traceparent propagation`)
- **Stage 0 baseline SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086` (`2026-12-02 10:49:30 +0530` — `feat(ui,backend): modernize UI design system and fix Redis execution snapshot sync`)
- **Baseline object type:** `commit` (exists in repository)
- **Ancestry:** `git merge-base --is-ancestor 23d14c8727fa0b3611dfa4efe021241befb4f086 HEAD` returned `0` (`STAGE_0_BASELINE_SHA` is an ancestor of `HEAD`, `3` commits behind `HEAD`).
- **Working tree state:** `6` modified tracked files and `22` untracked files/directories (`git status --short`).

**Why `baselineSha` (`23d14c...`) differs from `HEAD` (`f2065a...`):**  
`STAGE_0_BASELINE_SHA` is an intentional historical anchor commit from Stage 0 (used to construct stable GitHub blob URLs in `sourceLinks.ts` and informational baseline checks), whereas `currentHeadSha` is resolved dynamically from `git rev-parse HEAD`, which is `3` commits ahead on `conditional_execution`.

---

## 4. Reconciliation of All 499 Unique Source Paths

From `npm run validate:guide`:

| Non-Overlapping Partition (Current State) | Count | Notes |
| --- | ---: | --- |
| **Verified at current Git HEAD (`f2065a...`)** | `497` | Checked via `git cat-file -e ${currentHeadSha}:${relPath}` |
| **Verified only in working tree (not at HEAD)** | `2` | Both are newly created untracked test files: `frontend/src/test/Stage13ApiMetadata.test.tsx` (Stage 13) and `frontend/src/test/Stage12TroubleshootingUI.test.tsx` (Stage 12) |
| **Missing / unresolved** | `0` | Validator throws if `missingPaths.length > 0` |
| **Total unique paths verified** | **`499`** | `497 + 2 + 0 = 499` |

Historical baseline overlap (non-disjoint informational check):
- **Present at `STAGE_0_BASELINE_SHA` (`23d14c...`):** `487` of `499`
- **Absent at `STAGE_0_BASELINE_SHA`:** `12` of `499` (`10` committed between `23d14c...` and `f2065a...`, plus the `2` untracked test files above)
- **Present at `STAGE_0_BASELINE_SHA` but absent from `currentHeadSha`:** `0`

---

## 5. Stage 15 Path & Line-Range Verification Against Current HEAD

An independent read-only verification script was run against `HEAD` (`f2065a6e2a4119fdc85e46c37deca0b03d5ef075`) across all Stage 15 catalogs (`LOAD_TEST_SCRIPTS`, `PERFORMANCE_COMPONENTS`, `PERFORMANCE_METRICS`, `PROMETHEUS_SCRAPE_JOBS`, `PERFORMANCE_DASHBOARDS`, `PERFORMANCE_ALERT_RULES`, `SCALABILITY_DIMENSIONS`, `PERFORMANCE_FAILURE_SCENARIOS`, `PERFORMANCE_PLAYBOOKS`, `STAGE15_FINDINGS`):

- **Unique Stage 15 referenced source paths:** `36`
- **Paths present at `currentHeadSha` (`f2065a...`):** `36 / 36` (`0` working-tree-only, `0` modified in working tree)
- **Paths present at `STAGE_0_BASELINE_SHA` (`23d14c...`):** `36 / 36`
- **Stage 15 `SourceReference` entries:** `131` (all `131` include `lineRange`)
- **Stage 15 line ranges valid against `currentHeadSha` file line counts:** `131 / 131` (`0` errors, `0` stale/unverifiable ranges)

---

## 6. Limitations & Technical Assessment

- **Validator design note (non-blocking):** `getEffectiveLineCount` uses `Math.max(baseCount, wtCount)` rather than `currentHeadSha` directly; if a tracked file were shortened in the working tree relative to `STAGE_0_BASELINE_SHA`, `Math.max` would allow the larger `baseCount`. For Stage 15, independent verification directly against `currentHeadSha` confirmed `131 / 131` ranges are valid with `0` errors.
- **Technical assessment:** **PASS** — `baselineSha` and `currentHeadSha` are cleanly distinguished, `499` paths are fully accounted for (`497` at HEAD + `2` untracked Stage 12/13 test files), and all `36` Stage 15 paths and `131` Stage 15 line ranges resolve cleanly at `currentHeadSha` (`f2065a6e2a4119fdc85e46c37deca0b03d5ef075`).
