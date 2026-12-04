# Stage 2 Architecture Research Report — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 2 — Core Architecture Explorers  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Branch:** `conditional_execution`  
**Baseline Commit SHA:** `23d14c8727fa0b3611dfa4efe021241befb4f086`

---

## 1. Purpose

This report documents the repository-verified architectural facts used to populate Stage 2 of the OpenAutomate Architecture & Engineering Guide (`System Overview`, `Developer Onboarding Path`, and the `Three-View Architecture Explorer`).

## 2. Five-Area Repository Layout

OpenAutomate is structured into two distinct build ecosystems across five top-level product areas:

1. **Maven Reactor (`pom.xml`) — 3 modules:**
   - `execution-core`: Shared Java execution library defining the 9-subtype `TestNode` AST, `FlowExecutionEngine`, `StepExecutor`, and `BrowserSessionContext`.
   - `backend`: Spring Boot 4.1.2 Control Plane executable WAR serving 40 REST/STOMP controllers, security filters, 7-tier PostgreSQL lock ordering, Grid dispatch/recovery, and actuator metrics.
   - `worker`: Headless Playwright worker daemon (`RabbitAutoConfiguration` excluded) that polls Control Plane via outbound HTTP/HTTPS, executes tests, and uploads artifacts.
2. **npm / Vite Projects — 2 projects:**
   - `frontend`: React 18.3.1 + Vite 5.4.11 SPA (`frontend/package.json`) containing the Admin Console and the embedded Architecture & Engineering Guide at `/admin/architecture`.
   - `extension`: Chrome Manifest V3 browser extension (`extension/package.json`) for recording, inspection, and element picking.

## 3. Control Plane vs. Execution Plane & Execution Paths

- **Local Execution Path (In-Process):** Initiated from the workspace UI via `ExecutionController` and executed directly inside Control Plane's `ExecutionService`, invoking `FlowExecutionEngine` and Playwright in-process before persisting results and streaming STOMP updates.
- **Grid / Worker Execution Path (Distributed):** Enqueued into `execution_dispatch_queue` under 7-tier PostgreSQL locking in `CanonicalExecutionCoordinationService`. Workers poll Control Plane over outbound HTTP/HTTPS (`WorkerDispatchController`), execute with fencing tokens, and upload results/artifacts back to Control Plane.

## 4. Docker Compose Topology Baseline (`docker/docker-compose.yml`)

Direct inspection of `docker/docker-compose.yml` confirmed:

- **Services:** `19` Docker Compose services (`19` container instances).
- **Networks:** `9` declared Docker networks.
- **Volumes:** `29` declared volumes (`10` persistent data bind volumes plus configuration/mount volumes).

## 5. Visualization Library Compatibility

- Evaluated `@xyflow/react` `13.0.3` against `frontend/package.json` (`react` `18.3.1`, `react-dom` `18.3.1`).
- Verified peerDependencies (`react >=18`, `react-dom >=18`) are compatible with zero peer conflicts.
- Isolated `@xyflow/react` into its own Rollup manual chunk (`reactflow`) in `frontend/vite.config.ts` and lazy-loaded `ArchitectureFlowCanvas.tsx` via `React.lazy`.
