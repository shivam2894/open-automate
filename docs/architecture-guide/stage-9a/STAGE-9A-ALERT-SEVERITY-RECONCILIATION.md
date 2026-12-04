# STAGE-9A — Alert Severity Reconciliation (Audit A)

## Summary
- **Canonical YAML (`docker/observability/prometheus/rules/alert_rules.yml`):** `20` alert rules total — **`11` CRITICAL**, **`9` WARNING** (verified against current source).
- **Stage 9 Metadata (`frontend/src/data/architecture-guide/observability/observabilityRelationships.ts`):** `20` alert rules — **`11` CRITICAL**, **`9` WARNING** (100% match with YAML; zero transcription errors).
- **UI & Validation (`AlertingRulesExplorer.tsx`, `observabilityValidation.ts`):** Dynamically computes counts (`11 CRITICAL`, `9 WARNING`) from `ALERT_RULES`.

## Full 20-Alert Reconciliation Table
| # | Alert Name | YAML Severity | Metadata (`observabilityRelationships.ts`) | Phase A Report List | Disposition |
|---:|---|---|---|---|---|
| 1 | `WorkerHeartbeatLost` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 2 | `ExecutionQueueBacklog` | `WARNING` | `WARNING` | `WARNING` | Match |
| 3 | `OutboxRelayOldestMessageAgeWarning` | `WARNING` | `WARNING` | `WARNING` | Match |
| 4 | `OutboxRelayOldestMessageAgeCritical` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 5 | `OutboxDeadLetterSpike` | `WARNING` | `WARNING` | `WARNING` | Match |
| 6 | `DLQArchivalFailure` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 7 | `DLQMessagesAccumulating` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 8 | `RabbitMQMemoryAlarm` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 9 | `PostgresConnectionPoolExhausted` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 10 | `PostgresDeadlockDetected` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 11 | `ExecutionHighFailureRate` | `WARNING` | `WARNING` | `WARNING` | Match |
| 12 | `StorageAuthorityUnresponsive` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 13 | `RedisInstanceDown` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 14 | `AlloyTelemetryPipelineDropping` | `WARNING` | `WARNING` | `WARNING` | Match |
| 15 | `HostDiskSpaceCritical` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 16 | `ControlPlaneClusterDegraded` | `WARNING` | `WARNING` | `WARNING` | Match |
| 17 | `ControlPlaneQuorumLost` | `CRITICAL` | `CRITICAL` | `CRITICAL` | Match |
| 18 | `ControlPlaneInventoryUnavailable` | `WARNING` | `WARNING` | `WARNING` | Match |
| 19 | `WorkerCapacityTelemetryDisappeared` | `WARNING` | `WARNING` | `WARNING` | Match |
| 20 | `RabbitMQUnmatchedQueueDetected` | `WARNING` | `WARNING` | `WARNING` | Match |

## Finding
- **Finding ID:** `F9A-01`
- **Severity:** `LOW`
- **Exact File Paths:** `docs/architecture-guide/stage-9/STAGE-9-OBSERVABILITY-REPOSITORY-INVESTIGATION.md:19`, `docs/architecture-guide/stage-9/STAGE-9-RECORDING-AND-ALERT-RULE-INVENTORY.md:33`
- **Relevant Symbol/Heading:** Alert rule severity summary text
- **Evidence:** Both Phase A documents state `12 CRITICAL, 8 WARNING` in their summary headers, whereas `alert_rules.yml` (and the 20-item list inside `STAGE-9-RECORDING-AND-ALERT-RULE-INVENTORY.md`) actually has `11` CRITICAL and `9` WARNING.
- **Expected Documentation:** `20` alert rules (`11 CRITICAL, 9 WARNING`).
- **Actual Documentation:** `12 CRITICAL, 8 WARNING` in the two Phase A docs.
- **Impact:** Minor documentation summary contradiction; Stage 9 metadata, UI, and exit reports already reflect `11 CRITICAL, 9 WARNING`.
- **Recommended Correction:** Update those two summary lines in the Phase A docs to `11 CRITICAL, 9 WARNING`.
- **Action Type:** Documentation only (not implemented during read-only audit).
