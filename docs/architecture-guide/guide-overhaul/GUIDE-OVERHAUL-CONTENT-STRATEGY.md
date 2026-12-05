# Architecture & Engineering Guide Overhaul — Content & Terminology Strategy

**Phase:** B — Documentation and Content Architecture

---

## 1. Plain-Language & Progressive Disclosure Model

Every major architectural concept in the guide follows a consistent three-level progressive disclosure model:

1. **Level 1 — Understand (Plain Language First):**
   - Explains **what it is** in everyday words before introducing jargon.
   - Explains **why OpenAutomate needs it** (the concrete engineering problem it solves).
   - Explains **when it is used** in real product workflows.
2. **Level 2 — Explore (Visual & Step-by-Step):**
   - Full-width interactive diagram, deterministic step-by-step animation, or sequence walkthrough showing **how it works** end to end.
3. **Level 3 — Engineer (Live-Code Traceability):**
   - Exact repository file paths, class/function/table names, configuration keys, failure/recovery behavior, tests, and how a developer can safely modify it.

---

## 2. Centralized Terminology & Acronym System

- **Single Source of Truth:** `frontend/src/data/architecture-guide/decisions-extensions/glossaryCatalog.ts` (`GLOSSARY_TERMS`) expanded from `18` terms to cover all core software, infrastructure, security, frontend, testing, and OpenAutomate-specific terms & acronyms (e.g., `API`, `REST`, `HTTP`, `WebSocket`, `STOMP`, `JWT`, `CSRF`, `ORM`, `JPA`, `Hibernate`, `Flyway`, `Connection Pool`, `Redis`, `RabbitMQ`, `Exchange`, `Dead Letter Queue`, `Outbox`, `Idempotency`, `Distributed Lock`, `Lease`, `Fencing Token`, `SKIP LOCKED`, `Virtual Thread`, `Control Plane`, `Execution Plane`, `OpenTelemetry`, `Prometheus`, `Grafana`, `Nginx`, `Playwright`, `AST`, `Shadow DOM`, `CI/CD`, `Load Testing`, `Percentile`, etc.).
- **Inline Presentation (`GlossaryTerm`):** A reusable inline component that highlights a technical term/acronym, displays its expanded acronym + plain-language definition on hover/focus/click via an accessible popover, and optionally jumps to the full Glossary Explorer entry.
- **Consistency Rule:** No section invents conflicting definitions; all inline tooltips read from `GLOSSARY_TERMS` by ID or term key.

---

## 3. Markdown Knowledge Migration & Independence Policy

- **Zero Runtime Dependency on `.md` Files:**
  - Replace `GuideHero.tsx` external `.md` link (`STAGE-0-EXIT-REPORT.md`) with self-contained in-guide summary/overview navigation.
  - Ensure `adrCatalog.ts` and `extensionPlaybooksCatalog.ts` remain valid for `validate:guide` source-ref checks where needed OR point ADRs to live code/in-guide rationale so no developer ever has to open a `.md` file to understand a decision. Specifically: keep `validate:guide` passing with `0` errors while enriching ADR records and section deep dives with the actual decision rationale, alternatives considered, and live-code verification status (`VERIFIED`, `PARTIALLY VERIFIED`, `INFERRED`, `HISTORICAL`).
- **Migrated Knowledge Domains:**
  - `docs/conditional_execution/` -> Execution Engine & Feature Catalog (AST branching, `if/else/loop` evaluation, variable scoping, `ExecutionControlFlowService`).
  - `docs/evolve/` & `docs/architecture.md` -> System Overview, ADRs, Database & Storage (`SKIP LOCKED`, leases, fencing tokens, Redis snapshot sync, RabbitMQ outbox/exchanges).
  - `docs/security/` & `docs/personal-access-tokens-guide.md` -> Security Architecture (JWT, CSRF, PATs, worker tokens, project isolation).
  - `docs/deployment/` & `docs/ui-modernization/` -> Deployment Explorer & Design System context.

---

## 4. Live-Code Traceability Rules

- Every rewritten explanation preserves existing `SourceReference` entries, cross-stage IDs, and line ranges.
- `npm run validate:guide` remains green throughout all edits.
- Historical vs. current behavior is explicitly labeled (`Current Implementation` vs. `Historical Context`).
