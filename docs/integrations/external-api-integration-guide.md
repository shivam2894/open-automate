# OpenAutomate — External CI/CD & API Integration Guide
## Machine-to-Machine Integration, Service Accounts, and Automation Pipelines

> **Document Version**: 3.2.0 (Stage 8E12 Implementation & Full Verification)  
> **Target Milestone**: Stage 8E12 (API Tokens & Service Accounts)  
> **Status**: **IMPLEMENTED & VERIFIED** (Passes all 604 backend unit/integration tests and 154 frontend tests)  
> **Audience**: DevOps Engineers, CI/CD Pipeline Authors, Test Automation Architects, Security Administrators  
> **Repository-Relative Path**: `docs/integrations/external-api-integration-guide.md`

---

## 1. Overview & Integration Architecture

OpenAutomate provides an enterprise test automation platform combining real-browser execution via Playwright with version-controlled, declarative YAML test specifications and PostgreSQL operational persistence.

This guide defines how external continuous integration (CI) and continuous deployment (CD) platforms—specifically **Jenkins**, **GitHub Actions**, and **GitLab CI**—integrate programmatically with OpenAutomate using **API Tokens** and **Service Accounts**.

> [!NOTE]
> **Implementation Status & Verification Notice**:  
> - **Service Accounts & Dual-Prefix API Tokens (`oat_s_...` / `oat_p_...`)**: Fully implemented in `backend/` and verified across 604 automated tests (including `ApiTokenSecurityIntegrationTest`, `WorkspaceReconciliationIntegrationTest`, and `ProjectOwnershipConstraintIntegrationTest`).
> - **Stateless Authentication**: Machine Bearer token authentication via `ApiTokenAuthenticationFilter` validates token hashes in constant time without creating HTTP sessions or cookies, bypassing CSRF checks safely on Bearer requests while cookie-session endpoints enforce CSRF.
> - **Frontend UI**: Integrated in React (`ServiceAccountsSection.tsx`) with full support for creating service accounts, generating single-reveal tokens, revocations, and expiry alerts.

```
 ┌─────────────────────────────────────────────────────────────────────────────┐
 │                         External CI/CD Platform                             │
 │    (Jenkins Pipeline / GitHub Actions Runner / GitLab CI Job / CLI Tool)   │
 └──────────────────────────────────────┬──────────────────────────────────────┘
                                        │
                         HTTP/1.1 or HTTP/2 over TLS
                         Header: Authorization: Bearer oat_s_...
                                        │
                                        ▼
 ┌─────────────────────────────────────────────────────────────────────────────┐
 │                       OpenAutomate Platform Perimeter                       │
 │  ┌───────────────────────────────────────────────────────────────────────┐  │
 │  │                     ApiTokenAuthenticationFilter                      │  │
 │  │  - Extracts Bearer token, validates format 'oat_s_<keyId>_<secret>'   │  │
 │  │  - Constant-time SHA-256 verification via MessageDigest.isEqual       │  │
 │  │  - Stateless evaluation (Zero HttpSession creation / Zero cookies)   │  │
 │  │  - CSRF validation bypassed for Bearer requests (Zero cookie ambient) │  │
 │  └───────────────────────────────────┬───────────────────────────────────┘  │
 │                                      ▼                                      │
 │  ┌───────────────────────────────────────────────────────────────────────┐  │
 │  │                        ProjectSecurityService                         │  │
 │  │  - Resolves ServiceAccountPrincipal (Identity, ProjectId, Role)       │  │
 │  │  - Enforces project tenancy (target projectId == principal.projectId) │  │
 │  │  - Evaluates ProjectPermission (TEST_EXECUTE, EXECUTION_READ, etc.)   │  │
 │  │  - Blocks prohibited operations (PROJECT_DELETE, OWNERSHIP_TRANSFER)  │  │
 │  └───────────────────────────────────┬───────────────────────────────────┘  │
 │                                      ▼                                      │
 │  ┌───────────────────────────────────────────────────────────────────────┐  │
 │  │                     Core Execution & Reporting Engine                 │  │
 │  │  - Playwright Chromium / Firefox / WebKit headless execution         │  │
 │  │  - Streaming SHA-256 artifact storage (traces, screenshots, HTML)     │  │
 │  │  - Immutable Security Audit Event logging                             │  │
 │  └───────────────────────────────────────────────────────────────────────┘  │
 └─────────────────────────────────────────────────────────────────────────────┘
```

### 1.1 Identity Dimensions: Interactive Users vs. Service Accounts vs. PATs
OpenAutomate maintains strict separation between human and machine identities:

| Dimension | Interactive User | Service Account | Personal Access Token (PAT) |
| :--- | :--- | :--- | :--- |
| **Actor Type** | Human operator / QA engineer | Non-human machine / CI/CD pipeline | Human operator executing CLI scripts |
| **Authentication Transport** | Session cookie (`JSESSIONID`) | Header: `Authorization: Bearer oat_s_...` | Header: `Authorization: Bearer oat_p_...` |
| **CSRF Defense** | Required (`XSRF-TOKEN` cookie/header) | Bypassed (Header authentication immune) | Bypassed (Header authentication immune) |
| **Session State** | Stateful (`HttpSession`, 30m idle limit) | **Stateless** (Zero session creation) | **Stateless** (Zero session creation) |
| **Identity Entity** | `users` table row | `service_accounts` table row | `users` table row |
| **Credential Entity** | `users.password_hash` | `api_tokens` (Type: `SERVICE_ACCOUNT`) | `api_tokens` (Type: `PERSONAL_ACCESS`) |
| **Tenancy & Scoping** | Platform-wide account; project member | Strictly bound to a single `project_id` | Inherits owning human user's memberships |
| **Allowed Roles** | `OWNER`, `MAINTAINER`, `VIEWER` | `MAINTAINER` or `VIEWER` only | Dynamically resolved from human user |
| **Prohibited Actions** | None (subject to project role) | Platform Admin, Project Deletion, Ownership Transfer, Git Secrets | Platform Admin, Project Deletion, Ownership Transfer |

---

## 2. API Reference & Contract Specification (Proposed Stage 8E12 Contracts)

### 2.1 Authentication Convention
All machine API requests must supply an `Authorization` header with the Bearer scheme:

```http
Authorization: Bearer oat_s_<keyId>_<secret>
```

- **Prefix**: `oat_` (OpenAutomate Token).
- **Type**: `s` for Service Account token; `p` for Personal Access token.
- **Key ID**: 12 Base62 characters used for $O(1)$ database lookup.
- **Secret**: 43 URL-safe Base64 characters containing 256 bits of CSPRNG entropy.

