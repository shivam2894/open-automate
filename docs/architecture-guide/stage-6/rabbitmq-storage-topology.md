# RabbitMQ Storage & Messaging Topology

## Exchanges & Quorum Queues
- **7 static durable exchanges** (direct/topic) and **7 static platform Quorum queues** (`x-queue-type: quorum`).
- **Dynamic per-worker queues:** `RabbitMqTopologyConfiguration.declareWorkerQueues(...)` declares **2 additional Quorum queues per active worker** (`openautomate.execution.worker.<workerId>` and `openautomate.control.worker.<workerId>`).

## Durability & Delivery Guarantees
- **Transactional Outbox:** `OutboxRelayService` polls `transactional_outbox` and publishes with RabbitMQ Publisher Confirms (`CORRELATED`).
- **Idempotent Inbox:** `ControlPlaneInboxConsumer` uses `ackMode = MANUAL` and records processed message IDs in `control_plane_inbox` (at-least-once delivery with idempotent consumer deduplication).
- **Dead-Letter Queue:** Poison messages exceeding delivery limit route to `openautomate.dead-letter.direct` → `queue.platform.dead-letter`.
- **DLQ Evidence Encryption:** `DlqEvidenceService` encrypts dead-lettered payloads using AES-256-GCM before storing in `dlq_archive_records` (protected by `trg_protect_dlq_original_evidence` and `trg_prevent_dlq_deletion`).
