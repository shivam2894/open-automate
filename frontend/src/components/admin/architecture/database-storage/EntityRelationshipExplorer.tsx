import React, { useEffect, useMemo, useState } from 'react';
import {
  Background,
  BackgroundVariant,
  BaseEdge,
  Controls,
  EdgeLabelRenderer,
  Handle,
  Position,
  ReactFlow,
  getSmoothStepPath,
  type Edge,
  type EdgeProps,
  type EdgeTypes,
  type Node,
  type NodeProps,
  type NodeTypes,
} from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { GitFork, KeyRound, Link2, Maximize2, Minimize2, RotateCcw } from 'lucide-react';
import { DarkMiniMap, useDraggableFlowState } from '../shared/SmartFlowPrimitives';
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

function getCardinalityShortLabel(cardinality: ForeignKeyRelationship['cardinality']): string {
  if (cardinality === 'one-to-one') return '1 : 1';
  if (cardinality === 'many-to-many') return 'M : N';
  return 'N : 1';
}

function getCardinalityBadgeClasses(cardinality: ForeignKeyRelationship['cardinality']): string {
  if (cardinality === 'one-to-one') {
    return 'border-emerald-400/50 bg-emerald-500/15 text-emerald-800 dark:text-emerald-200';
  }
  if (cardinality === 'many-to-many') {
    return 'border-violet-400/50 bg-violet-500/15 text-violet-800 dark:text-violet-200';
  }
  return 'border-sky-400/50 bg-sky-500/15 text-sky-800 dark:text-sky-200';
}

interface ErTableNodeData extends Record<string, unknown> {
  table: DatabaseTable;
  isSelected: boolean;
  isFkRelated: boolean;
}

const ErTableNode: React.FC<NodeProps<Node<ErTableNodeData>>> = ({ data }) => {
  const { table, isSelected, isFkRelated } = data;

  const orderedCols = useMemo(() => {
    const pks = table.columns.filter((c) => c.isPrimaryKey);
    const fks = table.columns.filter((c) => !c.isPrimaryKey && c.isForeignKey);
    const uqs = table.columns.filter((c) => !c.isPrimaryKey && !c.isForeignKey && c.isUnique);
    const rest = table.columns.filter((c) => !c.isPrimaryKey && !c.isForeignKey && !c.isUnique);
    return [...pks, ...fks, ...uqs, ...rest];
  }, [table.columns]);

  const maxVisible = 8;
  const visibleCols = orderedCols.slice(0, maxVisible);
  const hiddenCount = orderedCols.length - visibleCols.length;

  return (
    <div
      className={`w-[290px] rounded-xl border bg-card/85 shadow-lg transition-colors text-left ${
        isSelected
          ? 'border-sky-400 ring-2 ring-sky-400/30'
          : isFkRelated
          ? 'border-amber-400/80 ring-1 ring-amber-400/30'
          : 'border-border hover:border-slate-500'
      }`}
    >
      <Handle
        type="target"
        position={Position.Left}
        className="!h-2.5 !w-2.5 !border-slate-900 !bg-sky-400"
      />
      <Handle
        type="source"
        position={Position.Right}
        className="!h-2.5 !w-2.5 !border-slate-900 !bg-sky-400"
      />

      {/* Entity Header */}
      <div className="flex items-center justify-between gap-2 rounded-t-xl border-b border-border bg-surface-raised/80 px-3 py-2">
        <span className="truncate font-mono text-xs font-bold text-foreground">{table.name}</span>
        <span className="shrink-0 rounded bg-card/85 px-1.5 py-0.5 font-mono text-[10px] text-foreground/85 border border-border">
          {table.columns.length} cols
        </span>
      </div>

      {/* Entity Attributes */}
      <div className="divide-y divide-border/60 px-2.5 py-1.5">
        {visibleCols.map((col) => (
          <div key={col.name} className="flex items-center justify-between gap-2 py-1 text-[10.5px]">
            <div className="flex min-w-0 items-center gap-1.5">
              {col.isPrimaryKey && (
                <span
                  title="Primary Key"
                  className="inline-flex items-center gap-0.5 rounded border border-amber-400/50 bg-amber-500/15 px-1 py-0.2 font-mono text-[9px] font-semibold text-amber-800 dark:text-amber-200"
                >
                  <KeyRound className="h-2.5 w-2.5" aria-hidden="true" />
                  PK
                </span>
              )}
              {col.isForeignKey && (
                <span
                  title={col.foreignKeyTarget ? `FK → ${col.foreignKeyTarget}` : 'Foreign Key'}
                  className="inline-flex items-center gap-0.5 rounded border border-cyan-400/50 bg-cyan-500/15 px-1 py-0.2 font-mono text-[9px] font-semibold text-cyan-800 dark:text-cyan-200"
                >
                  <Link2 className="h-2.5 w-2.5" aria-hidden="true" />
                  FK
                </span>
              )}
              {!col.isPrimaryKey && !col.isForeignKey && col.isUnique && (
                <span
                  title="Unique Constraint"
                  className="rounded border border-violet-400/40 bg-violet-500/15 px-1 py-0.2 font-mono text-[9px] font-semibold text-violet-800 dark:text-violet-200"
                >
                  UQ
                </span>
              )}
              <span className="truncate font-mono text-foreground">
                {col.name}
                {col.nullable ? <span className="text-muted-foreground">?</span> : null}
              </span>
            </div>
            <span className="shrink-0 font-mono text-[9.5px] text-muted-foreground">{col.dataType}</span>
          </div>
        ))}
        {hiddenCount > 0 && (
          <div className="pt-1 text-center font-mono text-[9.5px] text-muted-foreground">
            + {hiddenCount} more columns (click table to inspect)
          </div>
        )}
      </div>
    </div>
  );
};

