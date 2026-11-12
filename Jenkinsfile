// ==============================================================================
// OpenAutomate — Canonical Declarative Jenkins CI/CD Pipeline
// Governed by: migration/PHASE-10-JENKINS-CICD-INTEGRATION.md (Revision 10F)
// Architecture: Phase 09 Docker & Deployment Architecture Reconciled
// Target Host: egov-oam.pune.cdac.in (AlmaLinux 10 Hardened Host)
// ==============================================================================

pipeline {
    agent {
        label 'docker-maven-node-agent'
    }

    options {
        timeout(time: 60, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '30', artifactNumToKeepStr: '10'))
        disableConcurrentBuilds()
        ansiColor('xterm')
    }

    environment {
        JAVA_HOME = tool 'OpenJDK-21'
        MAVEN_HOME = tool 'Maven-3.9.9'
        NODE_HOME = tool 'Node-20.x'
        PATH = "${JAVA_HOME}/bin:${MAVEN_HOME}/bin:${NODE_HOME}/bin:${env.PATH}"
        
        // Registry Configuration
        DOCKER_REGISTRY_HOST = 'registry.cdac.in'
        DOCKER_REGISTRY_NAMESPACE = 'openautomate'
        DOCKER_REGISTRY_CREDS_ID = 'openautomate-docker-registry-creds'
        
        // Target Deployment VM
        TARGET_HOST = 'egov-oam.pune.cdac.in'
        DEPLOY_USER = 'deployer'
        DEPLOY_BASE_PATH = '/data/open-automate'
        SSH_KNOWN_HOSTS = '/etc/jenkins/known_hosts'
        SSH_KEY_ID = 'openautomate-vm-deploy-ssh-key'
        DEPLOY_API_TOKEN_ID = 'openautomate-deploy-devadmin-pat'
        
        // Release Identifiers
        GIT_SHORT_SHA = "${env.GIT_COMMIT ? env.GIT_COMMIT.take(7) : 'manual'}"
        RELEASE_ID = "release-${env.BUILD_TIMESTAMP ?: new Date().format('yyyyMMdd')}-${GIT_SHORT_SHA}-b${env.BUILD_NUMBER}"
        IMAGE_TAG = "${GIT_SHORT_SHA}-b${env.BUILD_NUMBER}"
        TX_ID = "tx-${RELEASE_ID}"
        
        // Pipeline Transaction State
        DEPLOYMENT_STATE = 'NOT_STARTED'
    }

    stages {
        // ======================================================================
        // Stage 1: Build Environment & Toolchain Pre-Flight Validation
        // ======================================================================
        stage('Toolchain & Pre-Flight Validation') {
            steps {
                sh '''
                    echo "=== [Stage 1] Validating Build Environment & Toolchains ==="
                    java -version
                    mvn -version
                    node --version
                    npm --version
                    docker --version
                    docker compose version
                    trivy --version
                    promtool --version
                    alloy --version
                '''
            }
        }

        // ======================================================================
        // Stage 2: Static Analysis, Linter & Security Scans
        // ======================================================================
        stage('Static Analysis & Vulnerability Gates') {
            parallel {
                stage('Backend Static Analysis') {
                    steps {
                        sh 'mvn checkstyle:check spotbugs:check -B'
                    }
                }
                stage('Frontend Lint & Typecheck') {
                    steps {
                        dir('frontend') {
                            sh 'npm ci'
                            sh 'npm run lint'
                            sh 'npm run typecheck'
                        }
                    }
                }
                stage('Filesystem Dependency & Secret Scan') {
                    steps {
                        sh '''
                            trivy fs --severity HIGH,CRITICAL \
                                     --scanners vuln,secret,config \
                                     --ignore-unfixed \
                                     --exit-code 1 .
                        '''
                    }
                }
            }
        }

        // ======================================================================
        // Stage 3: Backend Unit & Slice Tests (Surefire)
        // ======================================================================
        stage('Backend Unit & Slice Tests (Surefire)') {
            steps {
                sh 'mvn clean test -B -DforkCount=2 -DreuseForks=true'
            }
            post {
                always {
                    junit testResults: '**/target/surefire-reports/*.xml', allowEmptyResults: false
                }
            }
        }

        // ======================================================================
        // Stage 4: Containerized Integration Tests (Failsafe)
        // ======================================================================
        stage('Containerized Integration Tests (Failsafe)') {
            steps {
                sh 'mvn failsafe:integration-test failsafe:verify -B'
            }
            post {
                always {
                    junit testResults: '**/target/failsafe-reports/*.xml', allowEmptyResults: false
                }
            }
        }

        // ======================================================================
        // Stage 5: Frontend Vitest & Production Bundling
        // ======================================================================
        stage('Frontend Vitest & Bundling') {
            steps {
                dir('frontend') {
                    sh 'npm test -- --run'
                    sh 'npm run build'
                }
            }
        }

        // ======================================================================
        // Stage 6: Observability Configuration & Rule Validation
        // ======================================================================
        stage('Observability Rule & Pipeline Validation') {
            steps {
                sh '''
                    echo "=== [Stage 6] Validating Workspace Observability Configurations ==="
                    promtool check rules \
                        deployment/observability/prometheus/recording_rules.yml \
                        deployment/observability/prometheus/alert_rules.yml
                    promtool check config deployment/observability/prometheus/prometheus.yml
                    if [ -f deployment/observability/prometheus/rules_test.yml ]; then
                        promtool test rules deployment/observability/prometheus/rules_test.yml
                    fi
                    alloy fmt --check deployment/observability/alloy/config.alloy
                    alloy run --dry-run deployment/observability/alloy/config.alloy
                '''
            }
        }

        // ======================================================================
        // Stage 7: Container Image Build & Trivy Security Scan
        // ======================================================================
        stage('Image Build & Container Security Scan') {
            steps {
                sh '''
                    echo "=== [Stage 7] Building Control Plane Image ==="
                    docker build -t "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}" \
                                 -f docker/Dockerfile.control-plane .

                    echo "=== Building Worker Image ==="
                    docker build -t "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}" \
                                 -f docker/Dockerfile.worker .

                    echo "=== Scanning Built Images with Trivy ==="
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 \
                                "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}"
                    trivy image --severity HIGH,CRITICAL --ignore-unfixed --exit-code 1 \
                                "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}"
                '''
            }
        }

        // ======================================================================
        // Stage 8: Registry Publication & Digest Capture
        // ======================================================================
        stage('Registry Publication & Digest Capture') {
            when { branch 'main' }
            steps {
                withCredentials([usernamePassword(credentialsId: DOCKER_REGISTRY_CREDS_ID, usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                    sh '''
                        set +x
                        trap 'docker logout "$DOCKER_REGISTRY_HOST" >/dev/null 2>&1 || true' EXIT INT TERM
                        printf '%s' "$REG_PASS" | docker login "$DOCKER_REGISTRY_HOST" -u "$REG_USER" --password-stdin
                        set -x
                        
                        docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}"
                        docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}"
                        
                        CP_DIGEST=$(docker inspect --format='{{index .RepoDigests 0}}' "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}")
                        WORKER_DIGEST=$(docker inspect --format='{{index .RepoDigests 0}}' "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}")
                        
                        echo "Captured Control Plane Digest: ${CP_DIGEST}"
                        echo "Captured Worker Digest: ${WORKER_DIGEST}"
                        
                        echo "CP_DIGEST=${CP_DIGEST}" > build.digests
                        echo "WORKER_DIGEST=${WORKER_DIGEST}" >> build.digests
                        echo "RELEASE_ID=${RELEASE_ID}" >> build.digests
                        echo "IMAGE_TAG=${IMAGE_TAG}" >> build.digests
                    '''
                }
            }
        }

        // ======================================================================
        // Stage 9: Remote Staging & Bundle Transfer
        // ======================================================================
        stage('Remote Staging & Bundle Transfer') {
            when { branch 'main' }
            steps {
                sshagent([SSH_KEY_ID]) {
                    sh '''
                        echo "=== [Stage 9] Assembling Release Staging Bundle: ${RELEASE_ID} ==="
                        scripts/deployment/assemble_release_bundle.sh "${RELEASE_ID}" "${IMAGE_TAG}"
                        
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                            "${DEPLOY_USER}@${TARGET_HOST}" "mkdir -p -m 750 ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}"
                        
                        scp -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" -r \
                            target/staging_bundle/* \
                            "${DEPLOY_USER}@${TARGET_HOST}:${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/"
                        
                        ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                            "${DEPLOY_USER}@${TARGET_HOST}" \
                            "chmod 0750 ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/orchestrate_deploy.sh ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/verify_gates.py ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/crash_reconcile.sh"
                    '''
                }
            }
        }

        // ======================================================================
        // Stage 10: Detached Supervisor Execution & Transaction Monitoring
        // ======================================================================
        stage('Transactional Deployment & Telemetry Gates') {
            when { branch 'main' }
            steps {
                withCredentials([string(credentialsId: DEPLOY_API_TOKEN_ID, variable: 'DEVADMIN_TOKEN')]) {
                    sshagent([SSH_KEY_ID]) {
                        sh '''
                            set +x
                            # 1. Check transaction idempotency FIRST before transferring credentials or launching supervisor
                            TX_RECORD="${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json"
                            if ! CHECK_OUTPUT=$(ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                "${DEPLOY_USER}@${TARGET_HOST}" \
                                "if [ -f '${TX_RECORD}' ]; then
                                    python3 -c \\\"import json; print(json.load(open('${TX_RECORD}')).get('state', 'UNKNOWN'))\\\" 2>/dev/null || echo 'CORRUPT'
                                 else
                                    echo 'NOT_EXISTS'
                                 fi"); then
                                echo "ERROR: Initial SSH transaction-state lookup failed for ${TARGET_HOST}!" >&2
                                exit 1
                            fi

                            case "${CHECK_OUTPUT}" in
                                COMMITTED)
                                    echo "Transaction [${TX_ID}] is already COMMITTED. No deployment action taken."
                                    exit 0
                                    ;;
                                ROLLED_BACK|ABORTED)
                                    echo "Transaction [${TX_ID}] previously concluded in terminal state: ${CHECK_OUTPUT}."
                                    exit 1
                                    ;;
                                ROLLBACK_FAILED|RECOVERY_REQUIRED|CORRUPT)
                                    echo "CRITICAL: Transaction [${TX_ID}] in unrecoverable state: ${CHECK_OUTPUT}! Failing closed."
                                    exit 2
                                    ;;
                                PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
                                    echo "Transaction [${TX_ID}] is actively progressing (${CHECK_OUTPUT}). Attaching to monitor."
                                    ;;
                                NOT_EXISTS)
                                    # 2. Transfer ephemeral token via stdin with umask 077 & atomic rename ONLY when launching
                                    if ! printf '%s\n' "$DEVADMIN_TOKEN" | ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                        "${DEPLOY_USER}@${TARGET_HOST}" \
                                        "TOKEN_DIR=\\\"/run/user/\\\$(id -u ${DEPLOY_USER})\\\" && \
                                         mkdir -p -m 700 \\\"\\\${TOKEN_DIR}\\\" && \
                                         TOKEN_TMP=\\\"\\\${TOKEN_DIR}/deploy-${TX_ID}.token.tmp.\\\$\\\$\\\" && \
                                         TOKEN_FINAL=\\\"\\\${TOKEN_DIR}/deploy-${TX_ID}.token\\\" && \
                                         (umask 077 && cat > \\\"\\\${TOKEN_TMP}\\\") && \
                                         chmod 0600 \\\"\\\${TOKEN_TMP}\\\" && \
                                         mv -f \\\"\\\${TOKEN_TMP}\\\" \\\"\\\${TOKEN_FINAL}\\\""; then
                                        echo "ERROR: Failed transferring ephemeral deployer token to ${TARGET_HOST}!" >&2
                                        exit 1
                                    fi
                                    set -x

                                    echo "Submitting new detached transaction unit openautomate-deploy-${RELEASE_ID}..."
                                    if ! ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                        "${DEPLOY_USER}@${TARGET_HOST}" \
                                        "systemd-run --user --unit=openautomate-deploy-${RELEASE_ID} \
                                                     --remain-after-exit \
                                                     --setenv=RELEASE_ID='${RELEASE_ID}' \
                                                     --setenv=DEVADMIN_TOKEN_FILE=\"/run/user/\$(id -u ${DEPLOY_USER})/deploy-${TX_ID}.token\" \
                                                     ${DEPLOY_BASE_PATH}/staging/${RELEASE_ID}/orchestrate_deploy.sh '${RELEASE_ID}'"; then
                                        echo "ERROR: Failed submitting detached supervisor systemd-run unit on ${TARGET_HOST}!" >&2
                                        exit 1
                                    fi
                                    ;;
                                *)
                                    echo "CRITICAL: Unexpected initial transaction lookup response: '${CHECK_OUTPUT}'!" >&2
                                    exit 2
                                    ;;
                            esac
                            set -x

                            # 15-minute polling loop with absolute epoch deadline
                            DEADLINE_EPOCH=$(( $(date +%s) + 900 ))
                            CONSECUTIVE_SSH_ERRORS=0
                            DEPLOY_COMMITTED=0

                            while [ $(date +%s) -lt $DEADLINE_EPOCH ]; do
                                STATUS_JSON=$(ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                    "${DEPLOY_USER}@${TARGET_HOST}" \
                                    "cat ${DEPLOY_BASE_PATH}/transactions/${TX_ID}.json 2>/dev/null" || echo "SSH_TRANSPORT_ERROR")

                                if [ "$STATUS_JSON" = "SSH_TRANSPORT_ERROR" ]; then
                                    CONSECUTIVE_SSH_ERRORS=$((CONSECUTIVE_SSH_ERRORS + 1))
                                    if [ $CONSECUTIVE_SSH_ERRORS -ge 6 ]; then
                                        echo "ERROR: Exceeded 6 consecutive SSH transport errors to ${TARGET_HOST}!"
                                        exit 1
                                    fi
                                    sleep 5
                                    continue
                                fi
                                CONSECUTIVE_SSH_ERRORS=0

                                CURRENT_STATE=$(python3 -c "import json, sys; print(json.loads(sys.argv[1]).get('state', 'PENDING'))" "$STATUS_JSON" 2>/dev/null || echo "CORRUPT")
                                echo "[$(date -u +"%Y-%m-%dT%H:%M:%SZ")] Transaction [${TX_ID}] Remote State: ${CURRENT_STATE}"

                                case "$CURRENT_STATE" in
                                    COMMITTED)
                                        echo "Deployment Transaction COMMITTED successfully."
                                        DEPLOY_COMMITTED=1
                                        break
                                        ;;
                                    ROLLED_BACK)
                                        echo "Deployment failed acceptance gates. Subordinate rollback was verified."
                                        exit 1
                                        ;;
                                    ABORTED)
                                        echo "Deployment aborted during preflight. Production untouched."
                                        exit 1
                                        ;;
                                    ROLLBACK_FAILED|RECOVERY_REQUIRED|CORRUPT)
                                        echo "CRITICAL: Transaction in unrecoverable state: ${CURRENT_STATE}! Maintenance lockout engaged."
                                        exit 2
                                        ;;
                                    PENDING|PRECHECK|STAGED|PREPARED|ACTIVATING|ACTIVE|VERIFYING|ROLLING_BACK)
                                        sleep 5
                                        ;;
                                    *)
                                        echo "WARNING: Unexpected state: ${CURRENT_STATE}"
                                        sleep 5
                                        ;;
                                esac
                            done

                            if [ $DEPLOY_COMMITTED -ne 1 ]; then
                                echo "ERROR: Deployment transaction exceeded 15-minute deadline!"
                                exit 1
                            fi
                        '''
                    }
                }
            }
            post {
                always {
                    // Best-effort remote credential cleanup when SSH is reachable;
                    // fallback cleanup is provided by orchestrator EXIT trap, reconciler reaper, and volatile tmpfs lifecycle.
                    sshagent([SSH_KEY_ID]) {
                        sh '''
                            ssh -o StrictHostKeyChecking=yes -o UserKnownHostsFile="${SSH_KNOWN_HOSTS}" \
                                "${DEPLOY_USER}@${TARGET_HOST}" \
                                "rm -f /run/user/\$(id -u ${DEPLOY_USER})/deploy-${TX_ID}.token" 2>/dev/null || \
                                echo "WARNING: Remote token cleanup skipped (host unreachable via SSH); relies on remote reaper/tmpfs TTL."
                        '''
                    }
                }
                success {
                    script { env.DEPLOYMENT_STATE = 'COMMITTED' }
                }
                failure {
                    script {
                        if (env.DEPLOYMENT_STATE != 'COMMITTED') {
                            env.DEPLOYMENT_STATE = 'FAILED'
                        }
                    }
                }
            }
        }

        // ======================================================================
        // Stage 11: Decoupled Release Promotion (Mutable Registry Tag Update)
        // ======================================================================
        stage('Release Promotion') {
            when { branch 'main' }
            steps {
                catchError(buildResult: 'UNSTABLE', stageResult: 'FAILURE') {
                    withCredentials([usernamePassword(credentialsId: DOCKER_REGISTRY_CREDS_ID, usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                        sh '''
                            set +x
                            trap 'docker logout "$DOCKER_REGISTRY_HOST" >/dev/null 2>&1 || true' EXIT INT TERM
                            printf '%s' "$REG_PASS" | docker login "$DOCKER_REGISTRY_HOST" -u "$REG_USER" --password-stdin
                            set -x
                            
                            docker tag "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:${IMAGE_TAG}" \
                                       "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:latest"
                            docker tag "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:${IMAGE_TAG}" \
                                       "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:latest"
                            
                            docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/control-plane:latest"
                            docker push "${DOCKER_REGISTRY_HOST}/${DOCKER_REGISTRY_NAMESPACE}/worker:latest"
                        '''
                    }
                }
            }
        }
    }

    // ==========================================================================
    // Post-Execution Handling & Fenced Failure Notification
    // ==========================================================================
    post {
        failure {
            script {
                if (env.DEPLOYMENT_STATE == 'COMMITTED') {
                    slackSend channel: '#openautomate-alerts', color: '#FFA500',
                              message: "WARNING: Release '${RELEASE_ID}' COMMITTED to production, but Stage 11 tag promotion failed. (${env.BUILD_URL})"
                } else {
                    slackSend channel: '#openautomate-alerts', color: '#FF0000',
                              message: "PIPELINE FAILED: Pipeline '${env.JOB_NAME}' [${env.BUILD_NUMBER}] failed for release '${RELEASE_ID}'. (${env.BUILD_URL})"
                }
            }
        }
        unstable {
            slackSend channel: '#openautomate-alerts', color: '#FFA500',
                      message: "UNSTABLE: Release '${RELEASE_ID}' COMMITTED to production, but Stage 11 tag promotion failed. (${env.BUILD_URL})"
        }
        success {
            slackSend channel: '#openautomate-deploys', color: '#00FF00',
                      message: "SUCCESS: Release '${RELEASE_ID}' successfully committed to ${TARGET_HOST} and verified across all telemetry acceptance gates! (${env.BUILD_URL})"
        }
    }
}
