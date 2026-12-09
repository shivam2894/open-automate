import React from 'react';
import { Eye } from 'lucide-react';
import { GuideAnnotation } from '../types';

interface HighlightTargetProps {
  targetId: string;
  activeTargetId: string;
  calloutNumber?: number;
  children: React.ReactNode;
  className?: string;
}

/**
 * Wraps a control inside an isolated guide preview and highlights it with a crisp
 * focus ring and numbered callout marker when active for the current step.
 */
export const HighlightTarget: React.FC<HighlightTargetProps> = ({
  targetId,
  activeTargetId,
  calloutNumber = 1,
  children,
  className = '',
}) => {
  const isActive = targetId === activeTargetId;

  return (
    <div
      data-preview-target={targetId}
      data-highlighted={isActive ? 'true' : 'false'}
      className={`relative transition-all duration-200 ${
        isActive
          ? 'ring-2 ring-primary ring-offset-2 ring-offset-slate-950 rounded-lg shadow-[0_0_24px_-4px_rgba(16,185,129,0.45)] z-10'
          : 'opacity-80'
      } ${className}`}
    >
      {isActive && (
        <span
          aria-hidden="true"
          className="absolute -top-2.5 -right-2.5 w-6 h-6 rounded-full bg-primary text-primary-foreground text-[11px] font-bold flex items-center justify-center shadow-lg border-2 border-slate-950 z-20"
        >
          {calloutNumber}
        </span>
      )}
      {children}
    </div>
  );
};

interface PreviewFrameProps {
  title: string;
  altText: string;
  callouts: GuideAnnotation[];
  interactive?: boolean;
  children: React.ReactNode;
}

/**
 * Isolated non-mutating UI preview container with accessible description and
 * non-obscuring numbered callout legend.
 */
export const PreviewFrame: React.FC<PreviewFrameProps> = ({
  title,
  altText,
  callouts,
  interactive = false,
  children,
}) => {
  return (
    <figure
      aria-label={altText}
      className="rounded-2xl border border-border/80 bg-slate-950/95 overflow-hidden shadow-xl"
    >
      <div className="flex items-center justify-between gap-2 px-4 py-2.5 border-b border-slate-800/90 bg-slate-900/80">
        <div className="flex items-center gap-2 min-w-0">
          <div className="flex items-center gap-1.5 shrink-0" aria-hidden="true">
            <span className="w-2.5 h-2.5 rounded-full bg-slate-700" />
            <span className="w-2.5 h-2.5 rounded-full bg-slate-700" />
            <span className="w-2.5 h-2.5 rounded-full bg-slate-700" />
          </div>
          <span className="text-xs font-medium text-slate-300 truncate">{title}</span>
        </div>
        <span className="inline-flex items-center gap-1 px-2 py-0.5 rounded-full text-[10px] font-mono bg-primary/10 text-primary border border-primary/25 shrink-0">
          <Eye className="w-3 h-3" />
          <span>Safe Preview</span>
        </span>
      </div>

      {/* Non-mutating isolated UI surface */}
      <div className="p-4 sm:p-5 select-none" aria-hidden={interactive ? undefined : true}>
        {children}
      </div>

      {callouts.length > 0 && (
        <figcaption className="px-4 py-3 border-t border-slate-800/80 bg-slate-900/60 space-y-1.5">
          {callouts.map((c) => (
            <div key={`${c.targetId}-${c.number}`} className="flex items-start gap-2.5 text-xs text-slate-200">
              <span className="w-5 h-5 rounded-full bg-primary text-primary-foreground text-[11px] font-bold flex items-center justify-center shrink-0 mt-0.5">
                {c.number}
              </span>
              <span className="leading-relaxed">{c.label}</span>
            </div>
          ))}
        </figcaption>
      )}
    </figure>
  );
};
