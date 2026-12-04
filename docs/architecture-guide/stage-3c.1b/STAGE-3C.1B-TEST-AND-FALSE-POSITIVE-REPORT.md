# Stage 3C.1B Test & False-Positive Report

**Stage:** 3C.1B — Final Credential Detection Coverage & Security Audit Closure  
**Test Suite:** `frontend/src/test/auditProductionAssets.test.ts` (`3/3` tests passing)

---

## 1. Automated Scanner Tests (`auditProductionAssets.test.ts`)

1. **Positive Detection & Output-Safety Redaction:** Verified detection of synthetic `password`, `db_password`, `spring.datasource.password`, `api_key`, `clientSecret`, `access_token`, `refresh_token`, `Bearer` literal, JDBC/PostgreSQL connection strings with credentials, `oat_*`, `owk_*`, `ghp_*`, `AKIA*`, and RSA/EC/OpenSSH/DSA/PKCS#8 PEM private keys, confirming `0` raw secret substrings appear in serialized output (`redacted === '<REDACTED>'`).
2. **Negative & False-Positive Exclusions:** Verified `${DB_PASSWORD}`, `${API_KEY}`, `${CLIENT_SECRET}`, `YOUR_API_KEY`, `CHANGE_ME`, `REPLACE_ME`, empty values, UI labels (`"Enter your password"`), DB URL without credentials, public docs URL, `BEGIN CERTIFICATE`, `BEGIN PUBLIC KEY`, `s.internal`/`a.internal`/`i.internal`, and symbolic topology strings produce `0` `genuine` or `unresolved` findings.
3. **Ambiguous (`UNRESOLVED`) Handling:** Verified short `4–7` char non-placeholder contextual literals (`password`, `api_key`) are flagged as `unresolved` with raw values redacted.
