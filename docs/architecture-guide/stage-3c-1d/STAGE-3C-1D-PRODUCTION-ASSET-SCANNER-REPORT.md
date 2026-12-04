# Stage 3C.1D — Production Asset Scanner Hardening Report

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Stage:** Stage 3C.1D (Workstream C)  
**Scanner Script:** `frontend/scripts/audit-production-assets.mjs`  
**Scanner Tests:** `frontend/src/test/auditProductionAssets.test.ts`

---

## 1. Scanner Enhancements

Extended `scanTextContent()` in `frontend/scripts/audit-production-assets.mjs` with three new detection rules while preserving strict `<REDACTED>` output sanitization (never emitting matched secret values):

1. **`CRED_BASE64_EMBEDDED` (`Base64-Encoded Credentials`)**:
   - Inspects `Basic <base64>` headers and quoted Base64 string literals (length divisible by 4, >=16 chars for quoted literals, >=12 chars for `Basic` tokens).
   - Decodes Base64 to UTF-8 and verifies printable ASCII (`/^[\x20-\x7e]{6,}$/`).
   - Flags `genuine` when decoded text matches `user:password` (excluding URL schemes such as `http:`, `https:`, `data:`, `mailto:`, `urn:`, `file:`, `blob:`, `ws:`, `wss:`) or JSON/key-value credential payloads (`password`, `passwd`, `secret`, `client_secret`, `access_token`, `refresh_token`).
   - Excludes `data:image/`, `data:font/`, `data:application/`, `sourceMappingURL`, and `trace-viewer/` third-party assets as false positives.

2. **`CRED_VAR_ASSIGNMENT` (`Credential Variable Assignments`)**:
   - Detects credential variable/property assignments (`CREDS`, `CREDENTIALS`, `ADMIN_PASS`, `ADMIN_PASSWORD`, `AUTH_SECRET`, `BASIC_AUTH`) with quoted string literals >=6 chars.
   - Excludes standard Fetch/DOM `credentials` modes (`include`, `same-origin`, `omit`), booleans, and placeholders/env-vars.

3. **`CRED_STORAGE_OR_AUTH_SINK` (`Browser Storage & Cookie Credential Sinks`)**:
   - Detects literal secrets (>=6 chars) written to `localStorage.setItem` / `sessionStorage.setItem` under credential/auth-related keys or assigned to `document.cookie`.
   - Excludes auth scheme / cookie attribute names (`Basic`, `Bearer`, `Digest`, `Lax`, `Strict`, `None`) and placeholders/env-vars.

---

## 2. Scanner Unit Test Coverage

Added two test suites in `frontend/src/test/auditProductionAssets.test.ts`:
- Positive detection + `<REDACTED>` output-safety verification for Base64 `user:password`, `Basic <b64>`, Base64 JSON credential payloads, `localStorage.setItem`, and `document.cookie` sinks.
- Negative exclusion verification for `fetch(..., { credentials: "include" | "same-origin" })`, `localStorage.setItem('rabbitmq.auth-scheme', 'Basic')`, non-credential Base64 strings, and `data:image/svg+xml;base64,...` URIs.

---

## 3. Production Scan Results (`node scripts/audit-production-assets.mjs`)

- **Command:** `cd frontend && npm run build && node scripts/audit-production-assets.mjs`
- **Exit Code:** `0`
- **Inventory:** 38 total files (`6,428,952` bytes): 32 text files scanned, 6 binary files classified, 0 `.map` files.
- **Findings Summary:**
  - `Base64-Encoded Credentials`: 920 raw, 0 genuine, 920 falsePositives, 0 unresolved
  - `Private IPv4 & Loopback`: 1 raw, 0 genuine, 1 falsePositives, 0 unresolved
  - `Internal Hostnames & Domains`: 44 raw, 0 genuine, 44 falsePositives, 0 unresolved
  - `Generic Password Assignments`: 37 raw, 0 genuine, 37 falsePositives, 0 unresolved
  - `Credential Variable Assignments`: 5 raw, 0 genuine, 5 falsePositives, 0 unresolved
- **Total Genuine Exposures:** `0`
- **Total Unresolved:** `0`
- **Symbolic Topology Tokens Present in `ArchitectureGuidePage-*.js`:** `frontend-net`, `execution-net`, `datastore-net`, `management-net`, `control_plane_backend` (all `true`).
