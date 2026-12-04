import React, { lazy, Suspense, useMemo, useState } from 'react';
import { CheckSquare, Rocket, Search, Wrench } from 'lucide-react';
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
  type ExtensionModuleName,
  type ExtensionPlaybook,
  type Stage11ExtensionsSubSectionId,
  type VerificationClassification,
} from '../../../../data/architecture-guide';
import { ExtensionPlaybookStepper } from './ExtensionPlaybookStepper';
import type { OpenStageFn } from './CrossStageLinksBar';

const LazyImpactGraph = lazy(() =>
  import('./ExtensionImpactGraph').then((m) => ({ default: m.ExtensionImpactGraph }))
);

interface DeveloperExtensionSectionProps {
  activeSubSection: Stage11ExtensionsSubSectionId;
  selectedItemId: string | null;
  selectedStepNumber: number | null;
  onNavigateSubSection: (
    sub: Stage11ExtensionsSubSectionId,
    itemId?: string | null,
    step?: number | null
  ) => void;
  onOpenArchitectureComponent?: (componentId: string) => void;
  onOpenDecisions?: (adrId: string) => void;
  onOpenStage?: OpenStageFn;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage11ExtensionsSubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'playbooks', label: 'Extension Playbooks (10)', Icon: Wrench },
  { id: 'local-setup', label: 'Local Dev & Grid Setup', Icon: Rocket },
  { id: 'checklists', label: 'Verification Matrix & Impact', Icon: CheckSquare },
];

const CATEGORIES: ReadonlyArray<{ id: 'all' | ExtensionPlaybook['category']; label: string }> = [
  { id: 'all', label: 'All Categories' },
  { id: 'onboarding', label: 'Onboarding' },
  { id: 'execution-core', label: 'Execution Core' },
  { id: 'backend', label: 'Backend' },
  { id: 'frontend', label: 'Frontend' },
  { id: 'observability-infra', label: 'Observability & Infra' },
];

const MODULES: ReadonlyArray<'all' | ExtensionModuleName> = [
  'all',
  'execution-core',
  'backend',
  'worker',
  'frontend',
  'extension',
  'docker',
];

