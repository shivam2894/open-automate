# OpenAutomate — Feature Explorer Design & Coverage Plan (Phase A)

## 1. Purpose & Audience
**Feature Explorer** (`/feature-explorer`, permanent sidebar entry for all authenticated users) is an interactive, beginner-friendly, visual instruction center inside OpenAutomate.
- **Not** an architecture guide, API reference, or monitoring dashboard.
- Written in warm, everyday, jargon-free language so a non-technical user can open any guide and follow step-by-step visual instructions without asking a developer or admin.
- Whenever a technical label appears in the real UI (e.g., *Locator*, *Assertion*, *Trace*, *Service Account*), it is explained immediately in plain English and indexed in the **Plain-Language Glossary**.

---

## 2. Role-to-Feature Access Matrix

| Category / Feature | Normal User (`ROLE_USER`) | Admin (`ROLE_ADMIN`) | Dev Admin (`ROLE_DEV_ADMIN`) | Notes |
| :--- | :---: | :---: | :---: | :--- |
| **Feature Explorer** (`/feature-explorer`) | Yes | Yes | Yes | Accessible to all authenticated users; filters/marks admin-only guides |
| **Getting Started, Login, Password, Extension Pairing, PATs** | Yes | Yes | Yes | Forced password change explained gently |
| **Projects** (Create, Import Git/ZIP, Overview, Files, Delete) | Yes | Yes | Yes | Project-level `OWNER`/`MAINTAINER`/`VIEWER` differences noted |
| **Object Repository, Web Spy, Web Recorder** | Yes | Yes | Yes | Highlights Extension Pairing prerequisite |
| **Test Cases & Test Case Editor** (Basics, 71 Actions, Conditions, Loops, Variables, Validation) | Yes | Yes | Yes | Core multi-lesson curriculum |
| **Reusable Components Library** | Yes | Yes | Yes | Includes authoring steps & passing parameters |
| **Test Suites, Schedules, Data Manager, Test Resources** | Yes | Yes | Yes | Includes data-driven iteration & cron scheduling |
| **Test Execution, Settings, History, Results, Trace Viewer, Analytics** | Yes | Yes | Yes | Includes video retention, local reference, & TLS trace help |
| **Git Collaboration, Team Members, Service Accounts** | Yes | Yes | Yes | `Team Members` mutations gated to Project `OWNER` |
| **Admin Console** (Users, Project Governance, Grid Workers, Dispatch Queue, Audit Log, Maintenance) | Hidden / Role-notice only | Yes | Only if also `ROLE_ADMIN` | Normal users do not see operational admin instructions; if referenced, shown as `"Available to Administrators"` without privileged config details |
| **Dev Admin Console** (Logs, Metrics, Incidents, DLQ, Grafana, RabbitMQ, Portainer) | Hidden | Hidden | Yes | Shown only when `user.roles` includes `ROLE_DEV_ADMIN` |

---

## 3. Information Architecture (`/feature-explorer`)

### A. Sidebar & Routing
- Add permanent **Feature Explorer** item (`Compass` or `BookOpen` icon) to `AppLayout.tsx` in the top global navigation right under `Projects` (visible to all authenticated roles).
- Lazy-load `FeatureExplorerPage` at `/feature-explorer` wrapped only in `ProtectedRoute` (never `AdminRoute` or `DevAdminRoute`).
- Support URL query deep-linking: `?guide=<guideId>&step=<stepNumber>&mode=learn|quick&category=<catId>`.

### B. Landing Dashboard
- **Hero:** `"Learn how to use OpenAutomate, one step at a time."` + plain-language intro + search input (`"What do you want to learn?"`) + **"Browse All Guides"** button + role-filtered guide counter + plain-language **"Key Terms"** pill bar.
- **Categories (only features that actually exist):**
  1. `getting-started` — **Getting Started** (First login, Browser Extension pairing, Navigating your workspace)
  2. `projects` — **Projects & Collaboration** (Creating/Importing projects, Project Overview & Files, Team Members, Service Accounts, Personal Access Tokens, Git Collaboration)
  3. `capturing-elements` — **Finding & Recording Elements** (Web Spy, Object Repository, Web Recorder)
  4. `test-case-editor` — **Test Case Editor** (Dedicated multi-lesson curriculum — see Section 4)
  5. `suites-data` — **Suites, Schedules & Test Data** (Test Suites, Cron Schedules, Data Manager, Test Resources)
  6. `running-results` — **Running Tests & Reading Results** (Execution Settings, Running a Test, Live & Past Results, Video/Screenshots/Console Logs, Playwright Trace Viewer, Execution Analytics)
  7. `administration` — **Administration** *(Role-gated: `ROLE_ADMIN`)*
  8. `system-operations` — **Developer & System Operations** *(Role-gated: `ROLE_DEV_ADMIN`)*
