# STAGE-8A — Frontend & Extension Configuration Audit

## Scope
Audit of Concern 3: Frontend Vite build-time variables, static runtime `/api/v1` defaults, and Chrome Extension `chrome.storage.*` in Stage 8.

## Findings
Stage 8 previously combined the Vite React SPA and the MV3 Chrome Extension into a single precedence chain (`prec-frontend-ext`). In reality, they operate in separate execution environments and lifecycles:

1. **Frontend Vite Build (`prec-frontend-build`, `mechanismKind: 'build-time-injection'`):**
   - `VITE_*` variables are statically replaced into the JS bundle by Vite at build time (`npm run build` / `vite`).
   - Runtime API calls in `frontend/src/api/client.ts` use static relative `/api/v1` (proxied by Vite in dev and by Nginx in production).
2. **Chrome Extension Runtime Storage (`prec-extension-storage`, `mechanismKind: 'runtime-storage'`):**
   - MV3 extension state (`chrome.storage.local`, `chrome.storage.session`, `chrome.storage.sync`) is persisted at runtime in the browser profile.
   - `constants.ts` provides compile-time fallback defaults when storage keys are absent.

## Correction Applied
- Split `prec-frontend-ext` into two distinct models in `configurationRelationships.ts`: `prec-frontend-build` (`build-time-injection`) and `prec-extension-storage` (`runtime-storage`).
