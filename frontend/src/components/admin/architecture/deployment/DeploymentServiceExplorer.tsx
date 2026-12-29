import React, { useMemo, useState } from 'react';
import {
  Activity,
  AlertTriangle,
  ExternalLink,
  HardDrive,
  Network,
  Search,
  Server,
  Sliders,
} from 'lucide-react';
import {
  ARCHITECTURE_COMPONENTS,
  CONFIGURATION_ENTRIES,
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  HEALTH_CHECKS,
  OBSERVABILITY_COMPONENTS,
  OBSERVABILITY_FINDINGS,
  PERSISTENT_VOLUMES,
  type DeploymentServiceDefinition,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DeploymentServiceExplorerProps {
  selectedItemId: string | null;
  onSelectService: (serviceId: string) => void;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: (
    tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config' | 'observability',
    sub?: string,
    itemId?: string
  ) => void;
}

const TIERS: ReadonlyArray<{ id: 'all' | DeploymentServiceDefinition['tier']; label: string }> = [
  { id: 'all', label: 'All Tiers (19)' },
  { id: 'edge', label: 'Edge' },
  { id: 'application', label: 'Control Plane' },
  { id: 'worker', label: 'Workers' },
  { id: 'datastore', label: 'Datastores' },
  { id: 'observability', label: 'Observability' },
  { id: 'management', label: 'Management' },
];

export const DeploymentServiceExplorer: React.FC<DeploymentServiceExplorerProps> = ({
  selectedItemId,
  onSelectService,
  onNavigateSubSection,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const [query, setQuery] = useState('');
  const [tierFilter, setTierFilter] = useState<'all' | DeploymentServiceDefinition['tier']>('all');

  const filteredServices = useMemo(() => {
    const q = query.trim().toLowerCase();
    return DEPLOYMENT_SERVICES.filter((svc) => {
      if (tierFilter !== 'all' && svc.tier !== tierFilter) return false;
      if (!q) return true;
      return (
        svc.serviceName.toLowerCase().includes(q) ||
        svc.containerName.toLowerCase().includes(q) ||
        svc.role.toLowerCase().includes(q) ||
        svc.imageOrBuild.toLowerCase().includes(q)
      );
    });
  }, [query, tierFilter]);

  const activeService =
    DEPLOYMENT_SERVICES.find((s) => s.id === selectedItemId) ??
    filteredServices[0] ??
    DEPLOYMENT_SERVICES[0];

  const configMap = useMemo(() => new Map(CONFIGURATION_ENTRIES.map((c) => [c.id, c])), []);
  const stage2Map = useMemo(() => new Map(ARCHITECTURE_COMPONENTS.map((c) => [c.id, c])), []);
  const obsMap = useMemo(() => {
    const m = new Map<string, { id: string; label: string; sub: string }>();
    OBSERVABILITY_COMPONENTS.forEach((c) => m.set(c.id, { id: c.id, label: c.name, sub: 'overview' }));
    HEALTH_CHECKS.forEach((h) => m.set(h.id, { id: h.id, label: h.name, sub: 'health' }));
    OBSERVABILITY_FINDINGS.forEach((f) => m.set(f.id, { id: f.id, label: `${f.id}: ${f.title}`, sub: 'troubleshooting' }));
    return m;
  }, []);

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-card/80 p-4 flex flex-col md:flex-row md:items-center justify-between gap-3">
        <div className="relative flex-1 max-w-md">
          <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" aria-hidden="true" />
          <input
            type="search"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Filter services by name, container, role, or image..."
            aria-label="Filter deployment services"
            className="w-full rounded-lg border border-border bg-surface pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary"
          />
        </div>
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter services by tier">
          {TIERS.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              onClick={() => setTierFilter(id)}
              aria-pressed={tierFilter === id}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-medium transition-colors cursor-pointer ${
                tierFilter === id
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
        <div className="lg:col-span-4 rounded-xl border border-border/80 bg-card/80 p-3 space-y-1.5 max-h-[680px] overflow-y-auto">
          <div className="px-2 py-1 text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
            Services ({filteredServices.length} / {DEPLOYMENT_SERVICES.length})
          </div>
          {filteredServices.length === 0 ? (
            <div className="p-4 text-xs text-muted-foreground">No services match "{query}".</div>
          ) : (
            filteredServices.map((svc) => {
              const isSelected = svc.id === activeService.id;
              return (
                <button
                  key={svc.id}
                  type="button"
                  onClick={() => onSelectService(svc.id)}
                  aria-current={isSelected ? 'true' : undefined}
                  className={`w-full rounded-lg border px-3 py-2 text-left transition-colors cursor-pointer ${
                    isSelected
                      ? 'border-primary bg-primary/15 text-foreground'
                      : 'border-border/60 bg-surface/60 text-muted-foreground hover:text-foreground hover:border-cyan/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-mono font-semibold text-foreground truncate">
                      {svc.serviceName}
                    </span>
                    <span className="text-[10px] font-mono text-cyan shrink-0">{svc.tier}</span>
                  </div>
                  <div className="text-[11px] text-muted-foreground truncate mt-0.5">{svc.role}</div>
                </button>
              );
            })
          )}
        </div>

        <div className="lg:col-span-8 rounded-xl border border-border/80 bg-card/80 p-5 space-y-5">
          <div className="flex flex-wrap items-start justify-between gap-3 border-b border-border/60 pb-4">
            <div>
              <div className="flex items-center gap-2">
                <Server className="w-4 h-4 text-primary" aria-hidden="true" />
                <h3 className="text-base font-semibold font-mono text-foreground">
                  {activeService.serviceName}
                </h3>
              </div>
              <p className="text-xs text-muted-foreground mt-1">{activeService.role}</p>
            </div>
            <div className="flex items-center gap-2">
              <span className="rounded-md border border-cyan/40 bg-cyan/10 px-2 py-0.5 text-[11px] font-mono text-cyan">
                {activeService.tier}
              </span>
              <span className="rounded-md border border-emerald-500/40 bg-emerald-500/10 px-2 py-0.5 text-[11px] font-mono text-emerald-700 dark:text-emerald-300">
                {activeService.verificationStatus}
              </span>
            </div>
          </div>

          <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-xs">
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-[10px] font-mono uppercase text-muted-foreground">Container Name</div>
              <div className="mt-1 font-mono text-foreground">{activeService.containerName}</div>
            </div>
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-[10px] font-mono uppercase text-muted-foreground">Image / Build</div>
              <div className="mt-1 font-mono text-foreground break-all">{activeService.imageOrBuild}</div>
            </div>
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-[10px] font-mono uppercase text-muted-foreground">Ports &amp; Restart</div>
              <div className="mt-1 font-mono text-foreground">
                Published: {activeService.publishedPorts.length > 0 ? activeService.publishedPorts.join(', ') : 'None (internal only)'}
              </div>
              <div className="mt-0.5 font-mono text-muted-foreground">
                Internal: {activeService.internalPorts.length > 0 ? activeService.internalPorts.join(', ') : 'None'} · {activeService.restartPolicy}
              </div>
            </div>
            <div className="rounded-lg border border-border/70 bg-surface/70 p-3">
              <div className="text-[10px] font-mono uppercase text-muted-foreground">Resources &amp; Healthcheck</div>
              <div className="mt-1 font-mono text-foreground">
                Limits: {activeService.resources.cpus} CPU / {activeService.resources.memory} / {activeService.resources.pids} PIDs
              </div>
              <div className="mt-0.5 font-mono text-muted-foreground truncate" title={activeService.healthCheckSummary}>
                {activeService.healthCheckSummary}
              </div>
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs">
            <div className="space-y-2">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Connected Networks ({activeService.networkIds.length})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeService.networkIds.map((netId) => {
                  const net = DOCKER_NETWORKS.find((n) => n.id === netId);
                  return (
                    <button
                      key={netId}
                      type="button"
                      onClick={() => onNavigateSubSection('networks', netId)}
                      className="inline-flex items-center gap-1 rounded-md border border-emerald-500/35 bg-emerald-500/10 px-2 py-0.5 font-mono text-emerald-700 dark:text-emerald-300 hover:border-emerald-400 cursor-pointer"
                    >
                      <Network className="w-3 h-3" aria-hidden="true" />
                      <span>{net ? net.name : netId}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="space-y-2">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Mounted Volumes ({activeService.volumeIds.length}) &amp; Bind Mounts ({activeService.bindMounts.length})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeService.volumeIds.map((volId) => {
                  const vol = PERSISTENT_VOLUMES.find((v) => v.id === volId);
                  return (
                    <button
                      key={volId}
                      type="button"
                      onClick={() => onNavigateSubSection('storage', volId)}
                      className="inline-flex items-center gap-1 rounded-md border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
                    >
                      <HardDrive className="w-3 h-3" aria-hidden="true" />
                      <span>{vol ? vol.name : volId}</span>
                    </button>
                  );
                })}
                {activeService.volumeIds.length === 0 && activeService.bindMounts.length === 0 && (
                  <span className="text-muted-foreground">Stateless (no persistent volumes or bind mounts)</span>
                )}
              </div>
              {activeService.bindMounts.length > 0 && (
                <ul className="text-[11px] font-mono text-muted-foreground space-y-0.5">
                  {activeService.bindMounts.map((bm) => (
                    <li key={bm} className="truncate">• {bm}</li>
                  ))}
                </ul>
              )}
            </div>
          </div>

          <div className="space-y-2 text-xs">
            <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
              Compose Dependencies ({activeService.dependsOnServiceIds.length})
            </div>
            <div className="flex flex-wrap gap-1.5">
              {activeService.dependsOnServiceIds.length === 0 ? (
                <span className="text-muted-foreground">None (Tier 1 independent startup)</span>
              ) : (
                activeService.dependsOnServiceIds.map((depId) => {
                  const dep = DEPLOYMENT_SERVICES.find((s) => s.id === depId);
                  return (
                    <button
                      key={depId}
                      type="button"
                      onClick={() => onSelectService(depId)}
                      className="rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-primary cursor-pointer"
                    >
                      {dep ? dep.serviceName : depId}
                    </button>
                  );
                })
              )}
            </div>
          </div>

          <div className="grid grid-cols-1 md:grid-cols-2 gap-4 text-xs border-t border-border/60 pt-4">
            <div className="space-y-2">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Cross-Stage Links (Stage 2, Stage 8, Stage 9)
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeService.relatedStage2Ids.map((s2Id) => {
                  const comp = stage2Map.get(s2Id);
                  if (!comp) {
                    return (
                      <span key={s2Id} className="rounded border border-amber-500/40 px-2 py-0.5 text-amber-700 dark:text-amber-300 font-mono">
                        Unavailable Stage 2 ref: {s2Id}
                      </span>
                    );
                  }
                  return (
                    <button
                      key={s2Id}
                      type="button"
                      onClick={() => onOpenArchitectureComponent?.(s2Id)}
                      className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-foreground hover:border-primary cursor-pointer"
                    >
                      <ExternalLink className="w-3 h-3 text-primary" aria-hidden="true" />
                      <span>{comp.displayName} ({s2Id})</span>
                    </button>
                  );
                })}
                {activeService.relatedConfigIds.map((cfgId) => {
                  const cfg = configMap.get(cfgId);
                  if (!cfg) {
                    return (
                      <span key={cfgId} className="rounded border border-amber-500/40 px-2 py-0.5 text-amber-700 dark:text-amber-300 font-mono">
                        Unavailable Config ref: {cfgId}
                      </span>
                    );
                  }
                  return (
                    <button
                      key={cfgId}
                      type="button"
                      onClick={() => onOpenStage?.('config', 'inventory', cfgId)}
                      className="inline-flex items-center gap-1 rounded-md border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
                    >
                      <Sliders className="w-3 h-3" aria-hidden="true" />
                      <span>{cfg.key}</span>
                    </button>
                  );
                })}
                {activeService.relatedObservabilityIds.map((obsId) => {
                  const obs = obsMap.get(obsId);
                  if (!obs) {
                    return (
                      <span key={obsId} className="rounded border border-amber-500/40 px-2 py-0.5 text-amber-700 dark:text-amber-300 font-mono">
                        Unavailable Observability ref: {obsId}
                      </span>
                    );
                  }
                  return (
                    <button
                      key={obsId}
                      type="button"
                      onClick={() => onOpenStage?.('observability', obs.sub, obs.id)}
                      className="inline-flex items-center gap-1 rounded-md border border-emerald-500/35 bg-emerald-500/10 px-2 py-0.5 font-mono text-emerald-700 dark:text-emerald-300 hover:border-emerald-400 cursor-pointer"
                    >
                      <Activity className="w-3 h-3" aria-hidden="true" />
                      <span>{obs.label}</span>
                    </button>
                  );
                })}
              </div>
            </div>

            <div className="space-y-2">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Related Operational Findings ({activeService.relatedFindingIds.length})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeService.relatedFindingIds.length === 0 ? (
                  <span className="text-muted-foreground">No service-specific open findings</span>
                ) : (
                  activeService.relatedFindingIds.map((fId) => {
                    const finding = DEPLOYMENT_FINDINGS.find((f) => f.id === fId);
                    return (
                      <button
                        key={fId}
                        type="button"
                        onClick={() => onNavigateSubSection('troubleshooting', fId)}
                        className="inline-flex items-center gap-1 rounded-md border border-amber-500/40 bg-amber-500/10 px-2 py-0.5 font-mono text-amber-700 dark:text-amber-300 hover:border-amber-400 cursor-pointer"
                      >
                        <AlertTriangle className="w-3 h-3" aria-hidden="true" />
                        <span>{finding ? `${finding.id}: ${finding.severity}` : fId}</span>
                      </button>
                    );
                  })
                )}
              </div>
            </div>
          </div>

          <SourceRefList refs={activeService.sourceFiles} />
        </div>
      </div>
    </div>
  );
};
