import React, { useState } from 'react';
import { BookMarked, ChevronDown, ChevronRight, Code2, ExternalLink, GraduationCap, Shield } from 'lucide-react';
import {
  OFFICIAL_DOCS_BY_ID,
  SECTION_OFFICIAL_DOCS,
  type OfficialDocReference,
} from '../../../../data/architecture-guide/officialDocsCatalog';

export const OfficialDocLinkChip: React.FC<{ doc: OfficialDocReference }> = ({ doc }) => {
  const styleClass =
    doc.kind === 'spring-annotation'
      ? 'border-emerald-500/35 bg-emerald-500/10 text-emerald-800 dark:text-emerald-200 hover:border-emerald-400/70 hover:bg-emerald-500/20'
      : doc.kind === 'concept'
        ? 'border-amber-500/35 bg-amber-500/10 text-amber-800 dark:text-amber-200 hover:border-amber-400/70 hover:bg-amber-500/20'
        : 'border-sky-500/35 bg-sky-500/10 text-sky-800 dark:text-sky-200 hover:border-sky-400/70 hover:bg-sky-500/20';

  const Icon =
    doc.kind === 'spring-annotation'
      ? Code2
      : doc.kind === 'concept'
        ? Shield
        : BookMarked;

  return (
    <a
      href={doc.officialUrl}
      target="_blank"
      rel="noopener noreferrer"
      title={`${doc.fullForm ? `${doc.fullForm} — ` : ''}${doc.plainSummary} (Opens ${doc.officialSource} in a new tab)`}
      className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-[11px] font-medium transition-colors ${styleClass}`}
    >
      <Icon className="h-3 w-3 shrink-0" aria-hidden="true" />
      <span className={doc.kind === 'spring-annotation' ? 'font-mono' : ''}>{doc.name}</span>
      {doc.fullForm && (
        <span className="hidden sm:inline text-[10px] opacity-80">
          ({doc.fullForm.split('(')[0].trim()})
        </span>
      )}
      <ExternalLink className="h-2.5 w-2.5 shrink-0 opacity-75" aria-hidden="true" />
    </a>
  );
};

/**
 * Explicit "Before You Read: Prerequisites & Official Learning Links" panel rendered
 * above a section's explanation so readers are never expected to already know
 * the underlying technologies, protocols, security concepts, or Spring annotations.
 */
export const PrerequisitesPanel: React.FC<{
  sectionTabId: string;
  extraDocIds?: readonly string[];
}> = ({ sectionTabId, extraDocIds }) => {
  const [expanded, setExpanded] = useState(false);

  const ids = Array.from(
    new Set([...(SECTION_OFFICIAL_DOCS[sectionTabId] ?? []), ...(extraDocIds ?? [])])
  );
  const docs = ids
    .map((id) => OFFICIAL_DOCS_BY_ID[id])
    .filter((d): d is OfficialDocReference => Boolean(d));

  if (docs.length === 0) return null;

  return (
    <div className="rounded-xl border border-sky-500/30 bg-sky-500/[0.04] p-3.5 space-y-2.5">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <GraduationCap className="h-4 w-4 text-sky-400 shrink-0" aria-hidden="true" />
          <div>
            <span className="text-xs font-semibold text-foreground">
              Before You Read: Prerequisites &amp; Official Learning Links ({docs.length})
            </span>
            <p className="text-[11px] text-muted-foreground">
              New to any technology or annotation used in this section? Click any item below to open its official guide in a new tab.
            </p>
          </div>
        </div>
        <button
          type="button"
          onClick={() => setExpanded((v) => !v)}
          aria-expanded={expanded}
          className="inline-flex items-center gap-1 rounded-lg border border-sky-500/35 bg-card/80 px-2.5 py-1 text-[11px] font-medium text-sky-800 dark:text-sky-200 hover:border-sky-400/70 cursor-pointer"
        >
          {expanded ? <ChevronDown className="h-3 w-3" /> : <ChevronRight className="h-3 w-3" />}
          <span>{expanded ? 'Compact Chips' : 'Read Prerequisite Summaries'}</span>
        </button>
      </div>

      {expanded ? (
        <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2.5 pt-1">
          {docs.map((doc) => (
            <div
              key={doc.id}
              className="rounded-lg border border-border/70 bg-card/80 p-2.5 flex flex-col justify-between gap-2"
            >
              <div className="space-y-1">
                <div className="flex items-center justify-between gap-1.5">
                  <span
                    className={`text-xs font-semibold text-foreground ${
                      doc.kind === 'spring-annotation' ? 'font-mono text-emerald-700 dark:text-emerald-300' : ''
                    }`}
                  >
                    {doc.name}
                  </span>
                  <span className="rounded border border-border px-1.5 py-0.5 text-[9px] font-mono uppercase text-muted-foreground">
                    {doc.kind === 'spring-annotation'
                      ? 'Spring / SQL'
                      : doc.kind === 'concept'
                        ? 'Concept'
                        : 'Tech'}
                  </span>
                </div>
                {doc.fullForm && (
                  <div className="text-[10px] font-medium text-cyan-700 dark:text-cyan-300">
                    Full form: {doc.fullForm}
                  </div>
                )}
                <p className="text-[11px] leading-relaxed text-muted-foreground">
                  {doc.plainSummary}
                </p>
              </div>
              <a
                href={doc.officialUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="inline-flex items-center gap-1 text-[11px] font-medium text-sky-700 dark:text-sky-300 hover:underline w-fit"
              >
                <span>Learn more: {doc.officialSource}</span>
                <ExternalLink className="h-3 w-3" aria-hidden="true" />
              </a>
            </div>
          ))}
        </div>
      ) : (
        <div className="flex flex-wrap gap-1.5">
          {docs.map((doc) => (
            <OfficialDocLinkChip key={doc.id} doc={doc} />
          ))}
        </div>
      )}
    </div>
  );
};

export const SectionOfficialDocsBar = PrerequisitesPanel;
