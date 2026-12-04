# Redis Storage Topology

OpenAutomate isolates ephemeral caching from durable coordination state using **two separate Redis instances**:

1. **Redis Cache (`6379`)**
   - **Eviction Policy:** `allkeys-lru`
   - **Persistence:** Disabled (ephemeral cache only)
   - **Purpose:** Short-lived API/query caching and rate-limit counters.

2. **Redis State & Pub/Sub (`6380`)**
   - **Eviction Policy:** `noeviction`
   - **Persistence:** AOF `everysec`
   - **Purpose:** Execution live state, cancellation signals, worker heartbeats, and real-time log/status streaming via Pub/Sub.

## Key Findings
- **Zero `@Cacheable` / `@CacheEvict` usage:** All Redis access uses explicit `StringRedisTemplate` services.
- **8 verified key patterns** documented with data type, TTL, owner service, and fallback behavior.
- **Pub/Sub channel:** `openautomate:pubsub:execution:*` fans out live execution events to SSE/WebSocket subscribers.
