import React, { useEffect, useMemo, useState } from 'react';
import {
  Activity,
  Database,
  GitBranch,
  GitCompare,
  Radio,
} from 'lucide-react';
import {
  DATABASE_INTERACTIONS,
  DATA_FLOWS,
  EVENT_DEFINITIONS,
  EXECUTION_STATES,
  EXECUTION_TRANSITIONS,
  MESSAGING_ENDPOINTS,
  MESSAGING_RELATIONSHIPS,
  SEQUENCE_DIAGRAMS,
  computeStage4MetadataCounts,
  type LearningLevel,
  type Stage4SubSectionId,
} from '../../../data/architecture-guide';
import { DataFlowExplorer } from './DataFlowExplorer';
import { SequenceDiagramExplorer } from './SequenceDiagramExplorer';
import { MessagingExplorer } from './MessagingExplorer';
import { DatabaseFlowExplorer } from './DatabaseFlowExplorer';
import { ExecutionLifecycleExplorer } from './ExecutionLifecycleExplorer';

interface DataFlowSectionProps {
  activeSubSection: Stage4SubSectionId;
  selectedItemId: string | null;
  onNavigateSubSection: (sub: Stage4SubSectionId, itemId?: string | null) => void;
  onOpenArchitectureComponent: (componentId: string) => void;
  onOpenFeature: (featureId: string) => void;
}

const SUB_TABS: ReadonlyArray<{
  id: Stage4SubSectionId;
  label: string;
  Icon: React.ComponentType<{ className?: string }>;
}> = [
  { id: 'data-flows', label: 'Data Flows', Icon: GitCompare },
  { id: 'sequences', label: 'Sequence Diagrams', Icon: GitBranch },
  { id: 'messaging', label: 'Events & Messaging', Icon: Radio },
  { id: 'database', label: 'Database & Transactions', Icon: Database },
  { id: 'lifecycle', label: 'Execution Lifecycle', Icon: Activity },
];

export const DataFlowSection: React.FC<DataFlowSectionProps> = ({
  activeSubSection,
  selectedItemId,
  onNavigateSubSection,
  onOpenArchitectureComponent,
  onOpenFeature,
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
      computeStage4MetadataCounts({
        dataFlows: DATA_FLOWS,
        sequenceDiagrams: SEQUENCE_DIAGRAMS,
        messagingEndpoints: MESSAGING_ENDPOINTS,
        messagingRelationships: MESSAGING_RELATIONSHIPS,
        eventDefinitions: EVENT_DEFINITIONS,
        databaseInteractions: DATABASE_INTERACTIONS,
        executionStates: EXECUTION_STATES,
        executionTransitions: EXECUTION_TRANSITIONS,
      }),
    []
  );

  return (
    <div className="space-y-5">
      {/* Stage 4 Workstation Header */}
      <div className="rounded-xl border border-border/80 bg-[var(--surface-card-muted)] p-4 flex flex-wrap items-center justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold text-foreground">
            Data Flow, Sequences & Event/Messaging Explorer
          </h2>
          <p className="text-xs text-muted-foreground mt-0.5 tabular-nums">
            {counts.dataFlows} data flows • {counts.sequenceDiagrams} sequence diagrams ({counts.messages} steps) •{' '}
            {counts.eventDefinitions} event definitions • {counts.databaseInteractions} DB workflows •{' '}
            {counts.executionStates} states / {counts.executionTransitions} transitions
          </p>
        </div>

        <div className="flex items-center gap-1.5" role="group" aria-label="Learning level depth">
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

      {/* Stage 4 Sub-Navigation */}
      <nav aria-label="Stage 4 Runtime Explorers" className="flex flex-wrap gap-2">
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

      {activeSubSection === 'data-flows' && (
        <DataFlowExplorer
          selectedFlowId={selectedItemId ?? DATA_FLOWS[0].id}
          onSelectFlow={(flowId) => onNavigateSubSection('data-flows', flowId)}
          learningLevel={learningLevel}
          reducedMotion={reducedMotion}
          onOpenSequence={(seqId) => onNavigateSubSection('sequences', seqId)}
          onOpenFeature={onOpenFeature}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
        />
      )}

      {activeSubSection === 'sequences' && (
        <SequenceDiagramExplorer
          selectedSequenceId={selectedItemId ?? SEQUENCE_DIAGRAMS[0].id}
          onSelectSequence={(seqId) => onNavigateSubSection('sequences', seqId)}
          learningLevel={learningLevel}
          reducedMotion={reducedMotion}
          onOpenDataFlow={(flowId) => onNavigateSubSection('data-flows', flowId)}
          onOpenFeature={onOpenFeature}
        />
      )}

      {activeSubSection === 'messaging' && (
        <MessagingExplorer
          selectedEventId={selectedItemId}
          onSelectEvent={(eventId) => onNavigateSubSection('messaging', eventId)}
          learningLevel={learningLevel}
          reducedMotion={reducedMotion}
          onOpenArchitectureComponent={onOpenArchitectureComponent}
        />
      )}

      {activeSubSection === 'database' && (
        <DatabaseFlowExplorer
          selectedDbFlowId={selectedItemId ?? DATABASE_INTERACTIONS[0].id}
          onSelectDbFlow={(dbFlowId) => onNavigateSubSection('database', dbFlowId)}
          learningLevel={learningLevel}
          onOpenSequence={(seqId) => onNavigateSubSection('sequences', seqId)}
        />
      )}

      {activeSubSection === 'lifecycle' && (
        <ExecutionLifecycleExplorer
          selectedStateId={selectedItemId ?? EXECUTION_STATES[0].id}
          onSelectState={(stateId) => onNavigateSubSection('lifecycle', stateId)}
          learningLevel={learningLevel}
          reducedMotion={reducedMotion}
          onOpenSequence={(seqId) => onNavigateSubSection('sequences', seqId)}
        />
      )}
    </div>
  );
};

export default DataFlowSection;
