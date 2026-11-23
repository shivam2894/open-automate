package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.openautomate.service.execution.advanced.exceptions.TreeNodeNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Shared traversal, expansion synchronization, and state resolution helper for
 * W3C ARIA trees and hierarchical DOM navigation components.
 */
public final class TreeNavigationHelper {

    private static final Logger log = LoggerFactory.getLogger(TreeNavigationHelper.class);

    public enum SelectionState {
        SELECTED,
        UNSELECTED,
        INDETERMINATE,
        UNKNOWN
    }

    private TreeNavigationHelper() {
    }

    /**
     * Parses a nodePath object (List or String) into clean non-empty trimmed path segments.
     */
    public static List<String> parsePath(Object pathObj) {
        if (pathObj == null) {
            return Collections.emptyList();
        }
        if (pathObj instanceof List<?> list) {
            List<String> segments = new ArrayList<>();
            for (Object item : list) {
                if (item != null && !String.valueOf(item).isBlank()) {
                    segments.add(String.valueOf(item).trim());
                }
            }
            return segments;
        }
        String pathStr = String.valueOf(pathObj).trim();
        if (pathStr.isBlank()) {
            return Collections.emptyList();
        }
        String delimiter = pathStr.contains(" > ") ? " > " : (pathStr.contains("/") ? "/" : ">");
        String[] parts = pathStr.split(delimiter);
        List<String> segments = new ArrayList<>();
        for (String p : parts) {
            String trimmed = p.trim();
            if (!trimmed.isBlank()) {
                segments.add(trimmed);
            }
        }
        return segments;
    }

    /**
     * Resolves the target tree node by traversing the hierarchical path from root,
     * expanding intermediate ancestor nodes and awaiting lazy-load completion.
     */
    public static Locator resolveTargetNode(Locator treeContainer, List<String> pathSegments, int lazyLoadTimeoutMs) {
        if (treeContainer == null || treeContainer.count() == 0) {
            throw TreeNodeNotFoundException.treeNotFound("Tree container locator did not match any element.");
        }
        if (pathSegments == null || pathSegments.isEmpty()) {
            throw TreeNodeNotFoundException.nodeNotFound("Path segments cannot be empty.", "non-empty nodePath", "empty");
        }

        Locator currentScope = treeContainer.first();
        Locator targetNode = null;

        for (int i = 0; i < pathSegments.size(); i++) {
            String segment = pathSegments.get(i);
            boolean isLastSegment = (i == pathSegments.size() - 1);

            // If the root scope itself is a treeitem matching the first path segment
            if (i == 0 && scopeMatchesSegment(currentScope, segment)) {
                targetNode = currentScope;
            } else {
                // Locate child treeitems under the current scope
                Locator candidates = findChildItemsInScope(currentScope, segment);
                int candidateCount = candidates.count();

                if (candidateCount == 0) {
                    throw TreeNodeNotFoundException.nodeNotFound(
                            "Tree node segment '" + segment + "' not found under path: " + pathSegments.subList(0, i + 1),
                            segment, "not found");
                }

                if (candidateCount > 1) {
                    // Check if candidates can be disambiguated by exact label or data-node-id
                    Locator exact = candidates.filter(new Locator.FilterOptions().setHasText(segment));
                    if (exact.count() == 1) {
                        targetNode = exact.first();
                    } else {
                        throw TreeNodeNotFoundException.nodeAmbiguous(
                                "Tree node segment '" + segment + "' is ambiguous (matched " + candidateCount + " candidate nodes at current scope).",
                                "single matching treeitem", candidateCount + " matches");
                    }
                } else {
                    targetNode = candidates.first();
                }
            }

            // Intermediate nodes MUST be expanded so child nodes are rendered
            if (!isLastSegment) {
                ensureNodeExpanded(targetNode, segment, lazyLoadTimeoutMs);
                // Next scope is the child group / subtree of this expanded node
                Locator group = targetNode.locator("[role='group'], ul, ol").first();
                if (group.count() > 0) {
                    currentScope = group;
                } else {
                    currentScope = targetNode;
                }
            }
        }

        return targetNode;
    }

    /**
     * Finds immediate child treeitems matching the segment label within scope.
     */
    public static Locator findChildItemsInScope(Locator scope, String segment) {
        // Query treeitems or list items within the current scope
        Locator items = scope.locator(":scope > [role='treeitem'], :scope > li, :scope > [role='group'] > [role='treeitem'], :scope > ul > li");
        if (items.count() == 0) {
            // Broader fallback for custom tree components
            items = scope.locator("[role='treeitem'], li, .tree-node, [data-node-label]");
        }

        return items.filter(new Locator.FilterOptions().setHasText(segment));
    }

