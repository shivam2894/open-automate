# Stage 2A Responsive & Accessibility Report — OpenAutomate Architecture & Engineering Guide

**Stage:** Stage 2A — Architecture Evidence & Interaction Audit  
**Viewports Tested:** Desktop (`1440x900`), Tablet (`768x1024`), Mobile (`390x844`)

---

## 1. Viewport Verification Summary

| Viewport | Dimensions | Tabs Verified | Sidebar Behavior | Diagram & Controls | Result |
| --- | --- | --- | --- | --- | --- |
| Desktop | `1440 x 900` | Guide Home, System Overview, Developer Onboarding, 3-View Explorer (Views 1–3) | Expanded (`256px`), collapsible via `Collapse sidebar` | Side-by-side 8/4 grid (`xl:grid-cols-12`), `520px` canvas height, sticky inspector | **PASS** |
| Tablet | `768 x 1024` | 3-View Explorer (View 3 captured) | Expanded (`256px`), collapsible (`512px` content area) | Stacked layout (`grid-cols-1`), toolbar buttons wrap cleanly, inspector below canvas | **PASS** (`stage2a_tablet_explorer.png`) |
| Mobile (Expanded Sidebar) | `390 x 844` | Guide Home, System Overview, Developer Onboarding, 3-View Explorer | Global `AppLayout` defaults to expanded (`256px`), leaving `134px` for content | Narrow until user clicks `Collapse sidebar` | **QUALIFIED** (existing global `AppLayout` behavior) |
| Mobile (Collapsed Sidebar) | `390 x 844` | 3-View Explorer (View 3 captured) | Clicking `button[aria-label="Collapse sidebar"]` shrinks sidebar from `256px` to `64px` (`326px` content area) | Canvas height adjusted to `h-[380px] sm:h-[520px]`; controls, diagram, textual equivalent, and inspector accessible | **PASS** (`stage2a_mobile_collapsed_explorer.png`) |

## 2. Accessibility Controls & Limitations

- **Keyboard & ARIA:** Tabs use `role="tablist"` / `role="tab"` / `aria-selected`; diagram mode toggle uses `aria-pressed`; inspector uses `<aside aria-live="polite">`; onboarding progress bar uses `role="progressbar"` with `aria-valuenow`/`aria-valuemin`/`aria-valuemax`; ReactFlow canvas has `role="region"` and `aria-label`.
- **Mandatory Textual Equivalent:** Every view renders a full keyboard-navigable textual component & relationship list with inline `Evidence:` paths and clickable inspector synchronization.
- **Known Limitation:** `AppLayout` does not auto-collapse its sidebar on narrow viewports (`<768px`); users on mobile must tap the `Collapse sidebar` toggle (`PanelLeftClose`), which persists `openautomate_sidebar_collapsed=true` in `localStorage`. Per Stage 2A Section 7.3, `AppLayout` was not globally redesigned.
