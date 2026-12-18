import React from 'react';
import { FolderArchive, HardDrive, ShieldCheck } from 'lucide-react';
import type { ArtifactCategoryDef } from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ArtifactStorageExplorerProps {
  categories: readonly ArtifactCategoryDef[];
}

export const ArtifactStorageExplorer: React.FC<ArtifactStorageExplorerProps> = ({ categories }) => {
  return (
    <div className="space-y-6" data-testid="stage6-artifact-explorer">
      {/* Storage Modes & Limits Summary */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <HardDrive className="h-4 w-4 text-violet-400" />
          Artifact &amp; File Storage Architecture
        </div>
        <div className="grid gap-3 md:grid-cols-3 text-xs">
          <div className="rounded-lg bg-surface/80 p-3 space-y-1">
            <div className="font-semibold text-foreground">Storage Modes</div>
            <p className="text-muted-foreground">
              `LOCAL` vs `CENTRALIZED` (default). Atomic writes stage to `.tmp` files then rename
              via `Files.move(..., ATOMIC_MOVE, REPLACE_EXISTING)`.
            </p>
          </div>
          <div className="rounded-lg bg-surface/80 p-3 space-y-1">
            <div className="font-semibold text-foreground">Size &amp; Integrity Guardrails</div>
            <p className="text-muted-foreground">
              `10 MiB` per screenshot/log, `100 MiB` per video/trace/PDF. SHA-256 checksums,
              `Idempotency-Key` headers, and path-traversal validation.
            </p>
          </div>
          <div className="rounded-lg bg-surface/80 p-3 space-y-1">
            <div className="font-semibold text-foreground">Cleanup &amp; Reconciliation</div>
            <p className="text-muted-foreground">
              Temp `.tmp` files cleaned after `60m`. `ArtifactStorageReconciliationTask` runs every
              `6h` via lease-protected cluster coordination.
            </p>
          </div>
        </div>
      </div>

      {/* Artifact Categories */}
      <div className="grid gap-4 lg:grid-cols-2">
        {categories.map((cat) => (
          <div
            key={cat.id}
            className="rounded-xl border border-border bg-card/85 p-4 space-y-3"
          >
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <FolderArchive className="h-4 w-4 text-violet-400" />
                <h3 className="text-sm font-semibold text-foreground">{cat.category}</h3>
              </div>
              <span className="rounded-full border border-violet-500/40 bg-violet-500/10 px-2.5 py-0.5 font-mono text-[11px] text-violet-700 dark:text-violet-300">
                Max: {cat.maxSizeLimit}
              </span>
            </div>

            <dl className="space-y-1.5 text-xs">
              <div>
                <dt className="text-muted-foreground inline">Creator: </dt>
                <dd className="inline font-mono text-foreground">{cat.creationComponent}</dd>
              </div>
              <div>
                <dt className="text-muted-foreground inline">Path Pattern: </dt>
                <dd className="inline font-mono text-sky-700 dark:text-sky-300">{cat.logicalPathPattern}</dd>
              </div>
              <div>
                <dt className="text-muted-foreground inline">Metadata Table: </dt>
                <dd className="inline font-mono text-emerald-700 dark:text-emerald-300">{cat.metadataTable}</dd>
              </div>
              <div>
                <dt className="text-muted-foreground inline">Download Endpoint: </dt>
                <dd className="inline font-mono text-foreground">{cat.downloadEndpoint}</dd>
              </div>
              <div className="flex items-start gap-1.5 text-foreground/85 pt-1">
                <ShieldCheck className="h-3.5 w-3.5 text-emerald-400 shrink-0 mt-0.5" />
                <span>{cat.authorization}</span>
              </div>
              <div className="text-muted-foreground">Integrity: {cat.checksumAndIdempotency}</div>
              <div className="text-muted-foreground">Local vs Grid: {cat.localVsGrid}</div>
            </dl>

            <SourceRefList refs={cat.sourceRefs} />
          </div>
        ))}
      </div>
    </div>
  );
};
