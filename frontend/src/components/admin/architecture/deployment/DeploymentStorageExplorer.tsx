import React, { lazy, Suspense, useMemo } from 'react';
import { HardDrive, Server } from 'lucide-react';
import {
  DEPLOYMENT_SERVICES,
  PERSISTENT_VOLUMES,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

const LazyTopologyGraph = lazy(() =>
  import('./DeploymentTopologyGraph').then((m) => ({ default: m.DeploymentTopologyGraph }))
);

interface DeploymentStorageExplorerProps {
  selectedItemId: string | null;
  onSelectVolume: (volumeId: string) => void;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
}

export const DeploymentStorageExplorer: React.FC<DeploymentStorageExplorerProps> = ({
  selectedItemId,
  onSelectVolume,
  onNavigateSubSection,
}) => {
  const activeVol =
    PERSISTENT_VOLUMES.find((v) => v.id === selectedItemId) ?? PERSISTENT_VOLUMES[0];

  const mountingServices = useMemo(
    () => DEPLOYMENT_SERVICES.filter((s) => s.volumeIds.includes(activeVol.id)),
    [activeVol.id]
  );

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-4 space-y-2">
          <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground px-1">
            Named Persistent Volumes ({PERSISTENT_VOLUMES.length})
          </div>
          {PERSISTENT_VOLUMES.map((vol) => {
            const isSelected = vol.id === activeVol.id;
            return (
              <button
                key={vol.id}
                type="button"
                onClick={() => onSelectVolume(vol.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors cursor-pointer ${
                  isSelected
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-card/80 hover:border-cyan/50'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-mono font-semibold text-foreground">{vol.name}</span>
                  <span className="rounded border border-cyan/35 bg-cyan/10 px-1.5 py-0.5 text-[10px] font-mono text-cyan">
                    {vol.selinuxLabel}
                  </span>
                </div>
                <div className="text-[11px] font-mono text-muted-foreground truncate mt-1">
                  {vol.hostBindPath} → {vol.containerMountPath}
                </div>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-8 space-y-4">
          <div className="rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border/60 pb-3">
              <div className="flex items-center gap-2">
                <HardDrive className="w-4 h-4 text-cyan" aria-hidden="true" />
                <h4 className="text-sm font-semibold font-mono text-foreground">{activeVol.name}</h4>
              </div>
              <span className="rounded-md border border-cyan/40 bg-cyan/10 px-2 py-0.5 text-[11px] font-mono text-cyan">
                SELinux {activeVol.selinuxLabel}
              </span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
              <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
                <div className="text-[10px] font-mono uppercase text-muted-foreground">Host Bind Path</div>
                <div className="mt-1 font-mono text-foreground break-all">{activeVol.hostBindPath}</div>
              </div>
              <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
                <div className="text-[10px] font-mono uppercase text-muted-foreground">Container Mount Path</div>
                <div className="mt-1 font-mono text-foreground break-all">{activeVol.containerMountPath}</div>
              </div>
            </div>

            <p className="text-xs text-foreground leading-relaxed">{activeVol.persistenceNotes}</p>

            <div className="space-y-2">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Mounting Services ({mountingServices.length})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {mountingServices.map((svc) => (
                  <button
                    key={svc.id}
                    type="button"
                    onClick={() => onNavigateSubSection('services', svc.id)}
                    className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1 text-xs font-mono text-cyan hover:border-cyan cursor-pointer"
                  >
                    <Server className="w-3 h-3" aria-hidden="true" />
                    <span>{svc.serviceName}</span>
                  </button>
                ))}
              </div>
            </div>

            <SourceRefList refs={activeVol.sourceFiles} />
          </div>

          <Suspense
            fallback={
              <div className="h-[380px] rounded-xl border border-border/70 bg-surface/60 flex items-center justify-center text-xs font-mono text-muted-foreground">
                Loading storage mount graph...
              </div>
            }
          >
            <LazyTopologyGraph
              mode="storage"
              selectedId={activeVol.id}
              title="Service-to-Volume Mount Graph"
              description="Click a persistent volume or service node to inspect storage ownership."
              onSelectNode={(kind, id) => {
                if (kind === 'volume') onSelectVolume(id);
                else if (kind === 'service') onNavigateSubSection('services', id);
              }}
            />
          </Suspense>
        </div>
      </div>
    </div>
  );
};
