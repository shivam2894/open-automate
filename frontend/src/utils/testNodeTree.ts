import {
  ActionNode,
  CallComponentNode,
  ComparisonOperator,
  ConditionalBranch,
  ConditionalNode,
  ConditionType,
  LoopControlNode,
  LoopNode,
  RetryNode,
  TestNode,
  TryCatchNode,
  VariableNode,
  VariableOperation,
  WaitNode,
} from '../types';

export const MAX_CONDITIONAL_DEPTH = 5;

export interface Phase2PredicateDefinition {
  value: ConditionType;
  label: string;
  requiresObject: boolean;
  requiresAttribute: boolean;
  requiresVariable?: boolean;
  requiresOperator?: boolean;
  requiresExpectedValue: boolean;
  isRegex?: boolean;
  expectedValuePlaceholder?: string;
}

export const PHASE2_CONDITION_PREDICATES: Phase2PredicateDefinition[] = [
  { value: 'ELEMENT_EXISTS', label: 'Element Exists', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_NOT_EXISTS', label: 'Element Does Not Exist', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_VISIBLE', label: 'Element Is Visible', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_NOT_VISIBLE', label: 'Element Is Not Visible', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_ENABLED', label: 'Element Is Enabled', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_DISABLED', label: 'Element Is Disabled', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_CHECKED', label: 'Element Is Checked', requiresObject: true, requiresAttribute: false, requiresExpectedValue: false },
  { value: 'ELEMENT_TEXT_EQUALS', label: 'Element Text Equals', requiresObject: true, requiresAttribute: false, requiresExpectedValue: true, expectedValuePlaceholder: 'Expected exact text...' },
  { value: 'ELEMENT_TEXT_CONTAINS', label: 'Element Text Contains', requiresObject: true, requiresAttribute: false, requiresExpectedValue: true, expectedValuePlaceholder: 'Expected substring...' },
  { value: 'TEXT_MATCHES_REGEX', label: 'Element Text Matches Regex', requiresObject: true, requiresAttribute: false, requiresExpectedValue: true, isRegex: true, expectedValuePlaceholder: '^Order #\\d+$' },
  { value: 'ELEMENT_VALUE_EQUALS', label: 'Element Value Equals', requiresObject: true, requiresAttribute: false, requiresExpectedValue: true, expectedValuePlaceholder: 'Expected input value...' },
  { value: 'ELEMENT_ATTRIBUTE_EQUALS', label: 'Element Attribute Equals', requiresObject: true, requiresAttribute: true, requiresExpectedValue: true, expectedValuePlaceholder: 'Expected attribute value...' },
  { value: 'COUNT_COMPARE', label: 'Element Count Compare', requiresObject: true, requiresAttribute: false, requiresOperator: true, requiresExpectedValue: true, expectedValuePlaceholder: 'e.g. 3' },
  { value: 'VARIABLE_COMPARE', label: 'Variable Compare', requiresObject: false, requiresAttribute: false, requiresVariable: true, requiresOperator: true, requiresExpectedValue: true, expectedValuePlaceholder: 'Expected value or ${var}...' },
  { value: 'URL_CONTAINS', label: 'Page URL Contains', requiresObject: false, requiresAttribute: false, requiresExpectedValue: true, expectedValuePlaceholder: 'e.g. /dashboard' },
  { value: 'URL_EQUALS', label: 'Page URL Equals', requiresObject: false, requiresAttribute: false, requiresExpectedValue: true, expectedValuePlaceholder: 'https://example.com/home' },
  { value: 'URL_MATCHES_REGEX', label: 'Page URL Matches Regex', requiresObject: false, requiresAttribute: false, requiresExpectedValue: true, isRegex: true, expectedValuePlaceholder: '^https://.*/orders/\\d+$' },
  { value: 'TITLE_CONTAINS', label: 'Page Title Contains', requiresObject: false, requiresAttribute: false, requiresExpectedValue: true, expectedValuePlaceholder: 'e.g. Checkout' },
];

