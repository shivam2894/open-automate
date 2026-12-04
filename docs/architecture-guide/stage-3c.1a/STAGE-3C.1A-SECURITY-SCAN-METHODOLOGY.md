# Stage 3C.1A Security Scan Methodology

**Stage:** 3C.1A — Comprehensive Production Asset Security Verification  
**Script:** `frontend/scripts/audit-production-assets.mjs`

---

## 1. Reproducible Execution

```bash
cd /Users/shivam/Desktop/open-automate/frontend
node scripts/audit-production-assets.mjs
```

- Recursively walks `frontend/dist/` without modifying any files or making network requests.
- Separates text-based files (`.js`, `.mjs`, `.css`, `.html`, `.json`, `.svg`, `.xml`, `.txt`, `.webmanifest`, `.map`) from binary files (`.png`, `.ico`, `.ttf`, etc.).
- Redacts any credential/private-key match to `<REDACTED>` before logging and exits non-zero (`1`) if `totalGenuineExposures > 0` or `totalUnresolved > 0`.

## 2. Detection Categories & Patterns

1. **Private IPv4 & Loopback:** `10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`, `169.254.0.0/16`, `127.0.0.1`
2. **Internal Hostnames & Domains:** `*.internal`, `*.corp`, `*.local`, and project-specific internal domain patterns
3. **Credentials & Tokens:** OpenAutomate (`oat_*`, `owk_*`), GitHub (`ghp_*`), AWS (`AKIA*`), and `Bearer <token>` literals (`>=12` / `>=20` chars)
4. **PEM Private Keys:** `-----BEGIN (RSA |EC |OPENSSH |DSA )?PRIVATE KEY-----`
5. **Source Map References:** `.map` files, `sourceMappingURL=`, and `"sourcesContent":`
6. **Symbolic Topology Verification:** Confirms `frontend-net`, `execution-net`, `datastore-net`, `management-net`, and `control_plane_backend` remain present in `assets/ArchitectureGuidePage-*.js`.
