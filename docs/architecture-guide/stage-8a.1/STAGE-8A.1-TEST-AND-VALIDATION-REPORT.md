# STAGE-8A.1 — Test and Validation Report

## Automated Checks (`frontend/`)
1. **`npx tsc --noEmit`**: **PASSED** (exit code `0`).
2. **`npm run validate:guide`**: **PASSED** (exit code `0`)
   - `baselineSha`: `23d14c8727fa0b3611dfa4efe021241befb4f086`
   - `stage8.totalEntries`: `43`
   - `stage8.precedenceModels`: `6`
   - `stage8.dependencyEdges`: `22`
   - `stage8.uniqueSourceRefs`: `82`
   - `stage8.uniqueTestRefs`: `13`
   - `uniquePathsVerifiedAtSha`: `375`
3. **`npx vitest run --testTimeout=15000`**: **PASSED** (exit code `0`)
   - `Test Files`: `70 passed (70)`
   - `Tests`: `506 passed (506)`
   - Includes `src/test/Stage8ConfigurationExplorer.test.tsx` verifying the Worker 3-lane model (`prec-worker`) and Spring Boot active/bypass/derived separation (`prec-backend`).
4. **`npm run build`**: **PASSED** (exit code `0`, `2380 modules transformed`, `✓ built in 9.97s`).
5. **`node scripts/audit-production-assets.mjs`**: **PASSED** (exit code `0`)
   - `totalFiles`: `45` (`39` text, `6` binary, `0` source maps)
   - `totalGenuineExposures`: `0`
   - `totalUnresolved`: `0`

## Infrastructure Verification
- `git diff docker/docker-compose.yml` confirmed only the 2 stale comment lines above `openautomate-redis-cache` were updated in Stage 8A.1; zero runtime settings were altered.
- Read-only SSH verification against the deployed VM (`egov-oam.pune.cdac.in`) confirmed cgroup v2 `memory.max=805306368` (`768 MiB`) and live Redis `INFO memory` / `CONFIG GET` / `INFO persistence`.
