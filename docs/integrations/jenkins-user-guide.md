# Running OpenAutomate Tests Through Jenkins
## Step-by-Step Integration & Execution Guide

This guide explains how to automatically trigger, monitor, and report on OpenAutomate test suites from a Jenkins CI/CD pipeline.

---

## Section A — What This Integration Does

When integrated with Jenkins, OpenAutomate acts as your automated browser testing engine in continuous integration:

```
┌─────────────────┐      1. Trigger Suite Run       ┌───────────────────┐
│                 │ ──────────────────────────────> │                   │
│                 │                                 │   OpenAutomate    │
│                 │      2. Poll Execution Status   │   Test Engine     │
│     Jenkins     │ < - - - - - - - - - - - - - - > │                   │
│    Pipeline     │      (RUNNING -> PASSED/FAILED) │  (Executes tests  │
│                 │                                 │   in real browser)│
│                 │      3. Download JSON & HTML    │                   │
│                 │ <────────────────────────────── │                   │
└─────────────────┘                                 └───────────────────┘
         │
         ▼
4. Archive Reports &
   Succeed/Fail Build
```

1. **Jenkins triggers the test suite**: A pipeline job starts and sends an authenticated request to OpenAutomate.
2. **OpenAutomate executes the tests**: Tests run headlessly in real Chromium/Firefox/WebKit browsers according to your suite configuration.
3. **Jenkins monitors execution**: Jenkins periodically checks the test suite's progress until all tests finish.
4. **Jenkins retrieves reports**: Jenkins downloads structured JSON and standalone HTML execution reports.
5. **Jenkins updates the build status**: If any test fails, Jenkins marks the build as failed; if all tests pass, the build succeeds. Test reports remain attached to the Jenkins build for instant viewing and auditing.

**Practical Benefit**: You get automated regression testing on every code commit, pull request, or scheduled build without manual testing or human supervision.

---

## Section B — What You Need Before Starting

Before setting up the pipeline, ensure you have the following prerequisites:

| Prerequisite | Description | Where to Find It |
|---|---|---|
| **OpenAutomate Server** | A running OpenAutomate instance accessible from your Jenkins agent over HTTP or HTTPS. | Your team's OpenAutomate URL (e.g., `http://openautomate.company.internal:8080`). |
| **OpenAutomate Project** | A project in OpenAutomate containing at least one test suite with one or more test cases. | In OpenAutomate, see the **Projects** list on the home page. |
| **Project Owner or Admin Privileges** | Permission to create service accounts and generate API tokens in the project. | Contact your OpenAutomate project owner if you do not have permission. |
| **Jenkins Server** | A Jenkins controller (version 2.387+ recommended) with the **Pipeline** plugin installed. | Provided by your DevOps or infrastructure team. |
| **Jenkins Agent Tools** | The Jenkins agent running the pipeline must have `curl` and `jq` installed. | Standard on most Linux/macOS build agents. Verify by running `curl --version` and `jq --version` in a shell step. |
| **OpenAutomate Project ID** | The unique identifier of your OpenAutomate project. | Visible in your browser URL bar when viewing the project: `/workspace/<projectId>`. |
| **OpenAutomate Suite ID** | The unique identifier of the test suite you wish to run. | In OpenAutomate, navigate to the **Suites** tab and select the suite. Its ID is displayed at the top of the suite editor. |

---

## Section C — Prepare OpenAutomate

To allow Jenkins to interact with OpenAutomate securely, you create a **Service Account**. A service account represents a machine identity (Jenkins) rather than a human user. It uses an **API Token** so your pipeline does not need personal login credentials or passwords.

Follow these steps to set up the service account and generate an API token:

### Step 1: Sign in to OpenAutomate
Open your browser, navigate to your OpenAutomate instance (e.g., `http://localhost:5173` or your company URL), and sign in with your credentials.

### Step 2: Open Your Project
From the **Projects** home page, click on the project that contains the test suite you want to automate. You will be taken to the project workspace (`/workspace/<projectId>`).

### Step 3: Open the Service Accounts Tab
In the left sidebar, locate the **ACTIVE WORKSPACE** section (under your project name) and click **Service Accounts** (indicated by a key icon).

> **Direct URL Shortcut**: You can also navigate directly to `http://localhost:5173/workspace/<projectId>?tab=service-accounts` in your browser.