interface ErCardinalityEdgeData extends Record<string, unknown> {
  fk: ForeignKeyRelationship;
  isSelected: boolean;
}

const ErCardinalityEdge: React.FC<EdgeProps<Edge<ErCardinalityEdgeData>>> = ({
  id,
  sourceX,
  sourceY,
  targetX,
  targetY,
  sourcePosition,
  targetPosition,
  data,
}) => {
  const fk = data?.fk;
  const isSelected = Boolean(data?.isSelected);
  const [edgePath, labelX, labelY] = getSmoothStepPath({
    sourceX,
    sourceY,
    sourcePosition,
    targetX,
    targetY,
    targetPosition,
    borderRadius: 12,
  });

  const strokeColor = isSelected ? '#f59e0b' : '#38bdf8';
  const suffix = isSelected ? 'sel' : 'def';
  const cardinality = fk?.cardinality ?? 'many-to-one';
  const markerStart =
    cardinality === 'one-to-one' ? `url(#er-one-start-${suffix})` : `url(#er-many-start-${suffix})`;
  const markerEnd =
    cardinality === 'many-to-many' ? `url(#er-many-end-${suffix})` : `url(#er-one-end-${suffix})`;
  const isDbEnforced = fk?.enforcement === 'database-enforced';

  return (
    <>
      <BaseEdge
        id={id}
        path={edgePath}
        markerStart={markerStart}
        markerEnd={markerEnd}
        style={{
          stroke: strokeColor,
          strokeWidth: isSelected ? 2.4 : 1.7,
          strokeDasharray: isDbEnforced ? undefined : '5 4',
        }}
      />
      {fk && (
        <EdgeLabelRenderer>
          <div
            style={{
              position: 'absolute',
              transform: `translate(-50%, -50%) translate(${labelX}px,${labelY}px)`,
              pointerEvents: 'all',
            }}
            className={`nodrag nopan flex items-center gap-1.5 rounded-md border px-2 py-0.5 font-mono text-[10px] shadow-md ${
              isSelected
                ? 'border-amber-400/70 bg-card text-amber-100'
                : 'border-border bg-card/85 text-foreground'
            }`}
          >
            <span
              className={`rounded border px-1 py-0 text-[9px] font-bold ${getCardinalityBadgeClasses(
                fk.cardinality
              )}`}
            >
              {getCardinalityShortLabel(fk.cardinality)}
            </span>
            <span>
              {fk.fromColumn} → {fk.toColumn}
            </span>
          </div>
        </EdgeLabelRenderer>
      )}
    </>
  );
};

