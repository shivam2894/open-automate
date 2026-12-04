import React from 'react';
import { ArrowLeftRight, CheckCircle2, Info, X } from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import {
  DATA_FLOWS,
  type ArchitectureComponent,
  type DiagramViewId,
  type Relationship,
  type Stage4SubSectionId,
} from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface ArchitectureDetailsPanelProps {
  selectedComponent: ArchitectureComponent | null;
  selectedRelationship: Relationship | null;
  allComponents: readonly ArchitectureComponent[];
  allRelationships: readonly Relationship[];
  onSelectComponent: (componentId: string) => void;
  onSelectRelationship: (relationshipId: string) => void;
  onSwitchView: (viewId: DiagramViewId) => void;
  onClearSelection: () => void;
  onOpenStage4?: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

export const ArchitectureDetailsPanel: React.FC<ArchitectureDetailsPanelProps> = ({
  selectedComponent,
  selectedRelationship,
  allComponents,
  allRelationships,
  onSelectComponent,
  onSelectRelationship,
  onSwitchView,
  onClearSelection,
  onOpenStage4,
}) => {
  const componentNameById = new Map(allComponents.map((c) => [c.id, c.displayName]));

  if (!selectedComponent && !selectedRelationship) {
    return (
      <aside
        aria-label="Architecture item inspector"
        className={`${ds.card.base} p-5 space-y-2`}
      >
        <TopCardHighlight />
        <div className="flex items-center gap-2 text-xs font-semibold text-foreground">
          <Info className="w-4 h-4 text-cyan" aria-hidden="true" />
          <span>Inspector Panel</span>
        </div>
        <p className="text-xs text-muted-foreground leading-relaxed">
          Select any node or connection in the diagram—or choose an item from the accessible textual
          architecture list—to inspect responsibilities, interfaces, communication mechanisms, and
          pinned GitHub source references.
        </p>
      </aside>
    );
  }

  if (selectedRelationship) {
    const fromName =
      componentNameById.get(selectedRelationship.fromComponentId) ??
      selectedRelationship.fromComponentId;
    const toName =
      componentNameById.get(selectedRelationship.toComponentId) ??
      selectedRelationship.toComponentId;

    return (
      <aside
        aria-label="Relationship details"
        aria-live="polite"
        className={`${ds.card.base} p-5 space-y-4`}
      >
        <TopCardHighlight />
        <div className="flex items-start justify-between gap-2">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className={ds.badge.cyan}>{selectedRelationship.kind}</span>
              <span className={ds.badge.tech}>{selectedRelationship.syncMode}</span>
              <span className={ds.badge.success}>
                <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                <span>{selectedRelationship.evidenceStatus}</span>
              </span>
            </div>
            <h3 className="text-sm font-semibold text-foreground pt-1 flex items-center gap-1.5 flex-wrap">
              <span>{fromName}</span>
              <ArrowLeftRight className="w-3.5 h-3.5 text-primary" aria-hidden="true" />
              <span>{toName}</span>
            </h3>
          </div>
          <button
            type="button"
            onClick={onClearSelection}
            className={ds.button.icon}
            aria-label="Clear selection"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="space-y-1">
          <p className={ds.typography.categoryPreHeader}>Mechanism</p>
          <p className="font-mono text-xs text-primary">{selectedRelationship.mechanism}</p>
        </div>

        <div className="space-y-1">
          <p className={ds.typography.categoryPreHeader}>Direction &amp; Purpose</p>
          <p className="text-xs text-muted-foreground leading-relaxed">
            <span className="font-mono text-foreground">{selectedRelationship.direction}</span> —{' '}
            {selectedRelationship.description}
          </p>
        </div>

        <div className="space-y-1.5">
          <p className={ds.typography.categoryPreHeader}>Supporting Evidence</p>
          <SourceRefList refs={selectedRelationship.evidenceRefs} />
        </div>
      </aside>
    );
  }

  const comp = selectedComponent!;
  const incoming = allRelationships.filter((r) => r.toComponentId === comp.id);
  const outgoing = allRelationships.filter((r) => r.fromComponentId === comp.id);

  return (
    <aside
      aria-label="Component details"
      aria-live="polite"
      className={`${ds.card.base} p-5 space-y-4`}
    >
      <TopCardHighlight />
      <div className="flex items-start justify-between gap-2">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center gap-1.5">
            <span className={ds.badge.cyan}>{comp.kindLabel}</span>
            <span className={ds.badge.success}>
              <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
              <span>{comp.evidenceStatus}</span>
            </span>
          </div>
          <h3 className="text-base font-semibold text-foreground pt-1">{comp.displayName}</h3>
        </div>
        <button
          type="button"
          onClick={onClearSelection}
          className={ds.button.icon}
          aria-label="Clear selection"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      <p className="text-xs text-muted-foreground leading-relaxed">{comp.description}</p>

      <div className="space-y-1.5">
        <p className={ds.typography.categoryPreHeader}>Responsibilities</p>
        <ul className="space-y-1 text-xs text-foreground/90 list-disc pl-4">
          {comp.responsibilities.map((r) => (
            <li key={r}>{r}</li>
          ))}
        </ul>
      </div>

      {comp.interfaces && comp.interfaces.length > 0 && (
        <div className="space-y-1.5">
          <p className={ds.typography.categoryPreHeader}>Interfaces &amp; Ports</p>
          <div className="flex flex-wrap gap-1.5">
            {comp.interfaces.map((iface) => (
              <code key={iface} className={ds.typography.codeSnippet}>
                {iface}
              </code>
            ))}
          </div>
        </div>
      )}

      {(incoming.length > 0 || outgoing.length > 0) && (
        <div className="space-y-2">
          <p className={ds.typography.categoryPreHeader}>Verified Connections</p>
          <div className="space-y-1.5">
            {outgoing.map((rel) => (
              <button
                key={rel.id}
                type="button"
                onClick={() => onSelectRelationship(rel.id)}
                className="w-full text-left rounded-lg border border-border/70 bg-background/60 px-2.5 py-1.5 text-xs hover:border-primary/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                <span className="font-mono text-primary">→</span>{' '}
                <span className="font-medium text-foreground">
                  {componentNameById.get(rel.toComponentId) ?? rel.toComponentId}
                </span>{' '}
                <span className="font-mono text-[11px] text-muted-foreground">
                  ({rel.mechanism})
                </span>
              </button>
            ))}
            {incoming.map((rel) => (
              <button
                key={rel.id}
                type="button"
                onClick={() => onSelectRelationship(rel.id)}
                className="w-full text-left rounded-lg border border-border/70 bg-background/60 px-2.5 py-1.5 text-xs hover:border-primary/50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer"
              >
                <span className="font-mono text-cyan">←</span>{' '}
                <span className="font-medium text-foreground">
                  {componentNameById.get(rel.fromComponentId) ?? rel.fromComponentId}
                </span>{' '}
                <span className="font-mono text-[11px] text-muted-foreground">
                  ({rel.mechanism})
                </span>
              </button>
            ))}
          </div>
        </div>
      )}

      {comp.viewIds.length > 1 && (
        <div className="space-y-1.5">
          <p className={ds.typography.categoryPreHeader}>Appears in Views</p>
          <div className="flex flex-wrap gap-1.5">
            {comp.viewIds.map((v) => (
              <button
                key={v}
                type="button"
                onClick={() => {
                  onSwitchView(v);
                  onSelectComponent(comp.id);
                }}
                className={ds.button.outline}
              >
                {v}
              </button>
            ))}
          </div>
        </div>
      )}

      {onOpenStage4 && (
        (() => {
          const matchingFlows = DATA_FLOWS.filter((df) =>
            df.nodes.some((n) => n.componentId === comp.id)
          );
          if (matchingFlows.length === 0) return null;
          return (
            <div className="space-y-1.5">
              <p className={ds.typography.categoryPreHeader}>Runtime Data Flows</p>
              <div className="flex flex-wrap gap-1.5">
                {matchingFlows.map((df) => (
                  <button
                    key={df.id}
                    type="button"
                    onClick={() => onOpenStage4('data-flows', df.id)}
                    className={ds.button.outline}
                  >
                    {df.title}
                  </button>
                ))}
              </div>
            </div>
          );
        })()
      )}

      <div className="space-y-1.5">
        <p className={ds.typography.categoryPreHeader}>Source References</p>
        <SourceRefList refs={comp.sourceRefs} />
      </div>
    </aside>
  );
};
