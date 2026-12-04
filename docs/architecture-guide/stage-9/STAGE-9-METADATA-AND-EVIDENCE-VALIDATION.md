# STAGE-9 — Metadata and Evidence Validation

## Validation Rules Enforced (`observabilityValidation.ts` & `validate-architecture-guide.mjs`)
- Unique IDs across all 13 observability entity collections.
- Unique Grafana dashboard UIDs (`oam-exec-slo` through `oam-tenant-quotas`).
- Valid metric-to-dashboard, metric-to-alert, recording-rule, and troubleshooting references.
- Enforces `openautomate_worker_telemetry_drops_total` remains `exportStatus: 'not-exported'`.
- Rejects unsupported `runtime-verified` claims on metric entries without live Prometheus evidence.
- Rejects private IPv4 literals, internal hostnames (`cdac.in`), and credential literals.
- Verifies all `140` unique Stage 9 source references and `4` backend test references against `STAGE_0_BASELINE_SHA` (`23d14c8727fa0b3611dfa4efe021241befb4f086`).