- **Feature Cards:** Feature name, 1-line plain description, mini visual icon/preview, who can use it badge, estimated reading time, step count, and **"Learn how"** action.
- **Smart Plain-Language Search:** Searches feature names, plain-language descriptions, button labels, field names, common questions (e.g., `"how do I select a textbox"` -> Web Spy / Object Repository), and glossary terms.

### C. Guide Reader Experience
- **Two Modes:**
  - **Learn Mode:** Step-by-step navigator, progress bar, step counter (`Step 2 of 6`), Previous/Next, jump-to-step list, visual UI snippet with numbered callout + highlight box, *"What to do"*, *"What happens next"*, optional *"Helpful tip"*, optional *"Watch out (common mistake)"*, and completion card with **"Start again"** & **"Related guides"**.
  - **Quick Reference Mode:** Concise checklist of exact button/field actions for returning users.
- **Reduced Motion & Accessibility:** Respects `prefers-reduced-motion`, full keyboard navigation (arrow keys / Tab / Escape), semantic headings, high contrast, mobile-responsive layout with zero horizontal overflow.

---

## 4. Dedicated Test Case Editor Curriculum (Section 8)
1. **Editor Basics:** Opening a test case, layout tour, adding/editing/reordering/moving/deleting steps, `Validate Steps`, saving drafts vs complete tests, fixing `"Missing in Repo"` or validation errors.
2. **Every Web Testing Action (All 71 `ActionType`s grouped into digestible visual lessons):**
   - *Navigation & Basic Actions:* `OPEN_URL`, `CLICK`, `DOUBLE_CLICK`, `RIGHT_CLICK`, `HOVER`, `DRAG_TO`, `SCROLL_PAGE`, `SET_TEXT`, `CLEAR_TEXT`, `PRESS_KEY`.
   - *Forms & File Uploads:* `SELECT_OPTION`, `SELECT_CUSTOM_OPTION`, `CHECK`, `UNCHECK`, `SET_CHECKED`, `SELECT_RADIO`, `SET_RANGE_VALUE`, `SET_COLOR`, `SET_DATE_TIME`, `UPLOAD_FILE`.
   - *Rich & Complex Controls:* `SELECT_COMBOBOX_OPTION`, `SET_SLIDER_VALUE`, `SET_CONTENTEDITABLE_TEXT`, `FORMAT_RICH_TEXT`, `SELECT_CALENDAR_DATE`, `INTERACT_TABLE_CELL`, `EXPAND_TREE_NODE`, `SELECT_TREE_NODE`, `SCROLL_TO_VIRTUAL_ITEM`.
   - *Tabs, Frames & Browser Dialogs:* `HANDLE_DIALOG`, `SELECT_FILE_CHOOSER`, `SWITCH_TAB`, `CLOSE_TAB`, `SWITCH_TO_MAIN_TAB`, `SWITCH_FRAME`, `SWITCH_TO_PARENT_FRAME`, `DOWNLOAD_FILE`.
   - *Waiting & Timing:* All 13 `WAIT_FOR_*` actions (`VISIBLE`, `HIDDEN`, `PRESENT`, `ABSENT`, `ENABLED`, `DISABLED`, `STABLE`, `TEXT`, `ATTRIBUTE`, `URL`, `PAGE_READINESS`, `FUNCTION`, `NETWORK_RESPONSE`).
   - *Checking Results (Assertions):* All 17 `VERIFY_*` actions (`PRESENT`, `NOT_PRESENT`, `VISIBLE`, `NOT_VISIBLE`, `ENABLED`, `DISABLED`, `CHECKED`, `NOT_CHECKED`, `RADIO_SELECTED`, `RADIO_NOT_SELECTED`, `SELECTED_OPTION`, `TEXT`, `ATTRIBUTE`, `INPUT_VALUE`, `ELEMENT_COUNT`, `PAGE_TITLE`, `URL`).
   - *Network Mocking & Browser Permissions:* `MOCK_NETWORK_RESPONSE`, `CLEAR_NETWORK_MOCKS`, `GRANT_PERMISSIONS`, `CLEAR_PERMISSIONS`.
