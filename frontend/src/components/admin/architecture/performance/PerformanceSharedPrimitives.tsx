import React, { useState } from 'react';
import {
  Activity,
  AlertTriangle,
  Check,
  CheckCircle2,
  Copy,
  Cpu,
  FileCode2,
  HelpCircle,
  Radio,
  ShieldCheck,
  Sliders,
  Stethoscope,
} from 'lucide-react';
import type {
  LoadTestExecutionStatus,
  PerformanceCrossStageLinks as PerformanceCrossStageLinksData,
  PerformanceFindingSeverity,
  PerformanceVerificationStatus,
} from '../../../../data/architecture-guide/performance';
import type { SourceReference } from '../../../../data/architecture-guide/types';
import { CrossStageLinksBar, type OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';

export const ExecutionStatusBadge: React.FC<{ status: LoadTestExecutionStatus }> = ({ status }) => {
  if (status === 'executed-with-results') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-emerald/35 bg-emerald/10 px-1.5 py-0.5 font-mono text-[10px] text-emerald">
        <CheckCircle2 className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>executed-with-results</span>
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-1.5 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300">
      <AlertTriangle className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span>script-exists-not-executed</span>
    </span>
  );
};

export const PerformanceVerificationBadge: React.FC<{
  status: PerformanceVerificationStatus;
}> = ({ status }) => {
  if (status === 'verified') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-emerald/35 bg-emerald/10 px-1.5 py-0.5 font-mono text-[10px] text-emerald">
        <CheckCircle2 className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>verified</span>
      </span>
    );
  }
  if (status === 'partially-verified') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-1.5 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300">
        <AlertTriangle className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>partially-verified</span>
      </span>
    );
  }
  if (status === 'requires-live-runtime-verification') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-cyan/35 bg-cyan/10 px-1.5 py-0.5 font-mono text-[10px] text-cyan">
        <HelpCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>requires-live-runtime-verification</span>
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 rounded border border-rose-500/35 bg-rose-500/10 px-1.5 py-0.5 font-mono text-[10px] text-rose-700 dark:text-rose-300">
      <HelpCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span>not-found-in-current-repository</span>
    </span>
  );
};

export const FINDING_SEVERITY_CLASSES: Record<PerformanceFindingSeverity, string> = {
  high: 'border-rose-500/40 bg-rose-500/15 text-rose-700 dark:text-rose-300',
  medium: 'border-amber-500/40 bg-amber-500/15 text-amber-700 dark:text-amber-300',
  low: 'border-cyan/40 bg-cyan/15 text-cyan',
  informational: 'border-border bg-muted/50 text-muted-foreground',
};

export const CopyCommandButton: React.FC<{
  text: string;
  label?: string;
}> = ({ text, label = 'Copy' }) => {
  const [copied, setCopied] = useState(false);

  const handleCopy = async () => {
    try {
      if (navigator.clipboard?.writeText) {
        await navigator.clipboard.writeText(text);
      }
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1800);
    } catch {
      setCopied(false);
    }
  };

  return (
    <button
      type="button"
      onClick={handleCopy}
      aria-label={copied ? 'Copied command' : `${label}: ${text}`}
      className="inline-flex items-center gap-1 rounded border border-border/80 bg-surface-elevated px-2 py-1 font-mono text-[10px] text-muted-foreground transition-colors hover:border-emerald/40 hover:text-foreground active:scale-[0.98] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
    >
      {copied ? (
        <>
          <Check className="h-3 w-3 text-emerald" aria-hidden="true" />
          <span className="text-emerald">Copied</span>
        </>
      ) : (
        <>
          <Copy className="h-3 w-3" aria-hidden="true" />
          <span>{label}</span>
        </>
      )}
    </button>
  );
};

export const PerformanceSourceReferences: React.FC<{
  refs: readonly SourceReference[];
  title?: string;
}> = ({ refs, title = 'Source References' }) => {
  if (refs.length === 0) return null;
  return (
    <div className="space-y-1.5">
      <div className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
        {title} ({refs.length})
      </div>
      <div className="space-y-1">
        {refs.map((ref, idx) => (
          <div
            key={`${ref.path}-${ref.lineRange?.start ?? 0}-${idx}`}
            className="flex flex-wrap items-center justify-between gap-2 rounded border border-border/70 bg-background/60 px-2.5 py-1.5 text-[11px]"
          >
            <div className="flex min-w-0 items-center gap-1.5">
              <FileCode2 className="h-3.5 w-3.5 shrink-0 text-cyan" aria-hidden="true" />
              <span className="truncate font-mono text-foreground">{ref.path}</span>
              {ref.symbol && (
                <span className="truncate font-mono text-[10px] text-muted-foreground">
                  · {ref.symbol}
                </span>
              )}
            </div>
            <div className="flex shrink-0 items-center gap-2 font-mono text-[10px] text-muted-foreground">
              {ref.lineRange && (
                <span>
                  L{ref.lineRange.start}–{ref.lineRange.end}
                </span>
              )}
              <span className="rounded bg-muted/60 px-1.5 py-0.5 text-[9px] uppercase">
                {ref.referenceType}
              </span>
            </div>
          </div>
        ))}
      </div>
    </div>
  );
};

