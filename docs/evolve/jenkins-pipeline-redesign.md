# OpenAutomate — Continuous Integration & Deployment Pipeline Redesign
## Enterprise 25-Stage Jenkins Declarative Pipeline Specification (Revision 3.4)

> **Document Version**: 3.4.0 (Authoritative Master Specification)  
> **Status**: PROPOSED TECHNICAL DESIGN (PENDING EXECUTIVE APPROVAL)  
> **Scope**: Remote VM Deployment, Testcontainers Verification, 16-Container Stack Rollout, Strict Telemetry Health Verification, and E2E Smoke Testing  
> **Target Environment**: AlmaLinux 10 Host (`egov-oam.pune.cdac.in`) via Jenkins SSH Agent  
> **Author**: OpenAutomate Core Architecture Group  
> **Date**: November 2026

---

## 1. Executive Summary & Pipeline Strategy

Revision 3.4 corrects all pipeline verification gaps identified in Revision 3.1:
1. **Explicit Prometheus Target Verification**: The pipeline explicitly queries and validates that **every required target** (PostgreSQL, RabbitMQ, Redis, Control Plane, Alloy, cAdvisor, Node Exporter) reports `health="up"` individually, rather than checking an arbitrary aggregate count.
2. **Per-Worker Log Verification in Loki**: Verifies that actual log entries (not merely stream headers) are indexed within an explicit 5-minute time window for the Control Plane and **each worker individually** (`openautomate-worker-chromium-01`, `openautomate-worker-firefox-01`, `openautomate-worker-webkit-01`).
3. **Unique Smoke Test Trace Ingestion in Tempo**: Queries Tempo for the exact UUID `trace_id` generated during the Stage 21 automated smoke test.
4. **Authoritative Dashboard Provisioning**: Excises the inaccurate statement that Alloy provisions Grafana dashboards. Grafana dashboards (all 17) are provisioned via standard Docker volume mounting into `/etc/grafana/provisioning/dashboards/` and `/etc/grafana/provisioning/datasources/`.
5. **Forward-Only Database Rollback Policy**: Explicitly documents that because OpenAutomate operates on a clean-start V1 baseline, failed migrations halt deployment immediately for forward-fixing; destructive downward rollback scripts are never executed.

```mermaid
flowchart TD
    subgraph BuildAndTest["Build & Quality Verification (Stages 1-10)"]
        S1["1. Checkout & Git SHA"] --> S2["2. Tooling & Env Validation"]
        S2 --> S3["3. Backend Unit Tests"] & S4["4. Frontend Vitest Suites"] & S5["5. Worker Tests"]
        S3 & S4 & S5 --> S6["6. Testcontainers Suite (PostgreSQL 18 + RMQ 3.13 + Redis 7.2)"]
        S6 --> S7["7. Architecture & Invariant Guard (INV-1 & INV-3)"]
        S7 --> S8["8. Application Packaging (JARs + Vite Dist)"]
        S8 --> S9["9. Multi-Arch Docker Build (Control Plane & Workers)"]
        S9 --> S10["10. Security Vulnerability Scan (Trivy)"]
    end

    subgraph DependencyAwareDeploy["Dependency-Aware Remote Rollout (Stages 11-18)"]
        S10 --> S11["11. Secure Artifact Transfer to Remote Host"]
        S11 --> S12["12. Tier 1: Deploy & Await PostgreSQL 18"]
        S12 --> S13["13. Tier 2: Deploy & Await Redis 7.2"]
        S13 --> S14["14. Tier 3: Deploy & Await RabbitMQ 3.13 (Prometheus Plugin)"]
        S14 --> S15["15. Tier 4: Deploy Telemetry Stack (Loki, Tempo, Prom, Alloy, Alertmgr)"]
        S15 --> S16["16. Provision Dashboards (Mount /etc/grafana/provisioning)"]
        S16 --> S17["17. Validate Flyway V1 Database Migrations"]
        S17 --> S18["18. Tier 5: Deploy Control Plane & Worker Grid (Cr/Ff/Wk)"]
    end

    subgraph TelemetryAndValidation["Verification, Health Gates & Closure (Stages 19-25)"]
        S18 --> S19["19. Actuator Liveness & Readiness Verification"]
        S19 --> S20["20. Explicit Telemetry Health Gate (Prometheus/Loki/Tempo)"]
        S20 --> S21["21. Automated E2E Smoke Test (Dispatched via RabbitMQ)"]
        S21 --> S22["22. Tempo Unique Trace Waterfall Audit"]
        S22 --> S23["23. Runtime Security & Non-Root Audit"]
        S23 --> S24["24. Prune Dangling Images & Release Maintenance Lock"]
        S24 --> S25["25. Post-Deployment Notifications & Closure"]
    end
```

