import React, { useMemo, useState } from 'react';
import { AlertTriangle, CheckCircle2, Search, TestTube2 } from 'lucide-react';
import type {
  SecurityControlRow,
  SecurityFinding,
  SecuritySeverity,
  SecurityTestReference,
  Stage4SubSectionId,
  Stage6SubSectionId,
  ThreatDefinition,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface ControlsThreatsExplorerProps {
  controls: readonly SecurityControlRow[];
  tests: readonly SecurityTestReference[];
  threats: readonly ThreatDefinition[];
  findings: readonly SecurityFinding[];
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
  onOpenStage6: (sub: Stage6SubSectionId, itemId?: string | null) => void;
}

const SEVERITY_BADGE: Record<SecuritySeverity, string> = {
  CRITICAL: 'border-rose-500/50 bg-rose-500/20 text-rose-800 dark:text-rose-200',
  HIGH: 'border-orange-500/50 bg-orange-500/20 text-orange-800 dark:text-orange-200',
  MEDIUM: 'border-amber-500/50 bg-amber-500/20 text-amber-800 dark:text-amber-200',
  LOW: 'border-sky-500/50 bg-sky-500/20 text-sky-800 dark:text-sky-200',
  INFORMATIONAL: 'border-border bg-surface-raised text-foreground/85',
};

export const ControlsThreatsExplorer: React.FC<ControlsThreatsExplorerProps> = ({
  controls,
  tests,
  threats,
  findings,
  onOpenStage4,
  onOpenStage6,
}) => {
  const [search, setSearch] = useState('');
  const [severityFilter, setSeverityFilter] = useState<'ALL' | SecuritySeverity>('ALL');

  const filteredFindings = useMemo(() => {
    const q = search.trim().toLowerCase();
    return findings.filter((f) => {
      if (severityFilter !== 'ALL' && f.severity !== severityFilter) return false;
      if (!q) return true;
      return (
        f.id.toLowerCase().includes(q) ||
        f.title.toLowerCase().includes(q) ||
        f.affectedComponent.toLowerCase().includes(q)
      );
    });
  }, [findings, search, severityFilter]);

  return (
    <div className="space-y-6" data-testid="stage7-controls-threats-explorer">
      {/* Consolidated Security Control Matrix */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
          <CheckCircle2 className="h-4 w-4 text-emerald-400" />
          Consolidated Security Control Matrix ({controls.length})
        </div>
        <div className="overflow-x-auto rounded-lg border border-border">
          <table className="w-full text-left text-xs">
            <thead className="bg-surface/80 text-muted-foreground">
              <tr>
                <th className="px-3 py-2">Domain</th>
                <th className="px-3 py-2">Control</th>
                <th className="px-3 py-2">Enforcement</th>
                <th className="px-3 py-2">Status</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-border">
              {controls.map((c) => (
                <tr key={c.id}>
                  <td className="px-3 py-2 font-semibold text-foreground">{c.domain}</td>
                  <td className="px-3 py-2 text-foreground">
                    <div>{c.control}</div>
                    <div className="text-[11px] text-muted-foreground">{c.evidenceSummary}</div>
                  </td>
                  <td className="px-3 py-2 font-mono text-sky-700 dark:text-sky-300">{c.enforcementLocation}</td>
                  <td className="px-3 py-2 font-mono text-amber-700 dark:text-amber-300">{c.status}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {/* Security Findings & Risk Register */}
      <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
            <AlertTriangle className="h-4 w-4 text-amber-400" />
            Security Findings &amp; Risk Register ({filteredFindings.length} of {findings.length})
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <div className="relative min-w-[200px]">
              <Search className="pointer-events-none absolute left-3 top-2 h-3.5 w-3.5 text-muted-foreground" />
              <input
                type="text"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
                placeholder="Search findings..."
                aria-label="Search security findings"
                className="w-full rounded-lg border border-border bg-surface/80 pl-8 pr-3 py-1 text-xs text-foreground placeholder:text-muted-foreground"
              />
            </div>
            <select
              value={severityFilter}
              onChange={(e) => setSeverityFilter(e.target.value as 'ALL' | SecuritySeverity)}
              aria-label="Filter findings by severity"
              className="rounded-lg border border-border bg-surface/80 px-2.5 py-1 text-xs text-foreground"
            >
              <option value="ALL">All Severities</option>
              <option value="HIGH">HIGH</option>
              <option value="MEDIUM">MEDIUM</option>
              <option value="LOW">LOW</option>
            </select>
          </div>
        </div>

        <div className="space-y-3">
          {filteredFindings.map((f) => (
            <div
              key={f.id}
              className="rounded-lg border border-border bg-surface/80 p-4 space-y-2 text-xs"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  <span className="font-mono font-semibold text-sky-700 dark:text-sky-300">{f.id}</span>
                  <span className="font-semibold text-foreground">{f.title}</span>
                </div>
                <div className="flex items-center gap-2">
                  <span
                    className={`rounded border px-2 py-0.5 font-mono text-[10px] ${SEVERITY_BADGE[f.severity]}`}
                  >
                    {f.severity}
                  </span>
                  <span className="rounded bg-surface-raised px-2 py-0.5 text-[10px] text-foreground/85">
                    {f.status}
                  </span>
                </div>
              </div>
              <div className="text-foreground/85">{f.actualBehavior}</div>
              <div className="text-amber-700 dark:text-amber-300/90">Residual Risk: {f.residualRisk}</div>
              <div className="text-emerald-700 dark:text-emerald-300/90">Recommended: {f.recommendedRemediation}</div>
              <div className="flex flex-wrap items-center gap-2 pt-1">
                {f.crossLink?.stage4Sub && (
                  <button
                    type="button"
                    onClick={() => onOpenStage4(f.crossLink!.stage4Sub!, null)}
                    className="rounded border border-sky-500/40 bg-sky-500/10 px-2 py-0.5 text-[11px] text-sky-700 dark:text-sky-300 hover:bg-sky-500/20"
                  >
                    Open Stage 4 ({f.crossLink.stage4Sub})
                  </button>
                )}
                {f.crossLink?.stage6Sub && (
                  <button
                    type="button"
                    onClick={() => onOpenStage6(f.crossLink!.stage6Sub!, null)}
                    className="rounded border border-indigo-500/40 bg-indigo-500/10 px-2 py-0.5 text-[11px] text-indigo-700 dark:text-indigo-300 hover:bg-indigo-500/20"
                  >
                    Open Stage 6 ({f.crossLink.stage6Sub})
                  </button>
                )}
              </div>
              <SourceRefList refs={f.sourceRefs} />
            </div>
          ))}
        </div>
      </div>

      {/* Threat Model & Security Tests */}
      <div className="grid gap-4 lg:grid-cols-2">
        <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
          <h3 className="text-sm font-semibold text-foreground">
            Source-Backed Threat Model ({threats.length})
          </h3>
          <div className="space-y-2.5 text-xs">
            {threats.map((th) => (
              <div key={th.id} className="rounded-lg border border-border bg-surface/80 p-3 space-y-1">
                <div className="flex items-center justify-between gap-2">
                  <span className="font-semibold text-foreground">{th.threatName}</span>
                  <span className="font-mono text-[10px] text-amber-700 dark:text-amber-300">{th.status}</span>
                </div>
                <div className="text-muted-foreground">Entry: {th.entryPoint}</div>
                <div className="text-foreground/85">Residual: {th.residualRisk}</div>
              </div>
            ))}
          </div>
        </div>

        <div className="rounded-xl border border-border bg-card/85 p-4 space-y-3">
          <div className="flex items-center gap-2 text-sm font-semibold text-foreground">
            <TestTube2 className="h-4 w-4 text-emerald-400" />
            Security Test Coverage ({tests.length} Key Suites)
          </div>
          <div className="space-y-2.5 text-xs">
            {tests.map((st) => (
              <div key={st.id} className="rounded-lg border border-border bg-surface/80 p-3 space-y-1">
                <div className="font-mono font-semibold text-emerald-700 dark:text-emerald-300">{st.testFile}</div>
                <div className="text-foreground">{st.securityProperty}</div>
                <div className="text-muted-foreground">{st.positiveAndNegativeCoverage}</div>
              </div>
            ))}
          </div>
        </div>
      </div>
    </div>
  );
};
