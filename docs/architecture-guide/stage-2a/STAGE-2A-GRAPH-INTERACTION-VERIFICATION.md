# Stage 2A Graph Interaction Verification — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 2A — Architecture Evidence & Interaction Audit  
**Repository:** `/Users/shivam/Desktop/open-automate`  
**Verification Methods:** Vitest integration suite (`ArchitectureGuidePage.test.tsx`) + Headless Chrome CDP against `vite preview --port 4177`

---

## 1. Interaction Test Matrix

| Interaction | Expected Behavior | Actual Result | Evidence |
| --- | --- | --- | --- |
| View switching (View 1 -> View 2 -> View 3 -> View 1) | Renders `12`, `14`, `18` nodes respectively; updates title/description; clears prior selection | **PASS** (after fixing `handleSwitchView` to clear `selectedComponentId`) | `ArchitectureExplorerSection.tsx`, `verify_stage2a.mjs` (`staleClearedOnSwitch: true`), `ArchitectureGuidePage.test.tsx` |
| Node selection | Clicking `.react-flow__node` opens `[aria-label="Component details"]` with name, description, responsibilities, related links, and `sourceRefs` | **PASS** | `verify_stage2a.mjs` (`nodeInspectorOpened: true`), `ArchitectureGuidePage.test.tsx` |
| Edge selection | Clicking `.react-flow__edge` opens `[aria-label="Relationship details"]` with source/target, mechanism, direction, and `evidenceRefs` | **PASS** | `verify_stage2a.mjs` (`edgeInspectorOpened: true`), `ArchitectureGuidePage.test.tsx` |
| Selection clearing | Clicking Clear (`X`) or switching views restores default `[aria-label="Architecture item inspector"]` | **PASS** | `ArchitectureExplorerSection.tsx`, `ArchitectureGuidePage.test.tsx` |
| Graph controls (Pan, Zoom, Fit View, Reset) | `@xyflow/react` `<Controls showInteractive={false} />` provides zoom in/out/fitView; toolbar `Fit View` and `Reset` invoke `rfInstance.current?.fitView` | **PASS** | `ArchitectureFlowCanvas.tsx`, `verify_stage2a.mjs` |
| Textual Equivalent | Displays all view components (title, kind, description, inline `Evidence:` paths) and relationships (source -> target, mechanism, syncMode, direction, description, inline `Evidence:` paths) | **PASS** (enhanced with inline `Evidence:` paths and `syncMode`/`direction`) | `ArchitectureExplorerSection.tsx`, `ArchitectureGuidePage.test.tsx` |
| JS runtime exceptions | Zero uncaught exceptions during navigation, selection, zooming, and view switching | **PASS** (`0` exceptions) | `verify_stage2a.mjs` (`JS Exceptions: 0 []`) |
