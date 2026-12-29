import React, { useMemo, useState } from 'react';
import { GuideSubNav } from '../shared/GuideSubNav';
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
      <div className="rounded-xl border border-border bg-card/85 p-4 flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-base font-semibold text-foreground">
            Stage 8 — Configuration Explorer
          </h1>
          <p className="text-xs text-muted-foreground mt-0.5">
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
                  ? 'bg-sky-500/20 border border-sky-400/50 text-sky-800 dark:text-sky-200'
                  : 'bg-surface-raised/80 border border-border text-foreground/85 hover:bg-surface-raised'
              }`}
            >
              {lvl}
            </button>
          ))}
        </div>
      </div>

      {/* Sub-Navigation */}
      <GuideSubNav
        ariaLabel="Configuration explorer sub-sections"
        items={SUB_TABS}
        activeId={activeSubSection}
        onSelect={(id) => onNavigateSubSection(id as Stage8SubSectionId, null)}
      />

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
