import React, { useCallback, useEffect, useRef, useState } from 'react';
import {
  BaseEdge,
  EdgeLabelRenderer,
  MiniMap,
  getBezierPath,
  getSmoothStepPath,
  useEdgesState,
  useNodesState,
  type Edge,
  type EdgeProps,
  type Node,
} from '@xyflow/react';
import '@xyflow/react/dist/style.css';

export interface SmartEdgeData extends Record<string, unknown> {
  fullLabel?: string;
  shortLabel?: string;
  pathStyle?: 'bezier' | 'smoothstep';
  staggerIndex?: number;
  staggerTotal?: number;
  isSelected?: boolean;
}

function truncatePill(text: string, maxLen = 24): string {
  const clean = text.trim();
  if (clean.length <= maxLen) return clean;
  return `${clean.slice(0, maxLen - 1)}…`;
}

/**
 * Custom React Flow edge with EdgeLabelRenderer:
 * - Renders a compact, high-contrast pill staggered to avoid colliding with sibling edges.
 * - Expands to show the full relationship/FK/protocol label on hover or selection.
 */
export const SmartFlowEdge: React.FC<EdgeProps<Edge<SmartEdgeData>>> = ({
  id,
  sourceX,
  sourceY,
  targetX,
  targetY,
  sourcePosition,
  targetPosition,
  style,
  markerEnd,
  label,
  selected,
  data,
}) => {
  const [hovered, setHovered] = useState(false);

  const pathStyle = data?.pathStyle ?? 'bezier';
  const staggerIndex = typeof data?.staggerIndex === 'number' ? data.staggerIndex : 0;
  const staggerTotal = typeof data?.staggerTotal === 'number' ? data.staggerTotal : 1;

  // Offset curvature slightly for parallel edges so paths separate visually
  const parallelOffset =
    staggerTotal > 1 ? (staggerIndex - (staggerTotal - 1) / 2) * 0.16 : 0;

  const [edgePath, labelX, labelY] =
    pathStyle === 'smoothstep'
      ? getSmoothStepPath({
          sourceX,
          sourceY,
          sourcePosition,
          targetX,
          targetY,
          targetPosition,
          borderRadius: 14,
          offset: 26 + staggerIndex * 14,
        })
      : getBezierPath({
          sourceX,
          sourceY,
          sourcePosition,
          targetX,
          targetY,
          targetPosition,
          curvature: 0.28 + Math.abs(parallelOffset),
        });

  const rawLabel =
    (typeof data?.fullLabel === 'string' && data.fullLabel) ||
    (typeof label === 'string' ? label : '');
  const shortLabel =
    (typeof data?.shortLabel === 'string' && data.shortLabel) ||
    truncatePill(rawLabel, 22);

  const isHighlighted = Boolean(selected || data?.isSelected || hovered);
  const displayText = isHighlighted ? rawLabel : shortLabel;

  // Stagger label vertically/horizontally when multiple edges occupy the same corridor
  const dy = staggerTotal > 1 ? (staggerIndex - (staggerTotal - 1) / 2) * 24 : 0;
  const dx = staggerTotal > 1 ? ((staggerIndex % 2 === 0 ? -1 : 1) * 14) : 0;

  return (
    <>
      <BaseEdge
        id={id}
        path={edgePath}
        markerEnd={markerEnd}
        interactionWidth={22}
        style={{
          ...style,
          strokeWidth: isHighlighted ? 2.6 : (style?.strokeWidth ?? 1.6),
          opacity: isHighlighted ? 1 : 0.85,
          transition: 'stroke-width 120ms ease, opacity 120ms ease',
        }}
      />
      {rawLabel && (
        <EdgeLabelRenderer>
          <div
            onMouseEnter={() => setHovered(true)}
            onMouseLeave={() => setHovered(false)}
            style={{
              position: 'absolute',
              transform: `translate(-50%, -50%) translate(${labelX + dx}px, ${labelY + dy}px)`,
              zIndex: isHighlighted ? 1000 : 20,
              pointerEvents: 'all',
            }}
            className="nodrag nopan"
          >
            <div
              title={rawLabel}
              className={`rounded-md border font-mono leading-tight transition-all duration-150 select-none ${
                isHighlighted
                  ? 'max-w-[320px] whitespace-normal break-words border-emerald-400/80 bg-surface/80 px-2.5 py-1.5 text-[11px] font-semibold text-emerald-800 dark:text-emerald-200 shadow-xl ring-2 ring-emerald-500/25'
                  : 'max-w-[175px] truncate border-border bg-surface/80 px-2 py-0.5 text-[10px] font-medium text-foreground shadow-sm hover:border-cyan-400/70'
              }`}
            >
              {displayText}
            </div>
          </div>
        </EdgeLabelRenderer>
      )}
    </>
  );
};

