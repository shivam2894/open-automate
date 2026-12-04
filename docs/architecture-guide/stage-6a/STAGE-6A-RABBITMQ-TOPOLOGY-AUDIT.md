# STAGE-6A-RABBITMQ-TOPOLOGY-AUDIT

**Finding ID:** `F6-05`  
**Severity:** Medium (Static vs. Dynamic Queue Scope)  
**Classification:** `VERIFIED` (after Stage 6A UI & doc clarification)  
**Source File:** `backend/src/main/java/com/openautomate/config/messaging/RabbitMqTopologyConfiguration.java` (L26–L318)

## Findings
1. **7 Static Durable Exchanges (`RabbitMqTopologyConfiguration.java` L26–32, L75–108):**
   - `openautomate.worker.registration` (direct)
   - `openautomate.worker.dispatch` (direct)
   - `openautomate.execution.control` (topic)
   - `openautomate.execution.events` (topic)
   - `openautomate.scheduler.topic` (topic)
   - `openautomate.background.direct` (direct)
   - `openautomate.dead-letter.direct` (direct)
2. **7 Static Platform Quorum Queues (`L37–43, L114–236`):**
   - `queue.controlplane.worker-registration` (`x-delivery-limit: 5`, `x-single-active-consumer: true`)
   - `queue.controlplane.worker-lifecycle`
   - `queue.controlplane.execution-telemetry`
   - `queue.controlplane.execution-terminal`
   - `queue.scheduler.triggers`
   - `queue.background.tasks`
   - `queue.platform.dead-letter` (`x-overflow: reject-publish`)
3. **Dynamic Per-Worker Queues (`L241–307`):**
   - `declareWorkerQueues(RabbitAdmin admin, String workerId)` dynamically declares **2 additional Quorum queues per active Grid worker**:
     - `openautomate.execution.worker.<workerId>` (`x-delivery-limit: 3`, `x-single-active-consumer: true`)
     - `openautomate.control.worker.<workerId>` (`x-delivery-limit: 3`, `x-single-active-consumer: true`)
   - Therefore, the reported `7` queues represent **only the statically configured platform queues**, excluding the `2 * N` dynamically declared per-worker queues.
4. **Delivery Semantics:**
   - Uses `OutboxRelayService` (`transactional_outbox`) + Publisher Confirms (`CORRELATED`), `ControlPlaneInboxConsumer` (`ackMode = MANUAL` + `control_plane_inbox` deduplication), and DLX routing (`openautomate.dead-letter.direct` → `queue.platform.dead-letter`).
   - This provides **at-least-once delivery with idempotent consumer deduplication** (NOT exactly-once delivery).

## Remediation Applied
- Updated `RabbitMqStorageExplorer.tsx`, `DatabaseStorageSection.tsx`, and `docs/architecture-guide/stage-6/rabbitmq-storage-topology.md` to explicitly distinguish `7` static platform Quorum queues from `+2` dynamic per-worker Quorum queues, and use exact table names (`transactional_outbox`, `control_plane_inbox`, `dlq_archive_records`).
