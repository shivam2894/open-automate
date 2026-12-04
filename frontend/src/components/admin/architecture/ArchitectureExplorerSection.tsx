import React, { Suspense, useMemo, useState } from 'react';
import { ListTree, Network } from 'lucide-react';
import { ds, TopCardHighlight } from '../../../styles/design-system';
import {
  ARCHITECTURE_COMPONENTS,
  ARCHITECTURE_RELATIONSHIPS,
  DIAGRAM_VIEWS,
  validateArchitectureMetadata,
  type DiagramViewId,
  type Stage4SubSectionId,
} from '../../../data/architecture-guide';
import { ArchitectureDetailsPanel } from './ArchitectureDetailsPanel';
import { ChunkErrorBoundary } from './ChunkErrorBoundary';
import { createRetryableLazy } from './retryableLazy';

const architectureFlowCanvasLazy = createRetryableLazy(
  () => import('./ArchitectureFlowCanvas')
);
const ArchitectureFlowCanvas = architectureFlowCanvasLazy.Component;

interface ArchitectureExplorerSectionProps {
  activeViewId: DiagramViewId;
  onChangeView: (viewId: DiagramViewId) => void;
  initialSelectedComponentId?: string | null;
  onOpenStage4?: (sub: Stage4SubSectionId, itemId?: string | null) => void;
}

