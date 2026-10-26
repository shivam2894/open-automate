# OpenAutomate — Personal Access Token (PAT) End-User Guide

> **Audience**: Test Engineers, Developers, DevOps Engineers, and System Integrators using OpenAutomate REST APIs.

---

## 1. Overview

A **Personal Access Token (PAT)** is a long-lived credential that allows you to authenticate with OpenAutomate's REST APIs directly from automated scripts, CI/CD pipelines, command-line tools (`curl`, Python, Node.js), or developer tools (Postman, Insomnia) without requiring an interactive web login or browser cookies.

### Key Characteristics:
- **Format**: `oat_p_<keyId>_<secret>` (e.g. `oat_p_4f9a1b2c3d4e_a8f9c2d1e0b3c4d5e6f7a8b9c0d1e2f3`).
- **Identity**: Actions performed with a PAT are attributed to your user account and are recorded in the system audit log.
- **Project Permissions**: Inherits your exact project roles (`OWNER`, `MAINTAINER`, `VIEWER`) across all projects you belong to.
- **Privilege De-escalation**: For security, PATs **never** inherit Platform Administrator privileges (`ROLE_ADMIN`). Administrative endpoints cannot be accessed via PATs.
- **CSRF-Exempt**: Bearer token requests do not require CSRF tokens or cookies.

---

## 2. Step-by-Step: How to Generate a Token in the UI

Follow these steps to create your Personal Access Token in the OpenAutomate web interface:

### Step 1: Open Settings
1. Log in to the OpenAutomate web application (`http://localhost:5173` or your organization's URL).
2. Click your user profile avatar in the lower-left corner of the sidebar navigation.
3. In the pop-up menu, click **Personal Access Tokens** (or navigate directly to `/settings/tokens`).

### Step 2: Create Token
1. On the **Personal Access Tokens** page, click the **Generate New Token** button in the upper-right corner.
2. In the modal:
   - **Token Name**: Enter a descriptive name identifying where the token will be used (e.g. `GitHub-Actions-CI`, `Local-CLI-Automation`, `VS-Code-Script`).
   - **Expiration**: Select a validity window (e.g., 7 days, 30 days, 60 days, 90 days).
3. Click **Generate Token**.

### Step 3: Copy Your Secret
1. A secure disclosure modal will display your raw token:
   ```text
   oat_p_9a8b7c6d5e4f_8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d3e4f5a6b7c
   ```
2. Click the **Copy** button to save the token to your clipboard.
3. Store the token immediately in a secure password manager or CI/CD secret store.

> [!CAUTION]
> **This token will never be displayed again.** OpenAutomate only stores a salted SHA-256 hash. If you lose the token, you must revoke it and generate a new one.

---

## 3. How to Use the Token

### 3.1 Authentication Header
In every HTTP request, pass the token in the `Authorization` header with the `Bearer` scheme:

```http
Authorization: Bearer oat_p_9a8b7c6d5e4f_8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d3e4f5a6b7c
Content-Type: application/json
Accept: application/json
```

### 3.2 Secure Storage in Environment Variables
Avoid hardcoding tokens in scripts. Instead, export the token as an environment variable:

```bash
export OPENAUTOMATE_URL="http://localhost:8080"
export OPENAUTOMATE_PAT="oat_p_9a8b7c6d5e4f_8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d3e4f5a6b7c"
```

And reference it in curl commands:

```bash
curl -X GET "$OPENAUTOMATE_URL/api/v1/auth/me" \
  -H "Authorization: Bearer $OPENAUTOMATE_PAT"
```

---

## 4. Authorization Rules: What Can and Cannot Be Accessed

### ✅ Endpoints You CAN Access
Your PAT can access any non-administrative endpoint where your user account has permissions:

| Subsystem | What You Can Do |
| :--- | :--- |
| **Self Profile & Tokens** | Query `/api/v1/auth/me`, list, create, or revoke your own personal access tokens. |
| **Projects** | List projects, create projects, view metadata, and delete projects you own. |
| **Test Cases** | Create, view, update, and delete test cases and steps. |
| **Object Repository** | Inspect, create, and update locator strategies (CSS, XPath, Text, etc.). |
| **Test Suites** | Author and update test suites, configure parallel/isolated execution. |
| **Execution Engine** | Trigger test runs, poll live step statuses, and cancel active executions. |
| **Datasets** | Upload CSV, JSON, and Excel (`.xlsx`) datasets and inspect tabular rows. |
| **Schedules** | Create, update, toggle, and trigger scheduled runs. |
| **Git Collaboration** | Inspect branch status, commit changes, pull/push remotes, and resolve branches. |
| **Project Members** | View team members, invite members, or update roles (requires `OWNER` or `MAINTAINER`). |
| **Service Accounts** | Create and manage project-scoped CI/CD machine tokens. |
| **Analytics & Artifacts** | Download Playwright traces, execution videos, and view failure analytics. |

---

### ❌ Endpoints You CANNOT Access (Privilege De-escalation)

For enterprise security, OpenAutomate enforces **mandatory privilege de-escalation**:
- PATs **never** carry `ROLE_ADMIN` privileges.
- Even if your user account is an Administrator, a PAT **cannot** access platform administration endpoints.

Attempting to call these endpoints returns **`403 Forbidden`**:
- ❌ `/api/v1/admin/users/**` (User account creation, suspension, role assignment)
- ❌ `/api/v1/admin/projects/**` (Global project ownership transfers)
- ❌ `/api/v1/admin/audit-events/**` (Audit-Log Explorer search and CSV export)
- ❌ `/api/v1/admin/maintenance/**` (Orphaned workspace sweeps and quarantine purges)

*Administrative maintenance requires an interactive browser session with active session cookies.*

---

## 5. API Response Envelopes

### 5.1 Success Envelope
Successful requests return standard HTTP codes (`200 OK`, `201 Created`, `204 No Content`) with JSON bodies.

### 5.2 Error Envelope
All error responses adhere to the standard OpenAutomate error format:

```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "Detailed explanation of what went wrong",
  "timestamp": "2026-10-26T21:00:00.000Z",
  "validationErrors": {
    "fieldName": "Specific validation failure message"
  }
}
```

### Common HTTP Status Codes:
- **`200 OK`**: Request succeeded and returned data.
- **`201 Created`**: Resource created successfully.
- **`204 No Content`**: Action succeeded (e.g. revocation, deletion); no body returned.
- **`400 Bad Request`**: Malformed JSON, missing required fields, or validation failed.
- **`401 Unauthorized`**: Token missing, revoked, expired, or secret invalid.
- **`403 Forbidden`**: You are not a member of the project or tried to access an admin-only endpoint.
- **`404 Not Found`**: The requested project, test case, suite, or object does not exist.
- **`409 Conflict`**: Name conflict, active concurrency lock, or optimistic locking mismatch.

---

## 6. Complete API Reference

---

### Category A: Identity & Token Management

#### 1. Get Current User Profile
Check the identity and permissions of your token.
- **Method**: `GET`
- **Path**: `/api/v1/auth/me`
- **Request Body**: *None*

##### Success (`200 OK`):
```json
{
  "id": "e9b5f40e-2d93-4a11-b489-3543d2c3df42",
  "email": "jane.doe@company.com",
  "firstName": "Jane",
  "lastName": "Doe",
  "roles": ["ROLE_USER"],
  "status": "ACTIVE"
}
```

##### Failure (`401 Unauthorized` - Token Expired or Invalid):
```json
{
  "status": 401,
  "error": "Unauthorized",
  "message": "API token has expired",
  "timestamp": "2026-10-26T21:00:00Z"
}
```

---

#### 2. List Your Personal Access Tokens
View all active and revoked tokens created by your account.
- **Method**: `GET`
- **Path**: `/api/v1/auth/tokens`
- **Request Body**: *None*

##### Success (`200 OK`):
```json
[
  {
    "id": "7f8a9b0c-1d2e-3f4a-5b6c-7d8e9f0a1b2c",
    "keyId": "9a8b7c6d5e4f",
    "name": "CI-Runner",
    "tokenType": "PERSONAL_ACCESS",
    "expiresAt": "2026-11-25T18:00:00Z",
    "createdAt": "2026-10-26T18:00:00Z",
    "lastUsedAt": "2026-10-26T20:45:00Z",
    "revokedAt": null,
    "active": true
  }
]
```

---

#### 3. Create a New Personal Access Token
- **Method**: `POST`
- **Path**: `/api/v1/auth/tokens`
- **Request Headers**: `Content-Type: application/json`
- **Request Body**:
```json
{
  "name": "Nightly-Test-Runner",
  "expiresInDays": 30
}
```

##### Success (`201 Created`):
```json
{
  "id": "7f8a9b0c-1d2e-3f4a-5b6c-7d8e9f0a1b2c",
  "keyId": "9a8b7c6d5e4f",
  "name": "Nightly-Test-Runner",
  "tokenType": "PERSONAL_ACCESS",
  "rawToken": "oat_p_9a8b7c6d5e4f_8b9c0d1e2f3a4b5c6d7e8f9a0b1c2d3e4f5a6b7c",
  "scopes": null,
  "expiresAt": "2026-11-25T18:00:00Z",
  "createdAt": "2026-10-26T18:00:00Z"
}
```

##### Failure (`400 Bad Request` - Validation Error):
```json
{
  "status": 400,
  "error": "Validation Failed",
  "message": "Request validation failed on one or more fields",
  "timestamp": "2026-10-26T21:00:00Z",
  "validationErrors": {
    "name": "Token name must not be blank"
  }
}
```

---

#### 4. Revoke a Token
Immediately deactivate a personal token.
- **Method**: `DELETE`
- **Path**: `/api/v1/auth/tokens/{tokenId}`
- **Request Body**: *None*

##### Success (`204 No Content`):
*No response body.*

##### Failure (`404 Not Found`):
```json
{
  "status": 404,
  "error": "Not Found",
  "message": "API token not found: 7f8a9b0c-1d2e-3f4a-5b6c-7d8e9f0a1b2c",
  "timestamp": "2026-10-26T21:00:00Z"
}
```

---

### Category B: Projects

#### 1. List All Accessible Projects
- **Method**: `GET`
- **Path**: `/api/v1/projects`

##### Success (`200 OK`):
```json
[
  {
    "id": "ecommerce-regression",
    "name": "E-Commerce Regression",
    "description": "Storefront automation test suite",
    "filesystemPath": "/data/workspace/ecommerce-regression",
    "createdAt": "2026-10-15T09:00:00Z",
    "updatedAt": "2026-10-26T18:00:00Z"
  }
]
```

---

#### 2. Create a Project
- **Method**: `POST`
- **Path**: `/api/v1/projects`
- **Request Body**:
```json
{
  "name": "Billing Automation",
  "description": "Payment gateway and billing verification tests",
  "gitOption": "INIT_LOCAL"
}
```

##### Success (`201 Created`):
```json
{
  "id": "billing-automation",
  "name": "Billing Automation",
  "description": "Payment gateway and billing verification tests",
  "filesystemPath": "/data/workspace/billing-automation",
  "createdAt": "2026-10-26T21:05:00Z",
  "updatedAt": "2026-10-26T21:05:00Z"
}
```

##### Failure (`409 Conflict` - Project Already Exists):
```json
{
  "status": 409,
  "error": "Conflict",
  "message": "Project directory already exists: billing-automation",
  "timestamp": "2026-10-26T21:05:00Z"
}
```

---

### Category C: Test Cases

#### 1. List Test Cases in a Project
- **Method**: `GET`
- **Path**: `/api/v1/projects/{projectId}/test-cases`

##### Success (`200 OK`):
```json
[
  {
    "id": "tc-login-success",
    "name": "Valid Login",
    "description": "Verifies successful login flow",
    "stepCount": 4,
    "tags": ["smoke", "auth"],
    "updatedAt": "2026-10-25T14:30:00Z"
  }
]
```

##### Failure (`403 Forbidden` - Not a Project Member):
```json
{
  "status": 403,
  "error": "Forbidden",
  "message": "You are not a member of project 'ecommerce-regression'",
  "timestamp": "2026-10-26T21:00:00Z"
}
```

---

#### 2. Create or Update a Test Case
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/test-cases`
- **Request Body**:
```json
{
  "name": "Valid Login",
  "description": "Verifies successful login flow",
  "steps": [
    {
      "action": "OPEN_URL",
      "target": "https://www.saucedemo.com"
    },
    {
      "action": "SET_TEXT",
      "target": "obj-input-username",
      "value": "standard_user"
    },
    {
      "action": "SET_TEXT",
      "target": "obj-input-password",
      "value": "secret_sauce"
    },
    {
      "action": "CLICK",
      "target": "obj-btn-login"
    },
    {
      "action": "VERIFY_ELEMENT_TEXT",
      "target": "obj-inventory-header",
      "expected": "Products"
    }
  ]
}
```

##### Success (`201 Created`):
```json
{
  "id": "valid-login",
  "name": "Valid Login",
  "description": "Verifies successful login flow",
  "steps": [ ... ],
  "updatedAt": "2026-10-26T21:10:00Z"
}
```

---

### Category D: Object Repository

#### 1. Create a Test Object with Multiple Locators
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/objects`
- **Request Body**:
```json
{
  "name": "Login Button",
  "locators": [
    {
      "strategy": "CSS",
      "value": "input[data-test='login-button']",
      "priority": 1,
      "enabled": true
    },
    {
      "strategy": "XPATH",
      "value": "//input[@id='login-button']",
      "priority": 2,
      "enabled": true
    }
  ]
}
```

##### Success (`201 Created`):
```json
{
  "id": "obj-login-button",
  "name": "Login Button",
  "locators": [
    {
      "strategy": "CSS",
      "value": "input[data-test='login-button']",
      "priority": 1,
      "enabled": true
    },
    {
      "strategy": "XPATH",
      "value": "//input[@id='login-button']",
      "priority": 2,
      "enabled": true
    }
  ]
}
```

---

### Category E: Test Execution Engine

#### 1. Trigger Immediate Test Case Execution
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/executions`
- **Request Body**:
```json
{
  "testCaseId": "valid-login",
  "browser": "CHROMIUM",
  "headless": true
}
```

##### Success (`201 Created`):
```json
{
  "executionId": "exec-d4e5f6a7-b8c9-0d1e",
  "status": "RUNNING",
  "startTime": "2026-10-26T21:15:00Z",
  "testCaseId": "valid-login",
  "browser": "CHROMIUM"
}
```

---

#### 2. Poll Execution Status & Step Results
- **Method**: `GET`
- **Path**: `/api/v1/projects/{projectId}/executions/{executionId}`

##### Success (`200 OK` - Completed):
```json
{
  "id": "exec-d4e5f6a7-b8c9-0d1e",
  "status": "PASSED",
  "durationMs": 2840,
  "startTime": "2026-10-26T21:15:00Z",
  "endTime": "2026-10-26T21:15:02Z",
  "steps": [
    {
      "stepIndex": 1,
      "action": "OPEN_URL",
      "status": "PASSED",
      "durationMs": 1100
    },
    {
      "stepIndex": 2,
      "action": "SET_TEXT",
      "status": "PASSED",
      "durationMs": 350
    },
    {
      "stepIndex": 3,
      "action": "CLICK",
      "status": "PASSED",
      "durationMs": 280
    }
  ]
}
```

---

#### 3. Cancel Running Execution
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/executions/{executionId}/cancel`
- **Request Body**: *None*

##### Success (`200 OK`):
```json
{
  "executionId": "exec-d4e5f6a7-b8c9-0d1e",
  "status": "CANCELLED",
  "message": "Execution cancellation requested"
}
```

---

### Category F: Datasets (Data-Driven Testing)

#### 1. Upload a Dataset (CSV, JSON, or Excel)
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/datasets`
- **Request Headers**: `Content-Type: multipart/form-data`
- **Form Fields**:
  - `file`: binary spreadsheet or CSV file
  - `name`: dataset display name

##### Success (`201 Created`):
```json
{
  "id": "ds-user-credentials",
  "name": "User Credentials",
  "filename": "credentials.csv",
  "format": "CSV",
  "rowCount": 25,
  "columns": ["username", "role", "expected_status"]
}
```

##### Failure (`400 Bad Request` - Unsupported Format):
```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "Unsupported file format. Accepted formats are .csv, .json, and .xlsx",
  "timestamp": "2026-10-26T21:16:00Z"
}
```

---

### Category G: Git Collaboration

#### 1. Check Working Tree Git Status
- **Method**: `GET`
- **Path**: `/api/v1/projects/{projectId}/git/status`

##### Success (`200 OK`):
```json
{
  "currentBranch": "main",
  "clean": true,
  "uncommittedChanges": 0,
  "aheadRemote": 1,
  "behindRemote": 0
}
```

---

#### 2. Commit Working Tree Changes
- **Method**: `POST`
- **Path**: `/api/v1/projects/{projectId}/git/commit`
- **Request Body**:
```json
{
  "message": "Add test cases for checkout discounts"
}
```

##### Success (`200 OK`):
```json
{
  "commitId": "8f9a0b1c2d3e4f5a6b7c8d9e0f1a2b3c4d5e6f7a",
  "branch": "main",
  "filesCommitted": 3
}
```

---

### Category H: Privilege De-escalation (Blocked Endpoints)

#### 1. Attempting to Query Administrative Audit Logs
- **Method**: `GET`
- **Path**: `/api/v1/admin/audit-events`

##### Expected Result (`403 Forbidden`):
```json
{
  "status": 403,
  "error": "Forbidden",
  "message": "Access is denied",
  "timestamp": "2026-10-26T21:20:00Z"
}
```
*Explanation: PAT authentication intentionally strips `ROLE_ADMIN` privileges. Administrative operations require an interactive administrator browser session.*

---

## 7. Practical CLI Examples

### Example 1: Check Current User
```bash
curl -s -X GET "http://localhost:8080/api/v1/auth/me" \
  -H "Authorization: Bearer $OPENAUTOMATE_PAT" | jq .
