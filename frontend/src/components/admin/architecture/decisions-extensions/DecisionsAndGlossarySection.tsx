import React, { useMemo } from 'react';
import { AlertTriangle, BookOpen, GitCompare, ListChecks } from 'lucide-react';
import {
  ADR_CATALOG,
  ARCHITECTURE_COMPONENTS,
  AUTH_MECHANISMS,
  AUTHORIZATION_ROLES,
  CONFIGURATION_ENTRIES,
  DATABASE_TABLES,
  DEPLOYMENT_SERVICES,
  EXTENSION_IMPACT_EDGES,
  EXTENSION_PLAYBOOKS,
  GLOSSARY_TERMS,
  HEALTH_CHECKS,
  OBSERVABILITY_COMPONENTS,
  SECURITY_COMPONENTS,
  TRUST_BOUNDARIES,
  UNIFIED_STORAGE_SYSTEMS,
  validateStage11Metadata,
  type Stage11DecisionsSubSectionId,
} from '../../../../data/architecture-guide';
import { AdrExplorer } from './AdrExplorer';
import { GlossaryExplorer } from './GlossaryExplorer';
import type { OpenStageFn } from './CrossStageLinksBar';

interface DecisionsAndGlossarySectionProps {
  activeSubSection: Stage11DecisionsSubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage11DecisionsSubSectionId, itemId?: string | null) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenStage?: OpenStageFn;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage11DecisionsSubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'adrs', label: 'Architecture Decisions', Icon: BookOpen },
  { id: 'reconciliation', label: 'Reconciliation Matrix', Icon: GitCompare },
  { id: 'glossary', label: 'Domain Glossary', Icon: ListChecks },
];

