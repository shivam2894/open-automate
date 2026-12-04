# STAGE-8A.1 — Redis Runtime Memory Verification

## Evidence Source Classification
**Evidence Source:** **Deployed Target Environment** (verified via read-only SSH inspection of the running Docker Compose stack on `egov-oam.pune.cdac.in`, AlmaLinux VM). No runtime configuration values or Redis settings were modified (`FLUSHALL`, `FLUSHDB`, and `CONFIG SET` were not executed).

## D1. Target Environment
- **Host Memory (`free -m`):** Total `15727 MiB`, Used `5794 MiB`, Free `1329 MiB`, Buff/Cache `9192 MiB`, Available `9933 MiB`, Swap `32767 MiB` (`15 MiB` used).
- **Running Containers (`docker ps`):**
  - `openautomate-redis-cache` (`redis:7.2-alpine`, Up 7 days, healthy)
  - `openautomate-redis-state` (`redis:7.2-alpine`, Up 7 days, healthy)

## D2. Effective Container Memory Limits (`docker inspect` & Cgroup v2)
| Container | Declared Compose Limit | `HostConfig.Memory` | `MemoryReservation` | `MemorySwap` | Cgroup v2 `memory.max` | Cgroup `memory.current` | `docker stats` |
|---|---:|---:|---:|---:|---:|---:|---|
| `openautomate-redis-cache` | `768M` | `805306368` (768 MiB) | `268435456` (256 MiB) | `1610612736` (1536 MiB) | `805306368` (768 MiB) | `9539584` (~9.1 MiB) | `8.285MiB / 768MiB (1.08%)` |
| `openautomate-redis-state` | `768M` | `805306368` (768 MiB) | `268435456` (256 MiB) | `1610612736` (1536 MiB) | `805306368` (768 MiB) | `10383360` (~9.9 MiB) | `9.051MiB / 768MiB (1.18%)` |

**Conclusion:** Docker Compose **is** enforcing the `768 MiB` (`805306368` bytes) cgroup v2 memory limit on both containers.

## D3. Live Redis Memory & Persistence Behavior
- **`openautomate-redis-cache` (Port `6379`):**
  - `CONFIG GET maxmemory`: `2147483648` (`2.00G` / `2048 MB`)
  - `CONFIG GET maxmemory-policy`: `allkeys-lru`
  - `used_memory`: `1129288` (`1.08M`), `used_memory_rss_human`: `12.98M`, `used_memory_peak_human`: `1.13M`, `mem_fragmentation_ratio`: `12.47` (idle baseline RSS overhead)
  - `aof_enabled`: `0`, `rdb_bgsave_in_progress`: `0`, `aof_rewrite_in_progress`: `0`
- **`openautomate-redis-state` (Port `6380`):**
  - `CONFIG GET maxmemory`: `1073741824` (`1.00G` / `1024 MB`)
  - `CONFIG GET maxmemory-policy`: `noeviction`
  - `used_memory`: `1567600` (`1.49M`), `used_memory_rss_human`: `13.03M`, `used_memory_peak_human`: `1.96M`, `mem_fragmentation_ratio`: `8.93` (idle baseline RSS overhead)
  - `aof_enabled`: `1`, `aof_rewrite_in_progress`: `0`, `aof_current_size`: `40023` (~39 KiB), `aof_base_size`: `0`

## D4. Risk Assessment
1. **Cache Redis (`openautomate-redis-cache`):**
   - **Discrepancy confirmed at runtime:** Configured `maxmemory` (`2.00G`) exceeds the enforced cgroup `memory.max` (`768 MiB`).
   - **Immediate risk:** Low under observed workload (`1.08M` used, `1.08%` of `768 MiB`).
   - **Risk under cache growth:** Redis cannot reach `2.00G` before hitting `768 MiB` cgroup limit, so `allkeys-lru` eviction will not trigger before cgroup memory exhaustion / swap pressure (`MemorySwap = 1536 MiB`).
2. **State Redis (`openautomate-redis-state`):**
   - **Discrepancy confirmed at runtime:** Configured `maxmemory` (`1.00G`) exceeds the enforced cgroup `memory.max` (`768 MiB`).
   - **Immediate risk:** Low under observed workload (`1.49M` used, `1.18%` of `768 MiB`, AOF `40023` bytes).
   - **Risk under state growth:** Because `maxmemory-policy` is `noeviction` and `aof_enabled=1`, growing toward `768 MiB` combined with AOF rewrite `fork()` copy-on-write overhead could trigger cgroup OOM before `1.00G` `noeviction` rejects writes.

## D5. Sizing & Measurement Plan (No Unvalidated Changes Applied)
- No runtime settings were changed.
- With `9933 MiB` available host RAM on the deployed VM and `1.08M` / `1.49M` current Redis usage, either:
  - **Option A (keep `768 MiB` container limits):** Lower `redis-cache.conf` `maxmemory` below `768 MiB` (after measuring peak load cache working set) so `allkeys-lru` engages before cgroup pressure, and lower `redis-state.conf` `maxmemory` below `768 MiB` with AOF `fork()` headroom.
  - **Option B (keep `2048mb` / `1024mb` `maxmemory`):** Raise Compose container limits in a planned maintenance change after validating peak concurrent execution + worker memory budgets against the `15727 MiB` host RAM.
- **Rollback:** Revert `docker/redis-*.conf` or `docker/docker-compose.yml` and recreate only the affected Redis container.
