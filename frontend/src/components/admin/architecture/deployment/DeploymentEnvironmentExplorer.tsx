import React from 'react';
import { CheckCircle2, Cpu, Globe, Info, Shield } from 'lucide-react';
import {
  DEPLOYMENT_ENVIRONMENTS,
  HOST_PREREQUISITES,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DeploymentEnvironmentExplorerProps {
  selectedItemId: string | null;
}

export const DeploymentEnvironmentExplorer: React.FC<DeploymentEnvironmentExplorerProps> = ({
  selectedItemId,
}) => {
  return (
    <div className="space-y-6">
      <div className="rounded-xl border border-amber-500/35 bg-amber-500/[0.06] px-4 py-3 text-xs text-amber-800 dark:text-amber-200 flex items-start gap-2">
        <Info className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" aria-hidden="true" />
        <span>
          <strong>Documented vs. Runtime-Verified:</strong> Host prerequisites marked{' '}
          <code className="font-mono">partially-verified</code> represent documented host assumptions
          (e.g., AlmaLinux 10 hardware sizing, host <code className="font-mono">node_exporter</code>) not
          verified by running Compose alone.
        </span>
      </div>

      <section aria-label="Environment Profiles" className="space-y-3">
        <div className="flex items-center gap-2">
          <Globe className="w-4 h-4 text-cyan" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-foreground">
            Deployment Environment Profiles ({DEPLOYMENT_ENVIRONMENTS.length})
          </h3>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {DEPLOYMENT_ENVIRONMENTS.map((env) => {
            const isSelected = selectedItemId === env.id;
            return (
              <article
                key={env.id}
                className={`rounded-xl border p-4 space-y-3 ${
                  isSelected ? 'border-primary bg-primary/10' : 'border-border/80 bg-card/80'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <h4 className="text-sm font-semibold text-foreground">{env.name}</h4>
                    <div className="text-[11px] font-mono text-cyan mt-0.5">{env.manifestPath}</div>
                  </div>
                  <span className="rounded border border-emerald-500/40 bg-emerald-500/10 px-2 py-0.5 text-[10px] font-mono text-emerald-700 dark:text-emerald-300">
                    {env.verificationStatus}
                  </span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">{env.summary}</p>
                <div className="flex flex-wrap gap-2 text-[11px] font-mono">
                  <span className="rounded bg-surface px-2 py-0.5 border border-border/70">
                    Services: {env.serviceCount}
                  </span>
                  <span className="rounded bg-surface px-2 py-0.5 border border-border/70">
                    Observability: {env.observabilityIncluded ? 'Included' : 'Excluded'}
                  </span>
                  <span className="rounded bg-surface px-2 py-0.5 border border-border/70">
                    TLS: {env.tlsTermination}
                  </span>
                </div>
                <SourceRefList refs={env.sourceFiles} />
              </article>
            );
          })}
        </div>
      </section>

      <section aria-label="Host Prerequisites" className="space-y-3">
        <div className="flex items-center gap-2">
          <Cpu className="w-4 h-4 text-primary" aria-hidden="true" />
          <h3 className="text-sm font-semibold text-foreground">
            AlmaLinux Host Prerequisites ({HOST_PREREQUISITES.length})
          </h3>
        </div>
        <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
          {HOST_PREREQUISITES.map((hp) => {
            const isSelected = selectedItemId === hp.id;
            const isPartial = hp.verificationStatus === 'partially-verified';
            return (
              <article
                key={hp.id}
                className={`rounded-xl border p-4 space-y-3 ${
                  isSelected ? 'border-primary bg-primary/10' : 'border-border/80 bg-card/80'
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <Shield className="w-4 h-4 text-cyan shrink-0" aria-hidden="true" />
                    <h4 className="text-xs font-semibold text-foreground">{hp.title}</h4>
                  </div>
                  <span
                    className={`inline-flex items-center gap-1 rounded px-2 py-0.5 text-[10px] font-mono ${
                      isPartial
                        ? 'border border-amber-500/40 bg-amber-500/10 text-amber-700 dark:text-amber-300'
                        : 'border border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300'
                    }`}
                  >
                    <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                    <span>{hp.verificationStatus}</span>
                  </span>
                </div>
                <p className="text-xs text-muted-foreground leading-relaxed">{hp.requirement}</p>
                <div className="text-[11px] font-mono text-muted-foreground">
                  Category: {hp.category} · Provided by Compose: {hp.providedByCompose ? 'Yes' : 'No (host-managed)'}
                </div>
                <SourceRefList refs={hp.sourceFiles} />
              </article>
            );
          })}
        </div>
      </section>
    </div>
  );
};
