# Artifact & File Storage Architecture

## Storage Modes & Atomic Writes
- **Modes:** `LOCAL` vs. `CENTRALIZED` (default).
- **Atomic Persistence:** Files are streamed to `.tmp` staging paths and committed via `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`.
- **Path Security:** Path-traversal sanitization blocks `..` escapes outside the configured artifact root.

## Artifact Categories (6 Verified)
1. **Execution Screenshots** (`10 MiB` limit)
2. **Execution Videos** (`100 MiB` limit)
3. **Playwright Traces** (`100 MiB` limit)
4. **Execution Logs** (`10 MiB` limit)
5. **HTML/PDF Reports** (`100 MiB` limit)
6. **Dataset / Export Artifacts** (`100 MiB` limit)

All uploads carry SHA-256 checksums and `Idempotency-Key` headers, tracked in `execution_artifacts` with distributed `artifact_upload_leases`.
