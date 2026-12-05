# Architecture & Engineering Guide Overhaul — Findings & Qualifications

---

## 1. Qualifications & Environment Limitations

1. **Live Browser Screenshot Capture Unavailable (`F-GO-01`, Qualification):**
   - `chrome_devtools` MCP could not connect because Chrome remote debugging (`DevToolsActivePort`) was not active on the host, and `playwright` is not installed in `frontend/`.
   - Post-overhaul live browser screenshots were therefore not captured; visual verification in a running browser should be performed once Chrome remote debugging or Playwright is available.
2. **ADR Source-Ref Anchors (`F-GO-02`, Informational):**
   - All `43` ADR records in `adrCatalog.ts` now embed self-contained decision summaries, rationale, and live-code references directly in the guide so users never need to open `.md` files. Their `sourceDocument` / `sref(...)` metadata fields remain intact for `validate:guide` compatibility until the historical Markdown files are deleted by the repository owner (at which point `validate:guide` / `adrCatalog.ts` `sref` paths can be pointed solely to live Java/TS files).
3. **Pre-existing Shared Layout & Test Harness Qualifications:**
   - `F12D-03` (Informational): Global `AppLayout` mobile sidebar remains outside the scope of this guide overhaul.
   - `F12D-05` (Informational): Full frontend Vitest run uses `--testTimeout=15000`.
4. **Resolved Qualification:**
   - `F15D-02` (`CrossStageLinksBar.tsx` missing `QUERY_DEFINITIONS` and `COMPOSE_MANIFESTS`) is **resolved** and verified by `GuideOverhaulRegression.test.tsx`.
