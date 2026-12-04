# STAGE-8-FRONTEND-AND-INFRASTRUCTURE-CONFIGURATION

## Frontend (Vite SPA) & MV3 Extension
- **Build-time vs Runtime:** `VITE_REPO_BLOB_URL`, `VITE_LOCAL_WORKSPACE_ROOT` (strictly disabled when `!import.meta.env.DEV`), and `import.meta.env.DEV` are statically replaced at `vite build` time and cannot be changed post-build.
- **Runtime API:** `frontend/src/api/client.ts` uses relative `/api/v1` (proxied by Vite to `localhost:8080` in dev, and by Nginx in production).
- **Extension:** `extension/src/common/constants.ts` defines build-time bounds (`PAIRING_CHALLENGE_TTL_MS = 60_000`, `MAX_RECORDED_STEPS = 500`, `MAX_MESSAGE_PAYLOAD_BYTES = 65_536`), while pairing and session state persist in `chrome.storage.local` / `chrome.storage.session`.

## Infrastructure, Nginx & Observability
- `docker/docker-compose.yml` maps environment variables into `openautomate-control-plane`, `openautomate-worker-1..3`, `postgres`, `rabbitmq`, `redis-cache` (`6379`), `redis-state` (`6380`), and observability services.
- `docker/nginx/conf.d/default.conf` sets `client_max_body_size 100M`, TLSv1.2/1.3, `auth_request /api/v1/auth/verify-dev-admin` on `/grafana/`, `/rabbitmq/`, `/portainer/`.
- Observability retention: Loki `14d`, Tempo `168h` (`7d`), Prometheus `35d`.
- Noted config discrepancy in `docker-compose.yml` L622–623: `redis-cache.conf` sets `maxmemory 2048mb` while Compose caps `openautomate-redis-cache` container memory at `768M`.
