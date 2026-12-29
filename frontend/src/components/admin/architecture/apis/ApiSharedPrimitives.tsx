import React, { useState } from 'react';
import {
  AlertTriangle,
  Check,
  CheckCircle2,
  Copy,
  FileCode2,
  HelpCircle,
  MinusCircle,
} from 'lucide-react';
import type {
  ApiCrossStageLinks as ApiCrossStageLinksData,
  ApiVerificationStatus,
  HttpMethod,
} from '../../../../data/architecture-guide/apis';
import type { SourceReference } from '../../../../data/architecture-guide/types';
import { CrossStageLinksBar, type OpenStageFn } from '../decisions-extensions/CrossStageLinksBar';

export const METHOD_BADGE_CLASSES: Record<HttpMethod, string> = {
  GET: 'bg-cyan/15 text-cyan border-cyan/35',
  POST: 'bg-emerald/15 text-emerald border-emerald/35',
  PUT: 'bg-amber-500/15 text-amber-700 dark:text-amber-300 border-amber-500/35',
  PATCH: 'bg-violet-500/15 text-violet-700 dark:text-violet-300 border-violet-500/35',
  DELETE: 'bg-rose-500/15 text-rose-700 dark:text-rose-300 border-rose-500/35',
};

export const MethodBadge: React.FC<{ method: HttpMethod; className?: string }> = ({
  method,
  className = '',
}) => (
  <span
    className={`inline-flex items-center justify-center rounded border px-1.5 py-0.5 font-mono text-[10px] font-bold tracking-wider ${METHOD_BADGE_CLASSES[method]} ${className}`}
  >
    {method}
  </span>
);

export const VerificationBadge: React.FC<{ status: ApiVerificationStatus }> = ({ status }) => {
  if (status === 'verified') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-emerald/30 bg-emerald/10 px-1.5 py-0.5 font-mono text-[10px] text-emerald">
        <CheckCircle2 className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>Verified</span>
      </span>
    );
  }
  if (status === 'partially-verified') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-1.5 py-0.5 font-mono text-[10px] text-amber-700 dark:text-amber-300">
        <AlertTriangle className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>Partially Verified</span>
      </span>
    );
  }
  if (status === 'not-verified') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-rose-500/35 bg-rose-500/10 px-1.5 py-0.5 font-mono text-[10px] text-rose-700 dark:text-rose-300">
        <HelpCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
        <span>Not Verified</span>
      </span>
    );
  }
  return (
    <span className="inline-flex items-center gap-1 rounded border border-border bg-muted/40 px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground">
      <MinusCircle className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span>Not Applicable</span>
    </span>
  );
};

