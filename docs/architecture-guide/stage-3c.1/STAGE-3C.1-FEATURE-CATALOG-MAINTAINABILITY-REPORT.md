# Stage 3C.1 Feature Catalog Maintainability Report (`F-A-09`)

**Stage:** 3C.1  
**Finding:** `F-A-09` — Feature Catalog Maintainability Assessment

---

## 1. Inspection & Measurements

- **File:** `frontend/src/data/architecture-guide/featureCatalog.ts` (`1,556` lines)
- **Contents:** `14` `FeatureCatalogEntry` definitions (`247` feature-source associations, `170` unique source/test reference identities = `138` `SourceReference` + `32` `FeatureTestRef`, `56` same-feature duplicates, `8` shared identities, `21` repeated cross-feature appearances).
- **Dependencies & Consumers:** Imports only `STAGE_0_BASELINE_SHA` (`sourceLinks.ts`) and `FeatureCatalogEntry` (`types.ts`). Consumed directly by lazy-loaded `FeatureCatalogSection.tsx`, `validate-architecture-guide.mjs`, and `ArchitectureGuidePage.test.tsx` (isolated from `index.ts` root barrel in Stage 3C).

## 2. Decision: **Option B — Retain Single Cohesive Module**

Splitting `featureCatalog.ts` right now is **not justified** because:
1. Unlike `architectureData.ts` (which had 3 distinct entity types: Components, Relationships, Views), `featureCatalog.ts` is a homogeneous `FeatureCatalogEntry[]` array of `14` entries.
2. Splitting `14` entries into 8–14 category/feature files would duplicate imports across micro-files without reducing bundle size (`FeatureCatalogSection` is already a single lazy-loaded `104.72 kB` chunk) or improving validation.
3. All `14` feature IDs, ordering, APIs, DB refs, and Stage 3A.1 metrics remain intact and verified by `npm run validate:guide`.

**Revisit Trigger:** Split `featureCatalog.ts` by `FeatureCategory` only if the catalog grows beyond ~25 features or ~2,500 lines in future stages.