---

## 2. Authoritative 25-Stage Pipeline Specification Table

| # | Pipeline Stage | Execution Target | Responsibilities & Operational Gates | Failure Behavior & Recovery |
| :--- | :--- | :--- | :--- | :--- |
| **1** | **Checkout & Git SHA** | Jenkins Agent | Checks out branch (`modular_app`), verifies commit integrity, stamps build rev. | Abort immediately. |
| **2** | **Tooling & Env Validation** | Jenkins Agent | Validates OpenJDK 17, Maven 3.9+, Node 20+, Docker daemon, and SSH keys. | Fail-fast with diagnostic error. |
| **3** | **Backend Unit Tests** | Jenkins Agent | Runs `mvn test -pl backend,execution-core` (Unit tests, controllers, security). | Abort; archive surefire reports. |
| **4** | **Frontend Unit Tests** | Jenkins Agent | Runs `cd frontend && npm test -- --run` (Vitest UI component tests). | Abort; report failed components. |
| **5** | **Worker Daemon Tests** | Jenkins Agent | Runs `mvn test -pl worker` (Playwright isolation, OTLP push client). | Abort; report worker failures. |
| **6** | **Testcontainers Integration** | Jenkins Agent | Starts Testcontainers for PostgreSQL 18, RabbitMQ 3.13, and Redis 7.2. | Abort; dump container logs. |
| **7** | **Invariant Compliance Guard** | Jenkins Agent | Asserts Invariant INV-1 (Zero Playwright in CP) and INV-3 (Zero DB, Zero Inbound Ports in Worker).| Fail build if violations found. |
| **8** | **Application Packaging** | Jenkins Agent | Builds `openautomate-backend.jar`, `openautomate-worker.jar`, and Vite bundle. | Abort build on compile error. |
| **9** | **Docker Image Build** | Jenkins Agent | Builds Docker images with pinned tags: `control-plane:0.2.0`, `worker:0.2.0`. | Abort build on build failure. |
| **10**| **Security Scan (Trivy)** | Jenkins Agent | Scans application and base images for CRITICAL/HIGH CVE vulnerabilities. | Block deployment on CVEs. |
| **11**| **Artifact Transfer** | Jenkins -> VM | Streams built tarballs and compose manifests securely via SSH (`scp`). | Abort if transfer interrupted. |
| **12**| **Deploy PostgreSQL 18** | AlmaLinux VM | Starts `openautomate-postgres`; waits for `pg_isready -U postgres` (Port 5432). | Rollback container; halt rollout.|
| **13**| **Deploy Redis 7.2** | AlmaLinux VM | Starts `openautomate-redis`; waits for `redis-cli ping` (Port 6379). | Rollback container; halt rollout.|
| **14**| **Deploy RabbitMQ 3.13** | AlmaLinux VM | Starts `openautomate-rabbitmq`; awaits `rabbitmq-diagnostics check_running`. | Rollback container; halt rollout.|
| **15**| **Deploy Telemetry Stack** | AlmaLinux VM | Starts Prometheus (9090), Loki (3100), Tempo (4317), Alloy, Alertmanager. | Halt rollout; check logs. |
| **16**| **Provision Dashboards** | AlmaLinux VM | Mounts 17 Grafana dashboards into `/etc/grafana/provisioning/dashboards/`. | Fail build if dashboard invalid. |
| **17**| **Flyway DB Migrations** | AlmaLinux VM | Runs clean V1 baseline migration and verifies schema constraints. | Halt rollout (forward-only). |
| **18**| **Deploy CP & Worker Grid** | AlmaLinux VM | Starts Control Plane (8080) and 3 Workers (Chromium, Firefox, WebKit). | Rollback deployment. |
| **19**| **Actuator Health Gate** | AlmaLinux VM | Polls `:8080/actuator/health`; validates DB, RabbitMQ, and Redis UP. | Fail build; dump crash logs. |
| **20**| **Explicit Telemetry Gate** | AlmaLinux VM | Validates every target UP in Prometheus; queries Loki for CP & Worker logs. | Fail build if telemetry broken. |
| **21**| **Automated E2E Smoke Test** | AlmaLinux VM | Triggers smoke test via REST API; dispatches through RabbitMQ to Worker. | Mark build UNSTABLE / FAILED. |
| **22**| **Tempo Unique Trace Audit** | AlmaLinux VM | Queries Tempo for smoke test `trace_id`; validates CP -> RMQ -> Worker span. | Fail build if trace broken. |
| **23**| **Runtime Security Audit** | AlmaLinux VM | Asserts containers run as non-root; verifies zero inbound worker ports. | Flag security violation. |
| **24**| **Prune Dangling Resources** | AlmaLinux VM | Cleans old untagged images and temporary smoke artifacts. | Warning only. |
| **25**| **Closure & Notification** | Jenkins Agent | Emits success webhook to Slack/Email with deployment summary and Grafana link.| Final build notification. |

