# STAGE-8A — Redis Memory Consistency Audit

## Scope
Audit of Concern 6: Redis Cache `maxmemory 2048mb` vs Docker Compose container memory limit `768M` (and Redis State `1024mb` vs `768M`).

## Verified Repository Evidence
1. **Redis Cache (`openautomate-redis-cache`):**
   - `docker/redis-cache.conf:12-13`: `maxmemory 2048mb`, `maxmemory-policy allkeys-lru`, persistence disabled (`save ""`, `appendonly no`).
   - `docker/docker-compose.yml:622-623`: Header comment claims `2560M` limit / `2048mb` maxmemory.
   - `docker/docker-compose.yml:657`: Actual `deploy.resources.limits.memory: 768M`.
2. **Redis State (`openautomate-redis-state`):**
   - `docker/redis-state.conf:12-13`: `maxmemory 1024mb`, `maxmemory-policy noeviction`, AOF enabled (`appendonly yes`, `appendfsync everysec`).
   - `docker/docker-compose.yml:698-699`: Actual `deploy.resources.limits.memory: 768M`.
3. **Total Compose Limits:**
   - Sum of container memory limits across `docker/docker-compose.yml` is `22,400M`. Live VM RAM capacity is not verifiable from repository files alone.

## Risk & Engineering Assessment
- When Redis `maxmemory` exceeds the container cgroup memory limit (`2048mb > 768M` and `1024mb > 768M`), Redis will not trigger `allkeys-lru` eviction or `noeviction` OOM responses before the Linux kernel cgroup OOM killer terminates the Redis process (especially on `redis-state` during AOF rewrite `fork()`).
- **Why `docker-compose.yml` was NOT modified blindly:** Increasing container limits without verifying live VM host RAM capacity risks overcommitting host memory.

## Disposition & Recommendation
- Added `cfg-redis-cache-maxmemory` and `cfg-redis-state-maxmemory` to `configurationCatalog.ts` with `evidenceStatus: 'partially-verified'` documenting the exact mismatch.
- **Recommended action once live VM RAM is verified:** Either size `redis-cache.conf` `maxmemory` to `<= 576mb` (75% of `768M`) and `redis-state.conf` `maxmemory` to `<= 512mb` (leaving headroom for AOF rewrite), OR raise Compose container limits to `2560M` / `1536M` if host RAM permits.
