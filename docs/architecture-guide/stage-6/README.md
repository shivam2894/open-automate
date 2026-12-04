# Stage 6 — Database & Storage Explorer

**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  

## Summary
Stage 6 implements the interactive **Database & Storage Explorer** in the OpenAutomate Architecture & Engineering Guide (`?tab=storage`), covering:
- **PostgreSQL 18.3** (`40` tables, `601` columns, `75` unique SQL foreign keys, `48` indexes, `5` triggers) managed by Flyway (`V1__init_openautomate_platform.sql`) and Hibernate (`ddl-auto: validate`, `open-in-view: false`).
- **JPA & JdbcTemplate Access Layer** (`40` `@Entity` classes, `40` `JpaRepository` interfaces, `9` `JdbcTemplate` / `NamedParameterJdbcTemplate` services, deterministic 7-tier lock ordering, `FOR UPDATE SKIP LOCKED`, `clock_timestamp()`).
- **Dual Redis Topology**: Cache (`6379`, `allkeys-lru`, persistence disabled) vs. State & Pub/Sub (`6380`, `noeviction`, AOF `everysec`), `8` verified key patterns, and `openautomate:pubsub:execution:*` Pub/Sub channel.
- **RabbitMQ Quorum Messaging**: `7` durable exchanges, `7` Quorum queues, `OutboxRelayService` Publisher Confirms (`CORRELATED`), `ControlPlaneInboxConsumer` (`ackMode = MANUAL`), and `DlqEvidenceService` AES-256-GCM encryption.
- **Artifact & File Storage**: `6` artifact categories, `LOCAL` vs. `CENTRALIZED` default, atomic `.tmp` staging + `Files.move`, SHA-256 checksums, `10 MiB` / `100 MiB` size caps, `60m` temp cleanup, and `6h` `ArtifactStorageReconciliationTask`.

## Report Index
- [database-schema-inventory.md](./database-schema-inventory.md)
- [entity-repository-mapping.md](./entity-repository-mapping.md)
- [flyway-migration-audit.md](./flyway-migration-audit.md)
- [redis-storage-topology.md](./redis-storage-topology.md)
- [rabbitmq-storage-topology.md](./rabbitmq-storage-topology.md)
- [artifact-storage-architecture.md](./artifact-storage-architecture.md)
- [data-retention-and-cleanup.md](./data-retention-and-cleanup.md)
- [verification-report.md](./verification-report.md)
