# Final Findings and Qualifications

---

## 1. Resolved Qualifications

- **Markdown Independence (`F-GO-02`):** **RESOLVED** — All `43` ADR `sref(...)` anchors and `sourceDocument` labels in `adrCatalog.ts`, plus `README.md` / `docs/` mentions in `extensionPlaybooksCatalog.ts` and `sectionPlainLanguageGuides.ts`, were replaced with live-code anchors and self-contained explanations (`validate:guide` `exit 0`, `MarkdownIndependence.test.tsx` `3/3`).
- **Real Browser Visual Verification (`F-GO-01`):** **RESOLVED** — `23` real browser screenshots captured via headless Google Chrome CDP and inspected across `1440x900`, `1280x800`, `1024x768`, and `390x844`; `4` diagram layout/label fixes applied and verified.
- **CrossStageLinksBar Stage 6/10 Refs (`F15D-02`):** **RESOLVED** — `QUERY_DEFINITIONS` and `COMPOSE_MANIFESTS` wired cleanly.

---

## 2. Remaining Accepted Qualifications

| ID | Severity | Description | Impact | Status |
|---|---|---|---|---|
| `F12D-03` | Informational | Global `AppLayout` sidebar remains expanded (`256px`) at `390x844` mobile (`23-mobile-390-home.png`) | Out of scope (shared `AppLayout` untouched) | Accepted |
| `F12D-04` | Informational | Browser screenshots used mocked `ROLE_DEV_ADMIN` `/api/v1/auth/me` interception without live backend | Production auth flows tested separately | Accepted |
| `F12D-05` | Informational | Full Vitest suite uses `--testTimeout=15000` for clean completion across `85` suites | Test harness runtime note | Accepted |
| `F-ADR-UNV` | Informational | `5` historical ADRs retain unknown original rationale and `2` ADRs (`adr-026`, `adr-031-telemetry-coalescing`) remain `not-verified` at runtime | Honestly labeled in ADR Explorer | Accepted |
