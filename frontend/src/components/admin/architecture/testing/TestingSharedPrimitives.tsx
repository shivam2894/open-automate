import React, { useState } from 'react';
import {
  AlertTriangle,
  BookOpen,
  Check,
  CheckCircle2,
  Copy,
  FileCode2,
  HelpCircle,
  Stethoscope,
  Wrench,
  XCircle,
} from 'lucide-react';
import type {
  CiGateWiringStatus,
  TestingCrossStageLinks as TestingCrossStageLinksData,
  TraceabilityVerificationStatus,
} from '../../../../data/architecture-guide/testing';
import type { SourceReference } from '../../../../data/architecture-guide/types';
import { CrossStageLinksBar, type OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';

export const CiGateStatusBadge: React.FC<{ status: CiGateWiringStatus }> = ({ status }) => {
  if (status === 'configured-in-jenkinsfile') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-emerald/35 bg-emerald/10 px-1.5 py-0.5 font-mono text-[10px] text-emerald">
        <CheckCircle2 className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>Configured in Jenkinsfile</span>
      </span>
    );
  }
  if (status === 'manual-or-optional') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-cyan/35 bg-cyan/10 px-1.5 py-0.5 font-mono text-[10px] text-cyan">
        <Wrench className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>Manual / Optional</span>
      </span>
    );
  }
  if (status === 'unwired-from-ci') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-1.5 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300">
        <AlertTriangle className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>Unwired from CI</span>
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 rounded border border-rose-500/35 bg-rose-500/10 px-1.5 py-0.5 font-mono text-[10px] text-rose-700 dark:text-rose-300">
      <XCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span>Broken / Unconfigured</span>
    </span>
  );
};

export const TraceabilityStatusBadge: React.FC<{ status: TraceabilityVerificationStatus }> = ({
  status,
}) => {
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
  return (
    <span className="inline-flex items-center gap-1 rounded border border-rose-500/35 bg-rose-500/10 px-1.5 py-0.5 font-mono text-[10px] text-rose-700 dark:text-rose-300">
      <HelpCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span>not-found-in-current-repository</span>
    </span>
  );
};

export const CopyCommandButton: React.FC<{
  text: string;
  label?: string;
  className?: string;
}> = ({ text, label = 'Copy', className = '' }) => {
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
      className={`inline-flex items-center gap-1 rounded border border-border/80 bg-surface-elevated px-2 py-1 font-mono text-[10px] text-muted-foreground transition-colors hover:border-emerald/40 hover:text-foreground active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/70 ${className}`}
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

export const TestingSourceReferences: React.FC<{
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

export const TestingCrossStageLinks: React.FC<{
  links: TestingCrossStageLinksData;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}> = ({
  links,
  onOpenStage,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenTroubleshooting,
}) => {
  const hasBarLinks =
    (links.components?.length ?? 0) > 0 ||
    (links.security?.length ?? 0) > 0 ||
    (links.observability?.length ?? 0) > 0 ||
    (links.deployment?.length ?? 0) > 0;
  const hasExtra =
    (links.troubleshooting?.length ?? 0) > 0 || (links.decisions?.length ?? 0) > 0;

  if (!hasBarLinks && !hasExtra) {
    return (
      <div className="text-[11px] text-muted-foreground">
        No cross-stage links recorded for this item.
      </div>
    );
  }

  return (
    <div className="space-y-2">
      {hasBarLinks && (
        <CrossStageLinksBar
          links={{
            stage2Ids: links.components,
            stage7Ids: links.security,
            observabilityIds: links.observability,
            deploymentIds: links.deployment,
          }}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenStage={onOpenStage}
        />
      )}
      {hasExtra && (
        <div className="flex flex-wrap gap-1.5 text-xs">
          {(links.troubleshooting ?? []).map((scenarioId) => (
            <button
              key={`diag-${scenarioId}`}
              type="button"
              onClick={() => onOpenTroubleshooting?.(scenarioId)}
              className="inline-flex items-center gap-1 rounded border border-cyan/35 bg-cyan/10 px-2 py-0.5 font-mono text-[11px] text-cyan transition-colors hover:bg-cyan/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan/60"
            >
              <Stethoscope className="h-3 w-3" aria-hidden="true" />
              <span>Troubleshoot: {scenarioId}</span>
            </button>
          ))}
          {(links.decisions ?? []).map((adrId) => (
            <button
              key={`adr-${adrId}`}
              type="button"
              onClick={() => onOpenDecisions?.(adrId)}
              className="inline-flex items-center gap-1 rounded border border-emerald/35 bg-emerald/10 px-2 py-0.5 font-mono text-[11px] text-emerald transition-colors hover:bg-emerald/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald/60"
            >
              <BookOpen className="h-3 w-3" aria-hidden="true" />
              <span>Decision: {adrId}</span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
};
