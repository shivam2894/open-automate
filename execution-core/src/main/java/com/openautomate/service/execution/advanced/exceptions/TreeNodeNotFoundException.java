package com.openautomate.service.execution.advanced.exceptions;

/**
 * Thrown when a hierarchical tree node, path segment, expansion, or selection operation fails.
 */
public class TreeNodeNotFoundException extends AdvancedElementException {

    public TreeNodeNotFoundException(String message) {
        this(message, "[TREE_NODE_NOT_FOUND]", null, null);
    }

    public TreeNodeNotFoundException(String message, String diagnosticCode) {
        this(message, diagnosticCode, null, null);
    }

    public TreeNodeNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue) {
        super(message, "TREE_NODE_NOT_FOUND", diagnosticCode, expectedValue, actualValue);
    }

    public TreeNodeNotFoundException(String message, String diagnosticCode, String expectedValue, String actualValue, Throwable cause) {
        super(message, "TREE_NODE_NOT_FOUND", diagnosticCode, expectedValue, actualValue, cause);
    }

    public static TreeNodeNotFoundException treeNotFound(String message) {
        return new TreeNodeNotFoundException(message, "[TREE_NOT_FOUND]");
    }

    public static TreeNodeNotFoundException nodeNotFound(String message, String expected, String actual) {
        return new TreeNodeNotFoundException(message, "[TREE_NODE_NOT_FOUND]", expected, actual);
    }

    public static TreeNodeNotFoundException nodeAmbiguous(String message, String expected, String actual) {
        return new TreeNodeNotFoundException(message, "[TREE_NODE_AMBIGUOUS]", expected, actual);
    }

    public static TreeNodeNotFoundException notExpandable(String message, String expected, String actual) {
        return new TreeNodeNotFoundException(message, "[TREE_NODE_NOT_EXPANDABLE]", expected, actual);
    }

    public static TreeNodeNotFoundException expansionFailed(String message, String expected, String actual) {
        return new TreeNodeNotFoundException(message, "[TREE_NODE_EXPANSION_FAILED]", expected, actual);
    }

    public static TreeNodeNotFoundException selectionFailed(String message, String expected, String actual) {
        return new TreeNodeNotFoundException(message, "[TREE_NODE_SELECTION_FAILED]", expected, actual);
    }

    public static TreeNodeNotFoundException stateUnverifiable(String message, String expected, String actual) {
        return new TreeNodeNotFoundException(message, "[TREE_NODE_STATE_UNVERIFIABLE]", expected, actual);
    }
}
