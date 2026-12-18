import React, { useMemo } from 'react';
import { Lock, Server, Sliders } from 'lucide-react';
import {
  CONFIG_PRECEDENCE_MODELS,
  CONFIGURATION_ENTRIES,
  DEPLOYMENT_SERVICES,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';

interface DeploymentConfigurationExplorerProps {
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
  onOpenStage?: (
    tab: 'explorer' | 'features' | 'flows' | 'engine' | 'storage' | 'security' | 'config' | 'observability',
    sub?: string,
    itemId?: string
  ) => void;
}

export const DeploymentConfigurationExplorer: React.FC<DeploymentConfigurationExplorerProps> = ({
  selectedItemId,
  onNavigateSubSection,
  onOpenStage,
}) => {
  const configMap = useMemo(() => new Map(CONFIGURATION_ENTRIES.map((e) => [e.id, e])), []);

  const servicesWithConfigs = useMemo(
    () => DEPLOYMENT_SERVICES.filter((s) => s.relatedConfigIds.length > 0),
    []
  );

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-card/80 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold text-foreground">
            Deployment Configuration &amp; Secrets Mapping
          </h3>
          <p className="text-xs text-muted-foreground mt-0.5">
            Live integration with Stage 8 Configuration Explorer ({CONFIGURATION_ENTRIES.length} total properties; secret values are never exposed).
          </p>
        </div>
        <button
          type="button"
          onClick={() => onOpenStage?.('config', 'precedence-secrets')}
          className="inline-flex items-center gap-1.5 rounded-lg border border-cyan/40 bg-cyan/10 px-3 py-1.5 text-xs font-medium text-cyan hover:border-cyan cursor-pointer"
        >
          <Sliders className="w-3.5 h-3.5" aria-hidden="true" />
          <span>Open Stage 8 Precedence &amp; Secrets</span>
        </button>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-2 gap-4">
        {servicesWithConfigs.map((svc) => (
          <div key={svc.id} className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
            <div className="flex items-center justify-between">
              <button
                type="button"
                onClick={() => onNavigateSubSection('services', svc.id)}
                className="inline-flex items-center gap-1.5 text-xs font-mono font-semibold text-foreground hover:text-primary cursor-pointer"
              >
                <Server className="w-3.5 h-3.5 text-primary" aria-hidden="true" />
                <span>{svc.serviceName}</span>
              </button>
              <span className="text-[11px] font-mono text-muted-foreground">
                {svc.relatedConfigIds.length} config ref(s)
              </span>
            </div>

            <div className="space-y-1.5">
              {svc.relatedConfigIds.map((cfgId) => {
                const entry = configMap.get(cfgId);
                if (!entry) {
                  return (
                    <div
                      key={cfgId}
                      className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2 text-xs font-mono text-amber-700 dark:text-amber-300"
                    >
                      Unavailable Stage 8 configuration reference: {cfgId}
                    </div>
                  );
                }
                const isHighlighted = selectedItemId === cfgId;
                return (
                  <button
                    key={cfgId}
                    type="button"
                    onClick={() => onOpenStage?.('config', 'inventory', cfgId)}
                    className={`w-full rounded-lg border px-3 py-2 text-left text-xs transition-colors cursor-pointer ${
                      isHighlighted
                        ? 'border-primary bg-primary/15'
                        : 'border-border/70 bg-surface/70 hover:border-cyan/50'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-mono font-semibold text-cyan truncate">{entry.key}</span>
                      <div className="flex items-center gap-1.5 shrink-0">
                        {entry.secret && (
                          <span className="inline-flex items-center gap-1 rounded border border-rose-500/40 bg-rose-500/15 px-1.5 py-0.5 text-[10px] font-mono text-rose-700 dark:text-rose-300">
                            <Lock className="w-2.5 h-2.5" aria-hidden="true" />
                            <span>Secret</span>
                          </span>
                        )}
                        <span className="rounded border border-border bg-card px-1.5 py-0.5 text-[10px] font-mono text-muted-foreground">
                          {entry.evidenceStatus}
                        </span>
                      </div>
                    </div>
                    <p className="text-[11px] text-muted-foreground mt-1 line-clamp-1">{entry.description}</p>
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </div>

      <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-2">
        <h4 className="text-xs font-semibold uppercase tracking-wider text-muted-foreground">
          Documented Stage 8 Precedence Models ({CONFIG_PRECEDENCE_MODELS.length})
        </h4>
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2">
          {CONFIG_PRECEDENCE_MODELS.map((pm) => (
            <button
              key={pm.id}
              type="button"
              onClick={() => onOpenStage?.('config', 'precedence-secrets', pm.id)}
              className="rounded-lg border border-border/70 bg-surface/70 p-3 text-left hover:border-cyan/50 cursor-pointer"
            >
              <div className="text-xs font-semibold text-foreground">{pm.subsystem}</div>
              <div className="text-[11px] text-muted-foreground mt-1 line-clamp-2">{pm.notes}</div>
            </button>
          ))}
        </div>
      </div>
    </div>
  );
};