export const VARIABLE_OPERATIONS: Array<{
  value: VariableOperation;
  label: string;
  requiresObject: boolean;
  requiresAttribute: boolean;
  requiresValue: boolean;
}> = [
  { value: 'SET_VARIABLE', label: 'Set Variable', requiresObject: false, requiresAttribute: false, requiresValue: true },
  { value: 'CAPTURE_TEXT', label: 'Capture Element Text', requiresObject: true, requiresAttribute: false, requiresValue: false },
  { value: 'CAPTURE_ATTRIBUTE', label: 'Capture Element Attribute', requiresObject: true, requiresAttribute: true, requiresValue: false },
  { value: 'CAPTURE_VALUE', label: 'Capture Input Value', requiresObject: true, requiresAttribute: false, requiresValue: false },
  { value: 'COUNT_ELEMENTS', label: 'Count Matching Elements', requiresObject: true, requiresAttribute: false, requiresValue: false },
];

export const COMPARISON_OPERATORS: Array<{ value: ComparisonOperator; label: string }> = [
  { value: 'EQUALS', label: 'Equals' },
  { value: 'NOT_EQUALS', label: 'Not Equals' },
  { value: 'CONTAINS', label: 'Contains' },
  { value: 'NOT_CONTAINS', label: 'Does Not Contain' },
  { value: 'MATCHES_REGEX', label: 'Matches Regex' },
  { value: 'GREATER_THAN', label: 'Greater Than (>)' },
  { value: 'GREATER_THAN_OR_EQUAL', label: 'Greater Than or Equal (>=)' },
  { value: 'LESS_THAN', label: 'Less Than (<)' },
  { value: 'LESS_THAN_OR_EQUAL', label: 'Less Than or Equal (<=)' },
  { value: 'IS_EMPTY', label: 'Is Empty' },
  { value: 'IS_NOT_EMPTY', label: 'Is Not Empty' },
];

export function createDefaultVariableNode(id: string): VariableNode {
  return {
    id,
    nodeType: 'VARIABLE',
    name: 'Set Variable',
    variableName: 'myVar',
    operation: 'SET_VARIABLE',
    value: '',
    scope: 'FLOW',
    sensitive: false,
  };
}

export function getPredicateDefinition(type?: ConditionType): Phase2PredicateDefinition {
  return (
    PHASE2_CONDITION_PREDICATES.find((p) => p.value === type) ||
    PHASE2_CONDITION_PREDICATES[0]
  );
}

export function createDefaultConditionalNode(id: string, defaultObjectId?: string): ConditionalNode {
  return {
    id,
    nodeType: 'CONDITIONAL',
    name: 'Conditional Check',
    branches: [
      {
        branchKey: 'if',
        label: 'IF',
        condition: {
          operator: 'AND',
          clauses: [
            {
              conditionType: 'ELEMENT_VISIBLE',
              objectId: defaultObjectId || '',
            },
          ],
        },
        nodes: [],
      },
    ],
  };
}

export function createDefaultActionNode(id: string): ActionNode {
  return {
    id,
    nodeType: 'ACTION',
    name: '',
    action: 'CLICK',
    objectId: '',
    parameters: {},
  };
}

export function createDefaultWaitNode(id: string, defaultObjectId?: string): WaitNode {
  return {
    id,
    nodeType: 'WAIT',
    name: 'Wait Until',
    condition: {
      operator: 'AND',
      clauses: [
        {
          conditionType: 'ELEMENT_VISIBLE',
          objectId: defaultObjectId || '',
        },
      ],
    },
    timeoutMs: 10000,
    pollIntervalMs: 250,
  };
}

export function createDefaultRetryNode(id: string): RetryNode {
  return {
    id,
    nodeType: 'RETRY',
    name: 'Retry Block',
    policy: {
      maxAttempts: 3,
      backoffMs: 500,
      exponentialBackoff: false,
    },
    nodes: [],
  };
}

export function createDefaultTryCatchNode(id: string): TryCatchNode {
  return {
    id,
    nodeType: 'TRY_CATCH',
    name: 'Try / Catch / Finally',
    errorVariableName: '_error',
    tryNodes: [],
    catchNodes: [],
    finallyNodes: [],
  };
}

