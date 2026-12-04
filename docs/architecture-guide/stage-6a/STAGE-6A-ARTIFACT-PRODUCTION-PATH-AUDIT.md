# STAGE-6A-ARTIFACT-PRODUCTION-PATH-AUDIT

**Finding ID:** `F6-04`  
**Severity:** Medium (Local vs. Grid Parity)  
**Classification:** `VERIFIED WITH QUALIFICATION`

## Verification Summary
Inspected `execution-core/src/main/java/com/openautomate/service/execution/BrowserSessionContext.java` (L228) and `worker/src/main/java/com/openautomate/worker/execution/RemoteExecutionRunner.java` (L942), along with `LocalFilesystemArtifactStorageService.java` and Stage 6 metadata (`redisRabbitArtifactCatalog.ts`).

| Artifact Category | Grid Execution Support | Local Execution Support | Classification |
|---|---|---|---|
| Execution Screenshots (`10 MiB`) | `VERIFIED` | `VERIFIED` | `VERIFIED` |
| Execution Videos (`100 MiB`) | `VERIFIED` | `VERIFIED` | `VERIFIED` |
| Playwright Traces (`100 MiB`) | `VERIFIED` | `VERIFIED` | `VERIFIED` |
| Execution Logs / Console Logs (`10 MiB`) | `VERIFIED` (`RemoteExecutionRunner.java:942` calls `sessionContext.saveConsoleLogArtifact(logsDir)`) | **PARTIALLY IMPLEMENTED** (`ExecutionService` attaches `ConsoleMessageCollector` for step errors, but does NOT call `saveConsoleLogArtifact()` locally) | `VERIFIED WITH QUALIFICATION` |
| HTML/PDF Reports (`100 MiB`) | `VERIFIED` | `VERIFIED` | `VERIFIED` |
| Dataset / Export Artifacts (`100 MiB`) | `VERIFIED` | `VERIFIED` | `VERIFIED` |

## Integrity, Security & Cleanup Controls
- **Atomic writes:** `.tmp-*` staging + `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)` (`LocalFilesystemArtifactStorageService.java` L186, L233).
- **Authorization & Checksums:** SHA-256 verification, `Idempotency-Key` headers, and path-traversal guards.
- **Stage 6 Metadata Accuracy:** `redisRabbitArtifactCatalog.ts` L396 already accurately documents: `"Grid persists & uploads console-logs.json; Local ExecutionService does not call saveConsoleLogArtifact()."`