export const CopyCodeButton: React.FC<{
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
      setTimeout(() => setCopied(false), 1600);
    } catch {
      setCopied(false);
    }
  };

  return (
    <button
      type="button"
      onClick={handleCopy}
      aria-label={copied ? 'Copied to clipboard' : label}
      className={`inline-flex items-center gap-1 rounded border border-border bg-background/80 px-2 py-1 font-mono text-[10px] text-muted-foreground transition-colors duration-150 hover:border-cyan/40 hover:text-foreground focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary active:scale-[0.98] ${className}`}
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

export const ApiSourceRefList: React.FC<{
  refs: readonly SourceReference[];
  title?: string;
}> = ({ refs, title = 'Verified Source References' }) => {
  if (refs.length === 0) {
    return (
      <div className="rounded-lg border border-border/70 bg-background/40 px-3 py-2 text-[11px] text-muted-foreground">
        No source references recorded in current metadata.
      </div>
    );
  }

  return (
    <div className="space-y-1.5">
      <p className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">{title}</p>
      <ul className="space-y-1">
        {refs.map((ref, idx) => {
          const lineLabel = ref.lineRange ? `L${ref.lineRange.start}-${ref.lineRange.end}` : '';
          const fullText = lineLabel ? `${ref.path}:${lineLabel}` : ref.path;
          return (
            <li
              key={`${ref.path}-${idx}`}
              className="flex items-center justify-between gap-2 rounded-md border border-border/70 bg-background/60 px-2.5 py-1.5"
            >
              <div className="flex min-w-0 items-center gap-2">
                <FileCode2 className="h-3.5 w-3.5 shrink-0 text-cyan" aria-hidden="true" />
                <span className="truncate font-mono text-[11px] text-foreground">{ref.path}</span>
                {lineLabel && (
                  <span className="shrink-0 rounded bg-muted/60 px-1.5 py-0.5 font-mono text-[10px] text-muted-foreground">
                    {lineLabel}
                  </span>
                )}
                <span className="shrink-0 rounded border border-border/60 px-1 py-0.5 font-mono text-[9px] uppercase text-muted-foreground">
                  {ref.referenceType}
                </span>
              </div>
              <CopyCodeButton text={fullText} label="Copy path" />
            </li>
          );
        })}
      </ul>
    </div>
  );
};

export const ApiCrossStageLinks: React.FC<{
  links?: ApiCrossStageLinksData;
  onOpenStage?: OpenStageFn;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId?: string) => void;
  onOpenTroubleshooting?: (scenarioId: string) => void;
}> = ({ links, onOpenStage, onOpenArchitectureComponent, onOpenDecisions, onOpenTroubleshooting }) => {
  if (!links) {
    return (
      <div className="rounded-lg border border-border/60 bg-background/40 px-3 py-2 text-[11px] text-muted-foreground">
        No cross-stage architecture links mapped for this item.
      </div>
    );
  }

  const hasAny =
    (links.stage2ComponentIds?.length ?? 0) > 0 ||
    (links.stage6TableIds?.length ?? 0) > 0 ||
    (links.stage7SecurityIds?.length ?? 0) > 0 ||
    (links.stage8ConfigIds?.length ?? 0) > 0 ||
    (links.stage9ObservabilityIds?.length ?? 0) > 0 ||
    (links.stage10DeploymentIds?.length ?? 0) > 0 ||
    (links.stage11AdrIds?.length ?? 0) > 0 ||
    (links.stage12ScenarioIds?.length ?? 0) > 0;

  if (!hasAny) {
    return (
      <div className="rounded-lg border border-border/60 bg-background/40 px-3 py-2 text-[11px] text-muted-foreground">
        No cross-stage architecture links mapped for this item.
      </div>
    );
  }

  return (
    <div className="space-y-2">
      <CrossStageLinksBar
        links={{
          stage2Ids: links.stage2ComponentIds,
          stage6Ids: links.stage6TableIds,
          stage7Ids: links.stage7SecurityIds,
          configIds: links.stage8ConfigIds,
          observabilityIds: links.stage9ObservabilityIds,
          deploymentIds: links.stage10DeploymentIds,
        }}
        onOpenStage={onOpenStage}
        onOpenArchitectureComponent={onOpenArchitectureComponent}
      />
      {(links.stage11AdrIds?.length ?? 0) > 0 && (
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            Stage 11 ADRs:
          </span>
          {links.stage11AdrIds!.map((adrId) => (
            <button
              key={adrId}
              type="button"
              onClick={() => onOpenDecisions?.(adrId)}
              className="rounded border border-emerald/30 bg-emerald/10 px-2 py-0.5 font-mono text-[10px] text-emerald transition-colors hover:bg-emerald/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            >
              {adrId}
            </button>
          ))}
        </div>
      )}
      {(links.stage12ScenarioIds?.length ?? 0) > 0 && (
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground">
            Stage 12 Troubleshooting:
          </span>
          {links.stage12ScenarioIds!.map((scId) => (
            <button
              key={scId}
              type="button"
              onClick={() => onOpenTroubleshooting?.(scId)}
              className="rounded border border-cyan/30 bg-cyan/10 px-2 py-0.5 font-mono text-[10px] text-cyan transition-colors hover:bg-cyan/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            >
              {scId}
            </button>
          ))}
        </div>
      )}
    </div>
  );
};
