# STAGE-8A — Test and Validation Report

## Verification Pipeline Executed (`frontend/`)

1. **`npx tsc --noEmit`**: **PASSED** (exit code `0`, 0 TypeScript errors).
2. **`npm run validate:guide`**: **PASSED**
   - `baselineSha`: `23d14c8727fa0b3611dfa4efe021241befb4f086`
   - `stage8.totalEntries`: `43` (up from `38`)
   - `stage8.secretEntries`: `6`
   - `stage8.requiredEntries`: `26`
   - `stage8.byProductArea`: `{ backend: 25, worker: 7, frontend: 3, extension: 1, infrastructure: 4, observability: 3 }`
   - `stage8.byEvidenceStatus`: `{ verified-source: 40, partially-verified: 2, runtime-pending: 1 }`
   - `stage8.precedenceModels`: `6` (up from `5`)
   - `stage8.dependencyEdges`: `22`
   - `stage8.uniqueSourceRefs`: `80`
   - `stage8.uniqueTestRefs`: `13`
   - `uniquePathsVerifiedAtSha`: `373`
3. **`npx vitest run --testTimeout=15000`**: **PASSED**
   - `Test Files`: `70 passed (70)`
   - `Tests`: `506 passed (506)`
   - Includes `src/test/Stage8ConfigurationExplorer.test.tsx` verifying the 6 separated `CONFIG_PRECEDENCE_MODELS`, `mechanismKind` badges, and all 5 newly added Stage 8A entries (`cfg-exec-allow-local-navigation`, `cfg-redis-cache-maxmemory`, `cfg-redis-state-maxmemory`, `cfg-worker-heartbeat-interval`, `cfg-worker-poll-interval`).
4. **`npm run build`**: **PASSED** (`2380 modules transformed`, `✓ built in 10.29s`).
5. **`node scripts/audit-production-assets.mjs`**: **PASSED**
   - `totalFiles`: `45` (`39` text, `6` binary, `0` source maps)
   - `totalGenuineExposures`: `0`
   - `totalUnresolved`: `0`
