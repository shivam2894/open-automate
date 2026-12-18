import React, { useMemo, useState } from 'react';
import { AlertTriangle, CheckCircle2, FileCode2 } from 'lucide-react';
import {
  COMPOSE_MANIFESTS,
  type DeploymentManifestClassification,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DeploymentManifestExplorerProps {
  selectedItemId: string | null;
  onSelectManifest: (manifestId: string) => void;
}

const CLASSIFICATIONS: ReadonlyArray<{
  id: 'all' | DeploymentManifestClassification;
  label: string;
}> = [
  { id: 'all', label: 'All Manifests (7)' },
  { id: 'canonical-production', label: 'Canonical Production (1)' },
  { id: 'active-secondary', label: 'Active Secondary (3)' },
  { id: 'deprecated-legacy', label: 'Deprecated Legacy (3)' },
];

export const DeploymentManifestExplorer: React.FC<DeploymentManifestExplorerProps> = ({
  selectedItemId,
  onSelectManifest,
}) => {
  const [filter, setFilter] = useState<'all' | DeploymentManifestClassification>('all');

  const filtered = useMemo(
    () => COMPOSE_MANIFESTS.filter((m) => filter === 'all' || m.classification === filter),
    [filter]
  );

  const active =
    COMPOSE_MANIFESTS.find((m) => m.id === selectedItemId) ?? filtered[0] ?? COMPOSE_MANIFESTS[0];

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-card/80 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold text-foreground">Compose Manifests (7 Total)</h3>
          <p className="text-xs text-muted-foreground">
            1 canonical production manifest, 3 active secondary manifests, and 3 deprecated legacy manifests.
          </p>
        </div>
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter Compose manifests">
          {CLASSIFICATIONS.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              onClick={() => setFilter(id)}
              aria-pressed={filter === id}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-medium cursor-pointer ${
                filter === id
                  ? 'border-primary/60 bg-primary/15 text-primary'
                  : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 space-y-2">
          {filtered.map((manifest) => {
            const isSelected = manifest.id === active.id;
            const isLegacy = manifest.classification === 'deprecated-legacy';
            return (
              <button
                key={manifest.id}
                type="button"
                onClick={() => onSelectManifest(manifest.id)}
                className={`w-full rounded-xl border p-3.5 text-left transition-colors cursor-pointer ${
                  isSelected
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-card/80 hover:border-cyan/50'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-mono font-semibold text-foreground truncate">
                    {manifest.path}
                  </span>
                  <span
                    className={`shrink-0 rounded px-2 py-0.5 text-[10px] font-mono ${
                      manifest.classification === 'canonical-production'
                        ? 'bg-emerald-500/20 text-emerald-700 dark:text-emerald-300 border border-emerald-500/40'
                        : isLegacy
                        ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/40'
                        : 'bg-cyan/15 text-cyan border border-cyan/40'
                    }`}
                  >
                    {manifest.classification}
                  </span>
                </div>
                <p className="text-xs text-muted-foreground mt-1.5 line-clamp-2">{manifest.purpose}</p>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
          <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border/60 pb-3">
            <div className="flex items-center gap-2">
              <FileCode2 className="w-4 h-4 text-cyan" aria-hidden="true" />
              <h4 className="text-sm font-semibold font-mono text-foreground">{active.path}</h4>
            </div>
            <span className="rounded-md border border-border bg-surface px-2 py-0.5 text-[11px] font-mono text-emerald-700 dark:text-emerald-300">
              {active.verificationStatus}
            </span>
          </div>

          {active.classification === 'deprecated-legacy' && (
            <div
              role="note"
              className="rounded-lg border border-rose-500/40 bg-rose-500/10 px-3 py-2.5 text-xs text-rose-800 dark:text-rose-200 flex items-center gap-2"
            >
              <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0" aria-hidden="true" />
              <span>
                <strong>Deprecated Legacy Manifest:</strong> Retained for historical reference only — NOT an
                active production or verification entry point.
              </span>
            </div>
          )}

          {active.classification === 'canonical-production' && (
            <div
              role="note"
              className="rounded-lg border border-emerald-500/40 bg-emerald-500/10 px-3 py-2.5 text-xs text-emerald-800 dark:text-emerald-200 flex items-center gap-2"
            >
              <CheckCircle2 className="w-4 h-4 text-emerald-400 shrink-0" aria-hidden="true" />
              <span>
                <strong>Canonical Production Template:</strong> Rewritten by{' '}
                <code className="font-mono">assemble_release_bundle.sh</code> with{' '}
                <code className="font-mono">@sha256</code> image digests into{' '}
                <code className="font-mono">docker-compose.release.yml</code>.
              </span>
            </div>
          )}

          <p className="text-xs text-foreground leading-relaxed">{active.purpose}</p>

          <div className="grid grid-cols-3 gap-3 text-center">
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-lg font-bold font-mono text-foreground">{active.serviceCount}</div>
              <div className="text-[11px] text-muted-foreground">Services</div>
            </div>
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-lg font-bold font-mono text-foreground">{active.networkCount}</div>
              <div className="text-[11px] text-muted-foreground">Networks</div>
            </div>
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-lg font-bold font-mono text-foreground">{active.volumeCount}</div>
              <div className="text-[11px] text-muted-foreground">Volumes</div>
            </div>
          </div>

          <SourceRefList refs={active.sourceFiles} />
        </div>
      </div>
    </div>
  );
};
