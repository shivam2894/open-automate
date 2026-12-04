# Stage 3C.1C Security Regression Test Report

**Stage:** 3C.1C — Portainer Console Credential Investigation, Remediation & Production Security Verification

---

## 1. Executed Test Suites

- **`npx vitest run src/test/auditProductionAssets.test.ts`:** **PASS** (`3/3` tests) — verified positive detection and `<REDACTED>` redaction across generic passwords, API keys, OAuth tokens, DB connection strings, provider tokens, PEM keys; negative exclusion of placeholders, env-var refs, UI labels, minified JS expressions, public certs/keys; and `unresolved` classification for ambiguous short literals.
- **Scanner Integrity:** Detection rules were **not** weakened or suppressed for `PortainerConsolePage.tsx` or `index-*.js`, preserving exit code `1` on the 2 genuine `CRED_GENERIC_PASSWORD` findings.
