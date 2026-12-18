import React, { useMemo, useState } from 'react';
import { BookOpen, ExternalLink, Search } from 'lucide-react';
import {
  ADR_CATALOG,
  GLOSSARY_TERMS,
  type GlossaryTerm,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';
import { CrossStageLinksBar, type OpenStageFn } from './CrossStageLinksBar';

interface GlossaryExplorerProps {
  selectedItemId: string | null;
  onSelectTerm: (termId: string) => void;
  onOpenAdr: (adrId: string) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
}

const CATEGORIES: ReadonlyArray<{ id: 'all' | GlossaryTerm['category']; label: string }> = [
  { id: 'all', label: 'All Categories' },
  { id: 'execution', label: 'Execution' },
  { id: 'ast-authoring', label: 'AST & Authoring' },
  { id: 'worker-grid', label: 'Worker & Grid' },
  { id: 'database-storage', label: 'Database & Storage' },
  { id: 'security-auth', label: 'Security & Auth' },
  { id: 'observability-deployment', label: 'Observability & Deploy' },
  { id: 'frontend', label: 'Frontend & UI' },
];

export const GlossaryExplorer: React.FC<GlossaryExplorerProps> = ({
  selectedItemId,
  onSelectTerm,
  onOpenAdr,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const [query, setQuery] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'all' | GlossaryTerm['category']>('all');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return GLOSSARY_TERMS.filter((t) => {
      if (categoryFilter !== 'all' && t.category !== categoryFilter) return false;
      if (!q) return true;
      return (
        t.term.toLowerCase().includes(q) ||
        (t.acronym ?? '').toLowerCase().includes(q) ||
        t.definition.toLowerCase().includes(q) ||
        t.openAutomateMeaning.toLowerCase().includes(q)
      );
    });
  }, [query, categoryFilter]);

  const activeTerm =
    GLOSSARY_TERMS.find((t) => t.id === selectedItemId) ?? filtered[0] ?? GLOSSARY_TERMS[0];

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
          <div>
            <h3 className="text-sm font-semibold text-foreground">
              OpenAutomate Domain Glossary ({GLOSSARY_TERMS.length} Terms)
            </h3>
            <p className="text-xs text-muted-foreground">
              Distinguishes general technical concepts from OpenAutomate-specific implementation semantics.
            </p>
          </div>
          <div className="relative w-full md:w-80">
            <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" aria-hidden="true" />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search glossary terms or acronyms..."
              aria-label="Search domain glossary"
              className="w-full rounded-lg border border-border bg-surface pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary"
            />
          </div>
        </div>

        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter glossary by category">
          {CATEGORIES.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              onClick={() => setCategoryFilter(id)}
              aria-pressed={categoryFilter === id}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-medium cursor-pointer ${
                categoryFilter === id
                  ? 'border-primary/60 bg-primary/15 text-primary'
                  : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
        <div className="lg:col-span-5 rounded-xl border border-border/80 bg-card/80 p-3 space-y-1.5 max-h-[640px] overflow-y-auto">
          <div className="px-2 py-1 text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
            Terms ({filtered.length} / {GLOSSARY_TERMS.length})
          </div>
          {filtered.length === 0 ? (
            <div className="p-4 text-xs text-muted-foreground">No glossary terms match "{query}".</div>
          ) : (
            filtered.map((t) => {
              const isSelected = t.id === activeTerm.id;
              return (
                <button
                  key={t.id}
                  type="button"
                  onClick={() => onSelectTerm(t.id)}
                  aria-current={isSelected ? 'true' : undefined}
                  className={`w-full rounded-lg border px-3 py-2 text-left transition-colors cursor-pointer ${
                    isSelected
                      ? 'border-primary bg-primary/15'
                      : 'border-border/60 bg-surface/60 hover:border-cyan/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-semibold text-foreground">{t.term}</span>
                    <span className="text-[10px] font-mono text-cyan">{t.category}</span>
                  </div>
                  <div className="text-[11px] text-muted-foreground line-clamp-1 mt-0.5">{t.definition}</div>
                </button>
              );
            })
          )}
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
          <div className="flex flex-wrap items-start justify-between gap-2 border-b border-border/60 pb-3">
            <div>
              <div className="flex items-center gap-2">
                <BookOpen className="w-4 h-4 text-emerald-400" aria-hidden="true" />
                <h4 className="text-base font-semibold text-foreground">
                  {activeTerm.term}
                  {activeTerm.acronym ? ` (${activeTerm.acronym})` : ''}
                </h4>
              </div>
              <div className="text-[11px] font-mono text-muted-foreground mt-0.5">
                ID: {activeTerm.id} · Category: {activeTerm.category}
              </div>
              {activeTerm.fullForm && (
                <div className="text-xs font-medium text-cyan-700 dark:text-cyan-300 mt-1">
                  Full form: {activeTerm.fullForm}
                </div>
              )}
            </div>
            <div className="flex flex-wrap items-center gap-2">
              {activeTerm.officialDocUrl && (
                <a
                  href={activeTerm.officialDocUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="inline-flex items-center gap-1 rounded-md border border-sky-500/40 bg-sky-500/15 px-2.5 py-1 text-[11px] font-medium text-sky-800 dark:text-sky-200 hover:bg-sky-500/25"
                >
                  <span>{activeTerm.officialDocLabel ?? 'Official Docs'}</span>
                  <ExternalLink className="h-3 w-3" aria-hidden="true" />
                </a>
              )}
              <span className="rounded border border-emerald-500/40 bg-emerald-500/10 px-2 py-0.5 text-[10px] font-mono text-emerald-700 dark:text-emerald-300">
                {activeTerm.evidenceStatus}
              </span>
            </div>
          </div>

          <div className="rounded-xl border border-border/70 bg-surface/60 p-4 space-y-1 text-xs">
            <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
              General Technical Definition
            </div>
            <p className="text-foreground leading-relaxed">{activeTerm.definition}</p>
          </div>

          <div className="rounded-xl border border-primary/35 bg-primary/[0.05] p-4 space-y-1 text-xs">
            <div className="text-[10px] font-mono uppercase tracking-wider text-primary">
              OpenAutomate Implementation Meaning
            </div>
            <p className="text-foreground leading-relaxed">{activeTerm.openAutomateMeaning}</p>
          </div>

          {(activeTerm.relatedTermIds.length > 0 || activeTerm.relatedAdrIds.length > 0) && (
            <div className="space-y-2 text-xs">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Related Terminology &amp; ADRs
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeTerm.relatedTermIds.map((rtId) => {
                  const rt = GLOSSARY_TERMS.find((t) => t.id === rtId);
                  return (
                    <button
                      key={rtId}
                      type="button"
                      onClick={() => onSelectTerm(rtId)}
                      className="rounded-md border border-emerald-500/35 bg-emerald-500/10 px-2 py-0.5 font-mono text-emerald-700 dark:text-emerald-300 hover:border-emerald-400 cursor-pointer"
                    >
                      {rt ? rt.term : rtId}
                    </button>
                  );
                })}
                {activeTerm.relatedAdrIds.map((adrId) => {
                  const adr = ADR_CATALOG.find((a) => a.id === adrId);
                  return (
                    <button
                      key={adrId}
                      type="button"
                      onClick={() => onOpenAdr(adrId)}
                      className="rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
                    >
                      {adr ? `${adr.adrNumber ?? 'Stage 0'}: ${adr.title}` : adrId}
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          <div className="space-y-1.5">
            <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
              Cross-Stage Architecture Links
            </div>
            <CrossStageLinksBar
              links={activeTerm.crossStageLinks}
              onOpenArchitectureComponent={onOpenArchitectureComponent}
              onOpenStage={onOpenStage}
            />
          </div>

          <SourceRefList refs={activeTerm.sourceFiles} />
        </div>
      </div>
    </div>
  );
};