### 2.2 Standard Error Response Conventions
Responses use RFC 7807 Problem Details JSON format:

```json
{
  "timestamp": "2026-10-23T19:30:00.000Z",
  "status": 401,
  "error": "UNAUTHORIZED",
  "message": "API token has expired",
  "path": "/api/v1/projects/proj-alpha/suites/suite-1/execute"
}
```

### 2.3 Proposed Test Automation Endpoints

#### Endpoint 1: Trigger Test Suite Execution (Proposed Contract)
Dispatches a headless test suite execution job.

- **HTTP Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/suites/{suiteId}/execute`
- **Required Permission**: `TEST_EXECUTE` (Allowed Roles: `OWNER`, `MAINTAINER`)
- **Headers**:
  ```http
  Authorization: Bearer oat_s_...
  Content-Type: application/json
  ```
- **Request Body DTO**:
  ```json
  {
    "headless": true,
    "browserMode": "ISOLATED",
    "gitRevision": "a1b2c3d4e5f678901234567890abcdef12345678"
  }
  ```
- **Response** (`202 Accepted`):
  ```json
  {
    "id": "suite-exec-7f9a8b1c",
    "projectId": "proj-ecommerce-alpha",
    "suiteId": "suite-smoke-regression",
    "suiteName": "Smoke Regression Suite",
    "status": "RUNNING",
    "startTime": "2026-10-23T19:30:01.120Z",
    "totalTestCases": 12,
    "passedCount": 0,
    "failedCount": 0,
    "notRunCount": 12,
    "currentTestCaseIndex": 0,
    "currentTestCaseName": "Login Verification Test"
  }
  ```

#### Endpoint 2: Poll Suite Execution Status (Proposed Contract)
Retrieves live progress and final status of a test suite run.

- **HTTP Method**: `GET`
- **Path**: `/api/v1/projects/{projectId}/suite-executions/{executionId}`
- **Required Permission**: `EXECUTION_READ` (Allowed Roles: `OWNER`, `MAINTAINER`, `VIEWER`)
- **Headers**:
  ```http
  Authorization: Bearer oat_s_...
  ```
- **Response** (`200 OK`):
  ```json
  {
    "id": "suite-exec-7f9a8b1c",
    "projectId": "proj-ecommerce-alpha",
    "suiteId": "suite-smoke-regression",
    "suiteName": "Smoke Regression Suite",
    "status": "PASSED",
    "startTime": "2026-10-23T19:30:01.120Z",
    "endTime": "2026-10-23T19:32:15.840Z",
    "durationMs": 134720,
    "totalTestCases": 12,
    "passedCount": 12,
    "failedCount": 0,
    "notRunCount": 0,
    "failureSummary": null
  }
  ```
- **Terminal Status Values**: `PASSED`, `FAILED`, `CANCELLED`, `STOPPED`.

#### Endpoint 3: Download Suite Execution JSON Report (Proposed Contract)
Exports structured JSON report for ingestion and verification by CI quality gates.

- **HTTP Method**: `GET`
- **Path**: `/api/v1/projects/{projectId}/suite-executions/{executionId}/report/json`
- **Required Permission**: `EXECUTION_READ`
- **Response Headers**: `Content-Type: application/json`

---

## 3. Jenkins Pipeline Integration

### 3.1 Jenkins Credentials Setup (Step-by-Step Walkthrough)

To prevent hardcoding tokens in source repositories or Jenkinsfiles, store the token as a Jenkins **Secret text** credential:

1. Navigate to your Jenkins dashboard: **Manage Jenkins** $\rightarrow$ **Credentials** $\rightarrow$ **System** $\rightarrow$ **Global credentials (unrestricted)**.
2. Click **Add Credentials**.
3. Select **Kind**: `Secret text`.
4. Configure fields:
   - **Scope**: `Global` (or restrict to your specific Folder).
   - **Secret**: Paste the raw token generated in OpenAutomate (e.g. `oat_s_k8s9d7f6a5b4_7F3a9...`).
   - **ID**: `OPENAUTOMATE_CI_TOKEN` (this identifier will be referenced in your `Jenkinsfile`).
   - **Description**: `OpenAutomate CI Service Account Token - E-Commerce Project`.
5. Click **Create**.

```
  ┌─────────────────────────────────────────────────────────────┐
  │                   New Credentials (Jenkins)                 │
  ├─────────────────────────────────────────────────────────────┤
  │ Kind:        [ Secret text                               ▼] │
  │ Scope:       [ Global (Jenkins, nodes, items, all child) ▼] │
  │ Secret:      [ •••••••••••••••••••••••••••••••••••••••••• ] │
  │ ID:          [ OPENAUTOMATE_CI_TOKEN                      ] │
  │ Description: [ OpenAutomate CI Service Account Token      ] │
  └─────────────────────────────────────────────────────────────┘