export function createDefaultLoopNode(id: string, defaultObjectId?: string): LoopNode {
  return {
    id,
    nodeType: 'LOOP',
    name: 'Loop Block',
    loopType: 'WHILE',
    condition: {
      operator: 'AND',
      clauses: [
        {
          conditionType: 'ELEMENT_VISIBLE',
          objectId: defaultObjectId || '',
        },
      ],
    },
    maxIterations: 10,
    bodyNodes: [],
  };
}

export function createDefaultLoopControlNode(
  id: string,
  controlType: 'BREAK' | 'CONTINUE' = 'BREAK'
): LoopControlNode {
  return {
    id,
    nodeType: 'LOOP_CONTROL',
    name: controlType === 'BREAK' ? 'Break Loop' : 'Continue Loop',
    controlType,
  };
}

export function createDefaultCallComponentNode(id: string): CallComponentNode {
  return {
    id,
    nodeType: 'CALL_COMPONENT',
    name: 'Call Component',
    componentId: '',
    inputBindings: {},
    outputBindings: {},
  };
}

/**
 * Returns the maximum relative conditional nesting depth inside `node`.
 * An ActionNode has depth 0; a flat ConditionalNode has depth 1; a ConditionalNode
 * containing another ConditionalNode has depth 2, etc.
 */
export function getSubtreeConditionalDepth(node: TestNode): number {
  if (node.nodeType === 'CONDITIONAL') {
    const cond = node as ConditionalNode;
    let maxChild = 0;
    for (const branch of cond.branches || []) {
      for (const child of branch.nodes || []) {
        maxChild = Math.max(maxChild, getSubtreeConditionalDepth(child));
      }
    }
    for (const child of cond.elseNodes || []) {
      maxChild = Math.max(maxChild, getSubtreeConditionalDepth(child));
    }
    return 1 + maxChild;
  }
  if (node.nodeType === 'RETRY') {
    const retry = node as RetryNode;
    let maxChild = 0;
    for (const child of retry.nodes || []) {
      maxChild = Math.max(maxChild, getSubtreeConditionalDepth(child));
    }
    return maxChild;
  }
  if (node.nodeType === 'TRY_CATCH') {
    const tc = node as TryCatchNode;
    let maxChild = 0;
    for (const child of [...(tc.tryNodes || []), ...(tc.catchNodes || []), ...(tc.finallyNodes || [])]) {
      maxChild = Math.max(maxChild, getSubtreeConditionalDepth(child));
    }
    return maxChild;
  }
  if (node.nodeType === 'LOOP') {
    const loop = node as LoopNode;
    let maxChild = 0;
    for (const child of loop.bodyNodes || []) {
      maxChild = Math.max(maxChild, getSubtreeConditionalDepth(child));
    }
    return maxChild;
  }
  return 0;
}

export function containsNodeId(nodes: TestNode[], targetId: string): boolean {
  for (const n of nodes) {
    if (n.id === targetId) return true;
    if (n.nodeType === 'CONDITIONAL') {
      const cond = n as ConditionalNode;
      for (const b of cond.branches || []) {
        if (containsNodeId(b.nodes || [], targetId)) return true;
      }
      if (cond.elseNodes && containsNodeId(cond.elseNodes, targetId)) return true;
    } else if (n.nodeType === 'RETRY') {
      const retry = n as RetryNode;
      if (containsNodeId(retry.nodes || [], targetId)) return true;
    } else if (n.nodeType === 'TRY_CATCH') {
      const tc = n as TryCatchNode;
      if (containsNodeId(tc.tryNodes || [], targetId)) return true;
      if (containsNodeId(tc.catchNodes || [], targetId)) return true;
      if (containsNodeId(tc.finallyNodes || [], targetId)) return true;
    } else if (n.nodeType === 'LOOP') {
      const loop = n as LoopNode;
      if (containsNodeId(loop.bodyNodes || [], targetId)) return true;
    }
  }
  return false;
}

