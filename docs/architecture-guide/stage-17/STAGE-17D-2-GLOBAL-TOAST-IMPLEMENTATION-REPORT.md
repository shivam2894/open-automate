# Stage 17D.2 — Global Toast Notification Implementation Report (F16A-12)

## 1. Before & After Behavior

- **Before:** `frontend/src/App.tsx` had no global `ToastProvider` or `useToast` hook; transient mutation feedback relied solely on per-page inline banners.
- **After:**
  - Created `frontend/src/context/ToastContext.tsx` exporting `ToastProvider`, `useToast`, `ToastSeverity`, `ToastOptions`, and `ToastItem`.
  - Mounted `<ToastProvider>` once at the root in `frontend/src/App.tsx` outside `<BrowserRouter>` (so notifications survive route transitions), with a `ToastProviderMountedContext` guard preventing duplicate toast regions if nested.
  - Typed API: `showToast`, `dismissToast`, `clearToasts`, `success`, `error`, `warning`, `info` (plus safe no-op fallback when `useToast()` is called outside `<ToastProvider>`).
  - Reliability & Security: `MAX_VISIBLE_TOASTS = 4` (evicting oldest cleanly), duplicate `(severity, title, message)` refresh, pause-on-hover/focus, timer cleanup on dismiss/unmount, safe plain-text rendering (`sanitizeToastText` strips multi-line stack traces and avoids HTML injection).
  - Accessibility: `role="alert"` + `aria-live="assertive"` for `error`/`warning`, `role="status"` + `aria-live="polite"` for `success`/`info`, `aria-atomic="true"`, non-color severity icons + `sr-only` severity prefixes, focus-preserving render, `Dismiss notification` button, and `motion-reduce:transition-none`.
  - Representative Integrations: Integrated into `CreateProjectModal.tsx` (success + API error toasts while preserving inline `fieldErrors` and modal error banner) and `DlqRecordsPage.tsx` (replay/discard success/info/error toasts while preserving inline error banner).