export const DecisionsAndGlossarySection: React.FC<DecisionsAndGlossarySectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenArchitectureComponent,
  onOpenStage,
}) => {
  const validation = useMemo(
    () =>
      validateStage11Metadata({
        adrs: ADR_CATALOG,
        glossary: GLOSSARY_TERMS,
        playbooks: EXTENSION_PLAYBOOKS,
        impactEdges: EXTENSION_IMPACT_EDGES,
        validStage2Ids: new Set(ARCHITECTURE_COMPONENTS.map((c) => c.id)),
        validStage6Ids: new Set([
          ...DATABASE_TABLES.map((t) => t.id),
          ...UNIFIED_STORAGE_SYSTEMS.map((s) => s.id),
        ]),
        validStage7Ids: new Set([
          ...SECURITY_COMPONENTS.map((c) => c.id),
          ...TRUST_BOUNDARIES.map((b) => b.id),
          ...AUTH_MECHANISMS.map((a) => a.id),
          ...AUTHORIZATION_ROLES.map((r) => r.id),
        ]),
        validConfigIds: new Set(CONFIGURATION_ENTRIES.map((e) => e.id)),
        validObservabilityIds: new Set([
          ...OBSERVABILITY_COMPONENTS.map((c) => c.id),
          ...HEALTH_CHECKS.map((h) => h.id),
        ]),
        validDeploymentIds: new Set(DEPLOYMENT_SERVICES.map((s) => s.id)),
      }),
    []
  );

  const attentionAdrs = useMemo(
    () =>
      ADR_CATALOG.filter(
        (a) =>
          a.codeReconciliationStatus !== 'verified-implemented' ||
          !a.rationaleKnown ||
          Boolean(a.duplicateNumberWarning)
      ),
    []
  );

  return (
    <div className="space-y-5">
      <div className="rounded-2xl border border-border/80 bg-card/80 p-5 space-y-4">
        <div>
          <div className="flex items-center gap-2">
            <BookOpen className="w-5 h-5 text-primary" aria-hidden="true" />
            <h2 className="text-lg font-semibold text-foreground">
              Architecture Decisions (ADRs) &amp; Domain Glossary
            </h2>
          </div>
          <p className="text-xs text-muted-foreground mt-1">
            Source-reconciled ADR catalog ({validation.counts.adrs} records) with explicit duplicate-number
            warnings, independent historical rationale tracking, and {validation.counts.glossaryTerms} OpenAutomate-specific domain terms.
          </p>
        </div>

        {!validation.valid && (
          <div
            role="alert"
            className="rounded-xl border border-rose-500/50 bg-rose-500/15 p-3 text-xs text-rose-200 flex items-start gap-2"
          >
            <AlertTriangle className="w-4 h-4 text-rose-400 shrink-0 mt-0.5" aria-hidden="true" />
            <div>
              <div className="font-semibold">Stage 11 Metadata Validation Error</div>
              <ul className="mt-1 list-disc list-inside font-mono">
                {validation.errors.map((err) => (
                  <li key={err}>{err}</li>
                ))}
              </ul>
            </div>
          </div>
        )}

        <nav
          aria-label="Decisions and Glossary Subsections"
          className="flex flex-wrap gap-1.5 pt-1 border-t border-border/60"
        >
          {SUB_TABS.map(({ id, label, Icon }) => {
            const isActive = activeSubSection === id;
            return (
              <button
                key={id}
                type="button"
                onClick={() => onNavigateSubSection(id)}
                aria-current={isActive ? 'page' : undefined}
                className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors cursor-pointer ${
                  isActive
                    ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-surface text-muted-foreground hover:text-foreground'
                }`}
              >
                <Icon className="w-3.5 h-3.5" aria-hidden="true" />
                <span>{label}</span>
              </button>
            );
          })}
        </nav>
      </div>

      {activeSubSection === 'adrs' && (
        <AdrExplorer
          counts={validation.counts}
          selectedItemId={selectedItemId}
          onSelectAdr={(id) => onNavigateSubSection('adrs', id)}
          onOpenGlossaryTerm={(termId) => onNavigateSubSection('glossary', termId)}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenStage={onOpenStage}
        />
      )}

      {activeSubSection === 'reconciliation' && (
        <div className="rounded-xl border border-border/80 bg-card/80 p-5 space-y-4">
          <div>
            <h3 className="text-sm font-semibold text-foreground">
              ADR Reconciliation &amp; Documentation Drift Matrix ({attentionAdrs.length} Records Requiring Attention)
            </h3>
            <p className="text-xs text-muted-foreground mt-0.5">
              Highlights ADRs superseded in code, partially implemented, unverified, missing historical rationale, or sharing duplicate historical numbers.
            </p>
          </div>
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs border-collapse">
              <thead>
                <tr className="border-b border-border/70 text-[10px] font-mono uppercase text-muted-foreground">
                  <th className="py-2 pr-3">ADR / ID</th>
                  <th className="py-2 pr-3">Title</th>
                  <th className="py-2 pr-3">Code Reconciliation</th>
                  <th className="py-2 pr-3">Historical Rationale</th>
                  <th className="py-2">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border/50">
                {attentionAdrs.map((adr) => (
                  <tr key={adr.id} className="hover:bg-surface/40">
                    <td className="py-2.5 pr-3 font-mono text-cyan whitespace-nowrap">
                      {adr.adrNumber ?? 'Stage 0'}
                      {adr.duplicateNumberWarning ? ' (Dup)' : ''}
                    </td>
                    <td className="py-2.5 pr-3 text-foreground">{adr.title}</td>
                    <td className="py-2.5 pr-3 font-mono text-amber-300">{adr.codeReconciliationStatus}</td>
                    <td className="py-2.5 pr-3 font-mono">
                      {adr.rationaleKnown ? 'Known' : 'Unknown / Pending'}
                    </td>
                    <td className="py-2.5">
                      <button
                        type="button"
                        onClick={() => onNavigateSubSection('adrs', adr.id)}
                        className="text-primary hover:underline font-mono cursor-pointer"
                      >
                        Inspect →
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {activeSubSection === 'glossary' && (
        <GlossaryExplorer
          selectedItemId={selectedItemId}
          onSelectTerm={(id) => onNavigateSubSection('glossary', id)}
          onOpenAdr={(adrId) => onNavigateSubSection('adrs', adrId)}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenStage={onOpenStage}
        />
      )}
    </div>
  );
};

export default DecisionsAndGlossarySection;
