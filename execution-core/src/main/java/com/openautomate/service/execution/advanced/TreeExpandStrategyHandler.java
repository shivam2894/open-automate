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
 * Universal handler for EXPAND_TREE_NODE.
 * Automates deterministic expansion and collapse of hierarchical tree controls
 * (W3C ARIA trees, nested lists) with breadcrumb path traversal and lazy-load synchronization.
 */
public class TreeExpandStrategyHandler implements AdvancedElementStrategy {

    private static final Logger log = LoggerFactory.getLogger(TreeExpandStrategyHandler.class);

    @Override
    public ActionType getSupportedAction() {
        return ActionType.EXPAND_TREE_NODE;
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
            throw TreeNodeNotFoundException.nodeNotFound("Action EXPAND_TREE_NODE requires a non-empty 'nodePath' parameter.", "non-empty nodePath", "empty");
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

        // 2. Determine Desired State
        String desiredState = "EXPAND";
        if (params.containsKey("desiredState") && params.get("desiredState") != null) {
            desiredState = String.valueOf(params.get("desiredState")).trim().toUpperCase();
        } else if (Boolean.TRUE.equals(params.get("collapsed"))) {
            desiredState = "COLLAPSE";
        }

        // 3. Execute Desired Expansion Behavior
        switch (desiredState) {
            case "EXPAND" -> TreeNavigationHelper.ensureNodeExpanded(targetNode, targetSegment, timeoutMs);
            case "COLLAPSE" -> TreeNavigationHelper.ensureNodeCollapsed(targetNode, targetSegment, timeoutMs);
            case "TOGGLE" -> {
                boolean wasExpanded = TreeNavigationHelper.isNodeExpanded(targetNode);
                TreeNavigationHelper.clickExpanderToggle(targetNode);
                boolean toggled = TreeNavigationHelper.waitForExpansionState(targetNode, !wasExpanded, timeoutMs);
                if (!toggled) {
                    throw TreeNodeNotFoundException.expansionFailed(
                            "Failed to toggle tree node '" + targetSegment + "' from expanded=" + wasExpanded,
                            String.valueOf(!wasExpanded), String.valueOf(wasExpanded)
                    );
                }
            }
            default -> throw new IllegalArgumentException("Unsupported desiredState for EXPAND_TREE_NODE: " + desiredState);
        }

        result.setStatus(StepExecutionStatus.PASSED);
        return result;
    }
}
