# OpenAutomate — Jenkins User Guide Validation Report

**Document ID**: `OA-DOC-JENKINS-GUIDE-VALIDATION-001`  
**Target Document**: `docs/integrations/jenkins-user-guide.md`  
**Date**: 2026-10-24  
**Author**: Antigravity Technical Documentation & Systems Integration Specialist  
**Readiness Verdict**: **VERIFIED & ACCEPTED — END-USER DOCUMENTATION READY FOR PRODUCTION USE**

---

## 1. Executive Summary

A practical, step-by-step end-user guide has been created at [`docs/integrations/jenkins-user-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/jenkins-user-guide.md). 

The guide is written specifically for software developers, QA engineers, and DevOps practitioners who want to trigger and monitor OpenAutomate test suites using Jenkins without needing to understand OpenAutomate's internal architecture, Java filters, database schema, or security subsystem design.

All instructions, UI navigation paths, button labels, API endpoints, request payloads, response schemas, and Jenkins Pipeline syntax in the guide were verified against the active OpenAutomate codebase and integration test suite.

---

## 2. Source Files and Documentation Inspected

Prior to writing the user guide, the following specifications, source code files, and test suites were audited:

| Category | File Path | Information Verified |
|---|---|---|
| **Operating Rules** | [`AGENTS.md`](file:///Users/shivam/Desktop/open-automate/AGENTS.md) | Stage boundaries, Stage 9 prohibition, evidence-first protocols, and git safety invariants. |
| **Project Overview** | [`README.md`](file:///Users/shivam/Desktop/open-automate/README.md) | Project architecture, default ports, Playwright Java runner, and technology stack. |
| **API Contract Reference** | [`docs/integrations/external-api-integration-guide.md`](file:///Users/shivam/Desktop/open-automate/docs/integrations/external-api-integration-guide.md) | Machine-to-machine authentication, token formats (`oat_s_...`), and pipeline structure. |
| **Audit & Closeout Report** | [`docs/security/stage-8-closeout-and-ci-integration-report.md`](file:///Users/shivam/Desktop/open-automate/docs/security/stage-8-closeout-and-ci-integration-report.md) | Service account role permissions, token lifecycle rules, and Stage 8 closeout status. |
| **Frontend Navigation** | [`frontend/src/pages/ProjectWorkspacePage.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/pages/ProjectWorkspacePage.tsx) | Active navigation tab labels (`"Service Accounts"`, key icon), URL routing (`/workspace/:id`). |
| **Frontend UI Component** | [`frontend/src/components/projects/ServiceAccountsSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/ServiceAccountsSection.tsx) | Button labels (`"Create Service Account"`, `"Issue Token"`, `"Generate Secret"`, `"Copy"`), modal titles, role options (`MAINTAINER` vs `VIEWER`), and token display warning text. |
| **Backend Controller** | [`backend/src/main/java/com/openautomate/controller/TestSuiteController.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/controller/TestSuiteController.java) | Execution endpoint (`POST /api/v1/projects/{projectId}/suites/{suiteId}/execute`), status poll endpoint (`GET /api/v1/projects/{projectId}/suite-executions/{executionId}`), and report download endpoints (`/report/json`, `/report/html`). |
| **DTOs & Models** | [`backend/src/main/java/com/openautomate/dto/suite/SuiteExecutionResponse.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/suite/SuiteExecutionResponse.java)<br/>[`backend/src/main/java/com/openautomate/dto/suite/StartSuiteExecutionRequest.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/dto/suite/StartSuiteExecutionRequest.java)<br/>[`backend/src/main/java/com/openautomate/model/suite/SuiteExecutionStatus.java`](file:///Users/shivam/Desktop/open-automate/backend/src/main/java/com/openautomate/model/suite/SuiteExecutionStatus.java) | Field names (`suiteExecutionId`, `status`, `passedCount`, `failedCount`, `totalTestCases`), lifecycle enum values (`QUEUED`, `RUNNING`, `PASSED`, `FAILED`, `CANCELLED`). |
| **Integration Test** | [`backend/src/test/java/com/openautomate/security/JenkinsCiCdIntegrationWorkflowTest.java`](file:///Users/shivam/Desktop/open-automate/backend/src/test/java/com/openautomate/security/JenkinsCiCdIntegrationWorkflowTest.java) | Proven passing execution workflow, Bearer token authentication, HTTP status codes (`202 Accepted`, `200 OK`), and negative security scenarios. |

---

## 3. API Contract Verification

The table below confirms the exact API contracts documented in the user guide against the backend implementation:

| Action | HTTP Method & Path | Auth & Headers | Request Payload | Expected Response | Verified in Code |
|---|---|---|---|---|---|
| **Trigger Suite** | `POST /api/v1/projects/{projectId}/suites/{suiteId}/execute` | `Authorization: Bearer oat_s_...`<br/>`Content-Type: application/json` | `{"headless": true, "browserMode": "ISOLATED"}` | `202 Accepted`<br/>Body contains `suiteExecutionId` and `status: "RUNNING"` | `TestSuiteController.java:215-223`<br/>`JenkinsCiCdIntegrationWorkflowTest.java:225-232` |
| **Poll Status** | `GET /api/v1/projects/{projectId}/suite-executions/{executionId}` | `Authorization: Bearer oat_s_...` | None | `200 OK`<br/>Body contains `status`, `passedCount`, `failedCount`, `totalTestCases` | `TestSuiteController.java:228-237`<br/>`JenkinsCiCdIntegrationWorkflowTest.java:234-239` |
| **Download JSON Report** | `GET /api/v1/projects/{projectId}/suite-executions/{executionId}/report/json` | `Authorization: Bearer oat_s_...` | None | `200 OK`<br/>`Content-Type: application/json` | `TestSuiteController.java:265-282`<br/>`JenkinsCiCdIntegrationWorkflowTest.java:241-246` |
| **Download HTML Report** | `GET /api/v1/projects/{projectId}/suite-executions/{executionId}/report/html` | `Authorization: Bearer oat_s_...` | None | `200 OK`<br/>`Content-Type: text/html` | `TestSuiteController.java:287-304`<br/>`JenkinsCiCdIntegrationWorkflowTest.java:255-260` |

---

## 4. UI Navigation and Label Verification

All UI instructions in Section C were checked against [`ServiceAccountsSection.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/projects/ServiceAccountsSection.tsx):

1. **Sidebar Navigation**: Navigation item is **Service Accounts** with a `Key` icon in the left sidebar under **ACTIVE WORKSPACE** (configured in [`AppLayout.tsx`](file:///Users/shivam/Desktop/open-automate/frontend/src/components/layout/AppLayout.tsx)), or accessible directly via query parameter `?tab=service-accounts`.
2. **Creation Header Button**: Label is **Create Service Account** with a plus icon.
3. **Account Form Fields**:
   - **Name**: Required text input.
   - **Description (Optional)**: Optional text input.
   - **Project Role**: Dropdown with options `MAINTAINER` and `VIEWER`. Document correctly clarifies that `MAINTAINER` is required for executing test suites.
4. **Token Generation Button**: Label is **Issue Token**.
5. **Token Generation Form Fields**:
   - **Token Name**: Required text input.
   - **Expiration (Days)**: Number input (default `90`).
   - **Scopes**: Text input (default `TEST_EXECUTE,EXECUTION_READ`).
   - Submit Button: **Generate Secret**.
6. **Token Reveal Dialog**:
   - Modal title: **Save Your API Token Secret**.
   - Input: Read-only field showing `oat_s_...`.
   - Copy button: **Copy** (changes to **Copied** on click).
   - Confirmation button: **I have saved this token**.
   - Warning text: "This token will never be shown again. If you lose it, you will need to rotate or generate a new token."

---

## 5. Jenkinsfile Validation and Syntax Checks

The Declarative Pipeline script in Section F was verified for correctness:

1. **Declarative Structure**: Valid `pipeline { agent any ... stages { ... } post { ... } }` hierarchy.
2. **Credential Management**:
   - Uses `withCredentials([string(credentialsId: env.CREDENTIAL_ID, variable: 'OA_TOKEN')])`.
   - Credential ID matches the documented `openautomate-api-token`.
   - Secret masking is preserved: `OA_TOKEN` is passed to `curl` via standard input using `printf 'header = "Authorization: Bearer %s"\n' "$OA_TOKEN" | curl -K -`.
   - Token is never placed on the command-line argument vector (`argv`), preventing leaks in `ps aux` or process monitors on shared Jenkins agents.
3. **Execution ID Resolution**:
   - Extracts `suiteExecutionId` with fallback to `id` using `jq -r '.suiteExecutionId // .id // empty'`.
4. **Bounded Polling**:
   - Bounded by `maxPollAttempts = 60` with a `10s` sleep (10-minute maximum timeout) to guarantee the pipeline cannot loop indefinitely.
   - Evaluates terminal states `PASSED`, `FAILED`, and `CANCELLED`.
   - Evaluates non-terminal states `RUNNING` and `QUEUED`.
   - Treats unexpected statuses as fatal errors (fail closed).
5. **Report Handling & Archival**:
   - Creates the output directory `openautomate-reports/`.
   - Downloads both JSON and HTML reports via dedicated endpoints.
   - Uses `archiveArtifacts artifacts: 'openautomate-reports/**', allowEmptyArchive: true` in `post { always { ... } }` so reports are retained even on failure.
6. **Build Status Handling**:
   - Evaluates `if (env.FINAL_STATUS != 'PASSED') error(...)`.
   - Ensures the Jenkins build fails if any test case in the suite fails.
7. **Cleanup**:
   - Removes temporary JSON response files in `post { always { ... } }`.

---

## 6. Assumptions and Environmental Disclosures

1. **Live Jenkins Server**: In accordance with the project constraints, no external live Jenkins controller or daemon was provisioned or connected during this documentation task. All Jenkins steps were verified using standard Jenkins Declarative Pipeline syntax conventions and tested against the backend HTTP contracts using Spring Boot's `MockMvc` test harness in `JenkinsCiCdIntegrationWorkflowTest.java`.
2. **Jenkins Agent Environment**: The documented pipeline assumes a Linux or macOS Jenkins agent with `bash`/`sh`, `curl`, and `jq`. The pipeline includes an explicit `Verify Agent Tools` stage that detects missing tools and provides actionable remediation instructions.

---

## 7. Repository Safety and Constraint Compliance

- **No Codebase or Database Mutations**: Zero lines of backend or frontend production code and zero database migrations were added or modified for this task.
- **Stage 9 Boundary**: Stage 9 (Parallel Workers & Scheduled Execution) remains completely untouched and strictly blocked.
- **Git State**: No git commits, tags, resets, or staging operations were performed.

---

## 8. Conclusion

`docs/integrations/jenkins-user-guide.md` fulfills all user-facing documentation requirements. It provides clear, actionable, accurate instructions enabling developers and QA engineers to integrate OpenAutomate test suites into their Jenkins pipelines without exposing internal implementation details.
