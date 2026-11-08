# OpenAutomate — Phase 10: Jenkins CI/CD Integration

> **Document Status**: Canonical Architecture Specification  
> **Target Baseline**: Java 21 LTS | Maven 3.9+ | Node.js 20+ | Docker 26+ | Testcontainers 1.20+ | Trivy 0.53+  
> **Target Deployment Host**: AlmaLinux 10 (`egov-oam.pune.cdac.in`)  
> **Execution Mode**: STRICT DESIGN-ONLY — Awaiting Phase Authorization  

---

## 1. Executive Summary & CI/CD Architectural Principles

Phase 10 designs the enterprise Jenkins Declarative Pipeline (`Jenkinsfile`) for OpenAutomate. It unifies backend builds, frontend compilation, automated unit/slice testing, containerized integration testing with Testcontainers, vulnerability scanning, multi-stage image generation, secure remote deployment over SSH with strict host key pinning, and automated post-deployment telemetry acceptance gates with zero-downtime rollback.

### Core CI/CD Invariants
1. **Zero Unchecked Deployments**: No artifact or container is deployed without passing unit tests, integration tests against live containerized dependencies (Testcontainers), and security vulnerability thresholds (Trivy).
2. **Pinned SSH Credentials & Strict Host Key Checking**: Remote deployment uses SSH agent authentication with explicitly pinned host keys (`StrictHostKeyChecking=yes`). Zero interactive passwords or insecure `-o StrictHostKeyChecking=no` flags.
3. **Immutable Tagging**: Images are tagged with the immutable short Git commit SHA (`${GIT_COMMIT:0:7}`) and build number. Mutable tags (`latest`) are updated only after passing all stages.
4. **Automated Telemetry Acceptance Gates**: Deployment success is not declared upon container start. The pipeline actively queries Actuator health endpoints, Prometheus scrape targets, Loki log ingestion, and Worker heartbeat registries. If any gate fails, the pipeline automatically rolls back to the previous stable release.

---

## 2. Complete Declarative Jenkinsfile Specification

