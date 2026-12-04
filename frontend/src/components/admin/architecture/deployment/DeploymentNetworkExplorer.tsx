import React, { lazy, Suspense, useMemo, useState } from 'react';
import { Info, Network, Server } from 'lucide-react';
import {
  DEPLOYMENT_SERVICES,
  DOCKER_NETWORKS,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

const LazyTopologyGraph = lazy(() =>
  import('./DeploymentTopologyGraph').then((m) => ({ default: m.DeploymentTopologyGraph }))
);

interface DeploymentNetworkExplorerProps {
  selectedItemId: string | null;
  onSelectNetwork: (networkId: string) => void;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
}

export const DeploymentNetworkExplorer: React.FC<DeploymentNetworkExplorerProps> = ({
  selectedItemId,
  onSelectNetwork,
  onNavigateSubSection,
}) => {
  const [exposureFilter, setExposureFilter] = useState<'all' | 'internal-only' | 'external-bridge'>('all');

  const filtered = useMemo(
    () => DOCKER_NETWORKS.filter((n) => exposureFilter === 'all' || n.exposure === exposureFilter),
    [exposureFilter]
  );

  const activeNet =
    DOCKER_NETWORKS.find((n) => n.id === selectedItemId) ?? filtered[0] ?? DOCKER_NETWORKS[0];

  const connectedServices = useMemo(
    () => DEPLOYMENT_SERVICES.filter((s) => s.networkIds.includes(activeNet.id)),
    [activeNet.id]
  );

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-cyan/35 bg-cyan/[0.06] px-4 py-3 text-xs text-cyan flex items-start gap-2">
        <Info className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
        <span>
          <strong>Network Membership ≠ Application Authorization:</strong> Docker network attachment
          controls L3/L4 container reachability across the 7 internal and 2 external networks;
          application-level authentication/RBAC (tokens, CSRF, <code className="font-mono">auth_request</code>)
          still governs every endpoint.
        </span>
      </div>

      <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter networks by exposure">
        {[
          { id: 'all' as const, label: 'All Networks (9)' },
          { id: 'internal-only' as const, label: 'Internal Only (7)' },
          { id: 'external-bridge' as const, label: 'External Bridge (2)' },
        ].map(({ id, label }) => (
          <button
            key={id}
            type="button"
            onClick={() => setExposureFilter(id)}
            aria-pressed={exposureFilter === id}
            className={`rounded-lg border px-3 py-1 text-xs font-medium cursor-pointer ${
              exposureFilter === id
                ? 'border-primary/60 bg-primary/15 text-primary'
                : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
            }`}
          >
            {label}
          </button>
        ))}
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-4 space-y-2">
          {filtered.map((net) => {
            const isSelected = net.id === activeNet.id;
            return (
              <button
                key={net.id}
                type="button"
                onClick={() => onSelectNetwork(net.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors cursor-pointer ${
                  isSelected
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-card/80 hover:border-cyan/50'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-mono font-semibold text-foreground">{net.name}</span>
                  <span
                    className={`rounded px-1.5 py-0.5 text-[10px] font-mono ${
                      net.internal
                        ? 'bg-emerald-500/20 text-emerald-300 border border-emerald-500/40'
                        : 'bg-amber-500/20 text-amber-300 border border-amber-500/40'
                    }`}
                  >
                    {net.exposure}
                  </span>
                </div>
                <p className="text-[11px] text-muted-foreground mt-1 line-clamp-2">{net.purpose}</p>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-8 space-y-4">
          <div className="rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-border/60 pb-3">
              <div className="flex items-center gap-2">
                <Network className="w-4 h-4 text-emerald-400" aria-hidden="true" />
                <h4 className="text-sm font-semibold font-mono text-foreground">{activeNet.name}</h4>
              </div>
              <span className="text-[11px] font-mono text-muted-foreground">
                {activeNet.bridgeName ? `Bridge: ${activeNet.bridgeName}` : 'Default Docker bridge'}
                {activeNet.ipv6Disabled ? ' · IPv6 disabled' : ''}
              </span>
            </div>

            <p className="text-xs text-foreground leading-relaxed">{activeNet.purpose}</p>

            <div className="space-y-2">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Connected Services ({connectedServices.length})
              </div>
              <div className="flex flex-wrap gap-1.5">
                {connectedServices.map((svc) => (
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

            <SourceRefList refs={activeNet.sourceFiles} />
          </div>

          <Suspense
            fallback={
              <div className="h-[380px] rounded-xl border border-border/70 bg-surface/60 flex items-center justify-center text-xs font-mono text-muted-foreground">
                Loading network topology graph...
              </div>
            }
          >
            <LazyTopologyGraph
              mode="network"
              selectedId={activeNet.id}
              title={`Service-to-Network Graph: ${activeNet.name}`}
              description="Click a network or service node to inspect attachments."
              onSelectNode={(kind, id) => {
                if (kind === 'network') onSelectNetwork(id);
                else if (kind === 'service') onNavigateSubSection('services', id);
              }}
            />
          </Suspense>
        </div>
      </div>
    </div>
  );
};
