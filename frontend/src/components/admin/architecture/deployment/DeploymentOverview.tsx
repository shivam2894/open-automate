import React, { lazy, Suspense } from 'react';
import {
  Activity,
  AlertTriangle,
  Container,
  FileCode2,
  HardDrive,
  Info,
  Network,
  Server,
  Sliders,
} from 'lucide-react';
import {
  DEPLOYMENT_ENVIRONMENTS,
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  HOST_PREREQUISITES,
  PERSISTENT_VOLUMES,
  type Stage10MetadataCounts,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';

const LazyTopologyGraph = lazy(() =>
  import('./DeploymentTopologyGraph').then((m) => ({ default: m.DeploymentTopologyGraph }))
);

interface DeploymentOverviewProps {
  counts: Stage10MetadataCounts;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
  onOpenStage?: (
    tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config' | 'observability',
    sub?: string,
    itemId?: string
  ) => void;
}

export const DeploymentOverview: React.FC<DeploymentOverviewProps> = ({
  counts,
  onNavigateSubSection,
  onOpenStage,
}) => {
  const stats = [
    { label: 'Canonical Services', value: counts.canonicalServices, sub: 'services' as const, Icon: Server, tone: 'text-primary' },
    { label: 'Compose Manifests', value: counts.totalManifests, sub: 'manifests' as const, Icon: FileCode2, tone: 'text-cyan' },
    { label: 'Docker Networks', value: counts.networks, sub: 'networks' as const, Icon: Network, tone: 'text-emerald-400' },
    { label: 'Persistent Volumes', value: counts.namedVolumes, sub: 'storage' as const, Icon: HardDrive, tone: 'text-cyan' },
    { label: 'Open Findings', value: counts.findings, sub: 'troubleshooting' as const, Icon: AlertTriangle, tone: 'text-amber-400' },
    { label: 'Env Profiles / Host', value: `${counts.environments} / ${counts.hostPrerequisites}`, sub: 'environments' as const, Icon: Container, tone: 'text-violet-700 dark:text-violet-300' },
  ];

  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-amber-500/35 bg-amber-500/[0.06] px-4 py-3 flex flex-wrap items-center justify-between gap-3 text-xs">
        <div className="flex items-center gap-2 text-amber-800 dark:text-amber-200">
          <Info className="w-4 h-4 text-amber-400 shrink-0" aria-hidden="true" />
          <span>
            <strong>Documented Architecture Baseline:</strong> Inventory counts and topology reflect
            verified Stage 10A source &amp; Compose configuration — not live runtime container telemetry.
          </span>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => onOpenStage?.('config', 'inventory')}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-[11px] text-cyan hover:border-cyan/60 cursor-pointer"
          >
            <Sliders className="w-3 h-3" aria-hidden="true" />
            <span>Stage 8 Config</span>
          </button>
          <button
            type="button"
            onClick={() => onOpenStage?.('observability', 'overview')}
            className="inline-flex items-center gap-1 rounded-lg border border-border/80 bg-surface px-2.5 py-1 text-[11px] text-emerald-700 dark:text-emerald-300 hover:border-emerald-400/60 cursor-pointer"
          >
            <Activity className="w-3 h-3" aria-hidden="true" />
            <span>Stage 9 Observability</span>
          </button>
        </div>
      </div>

      <div className="grid grid-cols-2 sm:grid-cols-3 lg:grid-cols-6 gap-3">
        {stats.map(({ label, value, sub, Icon, tone }) => (
          <button
            key={label}
            type="button"
            onClick={() => onNavigateSubSection(sub)}
            className="rounded-xl border border-border/80 bg-card/80 p-3.5 text-left hover:border-primary/50 transition-colors cursor-pointer"
          >
            <div className="flex items-center justify-between">
              <span className="text-[11px] text-muted-foreground">{label}</span>
              <Icon className={`w-4 h-4 ${tone}`} aria-hidden="true" />
            </div>
            <div className="mt-1.5 text-xl font-bold font-mono text-foreground">{value}</div>
          </button>
        ))}
      </div>

      <Suspense
        fallback={
          <div className="h-[380px] rounded-xl border border-border/70 bg-surface/60 flex items-center justify-center text-xs font-mono text-muted-foreground">
            Loading deployment topology canvas...
          </div>
        }
      >
        <LazyTopologyGraph
          mode="topology"
          title="Canonical 19-Service Deployment Topology (docker/docker-compose.yml)"
          description="Click any service node to open its full configuration, network, volume, and finding details."
          onSelectNode={(kind, id) => {
            if (kind === 'service') onNavigateSubSection('services', id);
            else if (kind === 'network') onNavigateSubSection('networks', id);
            else if (kind === 'volume') onNavigateSubSection('storage', id);
          }}
        />
      </Suspense>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Docker Networks ({DOCKER_NETWORKS.length}: {counts.internalNetworks} internal / {counts.externalNetworks} external)
            </h3>
            <button
              type="button"
              onClick={() => onNavigateSubSection('networks')}
              className="text-[11px] text-cyan hover:underline cursor-pointer"
            >
              Explore Networks
            </button>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {DOCKER_NETWORKS.map((net) => (
              <button
                key={net.id}
                type="button"
                onClick={() => onNavigateSubSection('networks', net.id)}
                className={`rounded-lg border px-2.5 py-1 text-xs font-mono transition-colors cursor-pointer ${
                  net.internal
                    ? 'border-emerald-500/35 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300 hover:border-emerald-400'
                    : 'border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-300 hover:border-amber-400'
                }`}
              >
                {net.name}
              </button>
            ))}
          </div>
        </div>

        <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Named Persistent Volumes ({PERSISTENT_VOLUMES.length})
            </h3>
            <button
              type="button"
              onClick={() => onNavigateSubSection('storage')}
              className="text-[11px] text-cyan hover:underline cursor-pointer"
            >
              Explore Storage
            </button>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {PERSISTENT_VOLUMES.map((vol) => (
              <button
                key={vol.id}
                type="button"
                onClick={() => onNavigateSubSection('storage', vol.id)}
                className="rounded-lg border border-cyan/35 bg-cyan/10 px-2.5 py-1 text-xs font-mono text-cyan hover:border-cyan cursor-pointer"
              >
                {vol.name}
              </button>
            ))}
          </div>
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Canonical Services ({DEPLOYMENT_SERVICES.length})
            </h3>
            <button
              type="button"
              onClick={() => onNavigateSubSection('services')}
              className="text-[11px] text-cyan hover:underline cursor-pointer"
            >
              Open Services Explorer
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 gap-1.5">
            {DEPLOYMENT_SERVICES.map((svc) => (
              <button
                key={svc.id}
                type="button"
                onClick={() => onNavigateSubSection('services', svc.id)}
                className="flex items-center justify-between rounded-lg border border-border/70 bg-surface/70 px-2.5 py-1.5 text-left text-xs hover:border-primary/50 cursor-pointer"
              >
                <span className="font-mono text-foreground truncate">{svc.serviceName}</span>
                <span className="text-[10px] font-mono text-muted-foreground ml-2 shrink-0">{svc.tier}</span>
              </button>
            ))}
          </div>
        </div>

        <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
          <div className="flex items-center justify-between">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
              Open Operational Findings ({DEPLOYMENT_FINDINGS.length}: {counts.highFindings} HIGH / {counts.mediumFindings} MED / {counts.lowFindings} LOW)
            </h3>
            <button
              type="button"
              onClick={() => onNavigateSubSection('troubleshooting')}
              className="text-[11px] text-cyan hover:underline cursor-pointer"
            >
              Troubleshooting
            </button>
          </div>
          <div className="space-y-1.5">
            {DEPLOYMENT_FINDINGS.map((f) => (
              <button
                key={f.id}
                type="button"
                onClick={() => onNavigateSubSection('troubleshooting', f.id)}
                className="w-full flex items-center justify-between gap-2 rounded-lg border border-border/70 bg-surface/70 px-3 py-1.5 text-left text-xs hover:border-amber-400/50 cursor-pointer"
              >
                <span className="truncate text-foreground">
                  <span className="font-mono text-cyan mr-1.5">{f.id}</span>
                  {f.title}
                </span>
                <span
                  className={`shrink-0 rounded px-1.5 py-0.5 text-[10px] font-mono font-semibold ${
                    f.severity === 'HIGH'
                      ? 'bg-rose-500/20 text-rose-700 dark:text-rose-300 border border-rose-500/40'
                      : f.severity === 'MEDIUM'
                      ? 'bg-amber-500/20 text-amber-700 dark:text-amber-300 border border-amber-500/40'
                      : 'bg-slate-500/20 text-foreground/85 border border-slate-500/40'
                  }`}
                >
                  {f.severity}
                </span>
              </button>
            ))}
          </div>
          <div className="pt-2 border-t border-border/60 flex flex-wrap items-center justify-between gap-2 text-[11px] text-muted-foreground">
            <span>{DEPLOYMENT_ENVIRONMENTS.length} Environment Profiles · {HOST_PREREQUISITES.length} Host Prerequisites</span>
            <button
              type="button"
              onClick={() => onNavigateSubSection('pipeline')}
              className="text-cyan hover:underline cursor-pointer"
            >
              Launch CI/CD &amp; Lifecycle Players →
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
