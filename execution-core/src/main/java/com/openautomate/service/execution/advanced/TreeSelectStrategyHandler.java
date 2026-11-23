package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.execution.advanced.exceptions.TreeNodeNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Universal handler for SELECT_TREE_NODE.
 * Automates deterministic selection of hierarchical tree nodes (single-select, multi-select,
 * checkbox-based trees) with verified state derivation and cascading selection awareness.
 */
public class TreeSelectStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(TreeSelectStrategyHandler.class);

    @Override
    public ActionType getSupportedAction() {
        return ActionType.SELECT_TREE_NODE;
    }

    @Override
    public StrategyPriority getPriority() {
        return StrategyPriority.W3C_ARIA;
    }

    @Override
    public boolean canHandle(ElementClassification classification, StrategyExecutionContext context) {
        if (classification == null) {
            return true;
        }
        return classification.isTree()
                || classification.isTreeItem()
                || "ul".equalsIgnoreCase(classification.tagName())
                || "ol".equalsIgnoreCase(classification.tagName())
                || "div".equalsIgnoreCase(classification.tagName())
                || "nav".equalsIgnoreCase(classification.tagName());
    }

    @Override
    public StepExecutionResult execute(StrategyExecutionContext context) {
        StepExecutionResult result = context.result();
        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            return result;
        }

        Map<String, Object> params = context.step().getParameters() != null ? context.step().getParameters() : Collections.emptyMap();
        String targetName = context.resolvedLocator() != null && context.resolvedLocator().getTestObject() != null
                ? context.resolvedLocator().getTestObject().getName() : context.step().getObjectId();

        Object pathObj = params.get("nodePath");
        List<String> pathSegments = TreeNavigationHelper.parsePath(pathObj);
        if (pathSegments.isEmpty()) {
            throw TreeNodeNotFoundException.nodeNotFound("Action SELECT_TREE_NODE requires a non-empty 'nodePath' parameter.", "non-empty nodePath", "empty");
        }

        Locator treeLocator = context.targetLocator();
        if (treeLocator == null || treeLocator.count() == 0) {
            throw TreeNodeNotFoundException.treeNotFound("Tree container '" + targetName + "' not found on page.");
        }

        int timeoutMs = context.timeoutMs() > 0 ? context.timeoutMs() : 5000;
        int lazyLoadTimeout = params.containsKey("lazyLoadTimeoutMs") && params.get("lazyLoadTimeoutMs") != null
                ? Integer.parseInt(String.valueOf(params.get("lazyLoadTimeoutMs")).trim())
                : Math.min(timeoutMs, 5000);

        // 1. Resolve Target Node
        Locator targetNode = TreeNavigationHelper.resolveTargetNode(treeLocator, pathSegments, lazyLoadTimeout);
        String targetSegment = pathSegments.get(pathSegments.size() - 1);

        if (context.sessionContext() != null && context.sessionContext().isCancelled()) {
            result.setStatus(StepExecutionStatus.CANCELLED);
            return result;
        }

        // 2. Determine Selection Mode
        String selectionMode = "SELECT";
        if (params.containsKey("selectionMode") && params.get("selectionMode") != null) {
            selectionMode = String.valueOf(params.get("selectionMode")).trim().toUpperCase();
        }

        boolean doubleClick = Boolean.TRUE.equals(params.get("doubleClick"))
                || "DOUBLE_CLICK".equalsIgnoreCase(selectionMode);

        // 3. Resolve Click Target
        Locator clickTarget = targetNode;
        if ("CHECK".equals(selectionMode) || "UNCHECK".equals(selectionMode)) {
            Locator checkbox = targetNode.locator("input[type='checkbox'], [role='checkbox'], input[type='radio'], [role='radio']").first();
            if (checkbox.count() > 0 && checkbox.isVisible()) {
                clickTarget = checkbox;
            }
        } else {
            Locator label = targetNode.locator(".node-label, .tree-label, [data-label]").first();
            if (label.count() > 0 && label.isVisible()) {
                clickTarget = label;
            }
        }

        // 4. Evaluate Current State
        TreeNavigationHelper.SelectionState initialState = TreeNavigationHelper.getSelectionState(targetNode);
        boolean isCurrentlySelected = (initialState == TreeNavigationHelper.SelectionState.SELECTED);

        boolean wantsSelected = !"DESELECT".equals(selectionMode) && !"UNCHECK".equals(selectionMode);
        if ("TOGGLE".equals(selectionMode)) {
            wantsSelected = !isCurrentlySelected;
        }

        // If already in desired state and not toggle or doubleClick, complete as idempotent pass
        if (wantsSelected == isCurrentlySelected && !"TOGGLE".equals(selectionMode) && !doubleClick) {
            result.setStatus(StepExecutionStatus.PASSED);
            return result;
        }

        // 5. Perform Click / Selection
        clickTarget.scrollIntoViewIfNeeded();
        if (doubleClick) {
            clickTarget.dblclick();
        } else {
            clickTarget.click();
        }

        // 6. Verify Post-Selection State
        TreeNavigationHelper.SelectionState expectedState = wantsSelected
                ? TreeNavigationHelper.SelectionState.SELECTED
                : TreeNavigationHelper.SelectionState.UNSELECTED;

        boolean verified = waitForSelectionState(targetNode, expectedState, 2000);
        if (!verified) {
            TreeNavigationHelper.SelectionState actualState = TreeNavigationHelper.getSelectionState(targetNode);
            if (actualState == TreeNavigationHelper.SelectionState.UNKNOWN) {
                throw TreeNodeNotFoundException.stateUnverifiable(
                        "Unable to derive verifiable selection state on tree node '" + targetSegment + "'",
                        expectedState.name(), "UNKNOWN"
                );
            }
            throw TreeNodeNotFoundException.selectionFailed(
                    "Tree node '" + targetSegment + "' selection failed. Expected state: " + expectedState + ", actual: " + actualState,
                    expectedState.name(), actualState.name()
            );
        }

        result.setStatus(StepExecutionStatus.PASSED);
        return result;
    }

    private boolean waitForSelectionState(Locator node, TreeNavigationHelper.SelectionState expected, int maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        while (System.currentTimeMillis() < deadline) {
            TreeNavigationHelper.SelectionState current = TreeNavigationHelper.getSelectionState(node);
            if (current == expected) {
                return true;
            }
            node.page().waitForTimeout(50);
        }
        return TreeNavigationHelper.getSelectionState(node) == expected;
    }
}
