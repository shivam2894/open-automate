# STAGE-8A — Nginx Configuration Model Audit

## Scope
Audit of Concern 2: Nginx configuration, TLS certificates, and `auth_request` grouping in Stage 8 (`prec-nginx`).

## Findings
Stage 8 previously presented Nginx `default.conf`, TLS certificate mounts, and `auth_request` subrequests as a single precedence chain. These are three independent mechanisms that do not override one another:

1. **Static Ingress & Proxy Rules (`docker/nginx/conf.d/default.conf`, mounted `:ro`):**
   - Defines server blocks, upstream proxy targets, `client_max_body_size 100M`, security headers, and `/api/v1` + WebSocket upgrade routing.
2. **Mounted TLS Certificate Volumes:**
   - Supplies X.509 certificate and private key files from host/volume mounts referenced by `ssl_certificate` / `ssl_certificate_key`.
3. **Dynamic Per-Request `auth_request` Subrequest:**
   - Executes at HTTP request time against the backend authorization endpoint before proxying protected administrative consoles (e.g., Grafana, RabbitMQ, Portainer). It is runtime request-time enforcement, not static configuration precedence.

## Correction Applied
- Separated `prec-nginx` in `configurationRelationships.ts` under `mechanismKind: 'reverse-proxy-routing'` with explicit layers distinguishing static `default.conf`, mounted TLS volumes, and runtime `auth_request` subrequests.