export function findNodeById(nodes: TestNode[], targetId: string): TestNode | null {
  for (const n of nodes) {
    if (n.id === targetId) return n;
    if (n.nodeType === 'CONDITIONAL') {
      const cond = n as ConditionalNode;
      for (const b of cond.branches || []) {
        const found = findNodeById(b.nodes || [], targetId);
        if (found) return found;
      }
      if (cond.elseNodes) {
        const found = findNodeById(cond.elseNodes, targetId);
        if (found) return found;
      }
    } else if (n.nodeType === 'RETRY') {
      const retry = n as RetryNode;
      const found = findNodeById(retry.nodes || [], targetId);
      if (found) return found;
    } else if (n.nodeType === 'TRY_CATCH') {
      const tc = n as TryCatchNode;
      for (const list of [tc.tryNodes, tc.catchNodes, tc.finallyNodes]) {
        if (list) {
          const found = findNodeById(list, targetId);
          if (found) return found;
        }
      }
    } else if (n.nodeType === 'LOOP') {
      const loop = n as LoopNode;
      const found = findNodeById(loop.bodyNodes || [], targetId);
      if (found) return found;
    }
  }
  return null;
}

export function insertNodeInContainer(
  nodes: TestNode[],
  parentCondId: string | null,
  branchKey: string | null,
  newNode: TestNode,
  index?: number
): TestNode[] {
  const insertIntoList = (list: TestNode[]): TestNode[] => {
    const next = [...list];
    if (index !== undefined && index >= 0 && index <= next.length) {
      next.splice(index, 0, newNode);
    } else {
      next.push(newNode);
    }
    return next;
  };

  if (parentCondId === null) {
    return insertIntoList(nodes);
  }

  return nodes.map((n) => {
    if (n.nodeType === 'CONDITIONAL') {
      const cond = n as ConditionalNode;
      if (cond.id === parentCondId) {
        if (branchKey === 'else') {
          return { ...cond, elseNodes: insertIntoList(cond.elseNodes || []) };
        }
        return {
          ...cond,
          branches: (cond.branches || []).map((b) =>
            b.branchKey === branchKey ? { ...b, nodes: insertIntoList(b.nodes || []) } : b
          ),
        };
      }
      return {
        ...cond,
        branches: (cond.branches || []).map((b) => ({
          ...b,
          nodes: insertNodeInContainer(b.nodes || [], parentCondId, branchKey, newNode, index),
        })),
        elseNodes: cond.elseNodes
          ? insertNodeInContainer(cond.elseNodes, parentCondId, branchKey, newNode, index)
          : undefined,
      };
    }
    if (n.nodeType === 'RETRY') {
      const retry = n as RetryNode;
      if (retry.id === parentCondId) {
        return { ...retry, nodes: insertIntoList(retry.nodes || []) };
      }
      return {
        ...retry,
        nodes: insertNodeInContainer(retry.nodes || [], parentCondId, branchKey, newNode, index),
      };
    }
    if (n.nodeType === 'TRY_CATCH') {
      const tc = n as TryCatchNode;
      if (tc.id === parentCondId) {
        if (branchKey === 'catch') {
          return { ...tc, catchNodes: insertIntoList(tc.catchNodes || []) };
        }
        if (branchKey === 'finally') {
          return { ...tc, finallyNodes: insertIntoList(tc.finallyNodes || []) };
        }
        return { ...tc, tryNodes: insertIntoList(tc.tryNodes || []) };
      }
      return {
        ...tc,
        tryNodes: insertNodeInContainer(tc.tryNodes || [], parentCondId, branchKey, newNode, index),
        catchNodes: tc.catchNodes
          ? insertNodeInContainer(tc.catchNodes, parentCondId, branchKey, newNode, index)
          : undefined,
        finallyNodes: tc.finallyNodes
          ? insertNodeInContainer(tc.finallyNodes, parentCondId, branchKey, newNode, index)
          : undefined,
      };
    }
    if (n.nodeType === 'LOOP') {
      const loop = n as LoopNode;
      if (loop.id === parentCondId) {
        return { ...loop, bodyNodes: insertIntoList(loop.bodyNodes || []) };
      }
      return {
        ...loop,
        bodyNodes: insertNodeInContainer(loop.bodyNodes || [], parentCondId, branchKey, newNode, index),
      };
    }
    return n;
  });
}