```

### Example 2: List All Test Cases in a Project
```bash
curl -s -X GET "http://localhost:8080/api/v1/projects/my-project/test-cases" \
  -H "Authorization: Bearer $OPENAUTOMATE_PAT" | jq .
```

### Example 3: Trigger a Headless Chromium Test Run
```bash
curl -s -X POST "http://localhost:8080/api/v1/projects/my-project/executions" \
  -H "Authorization: Bearer $OPENAUTOMATE_PAT" \
  -H "Content-Type: application/json" \
  -d '{
    "testCaseId": "valid-login",
    "browser": "CHROMIUM",
    "headless": true
  }' | jq .
```

### Example 4: Poll Execution Status Until Completed
```bash
EXECUTION_ID="exec-d4e5f6a7-b8c9-0d1e"

while true; do
  STATUS=$(curl -s -X GET "http://localhost:8080/api/v1/projects/my-project/executions/$EXECUTION_ID" \
    -H "Authorization: Bearer $OPENAUTOMATE_PAT" | jq -r .status)
  echo "Current Execution Status: $STATUS"
  if [[ "$STATUS" == "PASSED" || "$STATUS" == "FAILED" || "$STATUS" == "CANCELLED" ]]; then
    break
  fi
  sleep 2
done
```

---

## 8. Troubleshooting & FAQ

#### Q: Why do I receive `401 Unauthorized`?
- **Cause 1**: The token has expired. Check `expiresAt` on `/settings/tokens`.
- **Cause 2**: The token was revoked.
- **Cause 3**: The token string in your header is missing the `Bearer ` prefix or has leading/trailing whitespace.
- **Cause 4**: The secret part of `oat_p_<keyId>_<secret>` was truncated or mistyped.

#### Q: Why do I receive `403 Forbidden` on project endpoints?
- **Cause**: Your user account is not a member of the project, or your assigned role (`VIEWER`) does not permit mutating actions like editing tests or running executions. Contact the project `OWNER` to adjust your membership role.

#### Q: Why do I receive `403 Forbidden` on `/api/v1/admin/*` endpoints even though I am an administrator?
- **Cause**: By security design, OpenAutomate enforces **privilege de-escalation** on all PATs. Administrator credentials must never be automated via long-lived static bearer tokens. Use an interactive browser session with session cookies for platform administration.

#### Q: I lost my token secret. How can I recover it?
- **Answer**: Tokens cannot be recovered. Go to **Settings** -> **Personal Access Tokens**, click **Revoke** on the lost token, and generate a new token.
