# STAGE-8A — Docker Compose Configuration Resolution Audit

## Scope
Audit of Concern 1: Docker Compose configuration precedence model in Stage 8 (`prec-docker-compose`).

## Findings
The original Stage 8 model collapsed distinct Docker Compose mechanisms into a single linear override chain. In reality, `docker/docker-compose.yml` uses three separate configuration mechanisms:

1. **Compose Variable Interpolation (`${VAR}` / `${VAR:-default}`):**
   - Resolved by Docker Compose CLI at compose-parse time from shell environment, `--env-file`, and `.env` in the compose directory.
   - Governs container image tags, port bindings, resource limits, and interpolated `environment:` values.
2. **Container Runtime Environment Injection (`environment:` / `env_file:`):**
   - Injected into each container's PID 1 environment (`OPENAUTOMATE_*`, `SPRING_PROFILES_ACTIVE`, `JAVA_OPTS`, `PLAYWRIGHT_BROWSERS_PATH`).
   - Consumed by the containerized process (e.g., Spring Boot, Worker, PostgreSQL, RabbitMQ, Redis).
3. **Mounted Configuration Volumes (`./redis-cache.conf:/usr/local/etc/redis/redis.conf:ro`, `./nginx/conf.d:/etc/nginx/conf.d:ro`, etc.):**
   - Read directly by the target service inside the container.
   - **Important:** Modifying a Compose `environment:` variable does **not** override a setting inside a mounted `.conf` or `.yml` file unless the service entrypoint explicitly substitutes it or consumes both.

## Correction Applied
- Updated `ConfigPrecedenceModel` in `frontend/src/data/architecture-guide/configuration/configurationTypes.ts` with `mechanismKind: ConfigMechanismKind`.
- Updated `prec-docker-compose` in `frontend/src/data/architecture-guide/configuration/configurationRelationships.ts` to `mechanismKind: 'deployment-composition'`, explicitly separating Compose interpolation, container environment injection, and mounted service configuration files.
- Updated `ConfigResolutionWalkthrough.tsx` to render the `mechanismKind` badge alongside `productArea`.
