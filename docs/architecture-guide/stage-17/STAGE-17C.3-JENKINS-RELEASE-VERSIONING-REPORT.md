# Stage 17C.3 — Jenkins Release Directory Versioning Report (F16A-09)

## 1. Inspection Findings

- **Canonical Deployment Pipeline:** `Jenkinsfile.deploy`, Stage 4 (`Deploy Frontend SPA`, lines 172–217).
- **Previous Defect:** Hardcoded `releases/0.1.0` in `mkdir -p`, `tar -xzf ... -C`, and `ln -sfn releases/0.1.0 .../current`, causing every deployment to overwrite the same directory and preventing versioned rollback.
- **Authoritative Version Source:** `frontend/package.json` (`"version"` field, currently `"0.1.0"`), combined with Jenkins `BUILD_NUMBER` (`-b${env.BUILD_NUMBER}`) when present so each build creates a unique release directory while keeping `package.json` as the single version authority.

## 2. Implementation (`Jenkinsfile.deploy`)

- Uses built-in Jenkins `readFile('frontend/package.json')` (zero extra Jenkins plugin dependencies).
- Extracts `"version"` and validates it strictly against `/^[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.-]+)?$/`.
- Fails immediately via `error(...)` if `"version"` is missing or malformed — no silent fallback to `0.1.0`.
- Uses `${frontendReleaseVersion}` (`${pkgVersion}${buildSuffix}`) consistently for logging, `mkdir -p`, `tar -xzf`, and `ln -sfn releases/${frontendReleaseVersion} .../current`, preserving previous release directories for rollback.

## 3. Verification & Limitations

- **Version Extraction & Validation Check:** Verified regex against valid semver (`0.1.0`, `1.2.3-rc.1`), missing version, and invalid version (`0.1`, `../bad`) using Node.js.
- **Limitation (`NOT VERIFIED`):** Live Jenkins controller declarative-linter validation and remote VM deployment were not executed (no live Jenkins/VM execution permitted in Stage 17C).
