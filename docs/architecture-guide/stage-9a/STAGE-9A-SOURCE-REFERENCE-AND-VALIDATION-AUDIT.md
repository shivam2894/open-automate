# STAGE-9A — Source Reference & Validation Integrity Audit (Audit G)

## Verified Counts & Definitions (`npm run validate:guide`)
| Metric | Value | Scope | Computation | Verified Against |
|---|---:|---|---|---|
| Observability components | `13` | Stage 9 | Dynamic (`OBSERVABILITY_COMPONENTS.length`) | `observabilityValidation.ts` |
| Metric entries | `14` | Stage 9 | Dynamic (`METRIC_DEFINITIONS.length`) | `observabilityValidation.ts` |
| Grafana dashboards | `14` | Stage 9 | Dynamic (`GRAFANA_DASHBOARDS.length`) | `observabilityValidation.ts` |
| Recording rules | `27` | Stage 9 | Dynamic (`RECORDING_RULES.length`) | `observabilityValidation.ts` |
| Alert rules | `20` | Stage 9 | Dynamic (`ALERT_RULES.length`) | `observabilityValidation.ts` |
| Troubleshooting scenarios | `16` | Stage 9 | Dynamic (`TROUBLESHOOTING_SCENARIOS.length`) | `observabilityValidation.ts` |
| Unique Stage 9 source refs | `140` | Stage 9 | Dynamic deduplicated `path:start-end` | `observabilityValidation.ts` |
| Unique Stage 9 test refs | `4` | Stage 9 | Dynamic deduplicated `path:suiteName` | `observabilityValidation.ts` |
| Unique paths verified at SHA | `410` | Global (Stages 0–9) | `git cat-file -e 23d14c8727fa0b3611dfa4efe021241befb4f086:<path>` | `validate-architecture-guide.mjs` |

## Validation Limitations Identified
- **Finding ID:** `F9A-04`
- **Severity:** `LOW`
- **Exact File Path:** `frontend/scripts/validate-architecture-guide.mjs:247-266` and `frontend/src/data/architecture-guide/observability/observabilityValidation.ts`
- **Evidence:**
  1. `validate-architecture-guide.mjs` verifies file existence at `STAGE_0_BASELINE_SHA` (`23d14c8727fa0b3611dfa4efe021241befb4f086`), not symbol/line-range existence inside each file.
  2. `validateStage9Metadata` does not currently receive `CONFIGURATION_ENTRIES` to validate `relatedConfigIds` cross-links (which allowed `F9A-03` `'cfg-otlp-endpoint'` / `'cfg-management-port'` to pass).
- **Recommended Correction:** Pass `validConfigIds` into `validateStage9Metadata` in a follow-up fix so broken cross-section config IDs fail validation automatically.
- **Action Type:** Validation script enhancement (not implemented during read-only audit).