const NODE_TYPES: NodeTypes = {
  erTable: ErTableNode,
};

const ER_EDGE_TYPES: EdgeTypes = {
  erCardinality: ErCardinalityEdge,
};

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
  const [isExpanded, setIsExpanded] = useState(false);

  useEffect(() => {
    if (!isExpanded) return;
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        setIsExpanded(false);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.body.style.overflow = prevOverflow;
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [isExpanded]);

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

  const computedNodes: Node<ErTableNodeData>[] = useMemo(() => {
    const cols = domainTables.length <= 6 ? 2 : 3;
    return domainTables.map((table, index) => {
      const col = index % cols;
      const row = Math.floor(index / cols);
      const isSelected = selectedTable?.name === table.name;
      const isFkRelated =
        Boolean(selectedFk) &&
        (selectedFk?.fromTable === table.name || selectedFk?.toTable === table.name);
      return {
        id: table.name,
        type: 'erTable',
        draggable: true,
        position: { x: col * 430, y: row * 320 },
        data: {
          table,
          isSelected,
          isFkRelated,
        },
      };
    });
  }, [domainTables, selectedTable, selectedFk]);

  const computedEdges: Edge<ErCardinalityEdgeData>[] = useMemo(
    () =>
      domainFks.map((fk) => ({
        id: fk.id,
        type: 'erCardinality',
        source: fk.fromTable,
        target: fk.toTable,
        data: {
          fk,
          isSelected: selectedFk?.id === fk.id,
        },
      })),
    [domainFks, selectedFk]
  );

  const { nodes, edges, onNodesChange, onEdgesChange, resetPositions } =
    useDraggableFlowState(computedNodes, computedEdges, selectedDomain);

  return (
    <div
      className={
        isExpanded
          ? 'fixed inset-0 z-50 flex flex-col gap-3 bg-surface/80 backdrop-blur-md p-4 overflow-hidden'
          : 'space-y-4'
      }
      role={isExpanded ? 'dialog' : undefined}
      aria-modal={isExpanded ? 'true' : undefined}
      aria-label={isExpanded ? 'Entity Relationship Diagram Fullscreen' : undefined}
      data-testid="stage6-er-explorer"
      data-er-expanded={isExpanded ? 'true' : 'false'}
    >
      {/* Domain Filter Header */}
      <div className="rounded-xl border border-border bg-card/85 p-3.5 flex flex-wrap items-center justify-between gap-3 shrink-0">
        <div className="flex items-center gap-2">
          <GitFork className="h-4 w-4 text-indigo-400" aria-hidden="true" />
          <span className="text-sm font-semibold text-foreground">
            Domain-Filtered ER Explorer
          </span>
          <span className="text-xs text-muted-foreground">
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
                  ? 'bg-indigo-500/20 border border-indigo-400/50 text-indigo-800 dark:text-indigo-200'
                  : 'bg-surface-raised/80 border border-border text-foreground/85 hover:bg-surface-raised'
              }`}
            >
              {domain}
            </button>
          ))}
          <button
            type="button"
            onClick={resetPositions}
            className="inline-flex items-center gap-1 rounded-lg border border-border bg-surface-raised/80 px-2.5 py-1 text-xs text-foreground hover:bg-surface-raised"
          >
            <RotateCcw className="h-3 w-3" aria-hidden="true" />
            Reset Layout
          </button>
          <button
            type="button"
            onClick={() => setShowTextualGraph((v) => !v)}
            className="rounded-lg border border-border bg-surface-raised/80 px-2.5 py-1 text-xs text-foreground hover:bg-surface-raised"
          >
            {showTextualGraph ? 'Hide Textual ER' : 'Textual ER Equivalent'}
          </button>
          <button
            type="button"
            onClick={() => setIsExpanded((v) => !v)}
            aria-expanded={isExpanded}
            className="inline-flex items-center gap-1.5 rounded-lg border border-sky-500/40 bg-sky-500/15 px-2.5 py-1 text-xs font-medium text-sky-800 dark:text-sky-200 hover:bg-sky-500/25"
          >
            {isExpanded ? (
              <>
                <Minimize2 className="h-3.5 w-3.5" aria-hidden="true" />
                Exit Fullscreen
              </>
            ) : (
              <>
                <Maximize2 className="h-3.5 w-3.5" aria-hidden="true" />
                Expand Fullscreen
              </>
            )}
          </button>
        </div>
      </div>

      {/* Crow's-Foot Notation Legend */}
      <div
        data-testid="er-cardinality-legend"
        className="rounded-xl border border-border bg-card/85 px-3.5 py-2 flex flex-wrap items-center gap-x-5 gap-y-1.5 text-[11px] text-foreground/85 shrink-0"
      >
        <span className="font-mono text-[10px] uppercase tracking-wider text-muted-foreground font-semibold">
          ER Notation
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="rounded border border-emerald-400/50 bg-emerald-500/15 px-1.5 py-0 font-mono text-[10px] font-bold text-emerald-800 dark:text-emerald-200">
            1 : 1
          </span>
          One-to-One
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="rounded border border-sky-400/50 bg-sky-500/15 px-1.5 py-0 font-mono text-[10px] font-bold text-sky-800 dark:text-sky-200">
            N : 1
          </span>
          Many-to-One (Crow&apos;s-Foot ⋔ → Bar |)
        </span>
        <span className="inline-flex items-center gap-1.5">
          <span className="rounded border border-violet-400/50 bg-violet-500/15 px-1.5 py-0 font-mono text-[10px] font-bold text-violet-800 dark:text-violet-200">
            M : N
          </span>
          Many-to-Many
        </span>
        <span className="inline-flex items-center gap-1.5 text-muted-foreground">
          <span className="inline-block w-5 border-t-2 border-sky-400" /> DB FK
        </span>
        <span className="inline-flex items-center gap-1.5 text-muted-foreground">
          <span className="inline-block w-5 border-t-2 border-dashed border-sky-400" /> App / Inferred
        </span>
      </div>

      {/* Interactive React Flow Canvas */}
      <div
        className={
          isExpanded
            ? 'flex-1 min-h-0 rounded-xl border border-border bg-surface/80 overflow-hidden relative'
            : 'h-[620px] rounded-xl border border-border bg-surface/80 overflow-hidden relative'
        }
      >
        <ReactFlow
          nodes={nodes}
          edges={edges}
          nodeTypes={NODE_TYPES}
          edgeTypes={ER_EDGE_TYPES}
          onNodesChange={onNodesChange}
          onEdgesChange={onEdgesChange}
          nodesDraggable
          fitView
          minZoom={0.25}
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
          {/* Crow's-Foot SVG Markers */}
          <svg style={{ position: 'absolute', width: 0, height: 0 }} aria-hidden="true">
            <defs>
              {[
                { suffix: 'def', color: '#38bdf8' },
                { suffix: 'sel', color: '#f59e0b' },
              ].map(({ suffix, color }) => (
                <React.Fragment key={suffix}>
                  <marker
                    id={`er-one-start-${suffix}`}
                    viewBox="0 0 12 12"
                    refX="3"
                    refY="6"
                    markerWidth="10"
                    markerHeight="10"
                    orient="auto"
                  >
                    <line x1="6" y1="2" x2="6" y2="10" stroke={color} strokeWidth="1.8" />
                  </marker>
                  <marker
                    id={`er-one-end-${suffix}`}
                    viewBox="0 0 12 12"
                    refX="9"
                    refY="6"
                    markerWidth="10"
                    markerHeight="10"
                    orient="auto"
                  >
                    <line x1="6" y1="2" x2="6" y2="10" stroke={color} strokeWidth="1.8" />
                  </marker>
                  <marker
                    id={`er-many-start-${suffix}`}
                    viewBox="0 0 14 14"
                    refX="2"
                    refY="7"
                    markerWidth="12"
                    markerHeight="12"
                    orient="auto"
                  >
                    <path d="M 12 2 L 2 7 L 12 12 M 2 7 L 12 7" fill="none" stroke={color} strokeWidth="1.6" />
                  </marker>
                  <marker
                    id={`er-many-end-${suffix}`}
                    viewBox="0 0 14 14"
                    refX="12"
                    refY="7"
                    markerWidth="12"
                    markerHeight="12"
                    orient="auto"
                  >
                    <path d="M 2 2 L 12 7 L 2 12 M 12 7 L 2 7" fill="none" stroke={color} strokeWidth="1.6" />
                  </marker>
                </React.Fragment>
              ))}
            </defs>
          </svg>
          <Background variant={BackgroundVariant.Dots} color="#334155" gap={22} size={1.2} />
          <Controls showInteractive={false} />
          <DarkMiniMap nodeColor={() => '#6366f1'} />
        </ReactFlow>
      </div>

      {/* Textual Equivalent for Accessibility & Non-Canvas Inspection */}
      {showTextualGraph && (
        <div className="rounded-xl border border-border bg-surface/80 p-4 text-xs text-foreground/85 space-y-2 max-h-56 overflow-y-auto shrink-0">
          <div className="font-semibold text-foreground">
            Textual ER Relationships — {selectedDomain}
          </div>
          <ul className="space-y-1 font-mono">
            {domainFks.map((fk) => (
              <li key={fk.id}>
                [{getCardinalityShortLabel(fk.cardinality)}] {fk.fromTable}.{fk.fromColumn} →{' '}
                {fk.toTable}.{fk.toColumn} ({fk.cardinality}, {fk.enforcement})
              </li>
            ))}
          </ul>
          {crossDomainFks.length > 0 && (
            <>
              <div className="pt-2 font-semibold text-foreground">
                Cross-Domain Foreign Keys ({crossDomainFks.length})
              </div>
              <ul className="space-y-1 font-mono text-muted-foreground">
                {crossDomainFks.map((fk) => (
                  <li key={fk.id}>
                    [{getCardinalityShortLabel(fk.cardinality)}] {fk.fromTable}.{fk.fromColumn} →{' '}
                    {fk.toTable}.{fk.toColumn}
                  </li>
                ))}
              </ul>
            </>
          )}
        </div>
      )}

      {/* Selected Node or Edge Inspector */}
      {(selectedTable || selectedFk) && (
        <div className="rounded-xl border border-border bg-card/85 p-4 space-y-2 shrink-0">
          {selectedTable && (
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <div className="font-mono text-sm font-semibold text-sky-700 dark:text-sky-300">
                  Table: {selectedTable.name}
                </div>
                <p className="text-xs text-foreground/85 mt-1">{selectedTable.purpose}</p>
              </div>
              <button
                type="button"
                onClick={() => {
                  setIsExpanded(false);
                  onNavigateSubSection('schema', selectedTable.name);
                }}
                className="rounded-lg border border-sky-500/40 bg-sky-500/10 px-3 py-1.5 text-xs text-sky-700 dark:text-sky-300 hover:bg-sky-500/20"
              >
                Inspect {selectedTable.columns.length} Columns in Schema Explorer
              </button>
            </div>
          )}
          {selectedFk && (
            <div className="space-y-1">
              <div className="flex flex-wrap items-center gap-2 font-mono text-sm font-semibold text-amber-700 dark:text-amber-300">
                <span
                  className={`rounded border px-1.5 py-0.5 text-[10px] font-bold ${getCardinalityBadgeClasses(
                    selectedFk.cardinality
                  )}`}
                >
                  {getCardinalityShortLabel(selectedFk.cardinality)}
                </span>
                <span>
                  {selectedFk.fromTable}.{selectedFk.fromColumn} → {selectedFk.toTable}.
                  {selectedFk.toColumn}
                </span>
              </div>
              <div className="text-xs text-foreground/85">
                Cardinality: <span className="font-mono">{selectedFk.cardinality}</span> • Enforcement:{' '}
                <span className="font-mono text-emerald-700 dark:text-emerald-300">{selectedFk.enforcement}</span>
              </div>
              <div className="text-xs font-mono text-muted-foreground">{selectedFk.constraintSummary}</div>
            </div>
          )}
        </div>
      )}
    </div>
  );
};
