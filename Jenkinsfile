// ==============================================================================
// OpenAutomate — Remote VM Deployment Jenkins Pipeline
// Architecture: Build locally on PC / Jenkins Agent -> Push & Run on AlmaLinux 10 VM
// Triggers: MANUAL ONLY (No SCM polling, no webhook triggers)
// Target VM: AlmaLinux 10 Docker Host (/data/open-automate)
// ==============================================================================

pipeline {
    agent any

    // No automated triggers: When the 'triggers' block is omitted in Declarative Pipeline,
    // Jenkins defaults to manual-only execution (starts strictly when clicking "Build Now").

    options {
        // Prevent concurrent deployments to avoid SSH/docker contention
        disableConcurrentBuilds()
        // Retain recent build logs
        buildDiscarder(logRotator(numToKeepStr: '20', artifactNumToKeepStr: '10'))
        timestamps()
        timeout(time: 30, unit: 'MINUTES')
    }

    parameters {
        string(
            name: 'VM_HOST',
            defaultValue: 'egov-oam.pune.cdac.in',
            description: 'IP address or hostname of the remote AlmaLinux 10 VM'
        )
        string(
            name: 'VM_USER',
            defaultValue: 'egov',
            description: 'SSH user account on the AlmaLinux 10 VM (must have docker permissions)'
        )
        string(
            name: 'SSH_CREDENTIAL_ID',
            defaultValue: 'almalinux-ssh-key',
            description: 'Jenkins SSH Private Key Credential ID for connecting to the AlmaLinux 10 VM'
        )
        choice(
            name: 'TARGET_PLATFORM',
            choices: ['linux/amd64', 'linux/arm64'],
            description: 'CPU architecture of the target AlmaLinux 10 VM (linux/amd64 for x86_64 Intel/AMD)'
        )
        choice(
            name: 'ACTION',
            choices: ['deploy', 'restart', 'stop', 'status'],
            description: 'Action to execute on the remote AlmaLinux 10 VM'
        )
        booleanParam(
            name: 'FORCE_REBUILD',
            defaultValue: false,
            description: 'Force clean Docker build locally without cache (--no-cache)'
        )
        booleanParam(
            name: 'PRUNE_IMAGES',
            defaultValue: true,
            description: 'Prune dangling Docker images on both local PC and remote VM after deployment'
        )
    }

    environment {
        REMOTE_DEPLOY_DIR    = '/opt/openautomate'
        DATA_BASE_DIR        = '/data/open-automate'
        DOCKER_BUILDKIT      = '1'
    }

    stages {
        // ----------------------------------------------------------------------
        // Stage 1: Checkout Source Code
        // ----------------------------------------------------------------------
        stage('Checkout Code') {
            steps {
                echo "==============================================================================="
                echo "Stage: Checking out Git repository on Jenkins host..."
                echo "Commit:   ${GIT_COMMIT ?: 'HEAD'}"
                echo "Branch:   ${GIT_BRANCH ?: 'modular_app'}"
                echo "Target:   ${params.VM_USER}@${params.VM_HOST} (Platform: ${params.TARGET_PLATFORM})"
                echo "==============================================================================="
                checkout scm
            }
        }

        // ----------------------------------------------------------------------
        // Stage 2: Test Remote VM SSH Connectivity & Prerequisites
        // ----------------------------------------------------------------------
        stage('Verify Remote VM') {
            steps {
                withCredentials([sshUserPrivateKey(credentialsId: params.SSH_CREDENTIAL_ID, keyFileVariable: 'SSH_KEY_FILE', usernameVariable: 'SSH_USER_NAME')]) {
                    script {
                        def sshCmd = "ssh -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no -o ConnectTimeout=10 ${params.VM_USER}@${params.VM_HOST}"
                        
                        echo "Testing SSH connectivity to AlmaLinux 10 VM (${params.VM_HOST})..."
                        sh """
                            if ! ${sshCmd} 'uname -a && (cat /etc/redhat-release 2>/dev/null || cat /etc/os-release)'; then
                                echo ""
                                echo "==============================================================================="
                                echo "SSH AUTHENTICATION FAILED for user [${params.VM_USER}] on [${params.VM_HOST}]"
                                echo "Resolution Steps on AlmaLinux 10 VM:"
                                echo "1. Ensure your public key is added to /home/${params.VM_USER}/.ssh/authorized_keys"
                                echo "2. Set strict permissions on the VM:"
                                echo "     chmod 700 /home/${params.VM_USER}/.ssh"
                                echo "     chmod 600 /home/${params.VM_USER}/.ssh/authorized_keys"
                                echo "     chown -R ${params.VM_USER}:${params.VM_USER} /home/${params.VM_USER}/.ssh"
                                echo "3. In Jenkins, verify Credential ID [${params.SSH_CREDENTIAL_ID}]:"
                                echo "   - Username must match '${params.VM_USER}'"
                                echo "   - Private key must match the public key in authorized_keys"
                                echo "==============================================================================="
                                exit 1
                            fi
                        """

                        echo "Verifying Docker and Docker Compose on remote VM..."
                        sh "${sshCmd} 'docker --version && docker compose version'"

                        echo "Ensuring persistent storage root exists on VM (${DATA_BASE_DIR})..."
                        def checkDirsCmd = "${sshCmd} 'test -d \"${DATA_BASE_DIR}\" && test -d \"${REMOTE_DEPLOY_DIR}\"'"
                        def dirsExist = (sh(script: checkDirsCmd, returnStatus: true) == 0)

                        if (!dirsExist) {
                            echo "Directories missing on remote VM. Attempting creation via sudo -n (if permitted)..."
                            def tryCreateCmd = "${sshCmd} 'sudo -n mkdir -p \"${DATA_BASE_DIR}\"/{postgres,workspaces,artifacts,logs,data,downloads} \"${REMOTE_DEPLOY_DIR}\" && sudo -n chmod -R 775 \"${DATA_BASE_DIR}\" \"${REMOTE_DEPLOY_DIR}\" && sudo -n chown -R ${params.VM_USER}:docker \"${REMOTE_DEPLOY_DIR}\" && sudo -n chcon -Rt svirt_sandbox_file_t \"${DATA_BASE_DIR}\" 2>/dev/null || true'"
                            sh(script: tryCreateCmd, returnStatus: true)

                            // Re-verify if directories exist now
                            def recheck = (sh(script: checkDirsCmd, returnStatus: true) == 0)
                            if (!recheck) {
                                echo "==============================================================================="
                                echo "PREREQUISITE MISSING: Required storage directories do not exist on AlmaLinux VM!"
                                echo "Target host: ${params.VM_HOST} (user: ${params.VM_USER})"
                                echo ""
                                echo "Please run this ONE-TIME command directly on your AlmaLinux 10 VM terminal:"
                                echo "  sudo mkdir -p ${DATA_BASE_DIR}/{postgres,workspaces,artifacts,logs,data,downloads}"
                                echo "  sudo mkdir -p ${REMOTE_DEPLOY_DIR}"
                                echo "  sudo chmod -R 775 ${DATA_BASE_DIR} ${REMOTE_DEPLOY_DIR}"
                                echo "  sudo chown -R ${params.VM_USER}:docker ${REMOTE_DEPLOY_DIR}"
                                echo "  sudo chcon -Rt svirt_sandbox_file_t ${DATA_BASE_DIR}"
                                echo ""
                                echo "OR grant passwordless sudo to user [${params.VM_USER}] on the VM:"
                                echo "  echo '${params.VM_USER} ALL=(ALL) NOPASSWD: ALL' | sudo tee /etc/sudoers.d/${params.VM_USER}"
                                echo "==============================================================================="
                                error("Missing required directories on remote VM: ${DATA_BASE_DIR} or ${REMOTE_DEPLOY_DIR}")
                            }
                        }
                        // Ensure container application user (UID 1001) owns writable subdirectories
                        def ensurePermsCmd = "${sshCmd} 'sudo -n chown -R 1001:1001 \"${DATA_BASE_DIR}\"/{artifacts,workspaces,logs,data,downloads} 2>/dev/null || sudo -n chmod -R 777 \"${DATA_BASE_DIR}\"/{artifacts,workspaces,logs,data,downloads} 2>/dev/null || true'"
                        sh(script: ensurePermsCmd, returnStatus: true)

                        echo "Directories ${DATA_BASE_DIR} and ${REMOTE_DEPLOY_DIR} verified on remote VM."
                    }
                }
            }
        }

        // ----------------------------------------------------------------------
        // Stage 3: Build Docker Images Locally on PC / Jenkins Agent
        // ----------------------------------------------------------------------
        stage('Build Docker Images Locally') {
            when {
                expression { params.ACTION == 'deploy' }
            }
            steps {
                script {
                    echo "Building Docker images locally for target architecture: ${params.TARGET_PLATFORM}..."
                    def noCacheFlag = params.FORCE_REBUILD ? '--no-cache' : ''

                    // Ensure worker entrypoint script has executable bit set
                    sh 'chmod +x docker/entrypoint-worker.sh'

                    // Verify Docker daemon socket connectivity
                    def dockerDaemonStatus = sh(script: 'docker info >/dev/null 2>&1', returnStatus: true)
                    if (dockerDaemonStatus != 0) {
                        echo "==============================================================================="
                        echo "ERROR: Unable to connect to Docker daemon socket (/var/run/docker.sock)!"
                        echo "If Jenkins is running inside a Docker container and Docker Desktop was restarted,"
                        echo "run this command on your host machine:"
                        echo "  docker exec -u 0 jenkins chmod 666 /var/run/docker.sock"
                        echo "==============================================================================="
                        error("Docker daemon socket permission denied or daemon not running.")
                    }

                    // Detect whether docker-buildx plugin is present or fallback to standard docker build
                    def hasBuildx = (sh(script: 'docker buildx version >/dev/null 2>&1', returnStatus: true) == 0)

                    if (hasBuildx) {
                        echo "Docker Buildx detected. Building with buildx (--load)..."
                        echo "Building Control Plane image (openautomate-control-plane:0.1.0)..."
                        sh "docker buildx build --platform ${params.TARGET_PLATFORM} ${noCacheFlag} -t openautomate-control-plane:0.1.0 -f docker/Dockerfile.control-plane --load ."

                        echo "Building Worker image (openautomate-worker:0.1.0)..."
                        sh "docker buildx build --platform ${params.TARGET_PLATFORM} ${noCacheFlag} -t openautomate-worker:0.1.0 -f docker/Dockerfile.worker --load ."
                    } else {
                        echo "Docker Buildx not detected. Using standard docker build with DOCKER_DEFAULT_PLATFORM..."
                        echo "Building Control Plane image (openautomate-control-plane:0.1.0)..."
                        sh "DOCKER_DEFAULT_PLATFORM=${params.TARGET_PLATFORM} docker build ${noCacheFlag} -t openautomate-control-plane:0.1.0 -f docker/Dockerfile.control-plane ."

                        echo "Building Worker image (openautomate-worker:0.1.0)..."
                        sh "DOCKER_DEFAULT_PLATFORM=${params.TARGET_PLATFORM} docker build ${noCacheFlag} -t openautomate-worker:0.1.0 -f docker/Dockerfile.worker ."
                    }

                    echo "Local Docker images built successfully:"
                    sh "docker images | grep openautomate || true"
                }
            }
        }

        // ----------------------------------------------------------------------
        // Stage 4: Transfer Images to Remote AlmaLinux 10 VM
        // ----------------------------------------------------------------------
        stage('Transfer Images to Remote VM') {
            when {
                expression { params.ACTION == 'deploy' }
            }
            steps {
                withCredentials([sshUserPrivateKey(credentialsId: params.SSH_CREDENTIAL_ID, keyFileVariable: 'SSH_KEY_FILE', usernameVariable: 'SSH_USER_NAME')]) {
                    script {
                        def sshCmd = "ssh -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no ${params.VM_USER}@${params.VM_HOST}"
                        def scpCmd = "scp -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no"

                        echo "Copying production Compose configuration to remote VM..."
                        sh "${scpCmd} docker-compose.prod.yml ${params.VM_USER}@${params.VM_HOST}:${REMOTE_DEPLOY_DIR}/docker-compose.yml"

                        echo "Checking remote .env configuration..."
                        sh """${sshCmd} '
                            if [ ! -f ${REMOTE_DEPLOY_DIR}/.env ]; then
                                echo "Notice: No active .env on remote VM. Initializing default baseline..."
                            fi
                        '"""
                        // Upload template if no .env exists on remote
                        sh "${scpCmd} .env.docker.example ${params.VM_USER}@${params.VM_HOST}:${REMOTE_DEPLOY_DIR}/.env.docker.example"
                        sh "${sshCmd} '[ -f ${REMOTE_DEPLOY_DIR}/.env ] || cp ${REMOTE_DEPLOY_DIR}/.env.docker.example ${REMOTE_DEPLOY_DIR}/.env'"

                        echo "Streaming compressed Control Plane image to remote VM (docker save | gzip | ssh docker load)..."
                        sh "docker save openautomate-control-plane:0.1.0 | gzip | ${sshCmd} 'gunzip | docker load'"

                        echo "Streaming compressed Worker image to remote VM (docker save | gzip | ssh docker load)..."
                        sh "docker save openautomate-worker:0.1.0 | gzip | ${sshCmd} 'gunzip | docker load'"

                        echo "Images loaded successfully on remote AlmaLinux VM:"
                        sh "${sshCmd} 'docker images | grep openautomate || true'"
                    }
                }
            }
        }

        // ----------------------------------------------------------------------
        // Stage 5: Execute Remote Action (Deploy / Restart / Stop / Status)
        // ----------------------------------------------------------------------
        stage('Execute Remote Action') {
            steps {
                withCredentials([sshUserPrivateKey(credentialsId: params.SSH_CREDENTIAL_ID, keyFileVariable: 'SSH_KEY_FILE', usernameVariable: 'SSH_USER_NAME')]) {
                    script {
                        def sshCmd = "ssh -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no ${params.VM_USER}@${params.VM_HOST}"

                        switch(params.ACTION) {
                            case 'deploy':
                                echo "Launching OpenAutomate stack on AlmaLinux VM..."
                                sh "${sshCmd} 'cd ${REMOTE_DEPLOY_DIR} && docker compose up -d --remove-orphans'"
                                break
                            case 'restart':
                                echo "Restarting OpenAutomate stack on remote VM..."
                                sh "${sshCmd} 'cd ${REMOTE_DEPLOY_DIR} && docker compose restart'"
                                break
                            case 'stop':
                                echo "Stopping OpenAutomate stack on remote VM..."
                                sh "${sshCmd} 'cd ${REMOTE_DEPLOY_DIR} && docker compose down'"
                                break
                            case 'status':
                                echo "Querying running containers on remote VM..."
                                sh "${sshCmd} 'cd ${REMOTE_DEPLOY_DIR} && docker compose ps'"
                                break
                        }
                    }
                }
            }
        }

        // ----------------------------------------------------------------------
        // Stage 6: Remote Health Verification
        // ----------------------------------------------------------------------
        stage('Health Verification') {
            when {
                expression { params.ACTION == 'deploy' || params.ACTION == 'restart' }
            }
            steps {
                withCredentials([sshUserPrivateKey(credentialsId: params.SSH_CREDENTIAL_ID, keyFileVariable: 'SSH_KEY_FILE', usernameVariable: 'SSH_USER_NAME')]) {
                    script {
                        def sshCmd = "ssh -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no ${params.VM_USER}@${params.VM_HOST}"

                        echo "Polling Control Plane health endpoint on remote VM..."
                        timeout(time: 4, unit: 'MINUTES') {
                            waitUntil {
                                // Check health directly on VM host via SSH
                                def internalCode = sh(
                                    script: "${sshCmd} 'curl -s -o /dev/null -w \"%{http_code}\" http://localhost:8080/actuator/health 2>/dev/null || true'",
                                    returnStdout: true
                                ).trim()
                                echo "Control Plane health check (VM localhost:8080) returned HTTP: ${internalCode}"
                                return (internalCode == '200')
                            }
                        }
                        echo "Control Plane is healthy and serving HTTP 200 OK on AlmaLinux 10 VM!"

                        // Check external reachability from Jenkins runner
                        def externalCode = sh(
                            script: "curl -s -o /dev/null -w '%{http_code}' --connect-timeout 5 http://${params.VM_HOST}:8080/actuator/health || true",
                            returnStdout: true
                        ).trim()
                        if (externalCode == '200') {
                            echo "External URL http://${params.VM_HOST}:8080 is directly accessible!"
                        } else {
                            echo "Notice: OpenAutomate is UP and healthy on VM localhost:8080."
                            echo "If http://${params.VM_HOST}:8080 is unreachable from your browser, ensure firewalld allows port 8080:"
                            echo "  sudo firewall-cmd --permanent --add-port=8080/tcp && sudo firewall-cmd --reload"
                        }

                        echo "Active container status on remote VM:"
                        sh "${sshCmd} 'docker ps --format \"table {{.Names}}\\t{{.Status}}\\t{{.Ports}}\"'"
                    }
                }
            }
        }
    }

    post {
        always {
            script {
                if (params.PRUNE_IMAGES && params.ACTION == 'deploy') {
                    echo "Cleaning up local dangling Docker images on Jenkins agent..."
                    sh 'docker image prune -f || true'

                    withCredentials([sshUserPrivateKey(credentialsId: params.SSH_CREDENTIAL_ID, keyFileVariable: 'SSH_KEY_FILE', usernameVariable: 'SSH_USER_NAME')]) {
                        echo "Cleaning up dangling Docker images on remote AlmaLinux VM..."
                        sh "ssh -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no -o ConnectTimeout=5 ${params.VM_USER}@${params.VM_HOST} 'docker image prune -f' || true"
                    }
                }
            }
        }
        success {
            echo "==============================================================================="
            echo "SUCCESS: OpenAutomate remote deployment completed successfully!"
            echo "Control Plane URL:       http://${params.VM_HOST}:8080"
            echo "Grid Workers Dashboard:  http://${params.VM_HOST}:8080/admin/grid/workers"
            echo "Target AlmaLinux VM:     ${params.VM_HOST}"
            echo "Persistent Storage:      ${DATA_BASE_DIR}"
            echo "==============================================================================="
        }
        failure {
            echo "==============================================================================="
            echo "FAILURE: Remote deployment encountered an error."
            echo "Attempting to fetch remote container logs (if reachable)..."
            withCredentials([sshUserPrivateKey(credentialsId: params.SSH_CREDENTIAL_ID, keyFileVariable: 'SSH_KEY_FILE', usernameVariable: 'SSH_USER_NAME')]) {
                sh "ssh -i \"\$SSH_KEY_FILE\" -o StrictHostKeyChecking=no -o ConnectTimeout=5 ${params.VM_USER}@${params.VM_HOST} 'cd ${REMOTE_DEPLOY_DIR} && docker compose logs --tail=50' || true"
            }
            echo "==============================================================================="
        }
    }
}