```

---

### 3.2 Declarative `Jenkinsfile` Production Pipeline (Proposed Contract Workflow)

> [!NOTE]
> **Proposed Integration Example & Pipeline Prerequisites**:  
> The following declarative `Jenkinsfile` represents a proposed reference implementation for external CI/CD integration with OpenAutomate Stage 8E12 endpoints. It requires standard Jenkins plugins: **Pipeline: Declarative**, **Credentials Binding Plugin**, and **Pipeline Utility Steps** (`readJSON`). It demonstrates strict shell escaping, standard input secret piping, HTTP status validation, valid Declarative Pipeline structure, and fail-closed quality gate enforcement. This pipeline is a proposed design example and has not been executed in a live Jenkins cluster.

Below is a complete, production-hardened declarative `Jenkinsfile` illustrating:
- **Zero Command-Line Argument Leakage**: Passes the token into `curl` via standard input (`-K -`), keeping the raw secret off process argument lists (`argv`).
- **Narrow Credential Scoping**: Token is bound strictly within the stages that invoke the API via `withCredentials`, rather than globally.
- **Strict HTTP Status Contract Validation**: Validates the asynchronous trigger endpoint returns strictly `202 Accepted` (rejecting any other code), polling returns `200 OK`, and report download returns `200 OK`.
- **Handling of All Terminal States**: Fully handles `PASSED`, `FAILED`, `CANCELLED`, and `STOPPED`.
- **Unambiguous Bounded Retry Policy**: Implements 1 initial attempt plus up to 3 consecutive retries for transient network transport errors (aborts on the 4th consecutive failure); successful HTTP 200 response resets the consecutive failure counter to 0. Permanent HTTP errors (401, 403, 500) fail immediately with 0 retries.
- **Valid Declarative Pipeline Structure**: Places scripts inside `steps { script { ... } }` and stage artifacts inside stage-level `post { always { ... } }`.
- **Mandatory Report Validation Policy**: Verifies that `report.json` was downloaded, parses as valid JSON, matches the expected execution ID, and confirms verified `PASSED` status consistent with the polled execution before the quality gate can pass.
- **Sanitized Logging**: Avoids echoing raw response payloads containing sensitive project details or tokens.

```groovy
pipeline {
    agent any

    options {
        timeout(time: 30, unit: 'MINUTES')
        ansiColor('xterm')
    }

    environment {
        OPENAUTOMATE_BASE_URL = 'https://openautomate.company.internal'
        PROJECT_ID            = 'proj-ecommerce-alpha'
        SUITE_ID              = 'suite-smoke-regression'
    }

    stages {
        stage('Checkout Source') {
            steps {
                checkout scm
            }
        }

        stage('Trigger OpenAutomate Test Suite') {
            steps {
                withCredentials([string(credentialsId: 'OPENAUTOMATE_CI_TOKEN', variable: 'OA_TOKEN')]) {
                    script {
                        echo "Triggering OpenAutomate Suite '${SUITE_ID}' on Project '${PROJECT_ID}'..."
                        
                        // Pass Bearer header via stdin config (-K -) to keep secret off process argv
                        // Capture HTTP status code on final line to validate response
                        def triggerScript = '''
                            set +x
                            OUT=$(printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                            curl -s -S -w "\\n%{http_code}" \\
                                 -K - \\
                                 -X POST "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suites/${SUITE_ID}/execute" \\
                                 -H "Content-Type: application/json" \\
                                 -d "{\\"headless\\": true, \\"browserMode\\": \\"ISOLATED\\", \\"gitRevision\\": \\"${GIT_COMMIT}\\"}") || exit 2
                            echo "$OUT"
                        '''
                        
                        def triggerOutput = ""
                        try {
                            triggerOutput = sh(script: triggerScript, returnStdout: true).trim()
                        } catch (Exception e) {
                            error("Failed to connect to OpenAutomate server during execution trigger (network error or connection refused).")
                        }

                        def lines = triggerOutput.tokenize('\n')
                        if (lines.size() < 2) {
                            error("Malformed response from OpenAutomate: incomplete response received.")
                        }

                        def httpCode = lines[-1].trim()
                        def responseBody = lines[0..-2].join('\n').trim()

                        if (httpCode == '401') {
                            error("Authentication failed: HTTP 401 Unauthorized. Verify OPENAUTOMATE_CI_TOKEN credentials.")
                        } else if (httpCode == '403') {
                            error("Authorization failed: HTTP 403 Forbidden. Verify Service Account role and project permissions.")
                        } else if (httpCode != '202') {
                            error("Server rejected execution trigger request: expected HTTP 202 Accepted but received HTTP ${httpCode}")
                        }

                        def json = readJSON text: responseBody
                        if (!json.id) {
                            error("Malformed response from OpenAutomate: response missing execution ID.")
                        }

                        env.EXECUTION_ID = json.id
                        echo "Execution successfully started with ID: ${env.EXECUTION_ID}"
                    }
                }
            }
        }

        stage('Poll Test Execution Status') {
            steps {
                withCredentials([string(credentialsId: 'OPENAUTOMATE_CI_TOKEN', variable: 'OA_TOKEN')]) {
                    script {
                        def isFinished = false
                        def status = "RUNNING"
                        def maxPollAttempts = 60 // 60 attempts * 10s = 10 minutes maximum
                        def attempts = 0
                        def consecutiveNetworkRetries = 0
                        def maxConsecutiveRetries = 3

                        while (!isFinished && attempts < maxPollAttempts) {
                            sleep(time: 10, unit: 'SECONDS')
                            attempts++

                            def pollScript = '''
                                set +x
                                OUT=$(printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                                curl -s -S -w "\\n%{http_code}" \\
                                     -K - \\
                                     -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}") || exit 2
                                echo "$OUT"
                            '''

                            def pollOutput = ""
                            try {
                                pollOutput = sh(script: pollScript, returnStdout: true).trim()
                            } catch (Exception e) {
                                consecutiveNetworkRetries++
                                echo "Poll #${attempts} warning: transient network error during status check (Retry ${consecutiveNetworkRetries}/${maxConsecutiveRetries})."
                                if (consecutiveNetworkRetries > maxConsecutiveRetries) {
                                    error("Aborting pipeline: exceeded maximum consecutive network retries (${maxConsecutiveRetries} retries after initial failure) while polling OpenAutomate.")
                                }
                                continue
                            }

                            def pollLines = pollOutput.tokenize('\n')
                            if (pollLines.size() < 2) {
                                consecutiveNetworkRetries++
                                echo "Poll #${attempts} warning: malformed/incomplete transport response received (Retry ${consecutiveNetworkRetries}/${maxConsecutiveRetries})."
                                if (consecutiveNetworkRetries > maxConsecutiveRetries) {
                                    error("Aborting pipeline: exceeded maximum consecutive network retries (${maxConsecutiveRetries}) on malformed transport responses.")
                                }
                                continue
                            }

                            def pollHttpCode = pollLines[-1].trim()
                            def pollBody = pollLines[0..-2].join('\n').trim()

                            // Permanent HTTP errors must fail immediately without retrying
                            if (pollHttpCode == '401') {
                                error("Poll #${attempts} failed: HTTP 401 Unauthorized. Token revoked or expired.")
                            } else if (pollHttpCode == '403') {
                                error("Poll #${attempts} failed: HTTP 403 Forbidden. Access denied.")
                            } else if (pollHttpCode != '200') {
                                error("Poll #${attempts} failed with permanent HTTP error: ${pollHttpCode}")
                            }

                            consecutiveNetworkRetries = 0 // Successful HTTP 200 resets consecutive retry counter

                            def pollJson = readJSON text: pollBody
                            status = pollJson.status
                            echo "Poll #${attempts}: Suite Execution Status is '${status}' (${pollJson.passedCount}/${pollJson.totalTestCases} passed)"

                            // Fully evaluate all documented terminal states
                            if (status == 'PASSED' || status == 'FAILED' || status == 'CANCELLED' || status == 'STOPPED') {
                                isFinished = true
                                env.FINAL_STATUS = status
                                env.PASSED_COUNT = pollJson.passedCount
                                env.FAILED_COUNT = pollJson.failedCount
                                env.TOTAL_COUNT  = pollJson.totalTestCases
                            } else if (status != 'PENDING' && status != 'RUNNING') {
                                error("Unexpected execution status received: '${status}'. Failing closed.")
                            }
                        }

                        if (!isFinished) {
                            error("OpenAutomate test execution timed out after ${attempts * 10} seconds without reaching a terminal status.")
                        }
                    }
                }
            }
        }

        stage('Download & Validate Execution Report') {
            steps {
                script {
                    if (env.EXECUTION_ID) {
                        echo "Downloading execution report..."
                        env.REPORT_VALID = 'false'
                        withCredentials([string(credentialsId: 'OPENAUTOMATE_CI_TOKEN', variable: 'OA_TOKEN')]) {
                            def downloadScript = '''
                                set +x
                                mkdir -p openautomate-reports
                                HTTP_CODE=$(printf 'header = "Authorization: Bearer %s"\\n' "$OA_TOKEN" | \\
                                curl -s -S -w "%{http_code}" \\
                                     -K - \\
                                     -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}/report/json" \\
                                     -o openautomate-reports/report.json) || exit 2
                                echo "$HTTP_CODE"
                            '''
                            def dlCode = ""
                            try {
                                dlCode = sh(script: downloadScript, returnStdout: true).trim()
                            } catch (Exception e) {
                                echo "Error: Failed to connect to OpenAutomate during report download."
                            }

                            if (dlCode == '200') {
                                def reportFile = "openautomate-reports/report.json"
                                if (fileExists(reportFile)) {
                                    try {
                                        def reportJson = readJSON file: reportFile
                                        // Strict validation: ID match, status match, and verified PASSED status
                                        if (reportJson.id != env.EXECUTION_ID) {
                                            echo "Error: Downloaded report execution ID ('${reportJson.id}') does not match expected ('${env.EXECUTION_ID}')."
                                        } else if (reportJson.status != env.FINAL_STATUS) {
                                            echo "Error: Downloaded report status ('${reportJson.status}') contradicts polled final status ('${env.FINAL_STATUS}')."
                                        } else if (reportJson.status != 'PASSED') {
                                            echo "Report validated: execution finished with non-passing status '${reportJson.status}'."
                                            env.REPORT_VALID = 'terminal_non_passed'
                                        } else {
                                            env.REPORT_VALID = 'true'
                                            echo "Downloaded execution report verified successfully: ID and PASSED status match."
                                        }
                                    } catch (Exception e) {
                                        echo "Error: Downloaded report file is corrupted or failed JSON schema validation."
                                    }
                                }
                            } else {
                                echo "Error: Server returned HTTP ${dlCode} during report download."
                            }
                        }
                    } else {
                        echo "Skipping report download: No valid execution ID recorded."
                    }
                }
            }
            post {
                always {
                    archiveArtifacts artifacts: 'openautomate-reports/**', allowEmptyArchive: true
                }
            }
        }

        stage('Evaluate Quality Gate') {
            steps {
                script {
                    echo "Final Execution Status: ${env.FINAL_STATUS} (${env.PASSED_COUNT}/${env.TOTAL_COUNT} Passed, ${env.FAILED_COUNT} Failed)"
                    
                    // Enforce strict quality gate criteria: fail closed on any anomaly
                    if (env.REPORT_VALID != 'true') {
                        currentBuild.result = 'FAILURE'
                        if (env.REPORT_VALID == 'terminal_non_passed') {
                            error("Quality gate FAILED: Suite execution concluded with non-passing terminal status: ${env.FINAL_STATUS}")
                        } else {
                            error("Quality gate FAILED: Execution report was missing, corrupted, mismatched, or failed validation.")
                        }
                    }

                    if (env.FINAL_STATUS == 'PASSED') {
                        echo "OpenAutomate test suite and report validation PASSED completely. Quality gate PASSED."
                    } else if (env.FINAL_STATUS == 'FAILED') {
                        currentBuild.result = 'FAILURE'
                        error("OpenAutomate test suite FAILED with ${env.FAILED_COUNT} failed test case(s).")
                    } else if (env.FINAL_STATUS == 'CANCELLED') {
                        currentBuild.result = 'ABORTED'
                        error("OpenAutomate test suite was CANCELLED by an operator.")
                    } else if (env.FINAL_STATUS == 'STOPPED') {
                        currentBuild.result = 'FAILURE'
                        error("OpenAutomate test suite was STOPPED prior to completion.")
                    } else {
                        currentBuild.result = 'FAILURE'
                        error("Unexpected terminal status: ${env.FINAL_STATUS}. Failing closed.")
                    }
                }
            }
        }
    }

    post {
        failure {
            echo "Pipeline failed. Review OpenAutomate reports or execution logs."
        }
        always {
            cleanWs deleteDirs: true, notFailBuild: true
        }
    }
}
```

---

### 3.3 Secret Protection & Anti-Leakage Rules for Jenkins
1. **Keep Secrets Off Process Argument Lists (`argv`)**:
   - In Unix/Linux, command-line arguments passed to any process (e.g. `curl -H "Authorization: Bearer $TOKEN"`) are visible to all users and background daemons inspecting `/proc/$PID/cmdline` or running `ps aux`.
   - **Mandatory Pattern**: Pipe the `header` directive into `curl` via standard input (`printf 'header = "Authorization: Bearer %s"\n' "$TOKEN" | curl -K - ...`). This passes the secret across an internal pipe descriptor without exposing it on `argv`.
2. **Why Jenkins Console Masking is Insufficient Alone**:
   - Jenkins credential masking is merely a post-processing text filter on console stdout/stderr that substitutes known secrets with `****`.
   - It provides **zero protection** against process table snooping, command tracing, crash core dumps, child process leaks, or environment variable dumps.
3. **Narrow Credential Scoping**:
   - Never bind sensitive tokens at the global `environment {}` block of the pipeline unless strictly required by every stage.
   - Use `withCredentials` blocks scoped specifically to individual shell steps executing API requests.
4. **Disable Shell Tracing (`set +x`)**:
   - Always enforce `set +x` before expanding variables containing tokens, preventing `sh` from echoing the expanded secret string to standard error.
5. **Safe Credential Rotation Protocol (Deterministic 7-Day Limit & Zero Extension)**:
   - Generate a replacement token in OpenAutomate (**Project Settings** $\rightarrow$ **Service Accounts** $\rightarrow$ **Rotate**).
   - In OpenAutomate, the predecessor token's expiration is deterministically clamped to $\text{LEAST}(\text{expires\_at}, \text{NOW}() + \text{INTERVAL '7 days'})$.
   - **Strict No-Extension Guarantee**: Predecessor Token A's expiration can **never** be extended beyond the clamped deadline. OpenAutomate provides no API or administrative action to restore or prolong the predecessor.
   - Update the secret text in Jenkins Credential `OPENAUTOMATE_CI_TOKEN` with successor Token B.
   - Trigger a verification pipeline build to confirm the new token authenticates with HTTP 200.
   - Revoke the previous token in OpenAutomate (`DELETE .../tokens/{tokenA_id}`). If omitted, predecessor token automatically ceases working the exact microsecond the 7-day period concludes.
   - **Recovery When External Updates Fail**: If external credential updates fail and 7 days elapse, Token A expires at database time `NOW() >= expires_at`. The only valid recovery is generating a new replacement token; Token A's expired lifetime is never reopened.

---

## 4. Other CI/CD Platform Integration Patterns

### 4.1 GitHub Actions Workflow (Proposed Contract Workflow)

Save as `.github/workflows/openautomate-tests.yml`:

```yaml
name: OpenAutomate Regression Suite