export const DeveloperExtensionSection: React.FC<DeveloperExtensionSectionProps> = ({
  activeSubSection,
  selectedItemId,
  selectedStepNumber,
  onNavigateSubSection,
  onOpenArchitectureComponent,
  onOpenDecisions,
  onOpenStage,
}) => {
  const [query, setQuery] = useState('');
  const [categoryFilter, setCategoryFilter] = useState<'all' | ExtensionPlaybook['category']>('all');
  const [moduleFilter, setModuleFilter] = useState<'all' | ExtensionModuleName>('all');
  const [classFilter, setClassFilter] = useState<'all' | VerificationClassification>('all');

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

  const filteredPlaybooks = useMemo(() => {
    const q = query.trim().toLowerCase();
    return EXTENSION_PLAYBOOKS.filter((pb) => {
      if (categoryFilter !== 'all' && pb.category !== categoryFilter) return false;
      if (moduleFilter !== 'all' && !pb.affectedModules.includes(moduleFilter)) return false;
      if (
        classFilter !== 'all' &&
        !pb.verificationMatrix.some((m) => m.classification === classFilter)
      ) {
        return false;
      }
      if (!q) return true;
      return (
        pb.title.toLowerCase().includes(q) ||
        pb.purpose.toLowerCase().includes(q) ||
        pb.affectedModules.some((m) => m.toLowerCase().includes(q)) ||
        pb.steps.some((s) => s.title.toLowerCase().includes(q))
      );
    });
  }, [query, categoryFilter, moduleFilter, classFilter]);

  const activePlaybook =
    activeSubSection === 'local-setup'
      ? EXTENSION_PLAYBOOKS[0]
      : EXTENSION_PLAYBOOKS.find((p) => p.id === selectedItemId) ??
        filteredPlaybooks[0] ??
        EXTENSION_PLAYBOOKS[0];

  return (
    <div className="space-y-5">
      <div className="rounded-2xl border border-border/80 bg-card/80 p-5 space-y-4">
        <div className="flex flex-col lg:flex-row lg:items-center justify-between gap-4">
          <div>
            <div className="flex items-center gap-2">
              <Wrench className="w-5 h-5 text-primary" aria-hidden="true" />
              <h2 className="text-lg font-semibold text-foreground">
                Developer Extension Guide &amp; Contribution Playbooks
              </h2>
            </div>
            <p className="text-xs text-muted-foreground mt-1">
              {validation.counts.playbooks} practical engineering playbooks ({validation.counts.playbookSteps} ordered steps)
              covering local Grid development, execution-core AST/actions, backend APIs, Flyway safety, and multi-module verification.
            </p>
          </div>

          {activeSubSection === 'playbooks' && (
            <div className="relative w-full lg:w-80">
              <Search className="w-3.5 h-3.5 text-muted-foreground absolute left-3 top-1/2 -translate-y-1/2" aria-hidden="true" />
              <input
                type="search"
                value={query}
                onChange={(e) => setQuery(e.target.value)}
                placeholder="Search playbooks, modules, or steps..."
                aria-label="Search extension playbooks"
                className="w-full rounded-xl border border-border bg-surface pl-8 pr-3 py-2 text-xs text-foreground placeholder:text-muted-foreground focus:outline-none focus:ring-2 focus:ring-primary"
              />
            </div>
          )}
        </div>

        <nav
          aria-label="Developer Extension Subsections"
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

      {activeSubSection === 'playbooks' && (
        <div className="space-y-4">
          <div className="rounded-xl border border-border/80 bg-card/80 p-4 space-y-2.5">
            <div className="flex flex-wrap gap-1.5" role="group" aria-label="Filter playbooks by category">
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
            <div className="flex flex-wrap items-center gap-2 text-[11px]">
              <span className="font-mono text-muted-foreground">Module:</span>
              {MODULES.map((mod) => (
                <button
                  key={mod}
                  type="button"
                  onClick={() => setModuleFilter(mod)}
                  aria-pressed={moduleFilter === mod}
                  className={`rounded border px-2 py-0.5 font-mono cursor-pointer ${
                    moduleFilter === mod
                      ? 'border-cyan bg-cyan/15 text-cyan'
                      : 'border-border/70 bg-surface text-muted-foreground hover:text-foreground'
                  }`}
                >
                  {mod}
                </button>
              ))}
              <span className="font-mono text-muted-foreground ml-2">Verification:</span>
              {(['all', 'Required', 'Conditional', 'Manual', 'Runtime-Only'] as const).map((cls) => (
                <button
                  key={cls}
                  type="button"
                  onClick={() => setClassFilter(cls)}
                  aria-pressed={classFilter === cls}
                  className={`rounded border px-2 py-0.5 font-mono cursor-pointer ${
                    classFilter === cls
                      ? 'border-emerald-400 bg-emerald-500/15 text-emerald-300'
                      : 'border-border/70 bg-surface text-muted-foreground hover:text-foreground'
                  }`}
                >
                  {cls}
                </button>
              ))}
            </div>
          </div>

          <div className="grid grid-cols-1 lg:grid-cols-12 gap-4">
            <div className="lg:col-span-4 rounded-xl border border-border/80 bg-card/80 p-3 space-y-1.5 max-h-[760px] overflow-y-auto">
              <div className="px-2 py-1 text-[11px] font-mono uppercase tracking-wider text-muted-foreground">
                Playbooks ({filteredPlaybooks.length} / {EXTENSION_PLAYBOOKS.length})
              </div>
              {filteredPlaybooks.length === 0 ? (
                <div className="p-4 text-xs text-muted-foreground">No playbooks match active filters.</div>
              ) : (
                filteredPlaybooks.map((pb) => {
                  const isSelected = pb.id === activePlaybook.id;
                  return (
                    <button
                      key={pb.id}
                      type="button"
                      onClick={() => onNavigateSubSection('playbooks', pb.id, 1)}
                      aria-current={isSelected ? 'true' : undefined}
                      className={`w-full rounded-lg border px-3 py-2.5 text-left transition-colors cursor-pointer ${
                        isSelected
                          ? 'border-primary bg-primary/15'
                          : 'border-border/60 bg-surface/60 hover:border-cyan/40'
                      }`}
                    >
                      <div className="text-xs font-semibold text-foreground">{pb.title}</div>
                      <div className="flex flex-wrap items-center gap-1.5 mt-1 text-[10px] font-mono text-cyan">
                        <span>{pb.steps.length} steps</span>
                        <span>·</span>
                        <span>{pb.affectedModules.join(', ')}</span>
                      </div>
                    </button>
                  );
                })
              )}
            </div>

            <div className="lg:col-span-8">
              <ExtensionPlaybookStepper
                playbook={activePlaybook}
                selectedStepNumber={selectedStepNumber}
                onSelectStep={(step) => onNavigateSubSection('playbooks', activePlaybook.id, step)}
                onOpenAdr={onOpenDecisions}
                onOpenArchitectureComponent={onOpenArchitectureComponent}
                onOpenStage={onOpenStage}
              />
            </div>
          </div>
        </div>
      )}

      {activeSubSection === 'local-setup' && (
        <ExtensionPlaybookStepper
          playbook={EXTENSION_PLAYBOOKS[0]}
          selectedStepNumber={selectedStepNumber}
          onSelectStep={(step) => onNavigateSubSection('local-setup', EXTENSION_PLAYBOOKS[0].id, step)}
          onOpenAdr={onOpenDecisions}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
          onOpenStage={onOpenStage}
        />
      )}

      {activeSubSection === 'checklists' && (
        <div className="space-y-4">
          <Suspense
            fallback={
              <div className="h-[360px] rounded-xl border border-border/70 bg-surface/60 flex items-center justify-center text-xs font-mono text-muted-foreground">
                Loading extension impact graph...
              </div>
            }
          >
            <LazyImpactGraph
              selectedPlaybookId={selectedItemId}
              onSelectPlaybook={(id) => onNavigateSubSection('playbooks', id, 1)}
            />
          </Suspense>

          <div className="rounded-xl border border-border/80 bg-card/80 p-5 space-y-3">
            <h3 className="text-sm font-semibold text-foreground">
              Multi-Module Verification Matrix (All {EXTENSION_PLAYBOOKS.length} Playbooks)
            </h3>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs border-collapse">
                <thead>
                  <tr className="border-b border-border/70 text-[10px] font-mono uppercase text-muted-foreground">
                    <th className="py-2 pr-3">Playbook</th>
                    <th className="py-2 pr-3">Module</th>
                    <th className="py-2 pr-3">Classification</th>
                    <th className="py-2 pr-3">Check</th>
                    <th className="py-2">Command</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border/50">
                  {EXTENSION_PLAYBOOKS.flatMap((pb) =>
                    pb.verificationMatrix.map((vm, idx) => (
                      <tr key={`${pb.id}-${vm.module}-${idx}`} className="hover:bg-surface/40">
                        <td className="py-2 pr-3 font-medium text-foreground">
                          <button
                            type="button"
                            onClick={() => onNavigateSubSection('playbooks', pb.id, 1)}
                            className="text-left hover:text-primary cursor-pointer"
                          >
                            {pb.title}
                          </button>
                        </td>
                        <td className="py-2 pr-3 font-mono text-cyan">{vm.module}</td>
                        <td className="py-2 pr-3 font-mono text-amber-300">{vm.classification}</td>
                        <td className="py-2 pr-3 text-muted-foreground">{vm.checkDescription}</td>
                        <td className="py-2 font-mono text-[11px] text-foreground">{vm.command}</td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default DeveloperExtensionSection;
