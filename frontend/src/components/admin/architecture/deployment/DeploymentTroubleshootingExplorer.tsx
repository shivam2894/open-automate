import React, { useMemo, useState } from 'react';
import { AlertOctagon, AlertTriangle, Info, Server } from 'lucide-react';
import {
  DEPLOYMENT_FINDINGS,
  DEPLOYMENT_SERVICES,
  type DeploymentFindingSeverity,
  type Stage10SubSectionId,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface DeploymentTroubleshootingExplorerProps {
  selectedItemId: string | null;
  onSelectFinding: (findingId: string) => void;
  onNavigateSubSection: (sub: Stage10SubSectionId, itemId?: string | null) => void;
}

const SEVERITY_ORDER: ReadonlyArray<'ALL' | DeploymentFindingSeverity> = ['ALL', 'HIGH', 'MEDIUM', 'LOW'];

export const DeploymentTroubleshootingExplorer: React.FC<DeploymentTroubleshootingExplorerProps> = ({
  selectedItemId,
  onSelectFinding,
  onNavigateSubSection,
}) => {
  const [severityFilter, setSeverityFilter] = useState<'ALL' | DeploymentFindingSeverity>('ALL');

  const filtered = useMemo(
    () => DEPLOYMENT_FINDINGS.filter((f) => severityFilter === 'ALL' || f.severity === severityFilter),
    [severityFilter]
  );

  const active =
    DEPLOYMENT_FINDINGS.find((f) => f.id === selectedItemId) ?? filtered[0] ?? DEPLOYMENT_FINDINGS[0];

  const affectedServices = useMemo(
    () => DEPLOYMENT_SERVICES.filter((s) => s.relatedFindingIds.includes(active.id)),
    [active.id]
  );

  const renderSeverityBadge = (severity: DeploymentFindingSeverity) => {
    if (severity === 'HIGH') {
      return (
        <span className="inline-flex items-center gap-1 rounded border border-rose-500/40 bg-rose-500/20 px-2 py-0.5 text-[10px] font-mono font-semibold text-rose-700 dark:text-rose-300">
          <AlertOctagon className="w-3 h-3" aria-hidden="true" />
          <span>HIGH</span>
        </span>
      );
    }
    if (severity === 'MEDIUM') {
      return (
        <span className="inline-flex items-center gap-1 rounded border border-amber-500/40 bg-amber-500/20 px-2 py-0.5 text-[10px] font-mono font-semibold text-amber-700 dark:text-amber-300">
          <AlertTriangle className="w-3 h-3" aria-hidden="true" />
          <span>MEDIUM</span>
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded border border-slate-500/40 bg-slate-500/20 px-2 py-0.5 text-[10px] font-mono font-semibold text-foreground/85">
        <Info className="w-3 h-3" aria-hidden="true" />
        <span>LOW</span>
      </span>
    );
  };

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-card/80 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h3 className="text-sm font-semibold text-foreground">
            Deployment Findings &amp; Troubleshooting ({DEPLOYMENT_FINDINGS.length} Open)
          </h3>
          <p className="text-xs text-muted-foreground">
            3 HIGH, 4 MEDIUM, and 1 LOW verified operational findings from Stage 10A discovery.
          </p>
        </div>
        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter findings by severity">
          {SEVERITY_ORDER.map((sev) => (
            <button
              key={sev}
              type="button"
              onClick={() => setSeverityFilter(sev)}
              aria-pressed={severityFilter === sev}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-mono cursor-pointer ${
                severityFilter === sev
                  ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                  : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
              }`}
            >
              {sev}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 space-y-2">
          {filtered.map((f) => {
            const isSelected = f.id === active.id;
            return (
              <button
                key={f.id}
                type="button"
                onClick={() => onSelectFinding(f.id)}
                className={`w-full rounded-xl border p-3.5 text-left transition-colors cursor-pointer ${
                  isSelected
                    ? 'border-primary bg-primary/15'
                    : 'border-border/80 bg-card/80 hover:border-cyan/50'
                }`}
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs font-mono font-semibold text-cyan">{f.id}</span>
                  {renderSeverityBadge(f.severity)}
                </div>
                <div className="text-xs font-semibold text-foreground mt-1">{f.title}</div>
              </button>
            );
          })}
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
          <div className="flex flex-wrap items-start justify-between gap-2 border-b border-border/60 pb-3">
            <div>
              <div className="flex items-center gap-2">
                <span className="text-xs font-mono text-cyan">{active.id}</span>
                {renderSeverityBadge(active.severity)}
                <span className="rounded border border-border bg-surface px-2 py-0.5 text-[10px] font-mono text-muted-foreground">
                  status: {active.status}
                </span>
              </div>
              <h4 className="text-sm font-semibold text-foreground mt-1.5">{active.title}</h4>
            </div>
          </div>

          <div className="space-y-3 text-xs">
            <div>
              <div className="text-[10px] font-mono uppercase text-muted-foreground">Summary</div>
              <p className="mt-1 text-foreground leading-relaxed">{active.summary}</p>
            </div>
            <div className="rounded-lg border border-amber-500/30 bg-amber-500/[0.06] p-3">
              <div className="text-[10px] font-mono uppercase text-amber-700 dark:text-amber-300">Operational Impact</div>
              <p className="mt-1 text-foreground">{active.impact}</p>
            </div>
            <div className="rounded-lg border border-emerald-500/30 bg-emerald-500/[0.06] p-3">
              <div className="text-[10px] font-mono uppercase text-emerald-700 dark:text-emerald-300">Recommended Remediation</div>
              <p className="mt-1 text-foreground">{active.recommendation}</p>
            </div>
          </div>

          <div className="space-y-2">
            <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
              Affected Services ({affectedServices.length})
            </div>
            <div className="flex flex-wrap gap-1.5">
              {affectedServices.length === 0 ? (
                <span className="text-xs text-muted-foreground">Pipeline / Host-level finding</span>
              ) : (
                affectedServices.map((svc) => (
                  <button
                    key={svc.id}
                    type="button"
                    onClick={() => onNavigateSubSection('services', svc.id)}
                    className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2.5 py-1 text-xs font-mono text-cyan hover:border-cyan cursor-pointer"
                  >
                    <Server className="w-3 h-3" aria-hidden="true" />
                    <span>{svc.serviceName}</span>
                  </button>
                ))
              )}
            </div>
          </div>

          <SourceRefList refs={active.sourceFiles} />
        </div>
      </div>
    </div>
  );
};