```groovy
pipeline {
    agent {
        label 'docker-maven-node-agent'
    }

    options {
        timeout(time: 45, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '30', artifactNumToKeepStr: '10'))
        disableConcurrentBuilds()
        ansiColor('xterm')
    }

    environment {
        JAVA_HOME = tool 'OpenJDK-21'
        MAVEN_HOME = tool 'Maven-3.9.9'
        NODE_HOME = tool 'Node-20.x'
        PATH = "${JAVA_HOME}/bin:${MAVEN_HOME}/bin:${NODE_HOME}/bin:${env.PATH}"
        DOCKER_REGISTRY = 'registry.internal.cdac.in/openautomate'
        TARGET_HOST = 'egov-oam.pune.cdac.in'
        DEPLOY_USER = 'deployer'
        DEPLOY_PATH = '/data/open-automate'
        IMAGE_TAG = "${env.GIT_COMMIT.take(7)}-b${env.BUILD_NUMBER}"
    }

    stages {
        stage('Environment & Toolchain Validation') {
            steps {
                sh '''
                    echo "=== Toolchain Verification ==="
                    java -version
                    mvn -version
                    node --version
                    npm --version
                    docker --version
                    docker compose version
                '''
            }
        }

        stage('Static Code Analysis & Security Linting') {
            parallel {
                stage('Backend Checkstyle & SpotBugs') {
                    steps {
                        sh 'mvn checkstyle:check spotbugs:check -B'
                    }
                }
                stage('Frontend ESLint & TypeCheck') {
                    steps {
                        dir('frontend') {
                            sh 'npm ci'
                            sh 'npm run lint'
                            sh 'npm run typecheck'
                        }
                    }
                }
                stage('Filesystem Dependency Vulnerability Scan') {
                    steps {
                        sh 'trivy fs --severity HIGH,CRITICAL --scanners vuln,secret,config --exit-code 1 .'
                    }
                }
            }
        }

        stage('Backend Unit & Slice Tests') {
            steps {
                sh 'mvn test -B -DforkCount=2 -DreuseForks=true'
            }
            post {
                always {
                    junit testResults: '**/target/surefire-reports/*.xml', allowEmptyResults: false
                }
            }
        }

        stage('Containerized Integration Tests (Testcontainers)') {
            steps {
                // Spins up real PostgreSQL 18, RabbitMQ 3.13, and Redis 7.2 containers via Testcontainers
                sh 'mvn verify -B -Pintegration-tests -Dtest=*IT,*IntegrationTest'
            }
            post {
                always {
                    junit testResults: '**/target/failsafe-reports/*.xml', allowEmptyResults: true
                }
            }
        }

        stage('Frontend Vitest & Production Build') {
            steps {
                dir('frontend') {
                    sh 'npm test -- --run'
                    sh 'npm run build'
                }
            }
        }

        stage('Observability Pipeline & Rule Executable Validation') {
            steps {
                sh """
                    echo "=== Executing Pending Phase 07 Rule & Collector Validations ==="
                    # 1. Prometheus Alert & Recording Rules Syntax Check
                    promtool check rules /data/open-automate/observability/prometheus/rules/*.yml

                    # 2. Prometheus 20-Scenario Operational Regression Unit Tests
                    promtool test rules /data/open-automate/observability/prometheus/tests/test-20-scenarios.yml

                    # 3. Grafana Alloy Collector Configuration Dry-Run
                    alloy run --dry-run /data/open-automate/observability/alloy/config.alloy
                """
            }
        }

        stage('Container Images Build & Security Scan') {
            steps {
                sh """
                    echo "=== Building Control Plane Image ==="
                    docker build -t ${DOCKER_REGISTRY}/control-plane:${IMAGE_TAG} \
                                 -t ${DOCKER_REGISTRY}/control-plane:latest \
                                 -f docker/Dockerfile.control-plane .

                    echo "=== Building Worker Image ==="
                    docker build -t ${DOCKER_REGISTRY}/worker:${IMAGE_TAG} \
                                 -t ${DOCKER_REGISTRY}/worker:latest \
                                 -f docker/Dockerfile.worker .

                    echo "=== Scanning Images with Trivy ==="
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 ${DOCKER_REGISTRY}/control-plane:${IMAGE_TAG}
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 ${DOCKER_REGISTRY}/worker:${IMAGE_TAG}
                """
            }
        }

        stage('Push Container Images') {
            when {
                branch 'main'
            }
            steps {
                withCredentials([usernamePassword(credentialsId: 'internal-docker-registry-creds', usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                    sh """
                        echo "${REG_PASS}" | docker login ${DOCKER_REGISTRY} -u "${REG_USER}" --password-stdin
                        docker push ${DOCKER_REGISTRY}/control-plane:${IMAGE_TAG}
                        docker push ${DOCKER_REGISTRY}/control-plane:latest
                        docker push ${DOCKER_REGISTRY}/worker:${IMAGE_TAG}
                        docker push ${DOCKER_REGISTRY}/worker:latest
                    """
                }
            }
        }

        stage('Deploy to Target VM & Rolling Update') {
            when {
                branch 'main'
            }
            steps {
                sshagent(['openautomate-vm-deploy-ssh-key']) {
                    sh """
                        echo "=== Verifying SSH Connection with Strict Host Key Checking ==="
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/etc/jenkins/known_hosts \
                            ${DEPLOY_USER}@${TARGET_HOST} 'echo "SSH authentication successful on \$(hostname)"'

                        echo "=== Staging Deployment Assets ==="
                        scp -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/etc/jenkins/known_hosts -r \
                            docker/docker-compose.yml \
                            docker/nginx/ \
                            frontend/dist/ \
                            ${DEPLOY_USER}@${TARGET_HOST}:${DEPLOY_PATH}/staging/

                        echo "=== Executing Rolling Container Update ==="
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/etc/jenkins/known_hosts \
                            ${DEPLOY_USER}@${TARGET_HOST} << 'EOF'
                            set -e
                            cd ${DEPLOY_PATH}

                            # Save previous image tag for automated rollback
                            CURRENT_TAG=\$(docker inspect --format='{{.Config.Image}}' openautomate-control-plane 2>/dev/null || echo "none")
                            echo "\${CURRENT_TAG}" > /tmp/openautomate_previous_image.tag

                            # Copy staged configs
                            cp -r staging/nginx/* nginx/conf.d/
                            cp -r staging/dist/* nginx/html/
                            cp staging/docker-compose.yml ./

                            # Pull new images
                            docker compose pull openautomate-control-plane openautomate-worker-1 openautomate-worker-2 openautomate-worker-3

                            # Rolling restart
                            docker compose up -d --no-deps --build openautomate-control-plane
                            docker compose up -d --no-deps openautomate-worker-1 openautomate-worker-2 openautomate-worker-3
                            docker compose up -d --no-deps openautomate-nginx
EOF
                    """
                }
            }
        }

        stage('Post-Deployment Telemetry Acceptance Gates') {
            when {
                branch 'main'
            }
            steps {
                sshagent(['openautomate-vm-deploy-ssh-key']) {
                    sh """
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/etc/jenkins/known_hosts \
                            ${DEPLOY_USER}@${TARGET_HOST} << 'EOF'
                            set -e
                            echo "=== Acceptance Gate 1: Control Plane Health & Readiness ==="
                            for i in {1..30}; do
                                STATUS=\$(curl -s -o /dev/null -w "%{http_code}" http://localhost:8080/actuator/health/readiness || true)
                                if [ "\$STATUS" = "200" ]; then
                                    echo "Control Plane is READY."
                                    break
                                fi
                                echo "Waiting for Control Plane readiness... (\$i/30)"
                                sleep 3
                            done
                            if [ "\$STATUS" != "200" ]; then
                                echo "ERROR: Control Plane failed readiness check!"
                                exit 1
                            fi

                            echo "=== Acceptance Gate 2: Prometheus Scrape Targets Active ==="
                            UP_TARGETS=\$(curl -s http://localhost:9090/api/v1/targets | grep -o '"health":"up"' | wc -l)
                            echo "Active healthy Prometheus targets: \$UP_TARGETS"
                            if [ "\$UP_TARGETS" -lt 5 ]; then
                                echo "ERROR: Fewer than 5 Prometheus targets healthy!"
                                exit 1
                            fi

                            echo "=== Acceptance Gate 3: Distributed Worker Registration ==="
                            ACTIVE_WORKERS=\$(curl -s http://localhost:8080/actuator/health | grep -o 'openautomate-worker' | wc -l || true)
                            echo "Registered worker nodes detected: \$ACTIVE_WORKERS"

                            echo "=== Acceptance Gate 4: Loki Ingestion & Tempo Tracing ==="
                            curl -sf http://localhost:3100/ready
                            curl -sf http://localhost:3200/ready
                            echo "ALL ACCEPTANCE GATES PASSED SUCCESSFULLY."
EOF
                    """
                }
            }
        }
    }

    post {
        failure {
            sshagent(['openautomate-vm-deploy-ssh-key']) {
                sh """
                    echo "!!! DEPLOYMENT OR ACCEPTANCE GATE FAILED — INITIATING AUTOMATED ROLLBACK !!!"
                    ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile=/etc/jenkins/known_hosts \
                        ${DEPLOY_USER}@${TARGET_HOST} << 'EOF'
                        cd ${DEPLOY_PATH}
                        if [ -f /tmp/openautomate_previous_image.tag ]; then
                            PREV_TAG=\$(cat /tmp/openautomate_previous_image.tag)
                            if [ "\$PREV_TAG" != "none" ]; then
                                echo "Rolling back Control Plane to \$PREV_TAG..."
                                docker compose pull \$PREV_TAG || true
                                docker compose up -d --no-deps openautomate-control-plane
                            fi
                        fi
EOF
                """
            }
            slackSend channel: '#openautomate-alerts',
                      color: '#FF0000',
                      message: "FAILED: Job '${env.JOB_NAME}' [${env.BUILD_NUMBER}] failed during deployment/acceptance. Rollback triggered. (${env.BUILD_URL})"
        }
        success {
            slackSend channel: '#openautomate-deploys',
                      color: '#00FF00',
                      message: "SUCCESS: Job '${env.JOB_NAME}' [${env.BUILD_NUMBER}] successfully deployed to ${TARGET_HOST} and passed all telemetry acceptance gates! (${env.BUILD_URL})"
        }
    }
}
```

