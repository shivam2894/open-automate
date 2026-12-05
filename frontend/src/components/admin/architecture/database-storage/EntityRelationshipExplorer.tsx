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
import '@xyflow/react/dist/style.css';
import { GitFork, RotateCcw } from 'lucide-react';
import {
  DarkMiniMap,
  SMART_EDGE_TYPES,
  enhanceSmartEdges,
  useDraggableFlowState,
} from '../shared/SmartFlowPrimitives';
import type {
  DatabaseDomainId,
  DatabaseTable,
  ForeignKeyRelationship,
  Stage6SubSectionId,
} from '../../../../data/architecture-guide';

interface EntityRelationshipExplorerProps {
  tables: readonly DatabaseTable[];
  foreignKeys: readonly ForeignKeyRelationship[];
  onNavigateSubSection: (sub: Stage6SubSectionId, itemId?: string | null) => void;
}

const DOMAIN_OPTIONS: readonly DatabaseDomainId[] = [
  'Execution, Grid & Telemetry',
  'Identity & Security',
  'Projects, Suites & Datasets',
  'Artifacts & Traces',
  'Cluster, Messaging & Operations',
];

export const EntityRelationshipExplorer: React.FC<EntityRelationshipExplorerProps> = ({
  tables,
  foreignKeys,
  onNavigateSubSection,
}) => {
  const [selectedDomain, setSelectedDomain] = useState<DatabaseDomainId>(
    'Execution, Grid & Telemetry'
  );
  const [selectedTable, setSelectedTable] = useState<DatabaseTable | null>(null);
  const [selectedFk, setSelectedFk] = useState<ForeignKeyRelationship | null>(null);
  const [showTextualGraph, setShowTextualGraph] = useState(false);

  const domainTables = useMemo(
    () => tables.filter((t) => t.domain === selectedDomain),
    [tables, selectedDomain]
  );

  const domainTableSet = useMemo(() => new Set(domainTables.map((t) => t.name)), [domainTables]);

  const domainFks = useMemo(
    () =>
      foreignKeys.filter(
        (fk) => domainTableSet.has(fk.fromTable) && domainTableSet.has(fk.toTable)
      ),
    [foreignKeys, domainTableSet]
  );

  const crossDomainFks = useMemo(
    () =>
      foreignKeys.filter(
        (fk) =>
          (domainTableSet.has(fk.fromTable) && !domainTableSet.has(fk.toTable)) ||
          (!domainTableSet.has(fk.fromTable) && domainTableSet.has(fk.toTable))
      ),
    [foreignKeys, domainTableSet]
  );

  const computedNodes: Node[] = useMemo(() => {
    const cols = 3;
    return domainTables.map((table, index) => {
      const col = index % cols;
      const row = Math.floor(index / cols);
      const pkCols = table.columns.filter((c) => c.isPrimaryKey).map((c) => c.name);
      return {
        id: table.name,
        draggable: true,
        position: { x: col * 390, y: row * 220 },
        data: {
          label: `${table.name}\nPK: ${pkCols.join(', ') || 'id'}\n${table.columns.length} cols`,
        },
        style: {
          width: 248,
          borderRadius: 10,
          cursor: 'grab',
          border:
            selectedTable?.name === table.name
              ? '2px solid rgb(56 189 248)'
              : '1px solid rgb(51 65 85)',
          background: 'rgb(15 23 42)',
          color: 'rgb(226 232 240)',
          fontSize: 11,
          fontFamily: 'ui-monospace, SFMono-Regular, Menlo, monospace',
          whiteSpace: 'pre-line',
          padding: 12,
        },
      };
    });
  }, [domainTables, selectedTable]);

  const computedEdges: Edge[] = useMemo(
    () =>
      enhanceSmartEdges(
        domainFks.map((fk) => {
          const fullLabel = `${fk.fromColumn} → ${fk.toColumn}`;
          const isSel = selectedFk?.id === fk.id;
          return {
            id: fk.id,
            source: fk.fromTable,
            target: fk.toTable,
            label: fullLabel,
            animated: false,
            markerEnd: { type: MarkerType.ArrowClosed, color: isSel ? '#f59e0b' : '#38bdf8' },
            style: {
              stroke: isSel ? '#f59e0b' : '#38bdf8',
              strokeWidth: isSel ? 2.5 : 1.6,
            },
            data: {
              fullLabel,
              isSelected: isSel,
            },
          };
        }),
        { pathStyle: 'smoothstep' }
      ),
    [domainFks, selectedFk]
  );

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } =
    useDraggableFlowState(computedNodes, computedEdges, selectedDomain);

  return (
    <div className="space-y-4" data-testid="stage6-er-explorer">
      {/* Domain Filter Header */}
      <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <GitFork className="h-4 w-4 text-indigo-400" />
          <span className="text-sm font-semibold text-slate-100">
            Domain-Filtered ER Explorer
          </span>
          <span className="text-xs text-slate-400">
            ({domainTables.length} tables, {domainFks.length} intra-domain FKs, {crossDomainFks.length} cross-domain FKs)
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {DOMAIN_OPTIONS.map((domain) => (
            <button
              key={domain}
              type="button"
              onClick={() => {
                setSelectedDomain(domain);
                setSelectedTable(null);
                setSelectedFk(null);
              }}
              className={`rounded-lg px-2.5 py-1 text-xs font-medium transition-colors ${
                selectedDomain === domain
                  ? 'bg-indigo-500/20 border border-indigo-400/50 text-indigo-200'
                  : 'bg-slate-800/70 border border-slate-700 text-slate-300 hover:bg-slate-800'
              }`}
            >
              {domain}
            </button>
          ))}
          <button
            type="button"
            onClick={resetPositions}
            className="inline-flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-800/70 px-2.5 py-1 text-xs text-slate-200 hover:bg-slate-800"
          >
            <RotateCcw className="h-3 w-3" aria-hidden="true" />
            Reset Layout
          </button>
          <button
            type="button"
            onClick={() => setShowTextualGraph((v) => !v)}
            className="rounded-lg border border-slate-700 bg-slate-800/70 px-2.5 py-1 text-xs text-slate-200 hover:bg-slate-800"
          >
            {showTextualGraph ? 'Hide Textual ER' : 'Textual ER Equivalent'}
          </button>
        </div>
      </div>

      {/* Interactive React Flow Canvas */}
      <div className="h-[560px] rounded-xl border border-slate-700/80 bg-slate-950/90 overflow-hidden">
        <ReactFlow
          nodes={nodes}
          edges={edges}
          edgeTypes={SMART_EDGE_TYPES}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          nodesDraggable
          fitView
          minZoom={0.3}
          maxZoom={2}
          proOptions={{ hideAttribution: true }}
          onNodeClick={(_, node) => {
            const tbl = tables.find((t) => t.name === node.id) ?? null;
            setSelectedTable(tbl);
            setSelectedFk(null);
          }}
          onEdgeClick={(_, edge) => {
            const fk = foreignKeys.find((f) => f.id === edge.id) ?? null;
            setSelectedFk(fk);
            setSelectedTable(null);
          }}
        >
          <Background variant={BackgroundVariant.Dots} color="#334155" gap={22} size={1.2} />
          <Controls showInteractive={false} />
          <DarkMiniMap nodeColor={() => '#6366f1'} />
        </ReactFlow>
      </div>

      {/* Textual Equivalent for Accessibility & Non-Canvas Inspection */}
      {showTextualGraph && (
        <div className="rounded-xl border border-slate-700/80 bg-slate-950/70 p-4 text-xs text-slate-300 space-y-2">
          <div className="font-semibold text-slate-100">
            Textual ER Relationships — {selectedDomain}
          </div>
          <ul className="space-y-1 font-mono">
            {domainFks.map((fk) => (
              <li key={fk.id}>
                {fk.fromTable}.{fk.fromColumn} → {fk.toTable}.{fk.toColumn} ({fk.cardinality},{' '}
                {fk.enforcement})
              </li>
            ))}
          </ul>
          {crossDomainFks.length > 0 && (
            <>
              <div className="pt-2 font-semibold text-slate-200">
                Cross-Domain Foreign Keys ({crossDomainFks.length})
              </div>
              <ul className="space-y-1 font-mono text-slate-400">
                {crossDomainFks.map((fk) => (
                  <li key={fk.id}>
                    {fk.fromTable}.{fk.fromColumn} → {fk.toTable}.{fk.toColumn}
                  </li>
                ))}
              </ul>
            </>
          )}
        </div>
      )}

      {/* Selected Node or Edge Inspector */}
      {(selectedTable || selectedFk) && (
        <div className="rounded-xl border border-slate-700/80 bg-slate-900/70 p-4 space-y-2">
          {selectedTable && (
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <div className="font-mono text-sm font-semibold text-sky-300">
                  Table: {selectedTable.name}
                </div>
                <p className="text-xs text-slate-300 mt-1">{selectedTable.purpose}</p>
              </div>
              <button
                type="button"
                onClick={() => onNavigateSubSection('schema', selectedTable.name)}
                className="rounded-lg border border-sky-500/40 bg-sky-500/10 px-3 py-1.5 text-xs text-sky-300 hover:bg-sky-500/20"
              >
                Inspect {selectedTable.columns.length} Columns in Schema Explorer
              </button>
            </div>
          )}
          {selectedFk && (
            <div className="space-y-1">
              <div className="font-mono text-sm font-semibold text-amber-300">
                {selectedFk.fromTable}.{selectedFk.fromColumn} → {selectedFk.toTable}.
                {selectedFk.toColumn}
              </div>
              <div className="text-xs text-slate-300">
                Cardinality: <span className="font-mono">{selectedFk.cardinality}</span> • Enforcement:{' '}
                <span className="font-mono text-emerald-300">{selectedFk.enforcement}</span>
              </div>
              <div className="text-xs font-mono text-slate-400">{selectedFk.constraintSummary}</div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