export function updateNodeById(
  nodes: TestNode[],
  nodeId: string,
  updater: (node: TestNode) => TestNode
): TestNode[] {
  return nodes.map((n) => {
    if (n.id === nodeId) {
      return updater(n);
    }
    if (n.nodeType === 'CONDITIONAL') {
      const cond = n as ConditionalNode;
      return {
        ...cond,
        branches: (cond.branches || []).map((b) => ({
          ...b,
          nodes: updateNodeById(b.nodes || [], nodeId, updater),
        })),
        elseNodes: cond.elseNodes
          ? updateNodeById(cond.elseNodes, nodeId, updater)
          : undefined,
      };
    }
    if (n.nodeType === 'RETRY') {
      const retry = n as RetryNode;
      return {
        ...retry,
        nodes: updateNodeById(retry.nodes || [], nodeId, updater),
      };
    }
    if (n.nodeType === 'TRY_CATCH') {
      const tc = n as TryCatchNode;
      return {
        ...tc,
        tryNodes: updateNodeById(tc.tryNodes || [], nodeId, updater),
        catchNodes: tc.catchNodes ? updateNodeById(tc.catchNodes, nodeId, updater) : undefined,
        finallyNodes: tc.finallyNodes ? updateNodeById(tc.finallyNodes, nodeId, updater) : undefined,
      };
    }
    if (n.nodeType === 'LOOP') {
      const loop = n as LoopNode;
      return {
        ...loop,
        bodyNodes: updateNodeById(loop.bodyNodes || [], nodeId, updater),
      };
    }
    return n;
  });
}

export function deleteNodeById(nodes: TestNode[], nodeId: string): TestNode[] {
  return nodes
    .filter((n) => n.id !== nodeId)
    .map((n) => {
      if (n.nodeType === 'CONDITIONAL') {
        const cond = n as ConditionalNode;
        return {
          ...cond,
          branches: (cond.branches || []).map((b) => ({
            ...b,
            nodes: deleteNodeById(b.nodes || [], nodeId),
          })),
          elseNodes: cond.elseNodes
            ? deleteNodeById(cond.elseNodes, nodeId)
            : undefined,
        };
      }
      if (n.nodeType === 'RETRY') {
        const retry = n as RetryNode;
        return {
          ...retry,
          nodes: deleteNodeById(retry.nodes || [], nodeId),
        };
      }
      if (n.nodeType === 'TRY_CATCH') {
        const tc = n as TryCatchNode;
        return {
          ...tc,
          tryNodes: deleteNodeById(tc.tryNodes || [], nodeId),
          catchNodes: tc.catchNodes ? deleteNodeById(tc.catchNodes, nodeId) : undefined,
          finallyNodes: tc.finallyNodes ? deleteNodeById(tc.finallyNodes, nodeId) : undefined,
        };
      }
      if (n.nodeType === 'LOOP') {
        const loop = n as LoopNode;
        return {
          ...loop,
          bodyNodes: deleteNodeById(loop.bodyNodes || [], nodeId),
        };
      }
      return n;
    });
}

