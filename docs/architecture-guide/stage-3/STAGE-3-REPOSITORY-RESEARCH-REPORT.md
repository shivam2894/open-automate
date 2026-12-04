# Stage 3 Repository Research Report — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 3 — Feature-to-Code Catalog  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**HEAD SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`

---

## 1. Research Method

Inspected `frontend/src/pages/`, `frontend/src/components/`, `frontend/src/hooks/`, `frontend/src/api/`, `backend/src/main/java/com/openautomate/controller/` (`40` controllers), `backend/src/main/java/com/openautomate/service/`, `execution-core/src/main/java/`, `worker/src/main/java/`, `extension/src/`, `backend/src/main/resources/db/migration/V1__init_openautomate_platform.sql` (`40` tables), and test suites across all modules.

## 2. Discovered & Verified Features (14)

1. `feat-auth-rbac`: Authentication, CSRF & Role-Based Access Control (`Security`)
2. `feat-project-management`: Project Management & Workspace Governance (`Project Management`)
3. `feat-test-authoring`: Test Case & Flow Authoring (`Test Authoring`)
4. `feat-object-repository`: Object Repository Management (`Object Management`)
5. `feat-web-spy`: Web Spy & Object Inspection (`Browser Automation`)
6. `feat-web-recorder`: Web Recorder & Flow Synthesis (`Browser Automation`)
7. `feat-extension-bridge`: Chrome MV3 Extension Bridge & Distribution (`Integrations`)
8. `feat-local-execution`: Local Browser Execution (In-Process) (`Execution & Orchestration`)
9. `feat-grid-execution`: Distributed Grid Execution & Worker Lifecycle (`Execution & Orchestration`)
10. `feat-execution-progress-reporting`: Live Execution Progress & Result Reporting (`Reporting & Observability`)
11. `feat-execution-artifacts`: Execution Artifacts & Playwright Trace Viewer (`Reporting & Observability`)
12. `feat-git-collaboration`: Project Git Synchronization & Versioning (`Integrations`)
13. `feat-data-driven-testing`: Data-Driven Datasets & Variable Mapping (`Test Authoring`)
14. `feat-admin-observability-incidents`: Admin Observability, Incidents & DLQ Replay (`Reporting & Observability`)

## 3. Source-Verification Audit

- Verified all `247` feature-source associations (`170` unique source/test reference identities: `138` unique implementation/configuration `SourceReference` + `32` unique `FeatureTestRef`) in `featureCatalog.ts` against disk and pinned commit `23d14c8727fa0b3611dfa4efe021241befb4f086` (`0` missing files, `0` missing symbols).
- Corrected initial assumptions caught during verification:
  - `FlowExecutionEngine.java` resides under `execution-core/src/main/java/com/openautomate/service/execution/flow/FlowExecutionEngine.java`.
  - `gridAdmin.ts`, `adminIncidents.ts`, and `adminDlq.ts` export individual async functions (`fetchGridWorkers`, `fetchIncidents`, `fetchDlqRecords`) rather than object wrappers.