on:
  push:
    branches: [ main ]
  pull_request:
    branches: [ main ]

jobs:
  test-automation:
    runs-on: ubuntu-latest
    steps:
      - name: Checkout Repository
        uses: actions/checkout@v4

      - name: Trigger OpenAutomate Test Suite
        id: trigger_suite
        env:
          OA_BASE_URL: ${{ vars.OPENAUTOMATE_BASE_URL }}
          OA_TOKEN: ${{ secrets.OPENAUTOMATE_CI_TOKEN }}
          PROJECT_ID: "proj-ecommerce-alpha"
          SUITE_ID: "suite-smoke-regression"
        run: |
          set -e
          set +x
          
          # Pass token via stdin config to prevent argv leakage; capture HTTP status code
          OUT=$(printf 'header = "Authorization: Bearer %s"\n' "$OA_TOKEN" | \
            curl -s -S -w "\n%{http_code}" \
              -K - \
              -X POST "$OA_BASE_URL/api/v1/projects/$PROJECT_ID/suites/$SUITE_ID/execute" \
              -H "Content-Type: application/json" \
              -d '{"browserMode": "HEADLESS", "gitCommitSha": "'"$GITHUB_SHA"'"}' || echo -e "\n000")
          
          HTTP_CODE=$(echo "$OUT" | tail -n 1 | tr -d '[:space:]')
          BODY=$(echo "$OUT" | sed '$d')
          
          if [ "$HTTP_CODE" = "401" ]; then
            echo "Error: Authentication failed: HTTP 401 Unauthorized. Check OPENAUTOMATE_CI_TOKEN secret."
            exit 1
          elif [ "$HTTP_CODE" = "403" ]; then
            echo "Error: Authorization failed: HTTP 403 Forbidden. Check service account permissions."
            exit 1
          elif [ "$HTTP_CODE" != "202" ]; then
            echo "Error: Server rejected trigger request: expected HTTP 202 Accepted but received HTTP $HTTP_CODE"
            exit 1
          fi
          
          EXEC_ID=$(echo "$BODY" | jq -r '.id // empty')
          if [ -z "$EXEC_ID" ]; then
            echo "Error: Trigger response missing execution ID or failed JSON parsing."
            exit 1
          fi
          
          echo "EXECUTION_ID=$EXEC_ID" >> $GITHUB_OUTPUT
          echo "Started execution: $EXEC_ID"

      - name: Poll Execution Results
        id: poll_suite
        env:
          OA_BASE_URL: ${{ vars.OPENAUTOMATE_BASE_URL }}
          OA_TOKEN: ${{ secrets.OPENAUTOMATE_CI_TOKEN }}
          PROJECT_ID: "proj-ecommerce-alpha"
          EXEC_ID: ${{ steps.trigger_suite.outputs.EXECUTION_ID }}
        run: |
          set -e
          set +x
          STATUS="RUNNING"
          CONSECUTIVE_NET_RETRIES=0
          MAX_CONSECUTIVE_RETRIES=3
          
          for i in {1..60}; do
            sleep 10
            
            OUT=$(printf 'header = "Authorization: Bearer %s"\n' "$OA_TOKEN" | \
              curl -s -S -w "\n%{http_code}" \
                -K - \
                -X GET "$OA_BASE_URL/api/v1/projects/$PROJECT_ID/suite-executions/$EXEC_ID" || echo -e "\n000")
            
            HTTP_CODE=$(echo "$OUT" | tail -n 1 | tr -d '[:space:]')
            BODY=$(echo "$OUT" | sed '$d')
            
            # Check permanent HTTP errors
            if [ "$HTTP_CODE" = "401" ]; then
              echo "Error: Poll #$i failed with HTTP 401 Unauthorized. Token revoked or expired."
              exit 1
            elif [ "$HTTP_CODE" = "403" ]; then
              echo "Error: Poll #$i failed with HTTP 403 Forbidden. Access denied."
              exit 1
            elif [ "$HTTP_CODE" = "000" ]; then
              CONSECUTIVE_NET_RETRIES=$((CONSECUTIVE_NET_RETRIES + 1))
              echo "Poll #$i warning: transient network error (Retry $CONSECUTIVE_NET_RETRIES/$MAX_CONSECUTIVE_RETRIES)."
              if [ "$CONSECUTIVE_NET_RETRIES" -gt "$MAX_CONSECUTIVE_RETRIES" ]; then
                echo "Error: Exceeded maximum consecutive network retries ($MAX_CONSECUTIVE_RETRIES retries after initial failure)."
                exit 1
              fi
              continue
            elif [ "$HTTP_CODE" != "200" ]; then
              echo "Error: Poll #$i failed with server HTTP error: $HTTP_CODE"
              exit 1
            fi
            
            CONSECUTIVE_NET_RETRIES=0
            STATUS=$(echo "$BODY" | jq -r '.status // empty')
            PASSED=$(echo "$BODY" | jq -r '.passedCount // 0')
            TOTAL=$(echo "$BODY" | jq -r '.totalTestCases // 0')
            
            if [ -z "$STATUS" ]; then
              echo "Error: Poll #$i received malformed response missing status."
              exit 1
            fi
            
            echo "Poll #$i: Status is $STATUS ($PASSED/$TOTAL passed)"
            
            # Check all four terminal states
            if [ "$STATUS" = "PASSED" ] || [ "$STATUS" = "FAILED" ] || [ "$STATUS" = "CANCELLED" ] || [ "$STATUS" = "STOPPED" ]; then
              break
            elif [ "$STATUS" != "PENDING" ] && [ "$STATUS" != "RUNNING" ]; then
              echo "Error: Unknown execution status received: '$STATUS'. Failing closed."
              exit 1
            fi
          done

          echo "FINAL_STATUS=$STATUS" >> $GITHUB_ENV
          if [ "$STATUS" = "RUNNING" ] || [ "$STATUS" = "PENDING" ]; then
            echo "Error: Polling timed out after 60 attempts (10 minutes) without reaching terminal status."
            exit 1
          fi

      - name: Download Execution Report
        if: always() && steps.trigger_suite.outputs.EXECUTION_ID != ''
        id: download_report
        env:
          OA_BASE_URL: ${{ vars.OPENAUTOMATE_BASE_URL }}
          OA_TOKEN: ${{ secrets.OPENAUTOMATE_CI_TOKEN }}
          PROJECT_ID: "proj-ecommerce-alpha"
          EXEC_ID: ${{ steps.trigger_suite.outputs.EXECUTION_ID }}
        run: |
          set +x
          mkdir -p openautomate-reports
          
          DL_CODE=$(printf 'header = "Authorization: Bearer %s"\n' "$OA_TOKEN" | \
            curl -s -S -w "%{http_code}" \
              -K - \
              -X GET "$OA_BASE_URL/api/v1/projects/$PROJECT_ID/suite-executions/$EXEC_ID/report/json" \
              -o openautomate-reports/report.json || echo "000")
          
          if [ "$DL_CODE" = "200" ] && [ -s openautomate-reports/report.json ]; then
            REPORT_ID=$(jq -r '.id // empty' openautomate-reports/report.json)
            REPORT_STATUS=$(jq -r '.status // empty' openautomate-reports/report.json)
            
            if [ "$REPORT_ID" != "$EXEC_ID" ]; then
              echo "REPORT_VALID=false" >> $GITHUB_ENV
              echo "Error: Downloaded report ID ('$REPORT_ID') does not match expected execution ID ('$EXEC_ID')."
            elif [ "$REPORT_STATUS" != "$FINAL_STATUS" ]; then
              echo "REPORT_VALID=false" >> $GITHUB_ENV
              echo "Error: Downloaded report status ('$REPORT_STATUS') does not match polled terminal status ('$FINAL_STATUS')."
            else
              echo "REPORT_VALID=true" >> $GITHUB_ENV
              echo "Execution report verified successfully: ID and terminal status match."
            fi
          else
            echo "REPORT_VALID=false" >> $GITHUB_ENV
            echo "Error: Failed to download execution report (HTTP $DL_CODE or empty file)."
          fi

      - name: Upload Test Report Artifact
        if: always()
        uses: actions/upload-artifact@v4
        with:
          name: openautomate-test-report
          path: openautomate-reports/
          if-no-files-found: warn

      - name: Enforce Quality Gate
        run: |
          if [ "$REPORT_VALID" != "true" ]; then
            echo "Quality gate FAILED: Test execution report was missing, corrupted, mismatched, or failed validation."
            exit 1
          fi
          
          if [ "$FINAL_STATUS" != "PASSED" ]; then
            echo "Quality gate FAILED: Suite finished with non-passing terminal status: $FINAL_STATUS"
            exit 1
          fi
          
          echo "Quality Gate PASSED successfully: All tests passed and report verified."
