import type { Edge, Node } from '@xyflow/react';
import type {
  ArchitectureComponent,
  DiagramGroup,
  DiagramViewDefinition,
  Relationship,
} from './types';

export interface ArchitectureNodeData extends Record<string, unknown> {
  component: ArchitectureComponent;
  isSelected: boolean;
}

export interface GroupNodeData extends Record<string, unknown> {
  group: DiagramGroup;
}

export interface ArchitectureEdgeData extends Record<string, unknown> {
  relationship: Relationship;
  isSelected: boolean;
}

/**
 * Pure adapter converting domain architecture metadata into React Flow nodes and edges.
 * Keeps architecture metadata decoupled from @xyflow/react internal types.
 */
export function buildReactFlowGraph(
  view: DiagramViewDefinition,
  components: readonly ArchitectureComponent[],
  relationships: readonly Relationship[],
  selectedNodeId: string | null,
  selectedEdgeId: string | null
): {
  nodes: Node[];
  edges: Edge[];
} {
  const componentMap = new Map(components.map((c) => [c.id, c]));
  const relationshipMap = new Map(relationships.map((r) => [r.id, r]));

  const groupNodes: Node<GroupNodeData>[] = view.groups.map((group) => ({
    id: `group-${group.id}`,
    type: 'architectureGroup',
    position: group.position,
    selectable: false,
    draggable: false,
    style: {
      width: group.dimensions.width,
      height: group.dimensions.height,
      zIndex: 0,
    },
    data: { group },
  }));

  const componentNodes: Node<ArchitectureNodeData>[] = [];
  for (const placement of view.nodes) {
    const component = componentMap.get(placement.componentId);
    if (!component) continue;
    componentNodes.push({
      id: component.id,
      type: 'architectureNode',
      position: placement.position,
      style: { zIndex: 10 },
      data: {
        component,
        isSelected: selectedNodeId === component.id,
      },
    });
  }

  const edges: Edge<ArchitectureEdgeData>[] = [];
  for (const relId of view.relationshipIds) {
    const relationship = relationshipMap.get(relId);
    if (!relationship) continue;
    const isSelected = selectedEdgeId === relationship.id;
    edges.push({
      id: relationship.id,
      source: relationship.fromComponentId,
      target: relationship.toComponentId,
      label: relationship.mechanism.length > 34
        ? `${relationship.mechanism.slice(0, 32)}…`
        : relationship.mechanism,
      animated: relationship.syncMode === 'async',
      style: {
        stroke: isSelected ? '#10b981' : '#38bdf8',
        strokeWidth: isSelected ? 2.5 : 1.5,
      },
      labelStyle: {
        fill: '#cbd5e1',
        fontSize: 10,
        fontFamily: 'ui-monospace, monospace',
      },
      labelBgStyle: {
        fill: '#0f172a',
        fillOpacity: 0.9,
      },
      data: {
        relationship,
        isSelected,
      },
    });
  }

  return {
    nodes: [...groupNodes, ...componentNodes],
    edges,
  };
}