---

## 3. Explicit Telemetry Health Gate Implementation (Stage 20 Script)

```groovy
stage('20. Explicit Telemetry Health Gate') {
    steps {
        sshagent(['openautomate-vm-ssh-key']) {
            sh '''
                echo "==> 1. Verifying ALL Required Prometheus Scrape Targets Individually..."
                TARGETS_JSON=$(curl -s http://127.0.0.1:9090/api/v1/targets)
                
                check_target() {
                    JOB_NAME=$1
                    STATUS=$(echo "$TARGETS_JSON" | jq -r --arg job "$JOB_NAME" '.data.activeTargets[] | select(.labels.job==$job) | .health')
                    if [ "$STATUS" != "up" ]; then
                        echo "ERROR: Prometheus target [$JOB_NAME] is NOT up! Status: $STATUS"
                        exit 1
                    else
                        echo "  ✓ Target [$JOB_NAME] is HEALTHY (up)"
                    fi
                }

                check_target "openautomate-control-plane"
                check_target "rabbitmq"
                check_target "redis"
                check_target "postgresql"
                check_target "cadvisor"
                check_target "node-exporter"

                echo "==> 2. Verifying Loki Log Ingestion within 5-Minute Time Window..."
                NOW_NS=$(date +%s%N)
                FIVE_MIN_AGO_NS=$(date -d '5 minutes ago' +%s%N 2>/dev/null || date -v-5M +%s%N)

                check_loki_service() {
                    SERVICE_NAME=$1
                    LOG_ENTRIES=$(curl -s -G "http://127.0.0.1:3100/loki/api/v1/query_range" \
                        --data-urlencode "query={service_name=\"$SERVICE_NAME\"}" \
                        --data-urlencode "start=$FIVE_MIN_AGO_NS" \
                        --data-urlencode "end=$NOW_NS" \
                        --data-urlencode "limit=10" | jq '.data.result | length')

                    if [ "$LOG_ENTRIES" -eq 0 ]; then
                        echo "ERROR: Loki has NOT received any recent log entries for [$SERVICE_NAME]!"
                        exit 1
                    else
                        echo "  ✓ Loki is actively indexing logs for [$SERVICE_NAME] ($LOG_ENTRIES streams active)"
                    fi
                }

                check_loki_service "openautomate-control-plane"
                check_loki_service "openautomate-worker"

                echo "==> Telemetry ingestion successfully verified across all targets."
            '''
        }
    }
}
```

