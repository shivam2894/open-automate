import React, { useMemo, useState } from 'react';
import { AlertTriangle, GitBranch, ShieldAlert, Workflow } from 'lucide-react';
import {
  CI_QUALITY_GAP_FINDINGS,
  CI_QUALITY_GATE_STAGES,
  type CiGateWiringStatus,
} from '../../../../data/architecture-guide/testing';
import {
  CiGateStatusBadge,
  CopyCommandButton,
  TestingSourceReferences,
} from './TestingSharedPrimitives';

interface CiQualityGatesExplorerProps {
  selectedItemId?: string | null;
  onSelectItem?: (itemId: string) => void;
}

const SEVERITY_BADGE: Record<'high' | 'medium' | 'low', string> = {
  high: 'border-rose-500/40 bg-rose-500/15 text-rose-700 dark:text-rose-300',
  medium: 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300',
  low: 'border-cyan/40 bg-cyan/15 text-cyan',
};

export const CiQualityGatesExplorer: React.FC<CiQualityGatesExplorerProps> = ({
  selectedItemId,
  onSelectItem,
}) => {
  const [statusFilter, setStatusFilter] = useState<CiGateWiringStatus | 'all'>('all');

  const isFindingSelected = Boolean(
    selectedItemId && CI_QUALITY_GAP_FINDINGS.some((f) => f.id === selectedItemId)
  );

  const selectedStage = useMemo(() => {
    if (selectedItemId && !isFindingSelected) {
      const found = CI_QUALITY_GATE_STAGES.find((s) => s.id === selectedItemId);
      if (found) return found;
    }
    return CI_QUALITY_GATE_STAGES[0];
  }, [selectedItemId, isFindingSelected]);

  const selectedFinding = useMemo(() => {
    if (selectedItemId && isFindingSelected) {
      return CI_QUALITY_GAP_FINDINGS.find((f) => f.id === selectedItemId) ?? CI_QUALITY_GAP_FINDINGS[0];
    }
    return CI_QUALITY_GAP_FINDINGS[0];
  }, [selectedItemId, isFindingSelected]);

  const filteredStages = useMemo(() => {
    if (statusFilter === 'all') return CI_QUALITY_GATE_STAGES;
    return CI_QUALITY_GATE_STAGES.filter((s) => s.status === statusFilter);
  }, [statusFilter]);

  const filteredFindings = useMemo(() => {
    if (statusFilter === 'all') return CI_QUALITY_GAP_FINDINGS;
    return CI_QUALITY_GAP_FINDINGS.filter((f) => f.status === statusFilter);
  }, [statusFilter]);

  return (
    <div className="space-y-6">
      {/* 4-Category Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border/80 bg-surface/60 p-3">
        <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
          <Workflow className="h-4 w-4 text-emerald" aria-hidden="true" />
          <span>11-Stage Jenkins Pipeline &amp; Quality-Gate Gap Register</span>
        </div>
        <div className="flex flex-wrap gap-1.5 text-[11px]">
          {(
            [
              { id: 'all', label: 'All Gates & Findings' },
              { id: 'configured-in-jenkinsfile', label: 'Configured Jenkins' },
              { id: 'manual-or-optional', label: 'Manual / Optional' },
              { id: 'unwired-from-ci', label: 'Unwired Repo Checks' },
              { id: 'broken-or-unconfigured', label: 'Broken / Unconfigured' },
            ] as const
          ).map((f) => (
            <button
              key={f.id}
              type="button"
              onClick={() => setStatusFilter(f.id)}
              className={`rounded border px-2 py-1 font-mono transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                statusFilter === f.id
                  ? 'border-emerald/55 bg-emerald/15 text-emerald'
                  : 'border-border/70 bg-background/60 text-muted-foreground hover:text-foreground'
              }`}
            >
              {f.label}
            </button>
          ))}
        </div>
      </div>

      {/* Section A: 11-Stage Jenkinsfile Pipeline */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div
          className="space-y-2 lg:col-span-6"
          role="list"
          aria-label="Jenkins Pipeline Stages"
        >
          <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-muted-foreground">
            Jenkinsfile Stages (1–11 in Execution Order)
          </h3>
          {filteredStages.map((stage) => {
            const active = selectedStage.id === stage.id && !isFindingSelected;
            const isMainBranch = stage.condition.includes('main');
            return (
              <button
                key={stage.id}
                type="button"
                role="listitem"
                aria-current={active ? 'true' : undefined}
                onClick={() => onSelectItem?.(stage.id)}
                className={`w-full rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${
                  active
                    ? 'border-emerald/55 bg-emerald/10'
                    : stage.status === 'broken-or-unconfigured'
                    ? 'border-rose-500/40 bg-rose-500/5 hover:border-rose-500/60'
                    : 'border-border/75 bg-surface/65 hover:border-emerald/35'
                }`}
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <span className="rounded bg-background/80 px-1.5 py-0.5 font-mono text-[10px] font-bold text-cyan">
                      Stage {stage.stageNumber}
                    </span>
                    <span className="text-xs font-semibold text-foreground">{stage.stageName}</span>
                  </div>
                  <CiGateStatusBadge status={stage.status} />
                </div>
                <div className="mt-1.5 flex flex-wrap items-center gap-2 font-mono text-[10px] text-muted-foreground">
                  <span
                    className={`inline-flex items-center gap-1 rounded px-1.5 py-0.5 ${
                      isMainBranch
                        ? 'border border-amber-500/35 bg-amber-500/10 text-amber-700 dark:text-amber-300'
                        : 'bg-muted/50'
                    }`}
                  >
                    <GitBranch className="h-2.5 w-2.5" aria-hidden="true" />
                    {stage.condition}
                  </span>
                </div>
              </button>
            );
          })}
        </div>

        <aside
          aria-label="Selected Jenkins Stage Detail"
          className="space-y-4 rounded-xl border border-border/80 bg-surface/70 p-4 lg:col-span-6"
        >
          <div className="flex flex-wrap items-start justify-between gap-2">
            <div>
              <div className="font-mono text-[10px] uppercase tracking-wider text-cyan">
                Jenkinsfile Stage {selectedStage.stageNumber}
              </div>
              <h4 className="mt-0.5 text-base font-bold text-foreground">
                {selectedStage.stageName}
              </h4>
            </div>
            <CiGateStatusBadge status={selectedStage.status} />
          </div>

          <p className="text-xs leading-relaxed text-muted-foreground">{selectedStage.summary}</p>

          <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
            <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
              Branch &amp; Execution Condition
            </div>
            <div className="mt-1 font-mono text-foreground">{selectedStage.condition}</div>
          </div>

          <div className="space-y-1.5">
            <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
              Commands Executed
            </div>
            {selectedStage.commands.map((cmd) => (
              <div
                key={cmd}
                className="flex items-center justify-between gap-2 rounded-lg border border-border/70 bg-background/85 px-3 py-2"
              >
                <code className="truncate font-mono text-[11px] text-emerald">{cmd}</code>
                <CopyCommandButton text={cmd} />
              </div>
            ))}
          </div>

          <TestingSourceReferences refs={selectedStage.sourceRefs} />
        </aside>
      </div>

      {/* Section B: Stage 14A Quality Gate Gap Findings (F14A-01..F14A-08) */}
      <div className="space-y-3">
        <div className="flex items-center gap-2">
          <ShieldAlert className="h-4 w-4 text-amber-700 dark:text-amber-300" aria-hidden="true" />
          <h3 className="font-mono text-xs font-semibold uppercase tracking-wider text-amber-700 dark:text-amber-300">
            Audited Quality-Gate Findings (F14A-01 – F14A-08)
          </h3>
        </div>

        <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
          <div
            className="grid grid-cols-1 gap-2 sm:grid-cols-2 lg:col-span-7"
            role="list"
            aria-label="Quality Gate Findings"
          >
            {filteredFindings.map((finding) => {
              const active = selectedFinding.id === finding.id && isFindingSelected;
              return (
                <button
                  key={finding.id}
                  type="button"
                  role="listitem"
                  aria-current={active ? 'true' : undefined}
                  onClick={() => onSelectItem?.(finding.id)}
                  className={`rounded-xl border p-3 text-left transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-400/70 ${
                    active
                      ? 'border-amber-400/70 bg-amber-500/15'
                      : 'border-border/75 bg-surface/65 hover:border-amber-500/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono text-xs font-bold text-foreground">
                      {finding.id}
                    </span>
                    <span
                      className={`rounded border px-1.5 py-0.5 font-mono text-[10px] uppercase ${SEVERITY_BADGE[finding.severity]}`}
                    >
                      {finding.severity}
                    </span>
                  </div>
                  <div className="mt-1 text-xs font-medium text-foreground">{finding.title}</div>
                  <div className="mt-2">
                    <CiGateStatusBadge status={finding.status} />
                  </div>
                </button>
              );
            })}
          </div>

          <aside
            aria-label="Selected Quality Gate Finding Detail"
            className="space-y-3 rounded-xl border border-amber-500/35 bg-surface/70 p-4 lg:col-span-5"
          >
            <div className="flex items-center justify-between gap-2">
              <span className="flex items-center gap-1.5 font-mono text-xs font-bold text-amber-700 dark:text-amber-300">
                <AlertTriangle className="h-4 w-4" aria-hidden="true" />
                <span>{selectedFinding.id}</span>
              </span>
              <CiGateStatusBadge status={selectedFinding.status} />
            </div>
            <h4 className="text-sm font-semibold text-foreground">{selectedFinding.title}</h4>
            <p className="text-xs leading-relaxed text-muted-foreground">
              {selectedFinding.summary}
            </p>
            <div className="rounded-lg border border-border/70 bg-background/60 p-3 text-xs">
              <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
                Recommendation
              </div>
              <p className="mt-1 text-foreground">{selectedFinding.recommendation}</p>
            </div>
            <div className="flex flex-wrap gap-1.5 font-mono text-[10px] text-cyan">
              {selectedFinding.affectedSurfaces.map((s) => (
                <span key={s} className="rounded border border-cyan/30 bg-cyan/10 px-1.5 py-0.5">
                  {s}
                </span>
              ))}
            </div>
            <TestingSourceReferences refs={selectedFinding.sourceRefs} />
          </aside>
        </div>
      </div>
    </div>
  );
};
