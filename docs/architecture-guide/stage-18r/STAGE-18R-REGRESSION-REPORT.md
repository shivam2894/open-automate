# Stage 18R — Regression Report

**Date:** 2026-12-07T00:15+05:30  
**Branch:** `conditional_execution` (`064a482b3ecb4e5747abe5ffa7361c6dae614600`)

---

## 1. Frontend Automated Suites (Post-Final Edit)

| Check | Command | Observed Result |
|---|---|---|
| Production TypeScript | `cd frontend && npm run typecheck:prod` | **PASS** (`0` errors) |
| Test TypeScript | `cd frontend && npm run typecheck:test` | **PASS** (`0` errors) |
| E2E TypeScript | `cd frontend && npm run typecheck:e2e` | **PASS** (`0` errors) |
| Accessibility E2E (`axe-core`) | `cd frontend && npm run test:e2e:a11y` | **PASS** (`4 passed (12.3s)`) |
| Full Playwright E2E Suite | `cd frontend && npm run test:e2e` | **PASS** (`14 passed (23.0s)`) |
| Full Vitest Unit/Component Suite | `cd frontend && npm test -- --run --testTimeout=15000` | **PASS** (`91 passed (91)` files, `713 passed (713)` tests, `44.65s`) |
| Architecture Guide Validator | `cd frontend && npm run validate:guide` | **PASS** |
| Production Build | `cd frontend && npm run build` | **PASS** (`9.19s`, `71` files, `8,757,932` bytes, `0` source maps) |
| Production Asset Audit | `cd frontend && node scripts/audit-production-assets.mjs` | **PASS** (`0` genuine exposures, `0` unresolved) |

---

## 2. Backend Automated Suites

| Check | Command | Observed Result |
|---|---|---|
| Non-DB Security & Config Unit Tests | `JAVA_HOME=/usr/local/opt/java/libexec/openjdk.jdk/Contents/Home mvn test -pl backend -Dtest=Stage7BWebSocketAndCookieSecurityTest,OpenAutomatePropertiesTest,ProdHikariPoolConfigurationTest` | **PASS** (`10` tests, `0` failures, `0` errors, `15.027s`) |
| `@SpringBootTest` DB Integration Tests | `mvn test -pl backend -Dtest=JenkinsCiCdIntegrationWorkflowTest` | **BLOCKED BY ENVIRONMENT** (Pre-existing Flyway V1 checksum mismatch on local `openautomate_p03_test`: `-186254898` vs `2026228956`) |
