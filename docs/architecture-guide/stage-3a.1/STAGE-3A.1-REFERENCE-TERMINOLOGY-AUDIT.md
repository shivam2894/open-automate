# Stage 3A.1 Reference Terminology Audit

**Stage:** 3A.1 — Final Metrics & Terminology Reconciliation

---

## 1. Terminology Correction

Calling all `170` unique entries "unique path/symbol pairs" is imprecise because `FeatureTestRef` entries represent test suites identified by `suiteName` rather than implementation `SourceReference` symbols.

**Standardized Terminology:**
- **170 unique source/test reference identities**, composed of:
  - **138 unique implementation/configuration source-reference identities** (`SourceReference`)
  - **32 unique test-reference identities** (`FeatureTestRef`)

## 2. Canonical Deduplication Key

In `computeFeatureCatalogReferenceMetrics` (`frontend/src/data/architecture-guide/validation.ts`), every reference is normalized to:

```text
${path}::${symbol_or_suiteName}::${referenceType}
```

- For `SourceReference`: uses `ref.path`, `ref.symbol ?? ''`, and `ref.referenceType` (`component`, `service`, `controller`, `entity`, `migration`, `config`, `entry-point`).
- For `FeatureTestRef`: uses `testRef.path`, `testRef.suiteName`, and `'test'`.

No defect was found in the deduplication algorithm; no application code change was required.
