import React, { useEffect, useMemo, useState } from 'react';
import {
  AlertTriangle,
  Cpu,
  Crosshair,
  GitBranch,
  Globe,
  Layers,
  Terminal,
} from 'lucide-react';
import {
  BROWSER_ACTIONS,
  BROWSER_LIFECYCLE_EVENTS,
  CONTROL_FLOW_FEATURES,
  ENGINE_COMPONENTS,
  ENGINE_DEPENDENCIES,
  EXECUTION_ERROR_CATEGORIES,
  LOCATOR_STRATEGIES,
  RETRY_POLICIES,
  SIMULATOR_SCENARIOS,
  STEP_PIPELINE_STAGES,
  computeStage5MetadataCounts,
  type LearningLevel,
  type Stage4SubSectionId,
  type Stage5SubSectionId,
} from '../../../../data/architecture-guide';
import { ExecutionEngineArchitectureExplorer } from './ExecutionEngineArchitectureExplorer';
import { StepExecutionPipelineExplorer } from './StepExecutionPipelineExplorer';
import { BrowserLifecycleExplorer } from './BrowserLifecycleExplorer';
import { LocatorActionExplorer } from './LocatorActionExplorer';
import { ControlFlowExplorer } from './ControlFlowExplorer';
import { ExecutionErrorExplorer } from './ExecutionErrorExplorer';
import { ExecutionSimulatorWorkbench } from './ExecutionSimulatorWorkbench';

interface ExecutionEngineSectionProps {
  activeSubSection: Stage5SubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage5SubSectionId, itemId?: string | null) => void;
  onOpenStage4: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage5SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'architecture', label: 'Engine Architecture', Icon: Cpu },
  { id: 'pipeline', label: 'Step Pipeline', Icon: Layers },
  { id: 'browser-lifecycle', label: 'Browser Lifecycle', Icon: Globe },
  { id: 'locators-actions', label: 'Locators & 71 Actions', Icon: Crosshair },
  { id: 'control-flow', label: 'Control Flow & Loops', Icon: GitBranch },
  { id: 'errors-results', label: 'Errors & Retries', Icon: AlertTriangle },
  { id: 'simulator', label: 'Simulator Workbench', Icon: Terminal },
];

export const ExecutionEngineSection: React.FC<ExecutionEngineSectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenStage4,
}) => {
  const [learningLevel, setLearningLevel] = useState<LearningLevel>('explore');
  const [reducedMotion, setReducedMotion] = useState(false);

  useEffect(() => {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return;
    const mq = window.matchMedia('(prefers-reduced-motion: reduce)');
    setReducedMotion(mq.matches);
    const handler = (e: MediaQueryListEvent) => setReducedMotion(e.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, []);

  const counts = useMemo(
    () =>
      computeStage5MetadataCounts({
        engineComponents: ENGINE_COMPONENTS,
        engineDependencies: ENGINE_DEPENDENCIES,
        pipelineStages: STEP_PIPELINE_STAGES,
        browserLifecycleEvents: BROWSER_LIFECYCLE_EVENTS,
        locatorStrategies: LOCATOR_STRATEGIES,
        browserActions: BROWSER_ACTIONS,
        controlFlowFeatures: CONTROL_FLOW_FEATURES,
        errorCategories: EXECUTION_ERROR_CATEGORIES,
        retryPolicies: RETRY_POLICIES,
        simulatorScenarios: SIMULATOR_SCENARIOS,
      }),
    []
  );

  return (
    <div className="space-y-5">
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-foreground">
            Execution Engine Deep Dive & Interactive Simulators
          </h2>
          <p className="text-xs text-muted-foreground mt-0.5 tabular-nums">
            {counts.engineComponents} engine components • {counts.pipelineStages} pipeline stages •{' '}
            {counts.locatorStrategies} locator strategies • {counts.browserActions} browser actions •{' '}
            {counts.simulatorScenarios} simulator scenarios
          </p>
        </div>

        <div className="flex items-center gap-1.5" role="group" aria-label="Stage 5 learning level">
          {(['understand', 'explore', 'engineer'] as const).map((lvl) => (
            <button
              key={lvl}
              type="button"
              onClick={() => setLearningLevel(lvl)}
              aria-pressed={learningLevel === lvl}
              className={`rounded-lg border px-2.5 py-1 text-xs capitalize cursor-pointer focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
                learningLevel === lvl
                  ? 'border-primary bg-primary/15 text-primary font-semibold'
                  : 'border-border/70 bg-background/70 text-muted-foreground hover:text-foreground'
              }`}
            >
              {lvl}
            </button>
          ))}
        </div>
      </div>

      <nav aria-label="Stage 5 Execution Engine Explorers" className="flex flex-wrap gap-2">
        {SUB_TABS.map(({ id, label, Icon }) => {
          const active = activeSubSection === id;
          return (
            <button
              key={id}
              type="button"
              onClick={() => onNavigateSubSection(id, null)}
              aria-current={active ? 'page' : undefined}
              className={`inline-flex items-center gap-2 rounded-xl border px-3.5 py-2 text-xs font-medium transition-colors active:scale-[0.97] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                active
                  ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                  : 'border-border/80 bg-[var(--surface-card-muted)] text-muted-foreground hover:text-foreground'
              }`}
            >
              <Icon className="w-3.5 h-3.5" aria-hidden="true" />
              <span>{label}</span>
            </button>
          );
        })}
      </nav>

      {activeSubSection === 'architecture' && (
        <ExecutionEngineArchitectureExplorer
          selectedComponentId={selectedItemId ?? ENGINE_COMPONENTS[0].id}
          onSelectComponent={(id) => onNavigateSubSection('architecture', id)}
          learningLevel={learningLevel}
          reducedMotion={reducedMotion}
          onOpenStage4={onOpenStage4}
        />
      )}

      {activeSubSection === 'pipeline' && (
        <StepExecutionPipelineExplorer learningLevel={learningLevel} />
      )}

      {activeSubSection === 'browser-lifecycle' && (
        <BrowserLifecycleExplorer learningLevel={learningLevel} />
      )}

      {activeSubSection === 'locators-actions' && (
        <LocatorActionExplorer learningLevel={learningLevel} />
      )}

      {activeSubSection === 'control-flow' && (
        <ControlFlowExplorer learningLevel={learningLevel} />
      )}

      {activeSubSection === 'errors-results' && (
        <ExecutionErrorExplorer
          learningLevel={learningLevel}
          onOpenStage4={onOpenStage4}
        />
      )}

      {activeSubSection === 'simulator' && (
        <ExecutionSimulatorWorkbench
          selectedScenarioId={selectedItemId ?? SIMULATOR_SCENARIOS[0].id}
          onSelectScenario={(id) => onNavigateSubSection('simulator', id)}
          reducedMotion={reducedMotion}
        />
      )}
    </div>
  );
};

export default ExecutionEngineSection;