3. **Conditional Execution (Separate Deep-Dive Visual Lessons):**
   - **IF** (making a decision based on what's on the page or a variable)
   - **ELSE IF** (checking alternative conditions in order)
   - **ELSE** (fallback path when earlier conditions are false)
   - **Multiple Rules (`ALL (AND)` / `ANY (OR)` / `NOT` & Condition Groups)** (including why `+ Add Group` acts like parentheses `( ... )` inside the `if`)
   - **All 18 Condition Predicates & 11 Comparison Operators**
   - **Nested Conditions** (real-world multi-level example, indentation, `Move:` dropdown, `MAX_CONDITIONAL_DEPTH = 5` rule)
4. **Loops, Variables, Error Recovery & Reusable Components:**
   - **Variables:** `SET_VARIABLE`, `CAPTURE_TEXT`, `CAPTURE_ATTRIBUTE`, `CAPTURE_VALUE`, `COUNT_ELEMENTS`, scopes (`FLOW`/`LOCAL`/`ITERATION`), `Mask` sensitive values, `${var}` usage.
   - **Loops & Loop Control:** `WHILE`, `REPEAT_UNTIL`, `FOR_COUNT`, `FOR_EACH`, `Max Iterations`, `BREAK`, `CONTINUE`.
   - **Retry & Try/Catch:** `RETRY` (attempts & backoff) and `TRY_CATCH` (`try`/`catch`/`finally` + `_error` variable).
   - **Reusable Components (`CALL_COMPONENT`):** Creating in `Components`, input/output parameters, calling inside a test case.
   - **Data-Driven Testing:** Attaching a Dataset & Mapping Profile in `TestCaseEditor`.

---

## 5. Visual-Preview & Staleness-Validation Strategy
1. **Architecture (`frontend/src/features/feature-explorer/`):**
   - `types/` — typed `FeatureGuide`, `GuideStep`, `VisualSnippetSpec`, `AnnotationTarget`, `GlossaryTerm`.
   - `visuals/` — **`VisualStage`** + **`HighlightCallout`** wrapper rendering **isolated live UI preview snippets** built with the exact OpenAutomate Tailwind tokens, Lucide icons, and real labels/controls from the source components (with all mutating callbacks replaced by safe no-ops and deterministic sample data).
   - `catalog/` — typed guide modules split by domain so route + guides lazy-load cleanly.
   - `search/` — plain-language keyword + synonym + control-label search index.
   - `validation/` — automated manifest & source-reference validator verifying:
     - Zero duplicate guide IDs or broken `relatedGuideIds`.
     - Every guide references valid `sourceFiles` in the repo.
     - Coverage check against the registered `FEATURE_INVENTORY` catalog (detects uncovered routes, tabs, `ActionType`s, `ConditionType`s, or `NodeType`s).
     - Role consistency check (no `ROLE_ADMIN`/`ROLE_DEV_ADMIN` feature exposed to `ROLE_USER`).

---

## 6. Phased Delivery Roadmap
- **Phase A (Current):** Complete product inventory (`FEATURE-INVENTORY.md`) + Design & Coverage Plan (`DESIGN-AND-COVERAGE-PLAN.md`). *(No dashboard code written yet.)*
- **Phase B:** Foundation — Sidebar entry, `/feature-explorer` route, Landing Dashboard, Category filter, Plain-Language Search, Role filtering, Guide Reader (Learn & Quick Reference modes), Progress, `VisualStage` & `HighlightCallout` annotation primitives, and Phase B tests.
- **Phase C:** Core Web Testing Guides — Getting Started, Projects, Object Repository, Web Spy, Web Recorder, Test Cases, Execution Settings, Running Tests & Results, Trace Viewer.
- **Phase D:** Comprehensive Test Case Editor Curriculum — Editor Basics, all 71 Actions, all 18 Conditions + 11 Operators, IF / ELSE IF / ELSE / Nested Conditions / AND-OR-NOT Groups, Variables, Loops, Retry/Try-Catch, Reusable Components, Data-Driven Editor.
- **Phase E:** Remaining Guides — Test Suites & Schedules, Data Manager, Test Resources, Execution Analytics, Git Collaboration, Team Members, Service Accounts, PATs, plus role-gated Admin Console & Dev Admin Console guides.
- **Phase F:** Visual, Accessibility & Completeness Audit — Verify all visuals, highlights, plain-language copy, role restrictions, responsive layout, axe/keyboard accessibility, automated completeness validation, full regression suite, and final coverage report.
