import React, { useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  ReactFlow,
  type Edge,
  type Node,
} from '@xyflow/react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
  useDraggableFlowState,
} from '../shared/SmartFlowPrimitives';
import '@xyflow/react/dist/style.css';
import { Network } from 'lucide-react';
import type { ConfigurationEntry } from '../../../../data/architecture-guide';

interface ConfigDependencyGraphExplorerProps {
  entries: readonly ConfigurationEntry[];
}

export const ConfigDependencyGraphExplorer: React.FC<ConfigDependencyGraphExplorerProps> = ({
  entries,
}) => {
  const [selectedId, setSelectedId] = useState<string>(entries[0]?.id ?? '');
  const [showTextual, setShowTextual] = useState(false);

  const selected = entries.find((e) => e.id === selectedId) ?? entries[0];

  const { nodes: computedNodes, edges: computedEdges } = useMemo(() => {
    if (!selected) return { nodes: [], edges: [] };
    const upstream = selected.dependencies
      .map((id) => entries.find((e) => e.id === id))
      .filter((x): x is ConfigurationEntry => Boolean(x));
    const downstream = entries.filter((e) => e.dependencies.includes(selected.id));

    const n: Node[] = [];
    const e: Edge[] = [];

    upstream.forEach((u, idx) => {
      n.push({
        id: u.id,
        draggable: true,
        position: { x: 40, y: idx * 120 },
        data: { label: `Upstream: ${u.key}` },
        style: { width: 260, borderRadius: 8, cursor: 'grab', background: 'var(--card)', color: 'var(--card-foreground)', border: '1px solid var(--border)', fontSize: 11, padding: 10 },
      });
      e.push({
        id: `${u.id}->${selected.id}`,
        source: u.id,
        target: selected.id,
        markerEnd: { type: MarkerType.ArrowClosed, color: '#38bdf8' },
        style: { stroke: '#38bdf8' },
      });
    });

    n.push({
      id: selected.id,
      draggable: true,
      position: { x: 390, y: 80 },
      data: { label: `${selected.key}\n(${selected.component})` },
      style: { width: 290, borderRadius: 10, cursor: 'grab', background: 'rgba(14, 165, 233, 0.14)', color: 'var(--card-foreground)', border: '2px solid #0ea5e9', fontSize: 11, whiteSpace: 'pre-line', padding: 12 },
    });

    downstream.forEach((d, idx) => {
      n.push({
        id: d.id,
        draggable: true,
        position: { x: 760, y: idx * 120 },
        data: { label: `Downstream: ${d.key}` },
        style: { width: 260, borderRadius: 8, cursor: 'grab', background: 'var(--card)', color: 'var(--card-foreground)', border: '1px solid #10b981', fontSize: 11, padding: 10 },
      });
      e.push({
        id: `${selected.id}->${d.id}`,
        source: selected.id,
        target: d.id,
        markerEnd: { type: MarkerType.ArrowClosed, color: '#10b981' },
        style: { stroke: '#10b981' },
      });
    });

    return { nodes: n, edges: enhanceSmartEdges(e, { pathStyle: 'bezier' }) };
  }, [entries, selected]);

  const { nodes, edges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(computedNodes, computedEdges, selectedId);

  return (
    <div className="space-y-4" data-testid="stage8-dependency-graph">
      <div className="rounded-xl border border-border bg-card/85 p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <Network className="h-4 w-4 text-emerald-400" />
          <span className="text-sm font-semibold text-foreground">
            Configuration Dependency &amp; Impact Graph
          </span>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          <select
            value={selectedId}
            onChange={(e) => setSelectedId(e.target.value)}
            aria-label="Select configuration for dependency graph"
            className="rounded-lg border border-border bg-surface/80 px-3 py-1.5 text-xs text-foreground"
          >
            {entries.map((e) => (
              <option key={e.id} value={e.id}>
                {e.key} ({e.productArea})
              </option>
            ))}
          </select>
          <button
            type="button"
            onClick={() => setShowTextual((v) => !v)}
            className="rounded-lg border border-border bg-surface-raised/80 px-3 py-1.5 text-xs text-foreground hover:bg-surface-raised"
          >
            {showTextual ? 'Hide Textual Graph' : 'Textual Dependency Equivalent'}
          </button>
        </div>
      </div>

      <div className="h-[400px] rounded-xl border border-border bg-surface/80 overflow-hidden">
        <ReactFlow
          nodes={nodes}
          edges={edges}
          edgeTypes={SMART_EDGE_TYPES}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          nodesDraggable
          fitView
          proOptions={{ hideAttribution: true }}
        >
          <Background variant={BackgroundVariant.Dots} color="#334155" gap={22} size={1.2} />
          <Controls showInteractive={false} />
          <DarkMiniMap />
        </ReactFlow>
      </div>

      {showTextual && selected && (
        <div className="rounded-xl border border-border bg-surface/80 p-4 text-xs text-foreground/85 space-y-1.5">
          <div className="font-semibold text-foreground">
            Textual Dependency Summary — {selected.key}
          </div>
          <div>
            Upstream Dependencies:{' '}
            <span className="font-mono text-sky-700 dark:text-sky-300">
              {selected.dependencies.length > 0 ? selected.dependencies.join(', ') : 'None'}
            </span>
          </div>
          <div>
            Consuming Component: <span className="font-mono">{selected.component}</span>
          </div>
          <div>
            Restart/Rebuild Required:{' '}
            <span className="font-mono">{selected.restartRequired ? 'Yes' : 'No'}</span>
          </div>
        </div>
      )}
    </div>
  );
};