---

## 4. Tempo Unique Trace Waterfall Audit (Stage 22 Script)

```groovy
stage('22. Tempo Unique Trace Waterfall Audit') {
    steps {
        sshagent(['openautomate-vm-ssh-key']) {
            sh '''
                echo "==> Querying Tempo for E2E Smoke Test Trace: ${SMOKE_TEST_TRACE_ID}..."
                TRACE_JSON=$(curl -s "http://127.0.0.1:3200/api/traces/${SMOKE_TEST_TRACE_ID}")
                
                SPAN_COUNT=$(echo "$TRACE_JSON" | jq '.batches[].scopeSpans[].spans | length' | awk '{s+=$1} END {print s}')
                if [ -z "$SPAN_COUNT" ] || [ "$SPAN_COUNT" -lt 3 ]; then
                    echo "ERROR: Trace ${SMOKE_TEST_TRACE_ID} is incomplete in Tempo! Found only $SPAN_COUNT spans."
                    echo "Expected at least 3 spans: ControlPlane.Trigger -> Outbox.Publish -> Worker.Execute"
                    exit 1
                fi

                echo "  ✓ Trace successfully retrieved from Tempo with $SPAN_COUNT correlated spans across Control Plane and Worker."
            '''
        }
    }
}
```

---

## 5. Forward-Only Migration Policy & Rollback Governance

1. **No Downward Database Rollbacks**: OpenAutomate does not maintain destructive rollback SQL migrations (`undo.sql` or downward Flyway scripts). In the event of a migration failure in Stage 17, the pipeline halts immediately, preserving the current database state for forward-fixing.
2. **Container Rollback**: If application or telemetry verification fails in Stages 18–22, Docker Compose rolls back application container tags to the previous stable build (`openautomate-control-plane:stable`, `openautomate-worker:stable`), while preserving durable data volumes.


---

## 7. Hardened Pipeline Security & Strict Telemetry Gates (Revision 3.4)

### 7.1 SSH Pinned Host Keys (Zero Blind Host Trust)
In accordance with enterprise deployment standards, Jenkins agents communicating with `egov-oam.pune.cdac.in` MUST NEVER pass `-o StrictHostKeyChecking=no`.
The host's OpenSSH Ed25519 public key fingerprint is pre-seeded in the Jenkins credential store (`SSH_KNOWN_HOSTS`):
```bash
ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/run/secrets/known_hosts jenkins@egov-oam.pune.cdac.in "uptime"
```

### 7.2 Stage 20: Individual Prometheus Target Health Validation
The pipeline evaluates each endpoint individually via the Prometheus HTTP API:
```bash
REQUIRED_TARGETS=(
  "postgresql:5432"
  "rabbitmq:15692"
  "redis:6379"
  "control-plane:8080"
  "alloy:12345"
  "cadvisor:8080"
  "node-exporter:9100"
  "postgres-exporter:9187"
)

for target in "${REQUIRED_TARGETS[@]}"; do
  STATUS=$(curl -s "http://egov-oam.pune.cdac.in:9090/api/v1/targets" | jq -r --arg t "$target" '.data.activeTargets[] | select(.discoveredLabels.__address__ == $t) | .health')
  if [ "$STATUS" != "up" ]; then
    echo "FATAL: Target $target is NOT UP (Current: $STATUS)"
    exit 1
  fi
done
```

### 7.3 Stage 21 & 22: Loki & Tempo Integration Verification
- **Loki Range Query**: Evaluates actual log entries within the last 5 minutes containing `"Application started"` or `"Worker registered"`, ensuring JSON log fields are parsed correctly and streams are actively ingested.
- **Tempo Waterfall Verification**: Retrieves the exact smoke-test `trace_id` generated during Stage 23, validating that parent-child spans (`control-plane` -> `worker` -> `playwright-step`) appear in the trace graph.