    /**
     * Checks if a tree node is currently expanded.
     */
    public static boolean isNodeExpanded(Locator node) {
        Object val = node.evaluate("""
                (el) => {
                    const ariaExp = el.getAttribute('aria-expanded');
                    if (ariaExp !== null) {
                        return ariaExp.toLowerCase() === 'true';
                    }
                    // Check child button with aria-expanded
                    const btn = el.querySelector('button[aria-expanded], [aria-expanded]');
                    if (btn) {
                        return btn.getAttribute('aria-expanded') === 'true';
                    }
                    // Check child group visibility
                    const group = el.querySelector('[role="group"], ul, ol');
                    if (group) {
                        const style = window.getComputedStyle(group);
                        return style.display !== 'none' && style.visibility !== 'hidden' && !group.hasAttribute('hidden');
                    }
                    return false;
                }
                """);
        return Boolean.TRUE.equals(val);
    }

    /**
     * Checks if a tree node is expandable (has children or an expander control).
     */
    public static boolean isNodeExpandable(Locator node) {
        Object val = node.evaluate("""
                (el) => {
                    if (el.hasAttribute('aria-expanded')) return true;
                    if (el.querySelector('button[aria-expanded], [aria-expanded], .expander, .tree-toggle, svg.chevron, span.arrow')) return true;
                    if (el.querySelector('[role="group"], ul, ol')) return true;
                    if (el.classList.contains('has-children') || el.classList.contains('parent')) return true;
                    return false;
                }
                """);
        return Boolean.TRUE.equals(val);
    }

    /**
     * Clicks the expander toggle or node to ensure it becomes expanded, awaiting lazy-load.
     */
    public static void ensureNodeExpanded(Locator node, String nodeLabel, int lazyLoadTimeoutMs) {
        if (isNodeExpanded(node)) {
            return;
        }

        if (!isNodeExpandable(node)) {
            throw TreeNodeNotFoundException.notExpandable(
                    "Tree node '" + nodeLabel + "' is a leaf node and cannot be expanded.",
                    "expandable node", "leaf node"
            );
        }

        clickExpanderToggle(node);

        // Await lazy loading and child appearance
        boolean expanded = waitForExpansionState(node, true, lazyLoadTimeoutMs);
        if (!expanded) {
            throw TreeNodeNotFoundException.expansionFailed(
                    "Failed to expand tree node '" + nodeLabel + "' within timeout (" + lazyLoadTimeoutMs + "ms).",
                    "expanded", "collapsed"
            );
        }
    }

    /**
     * Clicks the expander toggle or node to ensure it becomes collapsed.
     */
    public static void ensureNodeCollapsed(Locator node, String nodeLabel, int timeoutMs) {
        if (!isNodeExpanded(node)) {
            return;
        }

        clickExpanderToggle(node);

        boolean collapsed = waitForExpansionState(node, false, timeoutMs);
        if (!collapsed) {
            throw TreeNodeNotFoundException.expansionFailed(
                    "Failed to collapse tree node '" + nodeLabel + "' within timeout (" + timeoutMs + "ms).",
                    "collapsed", "expanded"
            );
        }
    }

    /**
     * Clicks the toggle button or expander control of a node, strictly avoiding unrelated action/menu buttons.
     */
    public static void clickExpanderToggle(Locator node) {
        // 1. Direct or child control with explicit aria-expanded (excluding unrelated buttons and the treeitem container itself)
        Locator ariaToggle = node.locator(
                ":scope > button[aria-expanded], :scope > * > button[aria-expanded], :scope > [aria-expanded]:not([role='treeitem']), :scope > * > [aria-expanded]:not([role='treeitem'])"
        ).first();
        if (ariaToggle.count() > 0 && ariaToggle.isVisible()) {
            ariaToggle.click();
            return;
        }

        // 2. Dedicated expander controls by specialized classes/attributes, explicitly excluding action/menu/delete buttons
        Locator dedicatedToggle = node.locator(
                ":scope > .tree-toggle, :scope > .expander, :scope > .tree-expander, :scope > .chevron, :scope > .arrow, :scope > [data-action='toggle'], :scope > [data-action='expand'], " +
                ":scope > * > .tree-toggle, :scope > * > .expander, :scope > * > .tree-expander, :scope > * > .chevron, :scope > * > .arrow, :scope > * > [data-action='toggle'], :scope > * > [data-action='expand']"
        ).first();
        if (dedicatedToggle.count() > 0 && dedicatedToggle.isVisible()) {
            dedicatedToggle.click();
            return;
        }

        // 3. Fallback: click the node element directly, never an arbitrary child button
        node.first().click();
    }

