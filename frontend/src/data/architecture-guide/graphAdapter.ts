import type { Edge, Node } from '@xyflow/react';
import { enhanceSmartEdges } from '../../components/admin/architecture/shared/SmartFlowPrimitives';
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

  const SCALE_X = 1.48;
  const SCALE_Y = 1.38;

  const groupNodes: Node<GroupNodeData>[] = view.groups.map((group) => ({
    id: `group-${group.id}`,
    type: 'architectureGroup',
    position: {
      x: Math.round(group.position.x * SCALE_X),
      y: Math.round(group.position.y * SCALE_Y),
    },
    selectable: false,
    draggable: false,
    style: {
      width: Math.round(group.dimensions.width * SCALE_X),
      height: Math.round(group.dimensions.height * SCALE_Y),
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
      draggable: true,
      position: {
        x: Math.round(placement.position.x * SCALE_X),
        y: Math.round(placement.position.y * SCALE_Y),
      },
      style: { zIndex: 10 },
      data: {
        component,
        isSelected: selectedNodeId === component.id,
      },
    });
  }

  const rawEdges: Edge<ArchitectureEdgeData>[] = [];
  for (const relId of view.relationshipIds) {
    const relationship = relationshipMap.get(relId);
    if (!relationship) continue;
    const isSelected = selectedEdgeId === relationship.id;
    rawEdges.push({
      id: relationship.id,
      source: relationship.fromComponentId,
      target: relationship.toComponentId,
      label: relationship.mechanism,
      animated: relationship.syncMode === 'async',
      style: {
        stroke: isSelected ? '#10b981' : '#38bdf8',
        strokeWidth: isSelected ? 2.5 : 1.6,
      },
      data: {
        relationship,
        isSelected,
        fullLabel: relationship.mechanism,
      },
    });
  }

  return {
    nodes: [...groupNodes, ...componentNodes],
    edges: enhanceSmartEdges(rawEdges, { pathStyle: 'bezier' }),
  };
}
