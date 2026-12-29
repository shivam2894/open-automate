import React from 'react';
import { AlertTriangle, ArrowUpRight, CheckCircle2, HelpCircle, History, Slash } from 'lucide-react';
import {
  FRONTEND_CROSS_STAGE_LINKS,
  LEARNING_LEVELS,
  STAGE16_FINDINGS,
  type Stage16EvidenceStatus,
} from '../../../../data/architecture-guide';
import type { LearningLevel } from '../../../../data/architecture-guide/types';
import { SourceRefList } from '../SourceRefList';

export type FrontendOpenStageFn = (tab: string, sub?: string, itemId?: string) => void;

export const EvidenceBadge: React.FC<{ status: Stage16EvidenceStatus }> = ({ status }) => {
  const styles: Record<Stage16EvidenceStatus, { cls: string; Icon: React.ComponentType<{ className?: string }> }> = {
    VERIFIED: {
      cls: 'border-emerald-500/40 bg-emerald-500/10 text-emerald-700 dark:text-emerald-300',
      Icon: CheckCircle2,
    },
    'PARTIALLY VERIFIED': {
      cls: 'border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200',
      Icon: AlertTriangle,
    },
    'HISTORICAL CONTEXT': {
      cls: 'border-sky-500/40 bg-sky-500/10 text-sky-800 dark:text-sky-200',
      Icon: History,
    },
    'NOT VERIFIED': {
      cls: 'border-zinc-500/40 bg-zinc-500/10 text-zinc-300',
      Icon: HelpCircle,
    },
    'NOT FOUND IN CURRENT REPOSITORY': {
      cls: 'border-rose-500/40 bg-rose-500/10 text-rose-800 dark:text-rose-200',
      Icon: Slash,
    },
  };
  const { cls, Icon } = styles[status];
  return (
    <span className={`inline-flex items-center gap-1 rounded-full border px-2 py-0.5 font-mono text-[10px] font-semibold ${cls}`}>
      <Icon className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span>{status}</span>
    </span>
  );
};

export const LearningLevelFilterBar: React.FC<{
  activeLevel: LearningLevel | 'all';
  onChange: (level: LearningLevel | 'all') => void;
}> = ({ activeLevel, onChange }) => (
  <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Learning level focus">
    <span className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground mr-1">
      Depth:
    </span>
    <button
      type="button"
      onClick={() => onChange('all')}
      aria-pressed={activeLevel === 'all'}
      className={`rounded-lg border px-2.5 py-1 text-xs font-medium transition-colors active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
        activeLevel === 'all'
          ? 'border-primary/60 bg-primary/15 text-primary'
          : 'border-border/70 bg-card text-muted-foreground hover:text-foreground'
      }`}
    >
      All Levels
    </button>
    {LEARNING_LEVELS.map((lvl) => (
      <button
        key={lvl.id}
        type="button"
        onClick={() => onChange(lvl.id)}
        aria-pressed={activeLevel === lvl.id}
        title={lvl.description}
        className={`rounded-lg border px-2.5 py-1 text-xs font-medium transition-colors active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
          activeLevel === lvl.id
            ? 'border-primary/60 bg-primary/15 text-primary'
            : 'border-border/70 bg-card text-muted-foreground hover:text-foreground'
        }`}
      >
        {lvl.title}
      </button>
    ))}
  </div>
);

