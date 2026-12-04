# Stage 3 Feature Traceability Matrix — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 3 — Feature-to-Code Catalog (Reconciled in Stage 3A)  
**Baseline SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`  
**Features Verified:** 14  
**Feature-source associations:** 247 (`215` `SourceReference` + `32` `FeatureTestRef`)  
**Unique source/test reference identities:** 170 (`138` implementation/configuration `SourceReference` + `32` `FeatureTestRef`)

---

| Feature ID | Feature Name | Category | Product Areas | APIs | DB Tables | Tests | Feature-Source Associations (Unique in Feature) | Evidence Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| `feat-auth-rbac` | Authentication, CSRF & Role-Based Access Control | Security | `frontend, backend` | 4 API(s) | 4 table(s) | 3 test suite(s) | 23 (18 unique) | VERIFIED_IMPLEMENTATION |
| `feat-project-management` | Project Management & Workspace Governance | Project Management | `frontend, backend` | 3 API(s) | 4 table(s) | 2 test suite(s) | 19 (16 unique) | VERIFIED_IMPLEMENTATION |
| `feat-test-authoring` | Test Case & Flow Authoring | Test Authoring | `frontend, backend, execution-core` | 3 API(s) | 2 table(s) | 3 test suite(s) | 22 (20 unique) | VERIFIED_IMPLEMENTATION |
| `feat-object-repository` | Object Repository Management | Object Management | `frontend, backend, execution-core` | 2 API(s) | 0 table(s) | 2 test suite(s) | 17 (13 unique) | VERIFIED_IMPLEMENTATION |
| `feat-web-spy` | Web Spy & Object Inspection | Browser Automation | `frontend, backend, extension` | 1 API(s) | 0 table(s) | 2 test suite(s) | 16 (11 unique) | VERIFIED_IMPLEMENTATION |
| `feat-web-recorder` | Web Recorder & Flow Synthesis | Browser Automation | `frontend, backend, extension` | 1 API(s) | 0 table(s) | 2 test suite(s) | 13 (9 unique) | VERIFIED_IMPLEMENTATION |
| `feat-extension-bridge` | Chrome MV3 Extension Bridge & Distribution | Integrations | `frontend, backend, extension` | 1 API(s) | 0 table(s) | 3 test suite(s) | 15 (10 unique) | VERIFIED_IMPLEMENTATION |
| `feat-local-execution` | Local Browser Execution (In-Process) | Execution & Orchestration | `frontend, backend, execution-core` | 2 API(s) | 3 table(s) | 2 test suite(s) | 15 (10 unique) | VERIFIED_IMPLEMENTATION |
| `feat-grid-execution` | Distributed Grid Execution & Worker Lifecycle | Execution & Orchestration | `frontend, backend, execution-core, worker` | 3 API(s) | 4 table(s) | 3 test suite(s) | 27 (21 unique) | VERIFIED_IMPLEMENTATION |
| `feat-execution-progress-reporting` | Live Execution Progress & Result Reporting | Reporting & Observability | `frontend, backend, infrastructure` | 2 API(s) | 1 table(s) | 2 test suite(s) | 15 (12 unique) | VERIFIED_IMPLEMENTATION |
| `feat-execution-artifacts` | Execution Artifacts & Playwright Trace Viewer | Reporting & Observability | `frontend, backend, execution-core, worker` | 2 API(s) | 3 table(s) | 2 test suite(s) | 16 (11 unique) | VERIFIED_IMPLEMENTATION |
| `feat-git-collaboration` | Project Git Synchronization & Versioning | Integrations | `frontend, backend` | 3 API(s) | 1 table(s) | 1 test suite(s) | 14 (11 unique) | VERIFIED_IMPLEMENTATION |
| `feat-data-driven-testing` | Data-Driven Datasets & Variable Mapping | Test Authoring | `frontend, backend` | 2 API(s) | 3 table(s) | 3 test suite(s) | 15 (12 unique) | VERIFIED_IMPLEMENTATION |
| `feat-admin-observability-incidents` | Admin Observability, Incidents & DLQ Replay | Reporting & Observability | `frontend, backend, infrastructure` | 3 API(s) | 3 table(s) | 2 test suite(s) | 20 (17 unique) | VERIFIED_IMPLEMENTATION |

---

> **Stage 3A Reconciliation Note:** The initial Stage 3 matrix counted `path:` fields including `32` `FeatureApiEndpoint.path` strings (`247 + 32 = 279`). Those `32` API paths are already counted in the `APIs` column and are excluded from `Feature-Source Associations` above.