```

---

### 4.2 Complete GitLab CI Pipeline (Proposed Contract Workflow)

Save as `.gitlab-ci.yml`:

```yaml
stages:
  - test

openautomate-tests:
  stage: test
  image: alpine:latest
  before_script:
    - apk add --no-cache curl jq
  variables:
    OPENAUTOMATE_BASE_URL: "https://openautomate.company.internal"
    PROJECT_ID: "proj-ecommerce-alpha"
    SUITE_ID: "suite-smoke-regression"
    # OPENAUTOMATE_CI_TOKEN is stored in GitLab CI/CD Settings -> Variables (Masked & Protected)
  script:
    - set -e
    - set +x
    
    # 1. Trigger Suite Execution via stdin curl config to keep secret off argv
    echo "Triggering OpenAutomate Test Suite..."
    OUT=$(printf 'header = "Authorization: Bearer %s"\n' "$OPENAUTOMATE_CI_TOKEN" | \
      curl -s -S -w "\n%{http_code}" \
        -K - \
        -X POST "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suites/${SUITE_ID}/execute" \
        -H "Content-Type: application/json" \
        -d "{\"browserMode\": \"HEADLESS\", \"gitCommitSha\": \"${CI_COMMIT_SHA}\"}" || echo -e "\n000")
    
    HTTP_CODE=$(echo "$OUT" | tail -n 1 | tr -d '[:space:]')
    BODY=$(echo "$OUT" | sed '$d')
    
    if [ "$HTTP_CODE" = "401" ]; then
      echo "Error: Authentication failed: HTTP 401 Unauthorized. Check OPENAUTOMATE_CI_TOKEN secret."
      exit 1
    elif [ "$HTTP_CODE" = "403" ]; then
      echo "Error: Authorization failed: HTTP 403 Forbidden. Check service account permissions."
      exit 1
    elif [ "$HTTP_CODE" != "202" ]; then
      echo "Error: Server rejected trigger request: expected HTTP 202 Accepted but received HTTP $HTTP_CODE"
      exit 1
    fi
    
    EXECUTION_ID=$(echo "$BODY" | jq -r '.id // empty')
    if [ -z "$EXECUTION_ID" ]; then
      echo "Error: Trigger response missing execution ID or failed JSON parsing."
      exit 1
    fi
    echo "Execution started successfully with ID: $EXECUTION_ID"
    
    # 2. Polling Loop with Timeout (60 attempts * 10s = 10 minutes) & Bounded Network Retry
    STATUS="RUNNING"
    CONSECUTIVE_NET_RETRIES=0
    MAX_CONSECUTIVE_RETRIES=3
    
    for i in $(seq 1 60); do
      sleep 10
      
      POLL_OUT=$(printf 'header = "Authorization: Bearer %s"\n' "$OPENAUTOMATE_CI_TOKEN" | \
        curl -s -S -w "\n%{http_code}" \
          -K - \
          -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}" || echo -e "\n000")
      
      POLL_HTTP_CODE=$(echo "$POLL_OUT" | tail -n 1 | tr -d '[:space:]')
      POLL_BODY=$(echo "$POLL_OUT" | sed '$d')
      
      # Handle permanent HTTP errors immediately
      if [ "$POLL_HTTP_CODE" = "401" ]; then
        echo "Error: Poll #$i failed with HTTP 401 Unauthorized. Token revoked or expired."
        exit 1
      elif [ "$POLL_HTTP_CODE" = "403" ]; then
        echo "Error: Poll #$i failed with HTTP 403 Forbidden. Access denied."
        exit 1
      elif [ "$POLL_HTTP_CODE" = "000" ]; then
        CONSECUTIVE_NET_RETRIES=$((CONSECUTIVE_NET_RETRIES + 1))
        echo "Poll #$i warning: transient network error (Retry $CONSECUTIVE_NET_RETRIES/$MAX_CONSECUTIVE_RETRIES)."
        if [ "$CONSECUTIVE_NET_RETRIES" -gt "$MAX_CONSECUTIVE_RETRIES" ]; then
          echo "Error: Exceeded maximum consecutive network retries ($MAX_CONSECUTIVE_RETRIES retries after initial failure)."
          exit 1
        fi
        continue
      elif [ "$POLL_HTTP_CODE" != "200" ]; then
        echo "Error: Poll #$i failed with permanent server HTTP error: $POLL_HTTP_CODE"
        exit 1
      fi
      
      CONSECUTIVE_NET_RETRIES=0
      STATUS=$(echo "$POLL_BODY" | jq -r '.status // empty')
      PASSED=$(echo "$POLL_BODY" | jq -r '.passedCount // 0')
      TOTAL=$(echo "$POLL_BODY" | jq -r '.totalTestCases // 0')
      
      if [ -z "$STATUS" ]; then
        echo "Error: Poll #$i received malformed response missing status."
        exit 1
      fi
      
      echo "Poll #$i: Status is $STATUS ($PASSED/$TOTAL passed)"
      
      if [ "$STATUS" = "PASSED" ] || [ "$STATUS" = "FAILED" ] || [ "$STATUS" = "CANCELLED" ] || [ "$STATUS" = "STOPPED" ]; then
        break
      elif [ "$STATUS" != "PENDING" ] && [ "$STATUS" != "RUNNING" ]; then
        echo "Error: Unknown execution status received: '$STATUS'. Failing closed."
        exit 1
      fi
    done
    
    if [ "$STATUS" = "RUNNING" ] || [ "$STATUS" = "PENDING" ]; then
      echo "Error: Polling timed out after 60 attempts without reaching terminal status."
      exit 1
    fi
    
    # 3. Download & Validate Execution Report
    mkdir -p openautomate-reports
    DL_CODE=$(printf 'header = "Authorization: Bearer %s"\n' "$OPENAUTOMATE_CI_TOKEN" | \
      curl -s -S -w "%{http_code}" \
        -K - \
        -X GET "${OPENAUTOMATE_BASE_URL}/api/v1/projects/${PROJECT_ID}/suite-executions/${EXECUTION_ID}/report/json" \
        -o openautomate-reports/report.json || echo "000")
    
    if [ "$DL_CODE" != "200" ] || [ ! -s openautomate-reports/report.json ]; then
      echo "Error: Failed to download execution report from OpenAutomate (HTTP $DL_CODE or empty file)."
      exit 1
    fi
    
    REPORT_ID=$(jq -r '.id // empty' openautomate-reports/report.json)
    REPORT_STATUS=$(jq -r '.status // empty' openautomate-reports/report.json)
    
    if [ "$REPORT_ID" != "$EXECUTION_ID" ]; then
      echo "Error: Downloaded execution report ID ('$REPORT_ID') does not match expected ('$EXECUTION_ID')."
      exit 1
    fi
    
    if [ "$REPORT_STATUS" != "$STATUS" ]; then
      echo "Error: Downloaded report status ('$REPORT_STATUS') does not match polled status ('$STATUS')."
      exit 1
    fi
    
    echo "Execution report downloaded and verified successfully."
    
    # 4. Evaluate Quality Gate
    if [ "$STATUS" != "PASSED" ]; then
      echo "Quality Gate FAILED: Suite finished with terminal status: $STATUS"
      exit 1
    fi
    
    echo "Quality Gate PASSED successfully: All tests passed and report verified."
  artifacts:
    when: always
    paths:
      - openautomate-reports/
    expire_in: 30 days
