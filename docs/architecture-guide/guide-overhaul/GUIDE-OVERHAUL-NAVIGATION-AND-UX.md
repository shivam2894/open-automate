# Architecture & Engineering Guide Overhaul — Navigation & UX

**Scope:** Top-level navigation, subsection navigation, global search, and visual hierarchy.

---

## 1. Two-Tier Navigation Separation

### Top-Level Navigation (`ArchitectureGuidePage.tsx`)
- Elevated container (`rounded-2xl border border-border/80 bg-[var(--surface-card-muted)] p-4`) with header `"Major Guide Sections"` and embedded `GlobalGuideSearch` (`Cmd/Ctrl+K`).
- `18` `GUIDE_TABS` organized into `4` clear domain groups (`Foundations`, `Runtime & Data`, `Security & Ops`, `Engineering & Scale`).
- Emerald primary active state (`border-primary/70 bg-primary/15 text-primary font-semibold`) with `aria-current="page"`.

### Subsection Navigation (`GuideSubNav.tsx`)
- Unified component deployed across all `12` multi-subsection guide tabs (replacing 4 inconsistent legacy styles, including hardcoded `bg-slate-900` in Stages 6–9).
- Recessed surface (`rounded-xl border border-border/60 bg-card/55 px-3.5 py-2.5`) with a `"Topics"` prefix badge + right divider.
- Distinct cyan active pill (`border-cyan-400/60 bg-cyan-500/15 text-cyan-200 font-semibold`) so users never confuse major guide sections with topic tabs inside a section.

---

## 2. Global Guide Search & Cross-Linking

- `GlobalGuideSearch.tsx` supports `Cmd/Ctrl+K` shortcut, `Escape` close, and instant filtering across all `17` section plain-language guides and all `36` `GLOSSARY_TERMS`.
- Clicking any inline `GlossaryTerm` popover's `"Open in Glossary"` button dispatches `openautomate:open-glossary-term`, navigating directly to `?tab=decisions&sub=glossary&item=<termId>`.
- `CrossStageLinksBar.tsx` now resolves Stage 6 `QUERY_DEFINITIONS` (`qry-skip-locked-claim`) and Stage 10 `COMPOSE_MANIFESTS` (`manifest-canonical`), eliminating the `F15D-02` `"Unavailable Stage 6/10 ref"` badges.
