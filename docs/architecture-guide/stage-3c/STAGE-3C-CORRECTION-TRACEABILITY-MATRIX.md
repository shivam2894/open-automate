# Stage 3C Correction Traceability Matrix

**Stage:** 3C — Engineering Corrections, Hardening & Regression Verification

| Stage 3B ID | Priority | Problem | Files Changed | Regression Test / Check | Final Status |
| --- | --- | --- | --- | --- | --- |
| `F-A-01` | P1 | Same-mount user-switch `localStorage` leak | `OnboardingPathSection.tsx` | Same-mount Scenarios A–E in `ArchitectureGuidePage.test.tsx` | **RESOLVED** |
| `F-A-02` | P2 | `feat-auth-rbac` claimed JWT instead of `JSESSIONID` | `featureCatalog.ts` | `F-A-02` assertion in `ArchitectureGuidePage.test.tsx` | **RESOLVED** |
| `F-A-03` | P2 | No URL deep-linking / history support | `ArchitectureGuidePage.tsx`, `FeatureCatalogSection.tsx` | `F-A-03` Vitest + `verify_stage3c.mjs` Back/Forward | **RESOLVED** |
| `F-A-04` | P2 | No `ErrorBoundary` around `React.lazy` `<Suspense>` | `ChunkErrorBoundary.tsx`, `ArchitectureGuidePage.tsx`, `ArchitectureExplorerSection.tsx` | `F-A-04` test in `ArchitectureGuidePage.test.tsx` | **RESOLVED** |
| `F-A-05` | P2 | Root barrel `index.ts` re-exported `featureCatalog.ts` | `index.ts`, `FeatureCatalogSection.tsx`, `ArchitectureGuidePage.test.tsx` | `npm run build` chunk isolation check | **RESOLVED** |
| `F-A-06` | P2 | Runtime-only validation; no CI/baseline-SHA check | `scripts/validate-architecture-guide.mjs`, `package.json` | `npm run validate:guide` (`179/179` paths at SHA) | **RESOLVED** |
| `F-A-07` | P3 | Animated edges ignored `prefers-reduced-motion` | `ArchitectureFlowCanvas.tsx` | `verify_stage3c.mjs` (`0/8` animated edges under reduce) | **RESOLVED** |
| `F-A-08` | P3 | Unmemoized `componentMap` in `FeatureDetailView` | `FeatureDetailView.tsx` | `FeatureDetailView` tests in `ArchitectureGuidePage.test.tsx` | **RESOLVED** |
| `F-A-09` | P3 | Monolithic `architectureData.ts` (`1,667` lines) | `architectureComponents.ts`, `architectureRelationships.ts`, `architectureViews.ts`, `architectureData.ts` | `npm run validate:guide` + Vitest count parity | **RESOLVED** |
| `F-A-10` | P4 | Internal hostnames/IPs in `ArchitectureGuidePage` chunk | Read-only dist inspection | Documented in `STAGE-3C-SECURITY-EXPOSURE-REVIEW.md` | **REVIEWED (DEFERRED REMEDIATION)** |
| `F-B-01` | P2 | Global `AppLayout` mobile sidebar collapse | Excluded by Stage 3C scope | — | **EXCLUDED** |
| `F-B-02` | P3 | `npm run lint` aliases `tsc --noEmit` | Excluded by Stage 3C scope | — | **EXCLUDED** |
| `F-C-01` | P4 | Backend webhook/bootstrap `permitAll` | Excluded by Stage 3C scope | — | **EXCLUDED** |
