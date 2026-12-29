import React, { useEffect, useId, useMemo, useRef, useState } from 'react';
import { BookOpen, ExternalLink, HelpCircle } from 'lucide-react';
import { GLOSSARY_TERMS } from '../../../../data/architecture-guide/decisions-extensions/glossaryCatalog';

interface GlossaryTermProps {
  termId: string;
  label?: string;
  onOpenInGlossary?: (termId: string) => void;
}

/**
 * Inline terminology trigger that renders a plain-language definition and
 * OpenAutomate-specific context on hover, focus, or click.
 */
export const GlossaryTerm: React.FC<GlossaryTermProps> = ({
  termId,
  label,
  onOpenInGlossary,
}) => {
  const [open, setOpen] = useState(false);
  const popoverId = useId();
  const containerRef = useRef<HTMLSpanElement>(null);

  const entry = useMemo(
    () => GLOSSARY_TERMS.find((item) => item.id === termId) ?? null,
    [termId]
  );

  useEffect(() => {
    if (!open) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpen(false);
      }
    };
    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    document.addEventListener('mousedown', handleClickOutside);
    return () => {
      window.removeEventListener('keydown', handleKeyDown);
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [open]);

  if (!entry) {
    return <span className="font-medium text-foreground">{label ?? termId}</span>;
  }

  const displayLabel = label ?? entry.term;

  const handleOpenGlossary = () => {
    setOpen(false);
    if (onOpenInGlossary) {
      onOpenInGlossary(entry.id);
      return;
    }
    window.dispatchEvent(
      new CustomEvent('openautomate:open-glossary-term', {
        detail: { termId: entry.id },
      })
    );
  };

  return (
    <span
      ref={containerRef}
      className="relative inline-flex items-baseline align-baseline"
      onMouseEnter={() => setOpen(true)}
      onMouseLeave={() => setOpen(false)}
    >
      <button
        type="button"
        aria-expanded={open}
        aria-describedby={open ? popoverId : undefined}
        onClick={() => setOpen((prev) => !prev)}
        onFocus={() => setOpen(true)}
        className="inline-flex items-center gap-1 rounded-md border border-cyan-500/35 bg-cyan-500/10 px-1.5 py-0.5 text-xs font-medium text-cyan-800 dark:text-cyan-200 transition-colors duration-150 hover:border-cyan-400/60 hover:bg-cyan-500/20 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-cyan-400 cursor-pointer"
      >
        <span>{displayLabel}</span>
        <HelpCircle className="h-3 w-3 shrink-0 text-cyan-700 dark:text-cyan-300/80" aria-hidden="true" />
      </button>

      {open && (
        <span
          id={popoverId}
          role="dialog"
          aria-label={`Glossary definition for ${entry.term}`}
          className="absolute left-0 top-full z-50 mt-2 w-80 max-w-[90vw] origin-top-left rounded-xl border border-border bg-popover p-3.5 text-left shadow-xl ring-1 ring-white/10"
        >
          <span className="flex items-start justify-between gap-2">
            <span className="text-xs font-semibold text-foreground">
              {entry.term}
              {entry.acronym ? (
                <span className="ml-1.5 rounded bg-primary/15 px-1.5 py-0.5 font-mono text-[10px] text-primary">
                  {entry.acronym}
                </span>
              ) : null}
            </span>
          </span>
          {entry.fullForm && (
            <span className="mt-1 block text-[11px] font-medium text-cyan-700 dark:text-cyan-300">
              Full form: {entry.fullForm}
            </span>
          )}
          <span className="mt-1.5 block text-xs leading-relaxed text-foreground/90">
            {entry.definition}
          </span>
          <span className="mt-2 block rounded-lg border border-border/70 bg-muted/40 p-2 text-[11px] leading-relaxed text-muted-foreground">
            <strong className="font-semibold text-foreground/90">In OpenAutomate: </strong>
            {entry.openAutomateMeaning}
          </span>
          <span className="mt-2.5 flex flex-wrap items-center justify-between gap-2 border-t border-border/60 pt-2">
            {entry.officialDocUrl ? (
              <a
                href={entry.officialDocUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 text-[11px] font-medium text-sky-700 dark:text-sky-300 hover:underline"
              >
                <span>{entry.officialDocLabel ?? 'Official Docs'}</span>
                <ExternalLink className="h-3 w-3" aria-hidden="true" />
              </a>
            ) : (
              <span className="inline-flex items-center gap-1 text-[10px] text-muted-foreground">
                <BookOpen className="h-3 w-3" aria-hidden="true" />
                Glossary term
              </span>
            )}
            <button
              type="button"
              onClick={handleOpenGlossary}
              className="inline-flex items-center gap-1 text-[11px] font-medium text-primary hover:underline cursor-pointer"
            >
              <span>Open in Glossary</span>
              <ExternalLink className="h-3 w-3" aria-hidden="true" />
            </button>
          </span>
        </span>
      )}
    </span>
  );
};
