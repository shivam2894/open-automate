# Stage 3C.1B Credential Detection Methodology

**Stage:** 3C.1B — Final Credential Detection Coverage & Security Audit Closure  
**Scanner:** `frontend/scripts/audit-production-assets.mjs` (`scanTextContent`, `auditProductionDist`, `classifyPlaceholderOrEnv`)

---

## 1. Detection Philosophy

- **Contextual assignment + high-confidence signatures:** Avoids flagging bare words like `password`, `secret`, `token`, or `key` in UI labels, prop names, or docs.
- **Placeholder & env-var exclusion (`classifyPlaceholderOrEnv`):** Recognizes `${VAR}`, `$VAR`, `<placeholder>`, `YOUR_*`, `CHANGE_ME`/`CHANGEME`, `REPLACE_ME`, `example*`, `placeholder*`, `***`, empty strings, and multi-word UI phrases containing spaces.
- **JS expression exclusion:** In `.js`/`.mjs` bundles, unquoted JS expressions (`!!x`, `async()=>{}`, `p.password`, `he.temporaryPassword`) are classified as `false_positive` (`Minified JS expression value`).
- **Ambiguous (`unresolved`) handling:** Contextual assignments with short (`4–7` char) non-placeholder literals are classified as `unresolved` (never silently suppressed) and trigger exit code `1`.
- **Strict Redaction:** Every finding emits `{ file, line, ruleId, category, classification, reason, redacted: '<REDACTED>' }` — raw secret values are never printed or serialized.
- **Exit Policy:** Exit `0` only when `totalGenuineExposures === 0 && totalUnresolved === 0`; exit `1` otherwise.
