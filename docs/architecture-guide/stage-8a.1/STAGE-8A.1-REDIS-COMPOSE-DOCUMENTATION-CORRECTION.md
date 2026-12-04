# STAGE-8A.1 — Redis Compose Documentation Correction

## Objective
Correct the stale header comment above `openautomate-redis-cache` in `docker/docker-compose.yml` without modifying any runtime setting.

## Before / After Comparison (`docker/docker-compose.yml:620-625`)

**Before:**
```yaml
  # ----------------------------------------------------------------------------
  # 8. Redis Cache (allkeys-lru, Non-Persistent, Port 6379)
  # Reconciliation: Container limit raised from Phase 09 §6 1280M -> 2560M so
  #                 docker/redis-cache.conf maxmemory 2048mb cannot cause OOM kill.
  # ----------------------------------------------------------------------------
```

**After:**
```yaml
  # ----------------------------------------------------------------------------
  # 8. Redis Cache (allkeys-lru, Non-Persistent, Port 6379)
  # Note: Container deploy.resources.limits.memory is 768M while
  #       docker/redis-cache.conf sets maxmemory 2048mb (see Stage 8A.1 audit).
  # ----------------------------------------------------------------------------
```

## Runtime Settings Verification
- `git diff docker/docker-compose.yml` confirms **zero** runtime values were altered (`deploy.resources.limits.memory: 768M`, `reservations.memory: 256M`, `redis-cache.conf`, `redis-state.conf`, eviction policies, and AOF settings are completely unchanged).