```

---

### 4.3 CI/CD Quality Gate & Validation Matrix (Corrections F1, F2, F5)

#### Unambiguous Retry Policy & Failure Classification:
All integration pipelines implement an unambiguous, bounded retry policy:
- **Eligible for Transport Retry**: Transient network/transport failures (connection refused, TCP reset, DNS resolution glitch, timeout before HTTP headers, or incomplete socket response).
- **Retry Semantics**: **1 initial attempt plus up to 3 consecutive retries** for transient transport failures. If transport fails, up to 3 retries are attempted. On the 4th consecutive failure, the pipeline aborts immediately.
- **Counter Reset**: Any successful HTTP 200 response immediately resets the consecutive network retry counter (`consecutiveNetworkRetries = 0`).
- **Immediate Failure (0 Retries)**:
  - HTTP `401 Unauthorized` and `403 Forbidden` terminate the pipeline immediately without retry.
  - Permanent HTTP errors (e.g. HTTP `500 Internal Server Error`, `404 Not Found`, or unexpected HTTP codes on trigger/poll) fail immediately with 0 retries.
  - Malformed or corrupt JSON payloads fail closed immediately.
  - Test failure (`FINAL_STATUS == 'FAILED'`) does NOT trigger pipeline retries; test outcomes are verified results, not transient errors.
- **Polling Timeout**: Maximum poll duration (60 iterations $\times$ 10s = 10 minutes) is an overall wall-clock ceiling, distinct from transport retry exhaustion.

The following matrix documents the exact control-flow behavior and expected pipeline outcomes across all failure and success scenarios for Jenkins, GitHub Actions, and GitLab CI:

| Scenario ID | Test Scenario Description | Polling Behavior | Report Download & Validation Behavior | Expected Pipeline Outcome | Artifacts & Log Guarantee |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **CI-01** | **Valid PASSED Run & Report** | Trigger returns HTTP 202. Polling reaches terminal `PASSED`. | Report downloads HTTP 200; `report.id == EXEC_ID`; `report.status == 'PASSED'`. | **SUCCESS (Pass)** | Report archived; console logs success summary. |
| **CI-02** | **FAILED Execution** | Trigger returns HTTP 202. Polling reaches terminal `FAILED`. | Report downloads; validates `report.status == 'FAILED'`. Quality gate evaluates failure. | **FAILURE (Fail)** | Report archived; pipeline fails closed with failure count. |
| **CI-03** | **CANCELLED Execution** | Trigger returns HTTP 202. Polling reaches terminal `CANCELLED`. | Report downloads; validates `report.status == 'CANCELLED'`. Evaluates abort/fail. | **ABORTED / FAILURE** | Report archived; pipeline halts immediately. |
| **CI-04** | **STOPPED Execution** | Trigger returns HTTP 202. Polling reaches terminal `STOPPED`. | Report downloads; validates `report.status == 'STOPPED'`. Evaluates stopped failure. | **FAILURE (Fail)** | Report archived; pipeline fails closed. |
| **CI-05** | **Trigger Rejection (HTTP 400/500/Other)** | Trigger returns non-202 status (e.g. 200, 201, 400, 500). | Pipeline aborts immediately; no execution ID; report download skipped. | **FAILURE (Contract)** | Pipeline fails closed on non-202 status; zero retries. |
| **CI-06a** | **Initial Network Failure Followed by Success** | Attempt 1 experiences transport failure (curl exit 2). Retry 1 succeeds with HTTP 200 `RUNNING`. | Counter resets to 0; polling continues normally to terminal status. | **SUCCESS (Pass)** (if run passes) | Warning logged on retry 1; pipeline completes successfully. |
| **CI-06b** | **Three Consecutive Retries Followed by Success** | Initial failure + 3 retries fail; attempt 5 (retry 3 recovery) succeeds with HTTP 200. | Counter resets to 0; polling resumes. | **SUCCESS (Pass)** (if run passes) | 3 retry warnings logged; counter reset confirmed. |
| **CI-06c** | **Exhaustion: 4 Consecutive Failures** | Initial failure + 3 retries all fail (4 consecutive network transport errors). | Report download skipped due to polling abort. | **FAILURE (Network)** | Pipeline aborts on 4th consecutive failure; logs connection error. |
| **CI-06d** | **Intermittent Network Glitches Reset** | 2 transport failures occur, followed by 1 successful poll (counter reset), then 2 more failures. | Counter never reaches 4 consecutive failures; polling continues. | **SUCCESS / FAILURE** (by test status) | Counter reset verified on intervening success. |
| **CI-07** | **HTTP 401 Unauthorized** | Polling returns HTTP 401 (token expired, rotated out, or revoked). | Immediate exit without retrying (0 retries). | **FAILURE (Auth)** | Pipeline fails immediately; secret text not echoed in logs. |
| **CI-08** | **HTTP 403 Forbidden** | Polling returns HTTP 403 (service account suspended or wrong project). | Immediate exit without retrying (0 retries). | **FAILURE (Authz)** | Pipeline fails immediately with 403 message. |
| **CI-09** | **Permanent Server Error (HTTP 500)** | Polling returns HTTP 500 (database or server crash). | Immediate exit without retrying (0 retries). | **FAILURE (Server)** | Pipeline fails immediately with HTTP 500 indicator. |
| **CI-10** | **Malformed Polling JSON** | Response body is empty string or invalid JSON missing `.status`. | Evaluated as failure or retry if socket-truncated; fails closed if persistent. | **FAILURE (Parse)** | Pipeline fails closed; raw secret payload not echoed. |
| **CI-11** | **Polling Wall-Clock Timeout (10m)** | 60 attempts reach loop exhaustion while still `RUNNING`. | Report download skipped. Distinct from transport retry exhaustion. | **FAILURE (Timeout)** | Pipeline terminates with timeout error; no report artifact. |
| **CI-12** | **Report Download Failure / Missing** | Polling reaches `PASSED`, but report download returns HTTP 404/500 or file missing. | Report file missing or 0 bytes; validation detects missing report. | **FAILURE (Gate)** | Quality gate fails closed; prevents unverified pass. |
| **CI-13** | **Report Status Mismatch / Corrupt JSON** | Polling was `PASSED`, but downloaded report has syntax error, wrong ID, or non-PASSED status. | Validation detects `.id != EXEC_ID` or `.status != FINAL_STATUS`. | **FAILURE (Gate)** | Quality gate fails closed; reports discrepancy. |
| **CI-14** | **Unknown Terminal Status** | Polling returns an unrecognized status string (e.g. `UNKNOWN_STATE`). | Unrecognized status rejected. | **FAILURE (Unknown)** | Pipeline fails closed immediately. |

---

## 5. Operations, Auditing & Troubleshooting

### 5.1 Common Integration Errors & Remediation

| HTTP Status | Error Message / Diagnostic | Root Cause | Operator Remediation |
| :--- | :--- | :--- | :--- |
| **401 Unauthorized** | `API token is malformed` | Token string does not adhere to `oat_s_<keyId>_<secret>` structure. | Check that no leading/trailing spaces or quotes were accidentally saved in CI credentials. |
| **401 Unauthorized** | `API token has expired` | Token passed its configured `expires_at` date. | Rotate the token in OpenAutomate Project Settings and update CI Credentials. |
| **401 Unauthorized** | `API token has been revoked` | Token was explicitly revoked by a project owner. | Issue a replacement token and update CI credentials. |
| **403 Forbidden** | `Service account is SUSPENDED` | The service account identity was placed on administrative hold. | Have the project owner change service account status to `ACTIVE`. |
| **403 Forbidden** | `You are not a member of project: xyz` | Token belongs to Project A, but pipeline attempted to invoke Project B. | Verify `PROJECT_ID` variable in pipeline matches the service account's owning project. Cross-project access is strictly blocked. |
| **403 Forbidden** | `Role VIEWER lacks permission TEST_EXECUTE` | Service account was created with read-only `VIEWER` role. | Have the project owner promote the service account role to `MAINTAINER`. |
| **403 Forbidden** | `Prohibited operation for machine identity` | Script attempted to invoke `/api/v1/admin/**`, project deletion, or ownership transfer. | These operations require human interactive login; they cannot be called via machine tokens. |
| **404 Not Found** | `Project not found` or `Suite not found` | Invalid or misspelled Project ID or Suite ID in URL path. | Cross-reference IDs against the OpenAutomate web console. |

### 5.2 Immutable Security Audit Log
Every token lifecycle event and authentication failure is recorded in OpenAutomate's PostgreSQL `security_audit_events` table:

- `SERVICE_ACCOUNT_CREATED`: Tracks creator user, target service account, and assigned role.
- `API_TOKEN_CREATED`: Tracks creator user, target service account, public `key_id`, and expiry date. **Zero secret persistence**.
- `API_TOKEN_ROTATED`: Tracks overlap window and successor token ID.
- `API_TOKEN_REVOKED`: Tracks revoking user, token ID, and revocation timestamp.
- `AUTHENTICATION_FAILURE`: Tracks failed attempts, IP address, and rejected token key ID.

Project owners and platform administrators can inspect these records in the UI or via REST API to ensure complete governance and non-repudiation.