### Step 4: Create a Service Account
1. Click the purple **Create Service Account** button in the upper right.
2. In the modal dialog, fill in:
   - **Name**: Enter a descriptive name, such as `jenkins-ci-runner`.
   - **Description (Optional)**: Enter a purpose description, such as `Jenkins CI/CD automated test pipeline agent`.
   - **Project Role**: Select **MAINTAINER**.
     > **Note**: The `MAINTAINER` role provides the required permissions to trigger test executions and download execution reports. The `VIEWER` role is read-only and cannot trigger test runs.
3. Click **Create Account**. The new service account will appear in the **Identities** list on the left side of the screen.

### Step 5: Select the Service Account and Issue a Token
1. In the **Identities** list on the left, click on your newly created service account (`jenkins-ci-runner`).
2. In the right-hand panel under **API Tokens**, click the **Issue Token** button.
3. In the **Issue API Token** dialog:
   - **Token Name**: Enter a label, such as `jenkins-pipeline-token`.
   - **Expiration (Days)**: Enter token validity (for example, `90` days).
   - **Scopes**: Leave the default values (`TEST_EXECUTE,EXECUTION_READ`).
4. Click **Generate Secret**.

### Step 6: Copy and Securely Store the Token
A confirmation dialog titled **Save Your API Token Secret** will appear displaying your raw token:

- The token starts with `oat_s_` (e.g., `oat_s_AbCdEf123456_...`).
- Click the **Copy** button to copy the token to your clipboard.
- **Important**: This raw secret is displayed only once. If you close this dialog without copying it, you cannot retrieve it again and must generate a new token.
- Click **I have saved this token** to close the dialog.

### Step 7: Record Your Configuration Details
Note the three values needed for your Jenkins pipeline:
1. **OpenAutomate Base URL**: e.g., `http://openautomate.company.internal:8080` (use the backend host and port accessible from your Jenkins agent).
2. **Project ID**: Visible in the URL bar (`/workspace/<projectId>`) or project settings.
3. **Suite ID**: Click the **Suites** tab, select your suite, and copy the suite ID from the header.

---

## Section D — Configure Jenkins Credentials

Never put your API token directly into a `Jenkinsfile` or Git repository. Instead, store it securely in **Jenkins Credentials** as a Secret text credential.

### Step 1: Navigate to Jenkins Credentials
1. Sign in to your Jenkins web console.
2. From the Jenkins home page, click **Manage Jenkins** in the left sidebar.
3. Under the **Security** section, click **Credentials**.
4. Click on the **System** store, then click **Global credentials (unrestricted)**.
5. In the left navigation, click **Add Credentials**.

### Step 2: Add the Secret Text Credential
Fill out the credential form:

| Field | Value to Enter | Explanation |
|---|---|---|
| **Kind** | **Secret text** | Select this from the drop-down menu. |
| **Scope** | **Global (Jenkins, nodes, items, all child items)** | Allows pipeline jobs to access this credential. |
| **Secret** | `oat_s_...` | Paste the raw API token you copied from OpenAutomate. |
| **ID** | `openautomate-api-token` | The identifier your `Jenkinsfile` will reference. **Use this exact ID.** |
| **Description** | `OpenAutomate API Token for Jenkins CI/CD` | A helpful description for your Jenkins administrators. |

Click **Create** (or **Save**).

### Step 3: How the Pipeline Uses This Credential
In your `Jenkinsfile`, the pipeline references this credential using the `withCredentials` block:

```groovy
withCredentials([string(credentialsId: 'openautomate-api-token', variable: 'OA_TOKEN')]) {
    // The OA_TOKEN variable is available here and automatically masked in console output
}
```

Jenkins automatically masks the token value with `****` in the build console logs, protecting your secret from accidental exposure.

---

## Section E — Create a Jenkins Pipeline

Follow these steps to set up a Jenkins Pipeline that runs tests stored in your repository:

### Step 1: Add the Jenkinsfile to Your Git Repository
In the root directory of your project repository, create a file named `Jenkinsfile` (no extension) and paste the pipeline script provided in [Section F](#section-f--provide-a-complete-ready-to-adapt-jenkinsfile).

Commit and push `Jenkinsfile` to your Git repository:

```bash
git add Jenkinsfile
git commit -m "ci: add OpenAutomate test execution pipeline"
git push origin main
```

### Step 2: Create a New Pipeline Job in Jenkins
1. Open Jenkins and click **New Item** in the left sidebar.
2. Enter a job name (for example, `openautomate-smoke-tests`).
3. Select **Pipeline** as the item type and click **OK**.

### Step 3: Configure the Job to Use Your Repository
1. On the job configuration page, scroll down to the **Pipeline** section.
2. In the **Definition** drop-down, select **Pipeline script from SCM**.
3. In the **SCM** drop-down, select **Git**.
4. Enter your Git repository URL (e.g., `git@github.com:my-org/my-project.git`).
5. Under **Credentials**, select your Git credentials if your repository is private.
6. Under **Branches to build**, specify your branch (e.g., `*/main`).
7. Ensure **Script Path** is set to `Jenkinsfile`.
8. Click **Save**.

### Step 4: Verify Network Connectivity
Ensure the Jenkins agent running this job can reach OpenAutomate. If OpenAutomate is running on an internal network or Docker host, ensure there is no firewall blocking port `8080` (or `443` for HTTPS).

---

## Section F — Provide a Complete, Ready-to-Adapt Jenkinsfile

Below is a complete, production-ready declarative `Jenkinsfile`. It triggers the test suite, monitors progress with bounded polling, downloads JSON and HTML reports, archives the reports in Jenkins, and sets the build status based on test results.

```groovy
pipeline {
    agent any

    options {
        // Prevent jobs from running indefinitely if a server becomes unresponsive
        timeout(time: 20, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '30'))
    }

    environment {
        // =========================================================================
        // CONFIGURATION: Replace these values with your OpenAutomate details
        // =========================================================================
        OPENAUTOMATE_BASE_URL = 'http://openautomate.company.internal:8080'
        PROJECT_ID            = 'my-project-id'
        SUITE_ID              = 'smoke-regression-suite'

        // Jenkins Credential ID configured in Section D
        CREDENTIAL_ID         = 'openautomate-api-token'
        // =========================================================================

        // Pipeline internal state
        EXECUTION_ID          = ''
        FINAL_STATUS          = 'UNKNOWN'
        PASSED_COUNT          = '0'
        FAILED_COUNT          = '0'
        TOTAL_COUNT           = '0'
    }

    stages {
        stage('Verify Agent Tools') {
            steps {
                script {
                    echo "Checking required command-line utilities (curl and jq)..."
                    def curlCheck = sh(script: 'command -v curl >/dev/null 2>&1', returnStatus: true)
                    if (curlCheck != 0) {
                        error "The Jenkins agent is missing the 'curl' command. Please install curl on this agent."
                    }
                    def jqCheck = sh(script: 'command -v jq >/dev/null 2>&1', returnStatus: true)
                    if (jqCheck != 0) {
                        error "The Jenkins agent is missing the 'jq' command. Please install jq on this agent."
                    }
                    echo "Environment check passed: curl and jq are available."
                }
            }
        }

        stage('Trigger Test Suite') {
            steps {
                withCredentials([string(credentialsId: env.CREDENTIAL_ID, variable: 'OA_TOKEN')]) {
                    script {
                        echo "Triggering test suite '${env.SUITE_ID}' in project '${env.PROJECT_ID}'..."

                        // Execute POST request. Token is passed via stdin to keep it off the process table (ps).
                        def triggerScript = '''
                            set +x
                            HTTP_CODE=$(printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                                curl -s -S -w "%{http_code}" \\
                                     -K - \\
                                     -X POST "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suites/${SUITE_ID}/execute" \\
                                     -H "Content-Type: application/json" \\
                                     -d '{"headless": true, "browserMode": "ISOLATED"}' \\
                                     -o trigger_response.json)
                            echo "$HTTP_CODE"
                        '''

                        def httpCode = sh(script: triggerScript, returnStdout: true).trim()

                        if (httpCode == '401') {
                            error "Authentication failed (HTTP 401 Unauthorized). Check that your API token is valid and not expired."
                        } else if (httpCode == '403') {
                            error "Access denied (HTTP 403 Forbidden). Verify the service account has the MAINTAINER role in project '${env.PROJECT_ID}'."
                        } else if (httpCode == '404') {
                            error "Resource not found (HTTP 404). Check that PROJECT_ID ('${env.PROJECT_ID}') and SUITE_ID ('${env.SUITE_ID}') are correct."
                        } else if (httpCode != '202' && httpCode != '200') {
                            def responseText = readFile(file: 'trigger_response.json')
                            error "Failed to start execution. Server returned HTTP ${httpCode}: ${responseText}"
                        }

                        // Extract execution ID from JSON response (handles suiteExecutionId or id)
                        def execId = sh(
                            script: "jq -r '.suiteExecutionId // .id // empty' trigger_response.json",
                            returnStdout: true
                        ).trim()

                        if (!execId) {
                            error "Malformed response from OpenAutomate: response does not contain an execution ID."
                        }

                        env.EXECUTION_ID = execId
                        echo "Execution started successfully. Execution ID: ${env.EXECUTION_ID}"
                    }
                }
            }
        }

        stage('Monitor Test Execution') {
            steps {
                withCredentials([string(credentialsId: env.CREDENTIAL_ID, variable: 'OA_TOKEN')]) {
                    script {
                        echo "Monitoring execution '${env.EXECUTION_ID}'..."

                        def isTerminal = false
                        def maxPollAttempts = 60   // 60 attempts * 10s = 10 minutes maximum
                        def attempt = 0
                        def pollIntervalSeconds = 10

                        while (!isTerminal && attempt < maxPollAttempts) {
                            sleep(time: pollIntervalSeconds, unit: 'SECONDS')
                            attempt++

                            // Poll execution status using curl with secret passed via stdin
                            def pollScript = '''
                                set +x
                                HTTP_CODE=$(printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                                    curl -s -S -w "%{http_code}" \\
                                         -K - \\
                                         -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}" \\
                                         -o poll_status.json)
                                echo "$HTTP_CODE"
                            '''

                            def pollCode = sh(script: pollScript, returnStdout: true).trim()

                            if (pollCode == '401' || pollCode == '403') {
                                error "Polling authorization failed with HTTP ${pollCode}. Token may have been revoked during execution."
                            } else if (pollCode != '200') {
                                echo "Poll attempt #${attempt}: Warning - server returned HTTP ${pollCode}. Retrying in ${pollIntervalSeconds}s..."
                                continue
                            }

                            // Extract current status and counts using jq
                            def status = sh(script: "jq -r '.status // empty' poll_status.json", returnStdout: true).trim()
                            def passed = sh(script: "jq -r '.passedCount // 0' poll_status.json", returnStdout: true).trim()
                            def failed = sh(script: "jq -r '.failedCount // 0' poll_status.json", returnStdout: true).trim()
                            def total  = sh(script: "jq -r '.totalTestCases // 0' poll_status.json", returnStdout: true).trim()

                            echo "Poll #${attempt}: Status = ${status} (Passed: ${passed}, Failed: ${failed}, Total: ${total})"

                            if (status == 'PASSED' || status == 'FAILED' || status == 'CANCELLED') {
                                isTerminal = true
                                env.FINAL_STATUS = status
                                env.PASSED_COUNT = passed
                                env.FAILED_COUNT = failed
                                env.TOTAL_COUNT  = total
                            } else if (status != 'RUNNING' && status != 'QUEUED') {
                                error "Received unexpected execution status: '${status}'. Failing closed."
                            }
                        }

                        if (!isTerminal) {
                            error "Execution timed out after ${attempt * pollIntervalSeconds} seconds without reaching a terminal status."
                        }

                        echo "Execution finished with status: ${env.FINAL_STATUS}"
                    }
                }
            }
        }

        stage('Download Reports') {
            steps {
                withCredentials([string(credentialsId: env.CREDENTIAL_ID, variable: 'OA_TOKEN')]) {
                    script {
                        if (!env.EXECUTION_ID) {
                            echo "Skipping report download: No execution ID available."
                            return
                        }

                        sh 'mkdir -p openautomate-reports'

                        // Download JSON report
                        echo "Downloading structured JSON report..."
                        sh '''
                            set +x
                            printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                            curl -s -S -K - \\
                                 -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}/report/json" \\
                                 -o openautomate-reports/suite-report.json || true
                        '''

                        // Download HTML report
                        echo "Downloading standalone HTML report..."
                        sh '''
                            set +x
                            printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                            curl -s -S -K - \\
                                 -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}/report/html" \\
                                 -o openautomate-reports/suite-report.html || true
                        '''
                    }
                }
            }
        }

        stage('Evaluate Results') {
            steps {
                script {
                    echo "========================================================"
                    echo "Test Suite Execution Summary:"
                    echo "  Project ID:      ${env.PROJECT_ID}"
                    echo "  Suite ID:        ${env.SUITE_ID}"
                    echo "  Execution ID:    ${env.EXECUTION_ID}"
                    echo "  Final Status:    ${env.FINAL_STATUS}"
                    echo "  Passed Tests:    ${env.PASSED_COUNT} / ${env.TOTAL_COUNT}"
                    echo "  Failed Tests:    ${env.FAILED_COUNT}"
                    echo "========================================================"

                    if (env.FINAL_STATUS != 'PASSED') {
                        error "OpenAutomate test suite failed with status '${env.FINAL_STATUS}' (${env.FAILED_COUNT} test(s) failed)."
                    } else {
                        echo "All tests passed successfully!"
                    }
                }
            }
        }
    }

    post {
        always {
            // Archive HTML and JSON reports in Jenkins build artifacts
            archiveArtifacts artifacts: 'openautomate-reports/**', allowEmptyArchive: true

            // Clean up temporary JSON response files from the workspace
            sh 'rm -f trigger_response.json poll_status.json'
        }
    }
}
```

### Explaining Key Parts of the Jenkinsfile

- **Values to Replace**:
  - `OPENAUTOMATE_BASE_URL`: Change to the URL where your OpenAutomate backend is reachable (e.g., `https://qa.openautomate.dev` or `http://192.168.1.50:8080`).
  - `PROJECT_ID`: Your target project ID.
  - `SUITE_ID`: Your test suite ID.
  - `CREDENTIAL_ID`: If you named your Jenkins credential something other than `openautomate-api-token`, update it here.
- **Credential Handling**:
  The script uses `withCredentials([string(credentialsId: ..., variable: 'OA_TOKEN')])`. When calling `curl`, the token is piped via `printf ... | curl -K -`. This ensures the token never appears in the agent's process list (`ps aux`) and is never printed in build logs.
- **Execution Polling**:
  The loop checks status every 10 seconds up to 60 times (10 minutes total). If your suite takes longer, increase `maxPollAttempts`.
- **Result Determination**:
  The pipeline checks `env.FINAL_STATUS`. If the status is anything other than `'PASSED'` (such as `'FAILED'` or `'CANCELLED'`), `error(...)` fails the Jenkins build immediately.
- **Report Archiving**:
  The `post { always { ... } }` block ensures reports are archived even if tests fail, making it easy to download and inspect failure details.

---

## Section G — Run the First Test

Follow this checklist to trigger and verify your first automated test run:

1. **Commit and Push**: Ensure the `Jenkinsfile` is committed to your repository branch.
2. **Confirm Credential**: Go to **Jenkins > Manage Jenkins > Credentials** and verify that `openautomate-api-token` exists and is marked as a **Secret text** credential.
3. **Trigger Build**: Navigate to your Jenkins job and click **Build Now** in the left sidebar.
4. **Open Console Output**:
   - In the **Build History** box, click the running build number (e.g., `#1`).
   - Click **Console Output** in the left sidebar.
5. **Observe Progress**:
   - Verify that the tool check passes (`curl` and `jq` found).
   - Observe the line `Execution started successfully. Execution ID: exec-...`.
   - Watch the polling loop output: `Poll #1: Status = RUNNING (Passed: 0, Failed: 0, Total: 5)`.
6. **Verify Completion**:
   - Watch the status transition to `PASSED` or `FAILED`.
   - Confirm reports are downloaded.
7. **View Archived Reports**:
   - Return to the build status page (`/job/<job-name>/<build-number>/`).
   - Look under **Build Artifacts**. You will see the `openautomate-reports` folder containing:
     - `suite-report.html`: Open directly in your browser to view a visual test execution report with screenshots and step breakdowns.
     - `suite-report.json`: Structured test execution data.
8. **Verify Failure Handling**:
   - If any test case in the suite fails, confirm that the Jenkins build turns **RED** (Failed).

---

## Section H — Common Problems

Use this table to diagnose and resolve common issues:

| Problem | What it usually means | What to check and fix |
|---|---|---|
| **Jenkins cannot connect to OpenAutomate** | Network or URL issue | • Verify `OPENAUTOMATE_BASE_URL` is reachable from the Jenkins agent: run `curl -I <OPENAUTOMATE_BASE_URL>/api/v1/auth/csrf` from the agent terminal.<br/>• Check DNS resolution, port numbers, and firewall rules between Jenkins and OpenAutomate. |
| **HTTP 401 Unauthorized** | Token is invalid, expired, or revoked | • Verify the credential secret in Jenkins matches the token from OpenAutomate.<br/>• In OpenAutomate, open **Service Accounts > API Tokens** and check if the token status is `Active` (not `Expired` or `Revoked`). If expired, generate a new token and update the Jenkins credential. |
| **HTTP 403 Forbidden** | Insufficient permissions | • Verify the service account belongs to the project specified by `PROJECT_ID`.<br/>• Confirm the service account has the **MAINTAINER** role (the `VIEWER` role cannot execute tests).<br/>• Check that the token has the `TEST_EXECUTE` scope. |
| **HTTP 404 Not Found** | Incorrect Project ID or Suite ID | • Double-check `PROJECT_ID` and `SUITE_ID` in your `Jenkinsfile`. Open the project and suite in the OpenAutomate web interface to confirm the exact ID strings. |
| **Missing `curl` or `jq` error** | Jenkins agent missing required CLI tools | • Install `curl` and `jq` on the Jenkins build machine or container image (e.g., `apt-get install -y curl jq` or `apk add curl jq`). |
| **Execution takes too long / Times out** | Test suite duration exceeds polling limit | • In the `Jenkinsfile`, increase `maxPollAttempts` (e.g., set to `120` for 20 minutes) or increase `timeout` in the `options` block. |
| **Reports are missing from build artifacts** | Execution aborted before reports generated | • Check the Jenkins console output to see if the execution was cancelled or if the OpenAutomate server encountered an unhandled exception before reaching a terminal status. |
| **Jenkins reports success when tests failed** | Pipeline logic not checking final status | • Ensure your `Jenkinsfile` includes the `Evaluate Results` stage which checks `if (env.FINAL_STATUS != 'PASSED') error(...)`. |

---

## Section I — Security Tips

Follow these best practices to keep your automated testing workflow secure:

- **Store tokens only in Jenkins Credentials**: Never hardcode API tokens into your `Jenkinsfile`, scripts, or Git repository.
- **Do not commit tokens to source control**: Add temporary response or secret files to `.gitignore`.
- **Do not print tokens in pipeline logs**: Always pass tokens to tools like `curl` via standard input (`-K -`) or file-based headers, rather than via command-line arguments that appear in process tables (`ps`).
- **Use HTTPS for production deployments**: Ensure `OPENAUTOMATE_BASE_URL` uses `https://` in production to protect credentials and test payloads in transit.
- **Apply the principle of least privilege**: Assign service accounts the `MAINTAINER` role for test execution. Never assign platform administrator privileges to CI/CD service accounts.
- **Rotate tokens periodically**: Set a sensible expiration time (e.g., 90 days) when issuing tokens, and rotate them before expiration using the rotation feature in the Service Accounts UI.
- **Revoke exposed tokens immediately**: If a token is accidentally logged or shared, go to **OpenAutomate > Service Accounts**, select the account, and click the trash can icon next to the token to revoke it immediately. Revocation takes effect instantly across all requests.
- **Restrict access to Jenkins build artifacts**: If your tests handle sensitive test data, restrict access to Jenkins job logs and archived HTML reports using Jenkins role-based authorization.

---

## Section J — Final Checklist

Before promoting your pipeline to production, verify each item:

- [ ] OpenAutomate is reachable from the Jenkins agent over the network.
- [ ] The correct `PROJECT_ID` and `SUITE_ID` are configured in the `Jenkinsfile`.
- [ ] The service account has the `MAINTAINER` role in the project.
- [ ] The API token has the `TEST_EXECUTE` and `EXECUTION_READ` scopes.
- [ ] The API token is stored as a **Secret text** credential in Jenkins with ID `openautomate-api-token`.
- [ ] `curl` and `jq` are installed and available on the Jenkins agent.
- [ ] Jenkins successfully triggers the test suite and receives an execution ID.
- [ ] The pipeline waits while tests execute and reports live progress.
- [ ] The pipeline reaches a terminal status (`PASSED` or `FAILED`).
- [ ] JSON and HTML reports are downloaded and archived in Jenkins build artifacts.
- [ ] A failed test suite causes the Jenkins build to fail.
- [ ] No API token is exposed in console logs or committed to source control.
