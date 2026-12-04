import React, { useState } from 'react';
import { ArrowDown, CheckCircle2, FileCode2, HelpCircle, ListTree, Workflow } from 'lucide-react';
import { ds } from '../../../styles/design-system';
import type { FeatureImplementationNode } from '../../../data/architecture-guide';
import { SourceRefList } from './SourceRefList';

interface FeatureTraceFlowProps {
  featureName: string;
  nodes: readonly FeatureImplementationNode[];
}

export const FeatureTraceFlow: React.FC<FeatureTraceFlowProps> = ({
  featureName,
  nodes,
}) => {
  const [selectedNodeId, setSelectedNodeId] = useState<string>(nodes[0]?.id ?? '');
  const [mode, setMode] = useState<'trace' | 'textual'>('trace');

  const selectedNode = nodes.find((n) => n.id === selectedNodeId) ?? nodes[0] ?? null;

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <p className={ds.typography.categoryPreHeader}>B. Implementation Flow &amp; Trace</p>
          <h3 className={ds.typography.h3}>
            Layered Execution Trace ({nodes.length} verified steps)
          </h3>
        </div>

        <div className="flex items-center gap-2" role="group" aria-label="Trace representation mode">
          <button
            type="button"
            onClick={() => setMode('trace')}
            aria-pressed={mode === 'trace'}
            className={`${mode === 'trace' ? ds.button.primary : ds.button.secondary} min-h-[38px] active:scale-[0.98] transition-transform duration-150`}
          >
            <Workflow className="w-3.5 h-3.5" aria-hidden="true" />
            <span>Interactive Trace</span>
          </button>
          <button
            type="button"
            onClick={() => setMode('textual')}
            aria-pressed={mode === 'textual'}
            className={`${mode === 'textual' ? ds.button.primary : ds.button.secondary} min-h-[38px] active:scale-[0.98] transition-transform duration-150`}
          >
            <ListTree className="w-3.5 h-3.5" aria-hidden="true" />
            <span>Textual Trace</span>
          </button>
        </div>
      </div>

      {mode === 'trace' ? (
        <div className="grid grid-cols-1 lg:grid-cols-12 gap-4 items-start">
          <ol className="lg:col-span-7 space-y-2" aria-label={`${featureName} implementation layers`}>
            {nodes.map((node, index) => {
              const isSelected = selectedNode?.id === node.id;
              return (
                <li key={node.id} className="space-y-2">
                  <button
                    type="button"
                    onClick={() => setSelectedNodeId(node.id)}
                    aria-pressed={isSelected}
                    className={`w-full text-left rounded-xl border p-3.5 transition-colors duration-150 active:scale-[0.99] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary cursor-pointer ${
                      isSelected
                        ? 'border-primary bg-primary/10'
                        : 'border-border/70 bg-background/60 hover:border-input-strong'
                    }`}
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="font-mono text-[10.5px] uppercase tracking-wider text-cyan">
                        {String(index + 1).padStart(2, '0')} · {node.layerLabel}
                      </span>
                      <span className={node.evidenceStatus === 'verified' ? ds.badge.success : ds.badge.warning}>
                        {node.evidenceStatus === 'verified' ? (
                          <CheckCircle2 className="w-3 h-3" aria-hidden="true" />
                        ) : (
                          <HelpCircle className="w-3 h-3" aria-hidden="true" />
                        )}
                        <span>{node.evidenceStatus}</span>
                      </span>
                    </div>
                    <p className="text-sm font-semibold text-foreground mt-1">{node.title}</p>
                    <p className="text-xs text-muted-foreground mt-0.5 leading-relaxed">
                      {node.description}
                    </p>
                    <p className="font-mono text-[10.5px] text-primary/90 mt-1.5 inline-flex items-center gap-1">
                      <FileCode2 className="w-3 h-3" aria-hidden="true" />
                      <span>{node.sourceRefs.length} source reference(s)</span>
                    </p>
                  </button>

                  {index < nodes.length - 1 && (
                    <div className="flex justify-center" aria-hidden="true">
                      <ArrowDown className="w-4 h-4 text-muted-foreground/60" />
                    </div>
                  )}
                </li>
              );
            })}
          </ol>

          <aside
            aria-label="Selected implementation node details"
            aria-live="polite"
            className={`lg:col-span-5 ${ds.card.flat} p-4 space-y-3 lg:sticky lg:top-4`}
          >
            {selectedNode ? (
              <>
                <div className="space-y-1">
                  <span className={ds.badge.cyan}>{selectedNode.layerLabel}</span>
                  <h4 className="text-sm font-semibold text-foreground pt-1">
                    {selectedNode.title}
                  </h4>
                  <p className="text-xs text-muted-foreground leading-relaxed">
                    {selectedNode.description}
                  </p>
                </div>
                <div className="space-y-1.5 pt-2 border-t border-border/60">
                  <p className={ds.typography.categoryPreHeader}>Verified Source References</p>
                  <SourceRefList refs={selectedNode.sourceRefs} />
                </div>
              </>
            ) : (
              <p className="text-xs text-muted-foreground">
                Select a layer step to inspect its source references.
              </p>
            )}
          </aside>
        </div>
      ) : (
        <div
          aria-label="Textual implementation trace"
          className={`${ds.card.flat} p-4 space-y-3`}
        >
          <ol className="space-y-3">
            {nodes.map((node, index) => (
              <li
                key={node.id}
                className="rounded-lg border border-border/70 bg-background/50 p-3 space-y-1.5"
              >
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="text-xs font-semibold text-foreground">
                    Step {index + 1} ({node.layerLabel}): {node.title}
                  </span>
                  <span className="font-mono text-[10px] text-primary">
                    {node.evidenceStatus}
                  </span>
                </div>
                <p className="text-xs text-muted-foreground">{node.description}</p>
                <p className="font-mono text-[10.5px] text-cyan break-all">
                  Sources: {node.sourceRefs.map((r) => `${r.path}${r.symbol ? ` (${r.symbol})` : ''}`).join(' | ')}
                </p>
              </li>
            ))}
          </ol>
        </div>
      )}
    </div>
  );
};