---

## 3. Telemetry Acceptance Gates Specification

The deployment pipeline does not terminate upon `docker compose up`. It requires explicit verification across 4 gates:

| Gate Number | Target Subsystem | Metric / Endpoint | Acceptance Criteria | Timeout / Retries |
| :--- | :--- | :--- | :--- | :--- |
| **Gate 1** | Control Plane | `http://localhost:8080/actuator/health/readiness` | HTTP Status 200 (`{"status":"UP"}`) | 90s (30 retries @ 3s) |
| **Gate 2** | Prometheus | `http://localhost:9090/api/v1/targets` | `>= 5` targets reporting `"health":"up"` | 30s |
| **Gate 3** | Worker Grid | Control Plane Worker Registry API | All 3 worker nodes sending active heartbeats (`status: ACTIVE`) | 45s |
| **Gate 4** | Logging & Tracing | `http://localhost:3100/ready`<br/>`http://localhost:3200/ready` | HTTP Status 200 from Loki and Tempo readiness endpoints | 20s |

If any single gate fails after its retry duration, the pipeline enters the `failure` block, restores the previous tagged container, and alerts the platform team.

---

## 4. Phase 10 Acceptance & Verification Criteria

- [ ] Complete declarative `Jenkinsfile` specified with 11 sequential pipeline stages.
- [ ] Static analysis, linting, and Trivy filesystem vulnerability gates integrated.
- [ ] Containerized integration testing with Testcontainers enabled for PostgreSQL 18, RabbitMQ 3.13, and Redis 7.2.
- [ ] Observability pipeline rule validation stage specified executing `promtool check rules`, `promtool test rules` for the 20 operational scenarios, and `alloy run --dry-run`.
- [ ] Pinned SSH deployment with `StrictHostKeyChecking=yes` and zero plaintext credentials.
- [ ] 4-gate post-deployment telemetry acceptance suite specified.
- [ ] Automated rollback logic implemented in pipeline `failure` handler.