export const SMART_EDGE_TYPES = {
  smart: SmartFlowEdge,
};

/**
 * Enhances a list of React Flow edges to use SmartFlowEdge with automatic
 * parallel-corridor label staggering and hover/click full-label expansion.
 */
export function enhanceSmartEdges<T extends Edge>(
  edges: T[],
  options?: { pathStyle?: 'bezier' | 'smoothstep' }
): Edge[] {
  const pairCounts = new Map<string, number>();
  const pairSeen = new Map<string, number>();

  for (const edge of edges) {
    const key = [edge.source, edge.target].sort().join('::');
    pairCounts.set(key, (pairCounts.get(key) ?? 0) + 1);
  }

  return edges.map((edge, idx) => {
    const key = [edge.source, edge.target].sort().join('::');
    const total = pairCounts.get(key) ?? 1;
    const seen = pairSeen.get(key) ?? 0;
    pairSeen.set(key, seen + 1);

    const existingData = (edge.data ?? {}) as Record<string, unknown>;
    const fullLabel =
      (typeof existingData.fullLabel === 'string' && existingData.fullLabel) ||
      (typeof edge.label === 'string' ? edge.label : '');

    // Spread labels slightly even for distinct nearby pairs in dense graphs
    const staggerIndex = total > 1 ? seen : idx % 2;
    const staggerTotal = total > 1 ? total : edges.length > 6 ? 2 : 1;

    return {
      ...edge,
      type: 'smart',
      data: {
        ...existingData,
        fullLabel,
        shortLabel:
          typeof existingData.shortLabel === 'string'
            ? existingData.shortLabel
            : truncatePill(fullLabel, 22),
        pathStyle:
          (existingData.pathStyle as 'bezier' | 'smoothstep' | undefined) ??
          options?.pathStyle ??
          'bezier',
        staggerIndex,
        staggerTotal,
      },
    };
  });
}

/**
 * Provides full React Flow node dragging (via useNodesState/onNodesChange) while
 * keeping node data/selection synced and preserving user-dragged positions until
 * the diagram layoutKey changes or resetPositions() is called.
 */
export function useDraggableFlowState<N extends Node, E extends Edge>(
  computedNodes: N[],
  computedEdges: E[],
  layoutKey: string | number = 'default'
) {
  const [nodes, setNodes, onNodesChange] = useNodesState<N>(computedNodes);
  const [edges, setEdges, onEdgesChange] = useEdgesState<E>(computedEdges);
  const prevLayoutKeyRef = useRef<string | number>(layoutKey);

  useEffect(() => {
    const layoutChanged = prevLayoutKeyRef.current !== layoutKey;
    prevLayoutKeyRef.current = layoutKey;

    if (layoutChanged) {
      setNodes(computedNodes);
      return;
    }

    setNodes((prev) => {
      if (prev.length !== computedNodes.length) {
        return computedNodes;
      }
      const prevMap = new Map(prev.map((n) => [n.id, n]));
      const allSameIds = computedNodes.every((n) => prevMap.has(n.id));
      if (!allSameIds) {
        return computedNodes;
      }
      return computedNodes.map((nextNode) => {
        const existing = prevMap.get(nextNode.id);
        if (!existing) return nextNode;
        return {
          ...nextNode,
          position: existing.position,
        };
      });
    });
  }, [computedNodes, layoutKey, setNodes]);

  useEffect(() => {
    setEdges(computedEdges);
  }, [computedEdges, setEdges]);

  const resetPositions = useCallback(() => {
    setNodes(computedNodes);
  }, [computedNodes, setNodes]);

  return {
    nodes,
    edges,
    onNodesChange,
    onEdgesChange,
    resetPositions,
  };
}

export const DarkMiniMap: React.FC<{ nodeColor?: (node: Node) => string }> = ({
  nodeColor,
}) => (
  <MiniMap
    pannable
    zoomable
    position="bottom-right"
    nodeColor={nodeColor ?? (() => '#38bdf8')}
    maskColor="rgba(2, 6, 23, 0.72)"
    style={{
      position: 'absolute',
      bottom: 12,
      right: 12,
      width: 152,
      height: 98,
      zIndex: 15,
      backgroundColor: 'rgba(15, 23, 42, 0.92)',
      border: '1px solid rgba(51, 65, 85, 0.85)',
      borderRadius: 8,
    }}
  />
);
