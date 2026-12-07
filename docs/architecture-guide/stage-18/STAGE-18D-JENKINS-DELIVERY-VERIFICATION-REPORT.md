# Stage 18D — Jenkins Delivery Pipeline Runtime Verification Report

**Date:** 2026-12-06  
**Inspected File:** `Jenkinsfile.deploy`  
**Disposition:** **NOT VERIFIED (Live Pipeline)** / **VERIFIED (Static & Local Packaging Dry-Check)**

---

## 1. Verified Through Source Inspection (`Jenkinsfile.deploy`)

1. **Authoritative Package Version (`lines 178–186`):** Reads `frontend/package.json`, extracts `"version"`, and fails the build via `error(...)` if missing or not matching strict semver (`^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$`).
2. **Deterministic Release Directory & Build Suffix (`lines 187–188, 217–221`):** Computes `frontendReleaseVersion = "${pkgVersion}${env.BUILD_NUMBER ? "-b${env.BUILD_NUMBER}" : ''}"`, extracts into `/data/open-automate/frontend/releases/${frontendReleaseVersion}`, removes macOS `._*` metadata files, sets ownership `101:101`, and atomically updates `/data/open-automate/frontend/current` via `ln -sfn`.
3. **Failure & Rollback Behavior (`lines 341–373`):** `withCredentials` + `sh` failures abort before symlink switching, preserving previous `releases/<version>` directories on the VM for manual `ln -sfn` rollback; `post.always` cleans local `frontend-dist.tar.gz` and `oa-configs.tar.gz`.
4. **Control Plane & Worker Images (`lines 68–69, 122–163`):** Streams `linux/amd64` Docker images via SSH and recreates containers with `--no-deps --force-recreate`.

---

## 2. Verified Through Local Dry-Check

- Validated `frontend/package.json` version `0.1.0` against the exact semver regex (`validSemver: true`, simulated release dir `releases/0.1.0-b999`).
- Executed `COPYFILE_DISABLE=1 tar -czf /tmp/stage18-frontend-dist.tar.gz -C frontend/dist .` -> succeeded (`3.3M` archive), then removed temporary tarball.

---

## 3. Not Verified / Out of Scope

- **Live Jenkins Controller Execution & Remote VM Deployment (`egov-oam.pune.cdac.in`):** Explicitly **NOT VERIFIED** (no live Jenkins controller run; production deployment prohibited by Stage 18 safety rules).
