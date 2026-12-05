import React from 'react';
import { BookMarked, Code2, ExternalLink, Shield } from 'lucide-react';
import {
  OFFICIAL_DOCS_BY_ID,
  SECTION_OFFICIAL_DOCS,
  type OfficialDocReference,
} from '../../../../data/architecture-guide/officialDocsCatalog';

export const OfficialDocLinkChip: React.FC<{ doc: OfficialDocReference }> = ({ doc }) => {
  const styleClass =
    doc.kind === 'spring-annotation'
      ? 'border-emerald-500/35 bg-emerald-500/10 text-emerald-200 hover:border-emerald-400/70 hover:bg-emerald-500/20'
      : doc.kind === 'concept'
        ? 'border-amber-500/35 bg-amber-500/10 text-amber-200 hover:border-amber-400/70 hover:bg-amber-500/20'
        : 'border-sky-500/35 bg-sky-500/10 text-sky-200 hover:border-sky-400/70 hover:bg-sky-500/20';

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

export const SectionOfficialDocsBar: React.FC<{
  sectionTabId: string;
  extraDocIds?: readonly string[];
}> = ({ sectionTabId, extraDocIds }) => {
  const ids = Array.from(
    new Set([...(SECTION_OFFICIAL_DOCS[sectionTabId] ?? []), ...(extraDocIds ?? [])])
  );
  const docs = ids
    .map((id) => OFFICIAL_DOCS_BY_ID[id])
    .filter((d): d is OfficialDocReference => Boolean(d));

  if (docs.length === 0) return null;

  return (
    <div className="space-y-1.5 pt-1 border-t border-border/50">
      <div className="text-[11px] font-medium text-muted-foreground">
        Official documentation &amp; annotations used here (opens official guide in new tab):
      </div>
      <div className="flex flex-wrap gap-1.5">
        {docs.map((doc) => (
          <OfficialDocLinkChip key={doc.id} doc={doc} />
        ))}
      </div>
    </div>
  );
};