export const CrossStageLinkPills: React.FC<{
  entityIds?: readonly string[];
  onOpenStage?: FrontendOpenStageFn;
  title?: string;
}> = ({ entityIds, onOpenStage, title = 'Cross-Stage Architecture Links' }) => {
  const links = entityIds
    ? FRONTEND_CROSS_STAGE_LINKS.filter((l) => entityIds.includes(l.sourceEntityId))
    : FRONTEND_CROSS_STAGE_LINKS;

  if (links.length === 0) return null;

  return (
    <div className="rounded-xl border border-border/70 bg-card p-3.5 space-y-2">
      <p className="text-[11px] font-semibold uppercase tracking-wider text-muted-foreground">
        {title}
      </p>
      <div className="flex flex-wrap gap-2">
        {links.map((link) => {
          const navigable = link.targetExists && link.navigableInGuide && Boolean(onOpenStage);
          return navigable ? (
            <button
              key={link.id}
              type="button"
              onClick={() =>
                onOpenStage?.(
                  link.targetTab,
                  link.targetSubSection,
                  link.targetScope === 'item' ? link.targetCatalogId : undefined
                )
              }
              title={link.relationship}
              className="inline-flex items-center gap-1.5 rounded-lg border border-cyan-500/35 bg-cyan-500/10 px-2.5 py-1 text-[11px] font-mono text-cyan-800 dark:text-cyan-200 hover:bg-cyan-500/20 active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-400 cursor-pointer"
            >
              <span>
                {link.targetTab}
                {link.targetSubSection ? ` / ${link.targetSubSection}` : ''}: {link.targetCatalogId}
              </span>
              <ArrowUpRight className="h-3 w-3 shrink-0" aria-hidden="true" />
            </button>
          ) : (
            <span
              key={link.id}
              title={link.relationship}
              className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-muted/40 px-2.5 py-1 text-[11px] font-mono text-muted-foreground"
            >
              <span>
                Unavailable target: {link.targetTab} / {link.targetCatalogId}
              </span>
            </span>
          );
        })}
      </div>
    </div>
  );
};

export const FindingsCalloutList: React.FC<{
  findingIds?: readonly string[];
  title?: string;
}> = ({ findingIds, title = 'Documented Stage 16A Findings (Open Gaps — Not Fixed Here)' }) => {
  const items = findingIds
    ? STAGE16_FINDINGS.filter((f) => findingIds.includes(f.id))
    : STAGE16_FINDINGS;

  if (items.length === 0) return null;

  return (
    <div className="rounded-xl border border-amber-500/30 bg-card p-4 space-y-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <h4 className="text-xs font-semibold uppercase tracking-wider text-amber-700 dark:text-amber-300 flex items-center gap-1.5">
          <AlertTriangle className="h-3.5 w-3.5" aria-hidden="true" />
          <span>{title}</span>
        </h4>
        <span className="font-mono text-[10px] text-muted-foreground">
          {items.length} finding(s)
        </span>
      </div>
      <div className="grid grid-cols-1 md:grid-cols-2 gap-3">
        {items.map((f) => (
          <div
            key={f.id}
            className="rounded-lg border border-border/80 bg-[var(--surface-card-muted)] p-3 space-y-2"
          >
            <div className="flex flex-wrap items-center justify-between gap-1.5">
              <span className="font-mono text-xs font-semibold text-foreground">{f.id}</span>
              <div className="flex flex-wrap items-center gap-1.5">
                <span
                  className={`rounded-full border px-2 py-0.5 font-mono text-[10px] uppercase ${
                    f.severity === 'medium'
                      ? 'border-amber-500/40 bg-amber-500/10 text-amber-800 dark:text-amber-200'
                      : 'border-sky-500/40 bg-sky-500/10 text-sky-800 dark:text-sky-200'
                  }`}
                >
                  {f.severity}
                </span>
                <EvidenceBadge status={f.evidenceStatus} />
              </div>
            </div>
            <p className="text-xs font-semibold text-foreground">{f.title}</p>
            <p className="text-xs text-muted-foreground leading-relaxed">{f.summary}</p>
            <p className="text-[11px] text-muted-foreground">
              <strong className="text-foreground">Impact:</strong> {f.impact}
            </p>
            <p className="text-[11px] text-emerald-700 dark:text-emerald-300/90">
              <strong className="text-emerald-800 dark:text-emerald-200">Direction:</strong> {f.recommendedDirection}
            </p>
            <SourceRefList refs={f.sourceRefs} />
          </div>
        ))}
      </div>
    </div>
  );
};
