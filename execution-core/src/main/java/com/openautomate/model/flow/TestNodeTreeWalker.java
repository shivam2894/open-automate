package com.openautomate.model.flow;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Depth-first canonical tree walker for {@link TestNode} hierarchies.
 */
public final class TestNodeTreeWalker {

    private TestNodeTreeWalker() {
    }

    public record WalkedNode(
            TestNode node,
            String path,
            int depth,
            String branchKey,
            int siblingIndex,
            TestNode parentNode
    ) {
    }

    @FunctionalInterface
    public interface NodeVisitor {
        void visit(WalkedNode walkedNode);
    }

    public static void walk(List<TestNode> rootNodes, NodeVisitor visitor) {
        if (rootNodes == null || rootNodes.isEmpty() || visitor == null) {
            return;
        }
        walkChildren(rootNodes, "nodes", 0, null, null, visitor);
    }

    private static void walkChildren(
            List<TestNode> nodes,
            String containerPath,
            int depth,
            String branchKey,
            TestNode parentNode,
            NodeVisitor visitor
    ) {
        if (nodes == null) {
            return;
        }
        for (int i = 0; i < nodes.size(); i++) {
            TestNode node = nodes.get(i);
            if (node == null) {
                continue;
            }
            String nodePath = containerPath + "[" + i + "]";
            visitor.visit(new WalkedNode(node, nodePath, depth, branchKey, i, parentNode));

            switch (node) {
                case ConditionalNode conditional -> {
                    List<ConditionalBranch> branches = conditional.getBranches();
                    for (int b = 0; b < branches.size(); b++) {
                        ConditionalBranch branch = branches.get(b);
                        if (branch == null) continue;
                        String bKey = branch.getBranchKey() != null && !branch.getBranchKey().isBlank()
                                ? branch.getBranchKey()
                                : ("branch_" + b);
                        walkChildren(branch.getNodes(), nodePath + ".branches[" + b + "].nodes",
                                depth + 1, bKey, conditional, visitor);
                    }
                    if (!conditional.getElseNodes().isEmpty()) {
                        walkChildren(conditional.getElseNodes(), nodePath + ".elseNodes",
                                depth + 1, "else", conditional, visitor);
                    }
                }
                case LoopNode loop -> walkChildren(loop.getBodyNodes(), nodePath + ".bodyNodes",
                        depth + 1, "loop_body", loop, visitor);
                case RetryNode retry -> walkChildren(retry.getNodes(), nodePath + ".nodes",
                        depth + 1, "retry_body", retry, visitor);
                case TryCatchNode tryCatch -> {
                    walkChildren(tryCatch.getTryNodes(), nodePath + ".tryNodes",
                            depth + 1, "try", tryCatch, visitor);
                    walkChildren(tryCatch.getCatchNodes(), nodePath + ".catchNodes",
                            depth + 1, "catch", tryCatch, visitor);
                    walkChildren(tryCatch.getFinallyNodes(), nodePath + ".finallyNodes",
                            depth + 1, "finally", tryCatch, visitor);
                }
                default -> {
                    // ActionNode, VariableNode, WaitNode, LoopControlNode, CallComponentNode have no child node lists
                }
            }
        }
    }

    public static List<WalkedNode> collectAllNodes(List<TestNode> rootNodes) {
        List<WalkedNode> collected = new ArrayList<>();
        walk(rootNodes, collected::add);
        return collected;
    }

    public static List<ActionNode> collectActionNodes(List<TestNode> rootNodes) {
        List<ActionNode> actions = new ArrayList<>();
        walk(rootNodes, w -> {
            if (w.node() instanceof ActionNode actionNode) {
                actions.add(actionNode);
            }
        });
        return actions;
    }

    public static int countTotalNodes(List<TestNode> rootNodes) {
        final int[] count = {0};
        walk(rootNodes, w -> count[0]++);
        return count[0];
    }

    public static int countActionNodes(List<TestNode> rootNodes) {
        final int[] count = {0};
        walk(rootNodes, w -> {
            if (w.node() instanceof ActionNode) {
                count[0]++;
            }
        });
        return count[0];
    }

    public static Optional<WalkedNode> findById(List<TestNode> rootNodes, String nodeId) {
        if (nodeId == null || rootNodes == null) {
            return Optional.empty();
        }
        final WalkedNode[] found = new WalkedNode[1];
        walk(rootNodes, w -> {
            if (found[0] == null && nodeId.equals(w.node().getId())) {
                found[0] = w;
            }
        });
        return Optional.ofNullable(found[0]);
    }
}
