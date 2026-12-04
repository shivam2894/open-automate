# Stage 3C.1 Lazy-Import Recovery Report (`F-A-04`)

**Stage:** 3C.1  
**Finding:** `F-A-04` — Real `React.lazy()` Failure Recovery

---

## 1. Root Cause Analysis

`React.lazy(loader)` caches the Promise returned by `loader()`, including a rejected Promise. In Stage 3C, `ChunkErrorBoundary` incremented `retryCount` to remount its child tree, which only re-rendered the *same* rejected `LazyExoticComponent` rather than re-invoking `loader()`.

## 2. Implemented Solution

- **Created `frontend/src/components/admin/architecture/retryableLazy.tsx`:**
  - `createRetryableLazy(loader)` wraps `React.lazy(loader)` in a thin `RetryableWrapper` and exposes `reset()`, which replaces `LazyComponent` with a fresh `React.lazy(loader)`.
- **Updated `ChunkErrorBoundary.tsx`:**
  - Added optional `onRetry?: () => void` invoked inside `handleRetry` *before* clearing `hasError` and incrementing `retryCount`.
  - Preserved `role="alert"` fallback, user-triggered `Retry`, and explicit `Reload Page` with zero automatic retry/reload loops.
- **Wired Both Lazy Integration Points:**
  - `ArchitectureGuidePage.tsx` (`FeatureCatalogSection` via `featureCatalogLazy.reset`)
  - `ArchitectureExplorerSection.tsx` (`ArchitectureFlowCanvas` via `architectureFlowCanvasLazy.reset`)

## 3. Regression Test Evidence (`ArchitectureGuidePage.test.tsx`)

Added `F-A-04 (Stage 3C.1)` test verifying:
1. Actual rejected `React.lazy()` imports for both `Feature-to-Code Catalog` and `Interactive Architecture Canvas` display `role="alert"`.
2. Clicking `Retry` invokes `loader` a second time (`toHaveBeenCalledTimes(2)`), renders the recovered component, and does not trigger `Reload Page`.
3. Persistent failures stay on `role="alert"` without auto-reloading, and remain recoverable via explicit `Reload Page`.
