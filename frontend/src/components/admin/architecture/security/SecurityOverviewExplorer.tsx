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
import { Shield } from 'lucide-react';
import type {
  SecurityComponent,
  Stage7MetadataCounts,
  TrustBoundary,
  TrustBoundaryCategory,
} from '../../../../data/architecture-guide';
import { SourceRefList } from '../SourceRefList';

interface SecurityOverviewExplorerProps {
  components: readonly SecurityComponent[];
  boundaries: readonly TrustBoundary[];
  counts: Stage7MetadataCounts;
}

const CATEGORY_COLOR: Record<TrustBoundaryCategory, string> = {
  'authenticated-authorized': '#10b981',
  'authenticated-separate-authz': '#38bdf8',
  'internal-trusted': '#818cf8',
  'public-entry': '#f59e0b',
  'explicit-permit-all': '#94a3b8',
  'unverified-boundary': '#f43f5e',
};

export const SecurityOverviewExplorer: React.FC<SecurityOverviewExplorerProps> = ({
  components,
  boundaries,
  counts,
}) => {
  const [selectedBoundary, setSelectedBoundary] = useState<TrustBoundary | null>(
    boundaries[0] ?? null
  );
  const [showTextual, setShowTextual] = useState(false);

  const computedNodes: Node[] = useMemo(
    () =>
      components.map((comp, idx) => ({
        id: comp.id,
        draggable: true,
        position: { x: (idx % 4) * 340, y: Math.floor(idx / 4) * 200 },
        data: { label: `${comp.name}\n[${comp.trustZone}]` },
        style: {
          width: 245,
          borderRadius: 10,
          cursor: 'grab',
          border: '1px solid rgb(51 65 85)',
          background: 'rgb(15 23 42)',
          color: 'rgb(226 232 240)',
          fontSize: 11,
          whiteSpace: 'pre-line',
          padding: 12,
        },
      })),
    [components]
  );

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        boundaries.map((tb) => ({
          id: tb.id,
          source: tb.fromComponentId,
          target: tb.toComponentId,
          label: tb.category,
          markerEnd: { type: MarkerType.ArrowClosed, color: CATEGORY_COLOR[tb.category] },
          style: {
            stroke: CATEGORY_COLOR[tb.category],
            strokeWidth: selectedBoundary?.id === tb.id ? 2.5 : 1.6,
          },
          data: { fullLabel: tb.category, isSelected: selectedBoundary?.id === tb.id },
        })),
        { pathStyle: 'bezier' }
      ),
    [boundaries, selectedBoundary]
  );

  const { nodes, edges, onNodesChange, onEdgesChange } =
    useDraggableFlowState(computedNodes, computedEdges, 'security-overview');

  return (
    <div className="space-y-5" data-testid="stage7-overview-explorer">
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="space-y-1">
          <div className="inline-flex items-center gap-2 text-sm font-semibold text-slate-100">
            <Shield className="h-4 w-4 text-emerald-400" />
            Security Architecture &amp; Trust Boundaries ({counts.securityComponents} Components,{' '}
            {counts.trustBoundaries} Boundaries)
          </div>
          <p className="text-xs text-slate-400">
            Network location alone does not establish authorization. Inspect each boundary for
            authentication, authorization, and verification status.
          </p>
        </div>
        <button
          type="button"
          onClick={() => setShowTextual((v) => !v)}
          className="rounded-lg border border-slate-700 bg-slate-800/70 px-3 py-1.5 text-xs text-slate-200 hover:bg-slate-800"
        >
          {showTextual ? 'Hide Textual Map' : 'Textual Trust Map'}
        </button>
      </div>

      <div className="h-[480px] rounded-xl border border-slate-700/80 bg-slate-950/90 overflow-hidden">
        <ReactFlow
          nodes={nodes}
          edges={edges}
          edgeTypes={SMART_EDGE_TYPES}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          nodesDraggable
          fitView
          proOptions={{ hideAttribution: true }}
          onEdgeClick={(_, edge) => {
            const found = boundaries.find((b) => b.id === edge.id) ?? null;
            setSelectedBoundary(found);
          }}
        >
          <Background variant={BackgroundVariant.Dots} color="#334155" gap={22} size={1.2} />
          <Controls showInteractive={false} />
          <DarkMiniMap nodeColor={() => '#10b981'} />
        </ReactFlow>
      </div>

      {showTextual && (
        <div className="rounded-xl border border-slate-700/80 bg-slate-950/70 p-4 text-xs text-slate-300 space-y-1.5">
          <div className="font-semibold text-slate-100">Textual Trust Boundary Summary</div>
          <ul className="space-y-1 font-mono">
            {boundaries.map((b) => (
              <li key={b.id}>
                {b.fromComponentId} → {b.toComponentId} [{b.category}] — {b.status}
              </li>
            ))}
          </ul>
        </div>
      )}

      {selectedBoundary && (
        <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-3">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-mono text-sm font-semibold text-sky-300">
              {selectedBoundary.fromComponentId} → {selectedBoundary.toComponentId}
            </span>
            <span className="rounded-full border border-slate-700 bg-slate-800 px-2.5 py-0.5 text-xs text-slate-200">
              {selectedBoundary.status}
            </span>
          </div>
          <dl className="grid gap-2 sm:grid-cols-3 text-xs">
            <div className="rounded-lg bg-slate-950/60 p-2.5">
              <dt className="text-slate-400">Authentication</dt>
              <dd className="mt-0.5 text-slate-200">{selectedBoundary.authenticationMechanism}</dd>
            </div>
            <div className="rounded-lg bg-slate-950/60 p-2.5">
              <dt className="text-slate-400">Authorization</dt>
              <dd className="mt-0.5 text-slate-200">{selectedBoundary.authorizationMechanism}</dd>
            </div>
            <div className="rounded-lg bg-slate-950/60 p-2.5">
              <dt className="text-slate-400">Credential / Token Type</dt>
              <dd className="mt-0.5 font-mono text-amber-300">{selectedBoundary.credentialType}</dd>
            </div>
          </dl>
          <p className="text-xs text-slate-300">{selectedBoundary.notes}</p>
          <SourceRefList refs={selectedBoundary.sourceRefs} />
        </div>
      )}
    </div>
  );
};
