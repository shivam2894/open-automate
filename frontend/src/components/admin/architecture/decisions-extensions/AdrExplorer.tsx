import React, { useMemo, useState } from 'react';
import {
  AlertTriangle,
  BookOpen,
  CheckCircle2,
  GitBranch,
  HelpCircle,
  Search,
} from 'lucide-react';
import {
  ADR_CATALOG,
  GLOSSARY_TERMS,
  type AdrCodeReconciliationStatus,
  type AdrRecord,
  type Stage11MetadataCounts,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';
import { CrossStageLinksBar, type OpenStageFn } from './CrossStageLinksBar';

interface AdrExplorerProps {
  counts: Stage11MetadataCounts;
  selectedItemId: string | null;
  onSelectAdr: (adrId: string) => void;
  onOpenGlossaryTerm: (termId: string) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
}

const STATUS_FILTERS: ReadonlyArray<{
  id: 'all' | AdrCodeReconciliationStatus;
  label: string;
}> = [
  { id: 'all', label: 'All Statuses' },
  { id: 'verified-implemented', label: 'Verified Implemented' },
  { id: 'superseded-in-code', label: 'Superseded in Code' },
  { id: 'partially-implemented', label: 'Partially Implemented' },
  { id: 'not-verified', label: 'Not Verified' },
];

export const AdrExplorer: React.FC<AdrExplorerProps> = ({
  counts,
  selectedItemId,
  onSelectAdr,
  onOpenGlossaryTerm,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<'all' | AdrCodeReconciliationStatus>('all');
  const [rationaleFilter, setRationaleFilter] = useState<'all' | 'known' | 'unknown'>('all');
  const [duplicatesOnly, setDuplicatesOnly] = useState(false);

  const filteredAdrs = useMemo(() => {
    const q = query.trim().toLowerCase();
    return ADR_CATALOG.filter((adr) => {
      if (statusFilter !== 'all' && adr.codeReconciliationStatus !== statusFilter) return false;
      if (rationaleFilter === 'known' && !adr.rationaleKnown) return false;
      if (rationaleFilter === 'unknown' && adr.rationaleKnown) return false;
      if (duplicatesOnly && !adr.duplicateNumberWarning) return false;
      if (!q) return true;
      return (
        adr.id.toLowerCase().includes(q) ||
        (adr.adrNumber ?? '').toLowerCase().includes(q) ||
        adr.title.toLowerCase().includes(q) ||
        adr.domain.toLowerCase().includes(q) ||
        adr.decision.toLowerCase().includes(q) ||
        adr.reconciliationNotes.toLowerCase().includes(q)
      );
    });
  }, [query, statusFilter, rationaleFilter, duplicatesOnly]);

  const activeAdr: AdrRecord =
    ADR_CATALOG.find((a) => a.id === selectedItemId) ?? filteredAdrs[0] ?? ADR_CATALOG[0];

  const renderStatusBadge = (status: AdrCodeReconciliationStatus) => {
    if (status === 'verified-implemented') {
      return (
        <span className="inline-flex items-center gap-1 rounded border border-emerald-500/40 bg-emerald-500/15 px-2 py-0.5 text-[10px] font-mono text-emerald-700 dark:text-emerald-300">
          <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
          <span>verified-implemented</span>
        </span>
      );
    }
    if (status === 'superseded-in-code') {
      return (
        <span className="inline-flex items-center gap-1 rounded border border-rose-500/40 bg-rose-500/15 px-2 py-0.5 text-[10px] font-mono text-rose-700 dark:text-rose-300">
          <AlertTriangle className="w-3 h-3" aria-hidden="true" />
          <span>superseded-in-code</span>
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1 rounded border border-amber-500/40 bg-amber-500/15 px-2 py-0.5 text-[10px] font-mono text-amber-700 dark:text-amber-300">
        <HelpCircle className="w-3 h-3" aria-hidden="true" />
        <span>{status}</span>
      </span>
    );
  };

  return (
    <div className="space-y-4">
      <div className="grid grid-cols-2 sm:grid-cols-4 lg:grid-cols-7 gap-2.5">
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-muted-foreground">Total ADRs</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.adrs}</div>
        </div>
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-emerald-700 dark:text-emerald-300">Verified</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.verifiedImplementedAdrs}</div>
        </div>
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-rose-700 dark:text-rose-300">Superseded</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.supersededAdrs}</div>
        </div>
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-amber-700 dark:text-amber-300">Partial</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.partiallyImplementedAdrs}</div>
        </div>
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-muted-foreground">Not Verified</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.notVerifiedAdrs}</div>
        </div>
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-cyan">Unknown Rationale</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.unknownRationaleAdrs}</div>
        </div>
        <div className="rounded-xl border border-border/80 bg-card/80 p-3">
          <div className="text-[10px] font-mono uppercase text-amber-700 dark:text-amber-300">Duplicate #s</div>
          <div className="text-lg font-bold font-mono text-foreground mt-0.5">{counts.duplicateAdrNumbers}</div>
        </div>
      </div>

      <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-3">
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-3">
          <div className="relative flex-1 max-w-md">
            <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" aria-hidden="true" />
            <input
              type="search"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
              placeholder="Search ADRs by number, ID, title, or reconciliation notes..."
              aria-label="Search architecture decisions"
              className="w-full rounded-lg border border-border bg-surface pl-8 pr-3 py-1.5 text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary"
            />
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            <button
              type="button"
              onClick={() => setRationaleFilter((prev) => (prev === 'unknown' ? 'all' : 'unknown'))}
              aria-pressed={rationaleFilter === 'unknown'}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-mono cursor-pointer ${
                rationaleFilter === 'unknown'
                  ? 'border-cyan bg-cyan/15 text-cyan font-semibold'
                  : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
              }`}
            >
              Unknown Rationale ({counts.unknownRationaleAdrs})
            </button>
            <button
              type="button"
              onClick={() => setDuplicatesOnly((prev) => !prev)}
              aria-pressed={duplicatesOnly}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-mono cursor-pointer ${
                duplicatesOnly
                  ? 'border-amber-400 bg-amber-500/15 text-amber-700 dark:text-amber-300 font-semibold'
                  : 'border-border/80 bg-surface text-muted-foreground hover:text-foreground'
              }`}
            >
              Duplicate # Collisions ({counts.duplicateAdrNumbers})
            </button>
          </div>
        </div>

        <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter ADRs by code reconciliation status">
          {STATUS_FILTERS.map(({ id, label }) => (
            <button
              key={id}
              type="button"
              onClick={() => setStatusFilter(id)}
              aria-pressed={statusFilter === id}
              className={`rounded-lg border px-2.5 py-1 text-[11px] font-medium cursor-pointer ${
                statusFilter === id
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
        <div className="lg:col-span-5 rounded-xl border border-border/80 bg-card/80 p-3 space-y-1.5 max-h-[680px] overflow-y-auto">
          <div className="px-2 py-1 text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
            ADRs ({filteredAdrs.length} / {ADR_CATALOG.length})
          </div>
          {filteredAdrs.length === 0 ? (
            <div className="p-4 text-xs text-muted-foreground">No ADR records match the active filters.</div>
          ) : (
            filteredAdrs.map((adr) => {
              const isSelected = adr.id === activeAdr.id;
              return (
                <button
                  key={adr.id}
                  type="button"
                  onClick={() => onSelectAdr(adr.id)}
                  aria-current={isSelected ? 'true' : undefined}
                  className={`w-full rounded-lg border px-3 py-2.5 text-left transition-colors cursor-pointer ${
                    isSelected
                      ? 'border-primary bg-primary/15'
                      : 'border-border/60 bg-surface/60 hover:border-cyan/40'
                  }`}
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-xs font-mono font-semibold text-cyan">
                      {adr.adrNumber ?? 'Stage 0'} · {adr.domain}
                    </span>
                    {renderStatusBadge(adr.codeReconciliationStatus)}
                  </div>
                  <div className="text-xs font-semibold text-foreground mt-1">{adr.title}</div>
                  <div className="flex flex-wrap items-center gap-2 mt-1 text-[10px] font-mono">
                    <span className={adr.rationaleKnown ? 'text-emerald-700 dark:text-emerald-300' : 'text-amber-700 dark:text-amber-300'}>
                      Rationale: {adr.rationaleKnown ? 'Known' : 'Unknown'}
                    </span>
                    {adr.duplicateNumberWarning && (
                      <span className="text-amber-700 dark:text-amber-300">· Duplicate # Warning</span>
                    )}
                  </div>
                </button>
              );
            })
          )}
        </div>

        <div className="lg:col-span-7 rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
          <div className="border-b border-border/60 pb-3 space-y-2">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <BookOpen className="w-4 h-4 text-cyan" aria-hidden="true" />
                <span className="text-xs font-mono text-cyan">
                  {activeAdr.adrNumber ?? 'Stage 0'} · Catalog ID: {activeAdr.id}
                </span>
              </div>
              {renderStatusBadge(activeAdr.codeReconciliationStatus)}
            </div>
            <h3 className="text-base font-semibold text-foreground">{activeAdr.title}</h3>
          </div>

          {activeAdr.duplicateNumberWarning && (
            <div
              role="note"
              className="rounded-lg border border-amber-500/40 bg-amber-500/10 px-3 py-2.5 text-xs text-amber-800 dark:text-amber-200 flex items-start gap-2"
            >
              <AlertTriangle className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" aria-hidden="true" />
              <span>{activeAdr.duplicateNumberWarning}</span>
            </div>
          )}

          {!activeAdr.rationaleKnown && (
            <div
              role="note"
              className="rounded-lg border border-cyan/40 bg-cyan/10 px-3 py-2.5 text-xs text-cyan flex items-start gap-2"
            >
              <HelpCircle className="w-4 h-4 shrink-0 mt-0.5" aria-hidden="true" />
              <div>
                <strong>Historical rationale is not available in the current documentation.</strong>{' '}
                <span>{activeAdr.rationaleSummary}</span>
              </div>
            </div>
          )}

          <div className="rounded-xl border border-border/70 bg-surface/60 p-4 space-y-2.5 text-xs">
            <div className="text-[10px] font-mono uppercase tracking-wider text-muted-foreground">
              Historical Decision Information ({activeAdr.documentedStatus})
            </div>
            <div>
              <span className="font-semibold text-foreground">Context: </span>
              <span className="text-muted-foreground">{activeAdr.context}</span>
            </div>
            <div>
              <span className="font-semibold text-foreground">Decision: </span>
              <span className="text-foreground">{activeAdr.decision}</span>
            </div>
            <div>
              <span className="font-semibold text-foreground">Consequences: </span>
              <span className="text-muted-foreground">{activeAdr.consequences}</span>
            </div>
          </div>

          <div className="rounded-xl border border-primary/35 bg-primary/[0.05] p-4 space-y-1.5 text-xs">
            <div className="text-[10px] font-mono uppercase tracking-wider text-primary">
              Current Implementation Reconciliation
            </div>
            <p className="text-foreground leading-relaxed">{activeAdr.reconciliationNotes}</p>
          </div>

          {(activeAdr.relatedAdrIds.length > 0 || activeAdr.relatedGlossaryIds.length > 0) && (
            <div className="space-y-2 text-xs">
              <div className="text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Related ADRs &amp; Glossary Terms
              </div>
              <div className="flex flex-wrap gap-1.5">
                {activeAdr.relatedAdrIds.map((relId) => {
                  const rel = ADR_CATALOG.find((a) => a.id === relId);
                  return (
                    <button
                      key={relId}
                      type="button"
                      onClick={() => onSelectAdr(relId)}
                      className="inline-flex items-center gap-1 rounded-md border border-border bg-surface px-2 py-0.5 font-mono text-cyan hover:border-cyan cursor-pointer"
                    >
                      <GitBranch className="w-3 h-3" aria-hidden="true" />
                      <span>{rel ? `${rel.adrNumber ?? 'Stage 0'}: ${rel.id}` : relId}</span>
                    </button>
                  );
                })}
                {activeAdr.relatedGlossaryIds.map((termId) => {
                  const term = GLOSSARY_TERMS.find((t) => t.id === termId);
                  return (
                    <button
                      key={termId}
                      type="button"
                      onClick={() => onOpenGlossaryTerm(termId)}
                      className="rounded-md border border-emerald-500/35 bg-emerald-500/10 px-2 py-0.5 font-mono text-emerald-700 dark:text-emerald-300 hover:border-emerald-400 cursor-pointer"
                    >
                      {term ? term.term : termId}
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
              links={activeAdr.crossStageLinks}
              onOpenArchitectureComponent={onOpenArchitectureComponent}
              onOpenStage={onOpenStage}
            />
          </div>

          <SourceRefList refs={activeAdr.sourceFiles} />
        </div>
      </div>
    </div>
  );
};