export const ArchitectureExplorerSection: React.FC<ArchitectureExplorerSectionProps> = ({
  activeViewId,
  onChangeView,
  initialSelectedComponentId = null,
  onOpenStage4,
}) => {
  const [selectedComponentId, setSelectedComponentId] = useState<string | null>(
    initialSelectedComponentId
  );
  const [selectedRelationshipId, setSelectedRelationshipId] = useState<string | null>(null);
  const [displayMode, setDisplayMode] = useState<'diagram' | 'textual'>('diagram');

  const validation = useMemo(
    () =>
      validateArchitectureMetadata(
        ARCHITECTURE_COMPONENTS,
        ARCHITECTURE_RELATIONSHIPS,
        DIAGRAM_VIEWS
      ),
    []
  );

  const activeView = useMemo(
    () => DIAGRAM_VIEWS.find((v) => v.id === activeViewId) ?? DIAGRAM_VIEWS[0],
    [activeViewId]
  );

  const viewComponents = useMemo(() => {
    const idSet = new Set(activeView.nodes.map((n) => n.componentId));
    return ARCHITECTURE_COMPONENTS.filter((c) => idSet.has(c.id));
  }, [activeView]);

  const viewRelationships = useMemo(() => {
    const idSet = new Set(activeView.relationshipIds);
    return ARCHITECTURE_RELATIONSHIPS.filter((r) => idSet.has(r.id));
  }, [activeView]);

  const selectedComponent = useMemo(
    () => ARCHITECTURE_COMPONENTS.find((c) => c.id === selectedComponentId) ?? null,
    [selectedComponentId]
  );

  const selectedRelationship = useMemo(
    () => ARCHITECTURE_RELATIONSHIPS.find((r) => r.id === selectedRelationshipId) ?? null,
    [selectedRelationshipId]
  );

  const componentNameMap = useMemo(
    () => new Map(ARCHITECTURE_COMPONENTS.map((c) => [c.id, c.displayName])),
    []
  );

  const handleSelectComponent = (id: string) => {
    setSelectedRelationshipId(null);
    setSelectedComponentId(id);
  };

  const handleSelectRelationship = (id: string) => {
    setSelectedComponentId(null);
    setSelectedRelationshipId(id);
  };

  const handleClearSelection = () => {
    setSelectedComponentId(null);
    setSelectedRelationshipId(null);
  };

  const handleSwitchView = (viewId: DiagramViewId) => {
    onChangeView(viewId);
    setSelectedComponentId(null);
    setSelectedRelationshipId(null);
  };

  return (
    <section aria-labelledby="architecture-explorer-heading" className="space-y-5">
      {/* View Switcher & Metadata Header */}
      <div className={`${ds.card.base} p-5 space-y-4`}>
        <TopCardHighlight />
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="space-y-1">
            <p className={ds.typography.categoryPreHeader}>Three-View Architecture Explorer</p>
            <h2 id="architecture-explorer-heading" className={ds.typography.h2}>
              {activeView.title}
            </h2>
            <p className="text-xs font-medium text-cyan">{activeView.questionAnswered}</p>
            <p className={ds.typography.bodyMuted}>{activeView.description}</p>
          </div>

          <div className="flex items-center gap-2 shrink-0" role="group" aria-label="Explorer representation mode">
            <button
              type="button"
              onClick={() => setDisplayMode('diagram')}
              aria-pressed={displayMode === 'diagram'}
              className={displayMode === 'diagram' ? ds.button.primary : ds.button.secondary}
            >
              <Network className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Interactive Diagram</span>
            </button>
            <button
              type="button"
              onClick={() => setDisplayMode('textual')}
              aria-pressed={displayMode === 'textual'}
              className={displayMode === 'textual' ? ds.button.primary : ds.button.secondary}
            >
              <ListTree className="w-3.5 h-3.5" aria-hidden="true" />
              <span>Textual Equivalent</span>
            </button>
          </div>
        </div>

        {/* 3 View Tabs */}
        <div role="tablist" aria-label="Architecture Views" className="flex flex-wrap gap-2 pt-2 border-t border-border/60">
          {DIAGRAM_VIEWS.map((view) => {
            const isActive = view.id === activeView.id;
            return (
              <button
                key={view.id}
                type="button"
                role="tab"
                aria-selected={isActive}
                onClick={() => handleSwitchView(view.id)}
                className={`px-3.5 py-2 rounded-lg text-xs font-medium border transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                  isActive
                    ? 'border-primary/60 bg-primary/15 text-primary font-semibold'
                    : 'border-border/70 bg-surface/60 text-muted-foreground hover:text-foreground hover:border-input-strong'
                }`}
              >
                {view.title}
              </button>
            );
          })}
        </div>
      </div>

      {!validation.valid && (
        <div
          role="alert"
          className="rounded-xl border border-destructive/40 bg-destructive/10 p-4 text-xs text-destructive"
        >
          Architecture metadata validation failed: {validation.errors.join('; ')}
        </div>
      )}

      {/* Main Split: Diagram/Textual View + Details Inspector */}
      {validation.valid && (
        <div className="grid grid-cols-1 xl:grid-cols-12 gap-5 items-start">
          <div className="xl:col-span-8 space-y-4">
            {displayMode === 'diagram' && (
              <div className={`${ds.card.base} p-4`}>
                <ChunkErrorBoundary
                  sectionLabel="Interactive Architecture Canvas"
                  onRetry={architectureFlowCanvasLazy.reset}
                >
                  <Suspense
                    fallback={
                      <div className="h-[380px] sm:h-[520px] flex items-center justify-center text-xs font-mono text-muted-foreground">
                        Loading interactive architecture canvas...
                      </div>
                    }
                  >
                    <ArchitectureFlowCanvas
                      view={activeView}
                      components={ARCHITECTURE_COMPONENTS}
                      relationships={ARCHITECTURE_RELATIONSHIPS}
                      selectedComponentId={selectedComponentId}
                      selectedRelationshipId={selectedRelationshipId}
                      onSelectComponent={handleSelectComponent}
                      onSelectRelationship={handleSelectRelationship}
                      onClearSelection={handleClearSelection}
                    />
                  </Suspense>
                </ChunkErrorBoundary>
              </div>
            )}

            {/* Mandatory Accessible Textual Architecture Representation */}
            <section
              aria-labelledby="textual-architecture-heading"
              className={`${ds.card.base} p-5 space-y-4`}
            >
              <div className="flex items-center justify-between gap-2">
                <div>
                  <p className={ds.typography.categoryPreHeader}>Accessible Textual View</p>
                  <h3 id="textual-architecture-heading" className={ds.typography.h3}>
                    Components &amp; Verified Relationships ({viewComponents.length} nodes ·{' '}
                    {viewRelationships.length} connections)
                  </h3>
                </div>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                {viewComponents.map((comp) => {
                  const isSel = selectedComponentId === comp.id;
                  return (
                    <button
                      key={comp.id}
                      type="button"
                      onClick={() => handleSelectComponent(comp.id)}
                      aria-pressed={isSel}
                      className={`text-left rounded-xl border p-3 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                        isSel
                          ? 'border-primary bg-primary/10'
                          : 'border-border/70 bg-background/60 hover:border-input-strong'
                      }`}
                    >
                      <div className="flex items-center justify-between gap-2">
                        <span className="text-xs font-semibold text-foreground">
                          {comp.displayName}
                        </span>
                        <span className="font-mono text-[10px] text-cyan">{comp.kindLabel}</span>
                      </div>
                      <p className="text-[11px] text-muted-foreground mt-1 line-clamp-2">
                        {comp.description}
                      </p>
                      {comp.sourceRefs.length > 0 && (
                        <p className="font-mono text-[10px] text-muted-foreground/80 truncate mt-1.5">
                          Evidence: {comp.sourceRefs.map((r) => r.path).join(', ')}
                        </p>
                      )}
                    </button>
                  );
                })}
              </div>

              <div className="space-y-2 pt-2 border-t border-border/60">
                <p className={ds.typography.categoryPreHeader}>Relationships in This View</p>
                <div className="space-y-1.5">
                  {viewRelationships.map((rel) => {
                    const isSel = selectedRelationshipId === rel.id;
                    return (
                      <button
                        key={rel.id}
                        type="button"
                        onClick={() => handleSelectRelationship(rel.id)}
                        aria-pressed={isSel}
                        className={`w-full text-left rounded-lg border px-3 py-2 text-xs transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                          isSel
                            ? 'border-primary bg-primary/10'
                            : 'border-border/70 bg-background/60 hover:border-input-strong'
                        }`}
                      >
                        <span className="font-semibold text-foreground">
                          {componentNameMap.get(rel.fromComponentId) ?? rel.fromComponentId}
                        </span>{' '}
                        <span className="font-mono text-primary">→</span>{' '}
                        <span className="font-semibold text-foreground">
                          {componentNameMap.get(rel.toComponentId) ?? rel.toComponentId}
                        </span>{' '}
                        <span className="font-mono text-[11px] text-cyan">
                          [{rel.mechanism} · {rel.syncMode} · {rel.direction}]
                        </span>
                        <p className="text-[11px] text-muted-foreground mt-0.5">
                          {rel.description}
                        </p>
                        {rel.evidenceRefs.length > 0 && (
                          <p className="font-mono text-[10px] text-muted-foreground/80 truncate mt-1">
                            Evidence: {rel.evidenceRefs.map((r) => r.path).join(', ')}
                          </p>
                        )}
                      </button>
                    );
                  })}
                </div>
              </div>
            </section>
          </div>

          <div className="xl:col-span-4 xl:sticky xl:top-4">
            <ArchitectureDetailsPanel
              selectedComponent={selectedComponent}
              selectedRelationship={selectedRelationship}
              allComponents={ARCHITECTURE_COMPONENTS}
              allRelationships={ARCHITECTURE_RELATIONSHIPS}
              onSelectComponent={handleSelectComponent}
              onSelectRelationship={handleSelectRelationship}
              onSwitchView={handleSwitchView}
              onClearSelection={handleClearSelection}
              onOpenStage4={onOpenStage4}
            />
          </div>
        </div>
      )}
    </section>
  );
};
