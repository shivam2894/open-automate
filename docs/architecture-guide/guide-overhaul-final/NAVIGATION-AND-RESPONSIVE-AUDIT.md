# Navigation and Responsive Audit

---

## 1. Navigation Hierarchy Verified

- **Top-Level Navigation:** Grouped into `4` domains (`Foundations`, `Runtime & Data`, `Security & Ops`, `Engineering & Scale`) with emerald active pill (`border-primary/70 bg-primary/15 text-primary`) and `GlobalGuideSearch` (`Cmd/Ctrl+K`).
- **Subsection Navigation:** Unified `<GuideSubNav />` (`Topics` prefix + cyan active pill) across all `12` multi-subsection sections.
- **Deep Links & Browser History:** `?tab=`, `?sub=`, `?item=`, `?feature=`, `?term=`, `?step=`, `?scenario=`, `?node=`, invalid fallback banners, and Back/Forward navigation preserved and tested in `ArchitectureGuidePage.test.tsx`, `Stage11DecisionsExtensionsUI.test.tsx`, `Stage14TestingExplorer.test.tsx`, and `Stage15PerformanceExplorer.test.tsx`.

---

## 2. Responsive Results (`1440x900`, `1280x800`, `1024x768`, `390x844`)

- `docW === winW` (`overflowX: false`) at `1440x900`, `1280x800`, `1024x768`, and `390x844`.
- On mobile `390x844` (`23-mobile-390-home.png`), the pre-existing global `AppLayout` sidebar remains `256px` wide (`F12D-03`, out of scope for this guide overhaul).
