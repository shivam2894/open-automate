# STAGE-7-INFRASTRUCTURE-AND-NGINX-SECURITY

| Control | Enforcement File | Class/Method/Endpoint | Test Reference | Evidence Status |
|---|---|---|---|---|
| Nginx TLS & Security Headers | `docker/nginx/conf.d/default.conf` | `TLSv1.2 TLSv1.3`, `nosniff`, `SAMEORIGIN` | — | Implemented (runtime verification required) |
| Edge `/actuator/` & Webhook Blocks | `docker/nginx/conf.d/default.conf` | `return 403` | `AlertmanagerWebhookControllerTest.java` | Implemented and verified |
| `auth_request` Dev Admin Gate | `docker/nginx/conf.d/default.conf`, `AuthController.java` | `/api/v1/auth/verify-dev-admin` | — | Implemented |
| Portainer `9000:9000` & `docker.sock` | `docker/docker-compose.yml` | `openautomate-portainer` | `AdminPortainerConsolePage.test.tsx` | Operational action required (`F7-01`) |
| RabbitMQ Static Basic Auth in Nginx | `docker/nginx/conf.d/default.conf` | `/rabbitmq/` | `AdminRabbitMqConsolePage.test.tsx` | Operational action required (`F7-02`) |