export const PerformanceCrossStageLinks: React.FC<{
  links: PerformanceCrossStageLinksData;
  onOpenStage?: OpenStageFn;
  onOpenTroubleshooting?: (scenarioId: string) => void;
  onOpenApis?: (sub: string, itemId?: string) => void;
  onOpenTesting?: (sub: string, itemId?: string) => void;
}> = ({ links, onOpenStage, onOpenTroubleshooting, onOpenApis, onOpenTesting }) => {
  const hasBar =
    (links.stage6Ids?.length ?? 0) > 0 ||
    (links.stage8Ids?.length ?? 0) > 0 ||
    (links.stage9Ids?.length ?? 0) > 0 ||
    (links.stage10Ids?.length ?? 0) > 0;
  const hasExtra =
    (links.stage5Ids?.length ?? 0) > 0 ||
    (links.stage12Ids?.length ?? 0) > 0 ||
    (links.stage13Ids?.length ?? 0) > 0 ||
    (links.stage14Ids?.length ?? 0) > 0;

  if (!hasBar && !hasExtra) {
    return (
      <div className="text-[11px] text-muted-foreground">
        No cross-stage links recorded for this entry.
      </div>
    );
  }

  return (
    <div className="space-y-2">
      {hasBar && (
        <CrossStageLinksBar
          links={{
            stage6Ids: links.stage6Ids,
            configIds: links.stage8Ids,
            observabilityIds: links.stage9Ids,
            deploymentIds: links.stage10Ids,
          }}
          onOpenStage={onOpenStage}
        />
      )}
      {hasExtra && (
        <div className="flex flex-wrap gap-1.5 text-xs">
          {(links.stage5Ids ?? []).map((id) => (
            <button
              key={`s5-${id}`}
              type="button"
              onClick={() => onOpenStage?.('engine', 'architecture', id)}
              className="inline-flex items-center gap-1 rounded border border-emerald/35 bg-emerald/10 px-2 py-0.5 font-mono text-[11px] text-emerald transition-colors hover:bg-emerald/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70"
            >
              <Cpu className="h-3 w-3" aria-hidden="true" />
              <span>Engine: {id}</span>
            </button>
          ))}
          {(links.stage12Ids ?? []).map((id) => (
            <button
              key={`s12-${id}`}
              type="button"
              onClick={() => onOpenTroubleshooting?.(id)}
              className="inline-flex items-center gap-1 rounded border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-[11px] text-cyan transition-colors hover:bg-cyan/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan/70"
            >
              <Stethoscope className="h-3 w-3" aria-hidden="true" />
              <span>Troubleshoot: {id}</span>
            </button>
          ))}
          {(links.stage13Ids ?? []).map((id) => (
            <button
              key={`s13-${id}`}
              type="button"
              onClick={() => onOpenApis?.('websocket', id)}
              className="inline-flex items-center gap-1 rounded border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-[11px] text-cyan transition-colors hover:bg-cyan/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan/70"
            >
              <Radio className="h-3 w-3" aria-hidden="true" />
              <span>API/Realtime: {id}</span>
            </button>
          ))}
          {(links.stage14Ids ?? []).map((id) => (
            <button
              key={`s14-${id}`}
              type="button"
              onClick={() => onOpenTesting?.('ci-gates', id)}
              className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-2 py-0.5 font-mono text-[11px] text-amber-700 dark:text-amber-300 transition-colors hover:bg-amber-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-amber-400/70"
            >
              <ShieldCheck className="h-3 w-3" aria-hidden="true" />
              <span>Testing Gate: {id}</span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
};

export const Stage15UnknownCapacityBanner: React.FC = () => (
  <div className="rounded-xl border border-amber-500/35 bg-amber-500/5 p-3.5 text-xs">
    <div className="flex items-center gap-2 font-mono text-[11px] font-semibold uppercase tracking-wider text-amber-700 dark:text-amber-300">
      <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
      <span>Benchmark &amp; Capacity Notice — Unmeasured Limits</span>
    </div>
    <p className="mt-1 leading-relaxed text-muted-foreground">
      All <strong>5</strong> scripts in <code className="font-mono text-foreground">load-tests/</code>{' '}
      have status <code className="font-mono text-amber-700 dark:text-amber-300">script-exists-not-executed</code> with{' '}
      <strong>0 retained benchmark results</strong>. Configured limits (e.g., 3 worker containers × 2
      slots = 6 default slots) are configuration facts, <strong>not</strong> proven maximum capacity.
    </p>
  </div>
);

export const MetricLifecyclePill: React.FC<{
  label: string;
  active: boolean;
}> = ({ label, active }) => (
  <span
    className={`inline-flex items-center gap-1 rounded border px-1.5 py-0.5 font-mono text-[10px] ${
      active
        ? 'border-emerald/35 bg-emerald/10 text-emerald'
        : 'border-border/60 bg-muted/30 text-muted-foreground'
    }`}
  >
    {active ? (
      <Activity className="h-2.5 w-2.5" aria-hidden="true" />
    ) : (
      <Sliders className="h-2.5 w-2.5" aria-hidden="true" />
    )}
    <span>
      {label}: {active ? 'yes' : 'no'}
    </span>
  </span>
);
