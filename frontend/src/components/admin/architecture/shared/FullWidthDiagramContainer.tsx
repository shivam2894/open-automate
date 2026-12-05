import React, { useState } from 'react';
import { Eye, Maximize2, Minimize2, RotateCcw, ScanSearch } from 'lucide-react';

interface FullWidthDiagramContainerProps {
  title: string;
  subtitle?: string;
  toolbarExtra?: React.ReactNode;
  onFitView?: () => void;
  onResetView?: () => void;
  textualAlternative?: React.ReactNode;
  textualButtonLabel?: string;
  detailsPanel?: React.ReactNode;
  minHeightClass?: string;
  children: React.ReactNode;
}

/**
 * Standard full-width container for all interactive architecture diagrams.
 * Guarantees 100% horizontal width for the graph canvas and places selected-node
 * or inspector details below the canvas rather than squeezing it with a side panel.
 */
export const FullWidthDiagramContainer: React.FC<FullWidthDiagramContainerProps> = ({
  title,
  subtitle,
  toolbarExtra,
  onFitView,
  onResetView,
  textualAlternative,
  textualButtonLabel = 'Textual Equivalent',
  detailsPanel,
  minHeightClass = 'min-h-[460px]',
  children,
}) => {
  const [expanded, setExpanded] = useState(false);
  const [showTextual, setShowTextual] = useState(false);

  return (
    <div
      className={
        expanded
          ? 'fixed inset-4 z-50 flex flex-col gap-3 rounded-2xl border border-border bg-background p-4 shadow-2xl overflow-auto'
          : 'w-full space-y-4'
      }
      data-diagram-layout="full-width"
    >
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-border/80 bg-[var(--surface-card-muted)] px-4 py-3">
        <div className="space-y-0.5 min-w-0">
          <h3 className="text-sm font-semibold text-foreground">{title}</h3>
          {subtitle ? <p className="text-xs text-muted-foreground">{subtitle}</p> : null}
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {toolbarExtra}
          {onFitView && (
            <button
              type="button"
              onClick={onFitView}
              className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-card px-2.5 py-1.5 text-xs font-medium text-foreground hover:border-primary/50 hover:text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              <ScanSearch className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Fit</span>
            </button>
          )}
          {onResetView && (
            <button
              type="button"
              onClick={onResetView}
              className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-card px-2.5 py-1.5 text-xs font-medium text-foreground hover:border-primary/50 hover:text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
            >
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
              <span>Reset</span>
            </button>
          )}
          {textualAlternative && (
            <button
              type="button"
              aria-pressed={showTextual}
              onClick={() => setShowTextual((prev) => !prev)}
              className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1.5 text-xs font-medium focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                showTextual
                  ? 'border-primary/60 bg-primary/15 text-primary'
                  : 'border-border bg-card text-foreground hover:border-primary/50'
              }`}
            >
              <Eye className="h-3.5 w-3.5" aria-hidden="true" />
              <span>{showTextual ? 'Show Interactive Diagram' : textualButtonLabel}</span>
            </button>
          )}
          <button
            type="button"
            aria-pressed={expanded}
            onClick={() => setExpanded((prev) => !prev)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-border bg-card px-2.5 py-1.5 text-xs font-medium text-foreground hover:border-primary/50 hover:text-primary focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
          >
            {expanded ? (
              <Minimize2 className="h-3.5 w-3.5" aria-hidden="true" />
            ) : (
              <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
            )}
            <span>{expanded ? 'Exit Fullscreen' : 'Expand'}</span>
          </button>
        </div>
      </div>

      {showTextual && textualAlternative ? (
        <div className="w-full rounded-2xl border border-border/80 bg-card/70 p-4">
          {textualAlternative}
        </div>
      ) : (
        <div
          className={`w-full ${expanded ? 'flex-1 min-h-[540px]' : minHeightClass} rounded-2xl border border-border/80 bg-card/40 overflow-hidden`}
        >
          {children}
        </div>
      )}

      {detailsPanel ? <div className="w-full">{detailsPanel}</div> : null}
    </div>
  );
};
