# Stage 3A Source-Link Revision Strategy

**Stage:** Stage 3A — Evidence Reconciliation & Source Traceability Audit  
**Source-Link Module:** `frontend/src/data/architecture-guide/sourceLinks.ts`  
**Pinned Baseline SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`

---

## 1. Baseline SHA Verification in Git History

- `git cat-file -t 23d14c8727fa0b3611dfa4efe021241befb4f086` → `commit`
- `git show -s --format="%H %ci %s" 23d14c8727fa0b3611dfa4efe021241befb4f086` → `23d14c8727fa0b3611dfa4efe021241befb4f086 2026-12-02 10:49:30 +0530 feat(ui,backend): modernize UI design system and fix Redis execution snapshot sync`
- Verified via `git show <SHA>:<path>` across all `170` unique Stage 3 file/symbol pairs: **`0` missing files** and **`0` missing symbols** at that exact commit.

## 2. Why Stage 0 Baseline Pinning & Optional Line Ranges Are Used

- **Pinned SHA (`STAGE_0_BASELINE_SHA`) vs. `HEAD`/branch:** Pinning to an immutable 40-char commit SHA guarantees GitHub blob links (`https://github.com/shivam2894/open-automate/blob/<SHA>/<path>`) never break or shift due to subsequent commits on `conditional_execution`.
- **Optional `lineRange`:** Stage 3 omits `lineRange` on `SourceReference` entries so symbol-level links remain accurate even if whitespace or unrelated lines change; when `lineRange` is provided, `buildGitHubSourceUrl` validates `start >= 1` and `end >= start` (omitting `#L...` if invalid).
- **Working Tree vs. History:** New uncommitted guide files (`featureCatalog.ts`, Stage 3 UI components) do not exist at `STAGE_0_BASELINE_SHA`, which is why Stage 3 catalog entries point only to committed application source files that existed at `23d14c8`.
- **URL Security & Dev Mode:** `buildGitHubSourceUrl` rejects leading `/`, `\`, `..`, encoded traversal (`%2e`/`%2f`/`%5c`), `?`, `#`, whitespace, non-hex SHAs, and malformed `VITE_REPO_BLOB_URL`. `buildDevVsCodeUrl` is gated strictly on `import.meta.env.DEV && VITE_LOCAL_WORKSPACE_ROOT`.

## 3. Future Baseline Update Procedure

When a new repository baseline commit is deliberately adopted:
1. Update `STAGE_0_BASELINE_SHA` in `frontend/src/data/architecture-guide/sourceLinks.ts`.
2. Re-run `git show <NEW_SHA>:<path>` verification across `architectureData.ts`, `onboarding.ts`, and `featureCatalog.ts` to catch moved/renamed symbols.
3. Re-run `npm test -- --run` to confirm `validateArchitectureMetadata`, `validateFeatureCatalogMetadata`, and `computeFeatureCatalogReferenceMetrics`.
