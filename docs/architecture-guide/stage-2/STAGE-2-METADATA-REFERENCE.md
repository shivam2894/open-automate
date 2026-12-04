# Stage 2 Metadata Reference — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 2 — Core Architecture Explorers  
**Location:** `frontend/src/data/architecture-guide/`

---

## 1. Core Type Definitions (`types.ts`)

- **`ArchitectureComponent`**: Represents a system actor, logical module, runtime service, Compose service/container, network, or external dependency with `id`, `name`, `layer`/`category`, `summary`, `responsibilities`, `interfaces`, and `sourceRefs`.
- **`Relationship`**: Represents a directed communication or dependency edge (`id`, `sourceId`, `targetId`, `protocol`, `mode` sync vs. async/stream, `description`, `sourceRefs`).
- **`DiagramViewId`**: Union of the three Stage 2 architectural views:
  1. System Context (`12` rendered nodes in headless verification)
  2. Logical Component Architecture (`14` rendered nodes in headless verification)
  3. Deployment & Infrastructure Topology (`18` rendered nodes in headless verification)
- **`DiagramViewDefinition`**: Holds `id`, `title`, `question`, `summary`, `groups` (`DiagramGroup[]`), `nodes` (`DiagramNodePlacement[]`), and `relationshipIds`.
- **`OnboardingStep`**: Represents each of the `10` guided developer onboarding steps (`stepNumber`, `title`, `summary`, `estimatedMinutes`, `keyPaths`, `sourceRefs`, `nextStepId`).

## 2. Section Registry (`sections.ts`)

- **Total sections:** `13`
- **Available in Stage 2 (`2`):**
  - `system-overview` (`System Overview & Onboarding Path`, level: `Understand`)
  - `architecture-explorer` (`Architecture Explorer`, level: `Explore`)
- **Planned for Stages 3–6 (`11`):** Remaining 11 sections retain `status: 'planned'`.

## 3. Graph Projection & Validation

- **`buildReactFlowGraph` (`graphAdapter.ts`)**: Converts a `DiagramViewDefinition`, component map, and relationship list into `@xyflow/react` `Node[]` and `Edge[]` structures, distinguishing synchronous/direct edges from asynchronous/streaming edges.
- **`validateArchitectureMetadata` (`validation.ts`)**: Validates that every `DiagramNodePlacement` references a known `ArchitectureComponent`, every `Relationship` references valid `sourceId`/`targetId` components, and every `sourceRef` passes `buildGitHubSourceUrl` sanitization.
