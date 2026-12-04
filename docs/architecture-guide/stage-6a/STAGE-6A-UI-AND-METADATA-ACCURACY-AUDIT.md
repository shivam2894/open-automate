# STAGE-6A-UI-AND-METADATA-ACCURACY-AUDIT

**Classification:** `VERIFIED`  
**Inspected Files:**
- `frontend/src/data/architecture-guide/database-storage/*.ts`
- `frontend/src/components/admin/architecture/database-storage/*.tsx`
- `frontend/src/pages/admin/ArchitectureGuidePage.tsx`
- `frontend/scripts/validate-architecture-guide.mjs`

## UI & Metadata Checklist
- **All 40 tables discoverable:** Yes (`SchemaExplorer.tsx` searches & filters all `40` tables, `601` columns, `48` indexes).
- **ER relationships & enforcement:** Yes (`EntityRelationshipExplorer.tsx` renders domain-filtered `@xyflow/react` graphs for all `75` unique SQL FKs with enforcement badges and a `Textual ER Equivalent` toggle).
- **Flyway & Entities:** Yes (`MigrationExplorer.tsx` and `EntityRepositoryExplorer.tsx` accurately distinguish `JpaRepository` vs. `JdbcTemplate` services and 7-tier lock ordering).
- **Redis Cache vs. State:** Yes (`RedisStorageExplorer.tsx` distinguishes port `6379` `allkeys-lru` no persistence vs. port `6380` `noeviction` AOF `everysec`, `8` key patterns, and `openautomate:pubsub:execution:*`).
- **RabbitMQ Static vs. Dynamic:** Yes (corrected in `RabbitMqStorageExplorer.tsx` and `DatabaseStorageSection.tsx` to distinguish `7` static queues from `+2` dynamic per-worker queues).
- **Verification Scope (`uniquePathsVerifiedAtSha: 309`):**
  - `309` is the **combined** count of unique repository paths across Stages 1–6 verified via `git cat-file -e 23d14c8727fa0b3611dfa4efe021241befb4f086:<path>`.
  - Stage 6 specifically contributes `106` unique `SourceReference` entries and `11` unique `TestReference` paths.