export function reorderNodeInContainer(
  nodes: TestNode[],
  parentCondId: string | null,
  branchKey: string | null,
  index: number,
  direction: 'up' | 'down'
): TestNode[] {
  const swap = (list: TestNode[]): TestNode[] => {
    const targetIdx = direction === 'up' ? index - 1 : index + 1;
    if (targetIdx < 0 || targetIdx >= list.length) return list;
    const next = [...list];
    const [moved] = next.splice(index, 1);
    next.splice(targetIdx, 0, moved);
    return next;
  };

  if (parentCondId === null) {
    return swap(nodes);
  }

  return nodes.map((n) => {
    if (n.nodeType === 'CONDITIONAL') {
      const cond = n as ConditionalNode;
      if (cond.id === parentCondId) {
        if (branchKey === 'else' && cond.elseNodes) {
          return { ...cond, elseNodes: swap(cond.elseNodes) };
        }
        return {
          ...cond,
          branches: (cond.branches || []).map((b) =>
            b.branchKey === branchKey ? { ...b, nodes: swap(b.nodes || []) } : b
          ),
        };
      }
      return {
        ...cond,
        branches: (cond.branches || []).map((b) => ({
          ...b,
          nodes: reorderNodeInContainer(b.nodes || [], parentCondId, branchKey, index, direction),
        })),
        elseNodes: cond.elseNodes
          ? reorderNodeInContainer(cond.elseNodes, parentCondId, branchKey, index, direction)
          : undefined,
      };
    }
    if (n.nodeType === 'RETRY') {
      const retry = n as RetryNode;
      if (retry.id === parentCondId) {
        return { ...retry, nodes: swap(retry.nodes || []) };
      }
      return {
        ...retry,
        nodes: reorderNodeInContainer(retry.nodes || [], parentCondId, branchKey, index, direction),
      };
    }
    if (n.nodeType === 'TRY_CATCH') {
      const tc = n as TryCatchNode;
      if (tc.id === parentCondId) {
        if (branchKey === 'catch' && tc.catchNodes) {
          return { ...tc, catchNodes: swap(tc.catchNodes) };
        }
        if (branchKey === 'finally' && tc.finallyNodes) {
          return { ...tc, finallyNodes: swap(tc.finallyNodes) };
        }
        return { ...tc, tryNodes: swap(tc.tryNodes || []) };
      }
      return {
        ...tc,
        tryNodes: reorderNodeInContainer(tc.tryNodes || [], parentCondId, branchKey, index, direction),
        catchNodes: tc.catchNodes
          ? reorderNodeInContainer(tc.catchNodes, parentCondId, branchKey, index, direction)
          : undefined,
        finallyNodes: tc.finallyNodes
          ? reorderNodeInContainer(tc.finallyNodes, parentCondId, branchKey, index, direction)
          : undefined,
      };
    }
    if (n.nodeType === 'LOOP') {
      const loop = n as LoopNode;
      if (loop.id === parentCondId) {
        return { ...loop, bodyNodes: swap(loop.bodyNodes || []) };
      }
      return {
        ...loop,
        bodyNodes: reorderNodeInContainer(loop.bodyNodes || [], parentCondId, branchKey, index, direction),
      };
    }
    return n;
  });
}

export interface TargetContainerOption {
  parentCondId: string | null;
  branchKey: string | null;
  label: string;
  depth: number;
  allowed: boolean;
  reason?: string;
}

