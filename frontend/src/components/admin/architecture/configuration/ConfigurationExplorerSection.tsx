import React, { useMemo, useState } from 'react';
import { GitCompare, Layers, Network, Sliders } from 'lucide-react';
import {
  CONFIGURATION_ENTRIES,
  CONFIG_PRECEDENCE_MODELS,
  CONFIG_RESOLUTION_WALKTHROUGH,
  computeStage8MetadataCounts,
  type LearningLevel,
  type Stage8SubSectionId,
} from '../../../../data/architecture-guide';
import { ConfigDependencyGraphExplorer } from './ConfigDependencyGraphExplorer';
import { ConfigResolutionWalkthrough } from './ConfigResolutionWalkthrough';
import { ConfigurationInventoryExplorer } from './ConfigurationInventoryExplorer';
import { EnvironmentComparisonView } from './EnvironmentComparisonView';

interface ConfigurationExplorerSectionProps {
  activeSubSection: Stage8SubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage8SubSectionId, itemId?: string | null) => void;
  onOpenFeature: (featureId: string) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage8SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'inventory', label: 'Property Inventory', Icon: Sliders },
  { id: 'env-comparison', label: 'Environment Matrix', Icon: GitCompare },
  { id: 'dependency-graph', label: 'Dependency Graph', Icon: Network },
  { id: 'resolution-walkthrough', label: 'Resolution & Precedence', Icon: Layers },
];

export const ConfigurationExplorerSection: React.FC<ConfigurationExplorerSectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenFeature,
}) => {
  const [learningLevel, setLearningLevel] = useState<LearningLevel>('engineer');

  const counts = useMemo(
    () =>
      computeStage8MetadataCounts({
        entries: CONFIGURATION_ENTRIES,
        precedenceModels: CONFIG_PRECEDENCE_MODELS,
      }),
    []
  );

  return (
    <div className="space-y-5" data-testid="configuration-explorer-section">
      {/* Header + Learning Level */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-base font-semibold text-slate-100">
            Stage 8 — Configuration Explorer
          </h1>
          <p className="text-xs text-slate-400 mt-0.5">
            {counts.totalEntries} verified properties • {counts.secretEntries} secret keys (masked) •{' '}
            {counts.precedenceModels} subsystem precedence models • {counts.uniqueSourceRefs} source
            refs
          </p>
        </div>
        <div
          className="flex items-center gap-1.5"
          role="group"
          aria-label="Configuration explanation depth"
        >
          {(['understand', 'explore', 'engineer'] as const).map((lvl) => (
            <button
              key={lvl}
              type="button"
              onClick={() => setLearningLevel(lvl)}
              className={`rounded-lg px-2.5 py-1 text-xs capitalize transition-colors ${
                learningLevel === lvl
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                  : 'bg-slate-800/70 border border-slate-700 text-slate-300 hover:bg-slate-800'
              }`}
            >
              {lvl}
            </button>
          ))}
        </div>
      </div>

      {/* Sub-Navigation */}
      <nav
        aria-label="Configuration explorer sub-sections"
        className="flex flex-wrap gap-2 border-b border-slate-800 pb-3"
      >
        {SUB_TABS.map(({ id, label, Icon }) => {
          const active = activeSubSection === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onNavigateSubSection(id, null)}
              aria-current={active ? 'page' : undefined}
              className={`inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${
                active
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-200'
                  : 'bg-slate-900/60 border border-slate-800 text-slate-300 hover:bg-slate-800/80'
              }`}
            >
              <Icon className="h-3.5 w-3.5" />
              {label}
            </button>
          );
        })}
      </nav>

      {activeSubSection === 'inventory' && (
        <ConfigurationInventoryExplorer
          entries={CONFIGURATION_ENTRIES}
          initialEntryId={selectedItemId}
          onOpenFeature={onOpenFeature}
        />
      )}

      {activeSubSection === 'env-comparison' && (
        <EnvironmentComparisonView entries={CONFIGURATION_ENTRIES} />
      )}

      {activeSubSection === 'dependency-graph' && (
        <ConfigDependencyGraphExplorer entries={CONFIGURATION_ENTRIES} />
      )}

      {activeSubSection === 'resolution-walkthrough' && (
        <ConfigResolutionWalkthrough
          steps={CONFIG_RESOLUTION_WALKTHROUGH}
          precedenceModels={CONFIG_PRECEDENCE_MODELS}
        />
      )}
    </div>
  );
};

export default ConfigurationExplorerSection;