    /**
     * Condition-based wait for node expansion state change and lazy-load resolution.
     */
    public static boolean waitForExpansionState(Locator node, boolean targetExpanded, int maxWaitMs) {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        while (System.currentTimeMillis() < deadline) {
            // Check if node is currently in loading state
            Boolean isLoading = (Boolean) node.evaluate("""
                    (el) => {
                        return el.getAttribute('aria-busy') === 'true'
                            || el.classList.contains('loading')
                            || el.classList.contains('is-loading')
                            || el.querySelector('.loading, .spinner, .tree-spinner, [aria-busy="true"]') !== null;
                    }
                    """);

            if (!Boolean.TRUE.equals(isLoading)) {
                boolean currentlyExpanded = isNodeExpanded(node);
                if (currentlyExpanded == targetExpanded) {
                    if (targetExpanded) {
                        Boolean hasGroupOrChildren = (Boolean) node.evaluate("""
                                (el) => {
                                    const group = el.querySelector('[role="group"], ul, ol');
                                    if (group) return true;
                                    const children = el.querySelectorAll('[role="treeitem"], li');
                                    return children.length > 0 || el.getAttribute('aria-expanded') === 'true';
                                }
                                """);
                        if (Boolean.TRUE.equals(hasGroupOrChildren)) {
                            return true;
                        }
                    } else {
                        return true;
                    }
                }
            }
            try {
                node.page().waitForTimeout(30);
            } catch (Exception e) {
                break;
            }
        }
        return isNodeExpanded(node) == targetExpanded;
    }

    /**
     * Derives the semantic selection state of a tree node.
     */
    public static SelectionState getSelectionState(Locator node) {
        String stateStr = (String) node.evaluate("""
                (el) => {
                    // 1. ARIA selected
                    const ariaSel = el.getAttribute('aria-selected');
                    if (ariaSel !== null) {
                        return ariaSel.toLowerCase() === 'true' ? 'SELECTED' : 'UNSELECTED';
                    }

                    // 2. ARIA checked
                    const ariaChk = el.getAttribute('aria-checked');
                    if (ariaChk !== null) {
                        if (ariaChk.toLowerCase() === 'mixed') return 'INDETERMINATE';
                        return ariaChk.toLowerCase() === 'true' ? 'SELECTED' : 'UNSELECTED';
                    }

                    // 3. Child checkbox / radio
                    const chk = el.querySelector('input[type="checkbox"], input[type="radio"], [role="checkbox"]');
                    if (chk) {
                        if (chk.indeterminate || chk.getAttribute('aria-checked') === 'mixed') return 'INDETERMINATE';
                        if (chk.checked || chk.getAttribute('aria-checked') === 'true') return 'SELECTED';
                        return 'UNSELECTED';
                    }

                    // 4. CSS class provenance
                    if (el.classList.contains('selected') || el.classList.contains('active')) {
                        return 'SELECTED';
                    }

                    return 'UNSELECTED';
                }
                """);

        if (stateStr == null) {
            return SelectionState.UNKNOWN;
        }
        try {
            return SelectionState.valueOf(stateStr);
        } catch (IllegalArgumentException e) {
            return SelectionState.UNKNOWN;
        }
    }

    public static boolean scopeMatchesSegment(Locator scope, String segment) {
        if (scope == null || segment == null || segment.isBlank()) return false;
        try {
            Boolean matches = (Boolean) scope.evaluate("""
                    (el, seg) => {
                        const role = el.getAttribute('role');
                        const isItem = role === 'treeitem' || el.tagName === 'LI' || el.classList.contains('tree-node') || el.classList.contains('treeitem');
                        if (!isItem) return false;
                        const label = el.getAttribute('aria-label') || el.getAttribute('data-node-label');
                        if (label && label.trim().toLowerCase() === seg.trim().toLowerCase()) return true;
                        const text = (el.innerText || el.textContent || '').trim();
                        return text === seg.trim() || text.startsWith(seg.trim());
                    }
                    """, segment);
            return Boolean.TRUE.equals(matches);
        } catch (Exception e) {
            return false;
        }
    }
}