export function listTargetContainers(
  nodes: TestNode[],
  movingNode: TestNode
): TargetContainerOption[] {
  const movingSubtreeDepth = getSubtreeConditionalDepth(movingNode);
  const options: TargetContainerOption[] = [
    {
      parentCondId: null,
      branchKey: null,
      label: 'Root Flow',
      depth: 0,
      allowed: movingSubtreeDepth <= MAX_CONDITIONAL_DEPTH,
    },
  ];

  const walk = (list: TestNode[], depth: number, prefix: string) => {
    for (const n of list) {
      const isContainer = n.nodeType === 'CONDITIONAL' || n.nodeType === 'RETRY' || n.nodeType === 'TRY_CATCH' || n.nodeType === 'LOOP';
      if (!isContainer) continue;
      const isSelfOrDescendant = n.id === movingNode.id || containsNodeId([movingNode], n.id);
      const blockLabel = n.name?.trim() || n.id;

      if (n.nodeType === 'CONDITIONAL') {
        const cond = n as ConditionalNode;
        for (const b of cond.branches || []) {
          const targetDepth = depth + 1;
          const exceedsDepth = targetDepth + movingSubtreeDepth > MAX_CONDITIONAL_DEPTH;
          options.push({
            parentCondId: cond.id,
            branchKey: b.branchKey,
            label: `${prefix}${blockLabel} > ${b.label || b.branchKey.toUpperCase()}`,
            depth: targetDepth,
            allowed: !isSelfOrDescendant && !exceedsDepth,
            reason: isSelfOrDescendant
              ? 'Cannot move block inside itself'
              : exceedsDepth
              ? `Exceeds max nesting depth (${MAX_CONDITIONAL_DEPTH})`
              : undefined,
          });
          if (!isSelfOrDescendant) {
            walk(b.nodes || [], targetDepth, `${prefix}${blockLabel} > ${b.label || b.branchKey.toUpperCase()} > `);
          }
        }

        if (cond.elseNodes !== undefined) {
          const targetDepth = depth + 1;
          const exceedsDepth = targetDepth + movingSubtreeDepth > MAX_CONDITIONAL_DEPTH;
          options.push({
            parentCondId: cond.id,
            branchKey: 'else',
            label: `${prefix}${blockLabel} > ELSE`,
            depth: targetDepth,
            allowed: !isSelfOrDescendant && !exceedsDepth,
            reason: isSelfOrDescendant
              ? 'Cannot move block inside itself'
              : exceedsDepth
              ? `Exceeds max nesting depth (${MAX_CONDITIONAL_DEPTH})`
              : undefined,
          });
          if (!isSelfOrDescendant) {
            walk(cond.elseNodes, targetDepth, `${prefix}${blockLabel} > ELSE > `);
          }
        }
      } else if (n.nodeType === 'RETRY') {
        const retry = n as RetryNode;
        const exceedsDepth = depth + movingSubtreeDepth > MAX_CONDITIONAL_DEPTH;
        options.push({
          parentCondId: retry.id,
          branchKey: 'retry_body',
          label: `${prefix}${blockLabel} > RETRY BODY`,
          depth,
          allowed: !isSelfOrDescendant && !exceedsDepth,
          reason: isSelfOrDescendant
            ? 'Cannot move block inside itself'
            : exceedsDepth
            ? `Exceeds max nesting depth (${MAX_CONDITIONAL_DEPTH})`
            : undefined,
        });
        if (!isSelfOrDescendant) {
          walk(retry.nodes || [], depth, `${prefix}${blockLabel} > RETRY BODY > `);
        }
      } else if (n.nodeType === 'TRY_CATCH') {
        const tc = n as TryCatchNode;
        const exceedsDepth = depth + movingSubtreeDepth > MAX_CONDITIONAL_DEPTH;
        for (const [key, title, childList] of [
          ['try', 'TRY', tc.tryNodes || []],
          ['catch', 'CATCH', tc.catchNodes || []],
          ['finally', 'FINALLY', tc.finallyNodes || []],
        ] as Array<[string, string, TestNode[]]>) {
          options.push({
            parentCondId: tc.id,
            branchKey: key,
            label: `${prefix}${blockLabel} > ${title}`,
            depth,
            allowed: !isSelfOrDescendant && !exceedsDepth,
            reason: isSelfOrDescendant
              ? 'Cannot move block inside itself'
              : exceedsDepth
              ? `Exceeds max nesting depth (${MAX_CONDITIONAL_DEPTH})`
              : undefined,
          });
          if (!isSelfOrDescendant) {
            walk(childList, depth, `${prefix}${blockLabel} > ${title} > `);
          }
        }
      } else if (n.nodeType === 'LOOP') {
        const loop = n as LoopNode;
        const exceedsDepth = depth + movingSubtreeDepth > MAX_CONDITIONAL_DEPTH;
        options.push({
          parentCondId: loop.id,
          branchKey: 'loop_body',
          label: `${prefix}${blockLabel} > BODY`,
          depth,
          allowed: !isSelfOrDescendant && !exceedsDepth,
          reason: isSelfOrDescendant
            ? 'Cannot move block inside itself'
            : exceedsDepth
            ? `Exceeds max nesting depth (${MAX_CONDITIONAL_DEPTH})`
            : undefined,
        });
        if (!isSelfOrDescendant) {
          walk(loop.bodyNodes || [], depth, `${prefix}${blockLabel} > BODY > `);
        }
      }
    }
  };

  walk(nodes, 0, '');
  return options;
}

