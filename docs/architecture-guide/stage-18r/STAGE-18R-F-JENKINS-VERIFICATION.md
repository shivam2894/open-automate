# Stage 18R-F — Jenkins Non-Production Pipeline Verification

**Date:** 2026-12-07T00:12+05:30  
**Inspected File:** `Jenkinsfile.deploy`  
**Disposition:** **NOT VERIFIED (Live Jenkins)** / **VERIFIED (Static & Local Packaging)**

---

## 1. Static & Local Packaging Verification

- `frontend/package.json` version `0.1.0` matches `Jenkinsfile.deploy` Stage 4 semver regex (`^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$`).
- Simulated release directory: `releases/0.1.0-b999` (current VM symlink `/data/open-automate/frontend/current -> releases/0.1.0` confirms prior non-suffixed release).
- Local `tar` packaging (`COPYFILE_DISABLE=1 tar -czf ... -C frontend/dist .`) produced a clean `3.3M` archive.
- Backend image tag (`registry.cdac.in/openautomate/control-plane:0.1.0-SNAPSHOT`) and worker image tag (`registry.cdac.in/openautomate/worker:0.1.0-SNAPSHOT`) match the live running containers on `egov-oam.pune.cdac.in`.

## 2. Not Verified

- Live Jenkins controller pipeline execution is **NOT VERIFIED** (no non-production Jenkins run triggered; production deployment prohibited).