export function moveNodeToContainer(
  nodes: TestNode[],
  nodeId: string,
  targetParentCondId: string | null,
  targetBranchKey: string | null
): TestNode[] {
  const moving = findNodeById(nodes, nodeId);
  if (!moving) return nodes;
  const options = listTargetContainers(nodes, moving);
  const target = options.find(
    (o) => o.parentCondId === targetParentCondId && o.branchKey === targetBranchKey
  );
  if (!target || !target.allowed) {
    return nodes;
  }
  const withoutNode = deleteNodeById(nodes, nodeId);
  return insertNodeInContainer(withoutNode, targetParentCondId, targetBranchKey, moving);
}

export interface NodePathEntry {
  nodeId: string;
  nodePath: string;
  stepIndex: number;
  depth: number;
  ancestorConditionalIds: string[];
}

/**
 * Collects canonical paths and 1-based DFS step indices matching backend
 * TestNodeTreeWalker.collectAllNodes().
 */
export function collectNodePaths(nodes: TestNode[]): NodePathEntry[] {
  const entries: NodePathEntry[] = [];
  let seq = 0;

  const walk = (
    list: TestNode[],
    containerPath: string,
    depth: number,
    ancestors: string[]
  ) => {
    for (let i = 0; i < list.length; i++) {
      const node = list[i];
      if (!node) continue;
      seq += 1;
      const nodePath = `${containerPath}[${i}]`;
      entries.push({
        nodeId: node.id,
        nodePath,
        stepIndex: seq,
        depth,
        ancestorConditionalIds: ancestors,
      });

      if (node.nodeType === 'CONDITIONAL') {
        const cond = node as ConditionalNode;
        const nextAncestors = [...ancestors, cond.id];
        (cond.branches || []).forEach((b: ConditionalBranch, bIdx: number) => {
          walk(
            b.nodes || [],
            `${nodePath}.branches[${bIdx}].nodes`,
            depth + 1,
            nextAncestors
          );
        });
        if (cond.elseNodes && cond.elseNodes.length > 0) {
          walk(
            cond.elseNodes,
            `${nodePath}.elseNodes`,
            depth + 1,
            nextAncestors
          );
        }
      } else if (node.nodeType === 'RETRY') {
        const retry = node as RetryNode;
        walk(
          retry.nodes || [],
          `${nodePath}.nodes`,
          depth + 1,
          [...ancestors, retry.id]
        );
      } else if (node.nodeType === 'TRY_CATCH') {
        const tc = node as TryCatchNode;
        const nextAncestors = [...ancestors, tc.id];
        walk(tc.tryNodes || [], `${nodePath}.tryNodes`, depth + 1, nextAncestors);
        if (tc.catchNodes && tc.catchNodes.length > 0) {
          walk(tc.catchNodes, `${nodePath}.catchNodes`, depth + 1, nextAncestors);
        }
        if (tc.finallyNodes && tc.finallyNodes.length > 0) {
          walk(tc.finallyNodes, `${nodePath}.finallyNodes`, depth + 1, nextAncestors);
        }
      } else if (node.nodeType === 'LOOP') {
        const loop = node as LoopNode;
        walk(loop.bodyNodes || [], `${nodePath}.bodyNodes`, depth + 1, [...ancestors, loop.id]);
      }
    }
  };

  walk(nodes, 'nodes', 0, []);
  return entries;
}

export function findNodeEntryForIssue(
  nodes: TestNode[],
  issue: { authoredNodeId?: string; nodePath?: string; stepIndex?: number }
): NodePathEntry | undefined {
  const entries = collectNodePaths(nodes);
  if (issue.authoredNodeId) {
    const byId = entries.find((e) => e.nodeId === issue.authoredNodeId);
    if (byId) return byId;
  }
  if (issue.nodePath) {
    const byExactPath = entries.find((e) => e.nodePath === issue.nodePath);
    if (byExactPath) return byExactPath;
    // Handle branch/condition subpaths like nodes[0].branches[0].condition
    const byPrefix = entries
      .filter((e) => issue.nodePath!.startsWith(e.nodePath))
      .sort((a, b) => b.nodePath.length - a.nodePath.length)[0];
    if (byPrefix) return byPrefix;
  }
  if (issue.stepIndex) {
    return entries.find((e) => e.stepIndex === issue.stepIndex);
  }
  return undefined;
}
