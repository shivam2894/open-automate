package com.openautomate.service.execution.healing;

import com.openautomate.model.ActionType;
import com.openautomate.model.healing.ElementFingerprint;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Explicit, conservative action-risk classification for Self-Healing auto-execution policy (Phase 5C).
 */
public final class ActionRiskClassifier {

    public enum ActionRisk {
        LOW(0.75, true),
        MEDIUM(0.80, true),
        HIGH(1.00, false);

        private final double minConfidence;
        private final boolean autoExecuteAllowed;

        ActionRisk(double minConfidence, boolean autoExecuteAllowed) {
            this.minConfidence = minConfidence;
            this.autoExecuteAllowed = autoExecuteAllowed;
        }

        public double getMinConfidence() {
            return minConfidence;
        }

        public boolean isAutoExecuteAllowed() {
            return autoExecuteAllowed;
        }
    }

    private static final Set<ActionType> LOW_RISK_ACTIONS = Set.of(
            ActionType.HOVER,
            ActionType.SCROLL_PAGE,
            ActionType.WAIT_FOR_ELEMENT_VISIBLE,
            ActionType.WAIT_FOR_ELEMENT_HIDDEN,
            ActionType.WAIT_FOR_ELEMENT_PRESENT,
            ActionType.WAIT_FOR_ELEMENT_ABSENT,
            ActionType.WAIT_FOR_ELEMENT_ENABLED,
            ActionType.WAIT_FOR_ELEMENT_DISABLED,
            ActionType.WAIT_FOR_ELEMENT_STABLE,
            ActionType.WAIT_FOR_TEXT,
            ActionType.WAIT_FOR_ATTRIBUTE,
            ActionType.VERIFY_ELEMENT_PRESENT,
            ActionType.VERIFY_ELEMENT_NOT_PRESENT,
            ActionType.VERIFY_ELEMENT_VISIBLE,
            ActionType.VERIFY_ELEMENT_NOT_VISIBLE,
            ActionType.VERIFY_ELEMENT_ENABLED,
            ActionType.VERIFY_ELEMENT_DISABLED,
            ActionType.VERIFY_CHECKED,
            ActionType.VERIFY_NOT_CHECKED,
            ActionType.VERIFY_RADIO_SELECTED,
            ActionType.VERIFY_RADIO_NOT_SELECTED,
            ActionType.VERIFY_SELECTED_OPTION,
            ActionType.VERIFY_TEXT,
            ActionType.VERIFY_ATTRIBUTE,
            ActionType.VERIFY_INPUT_VALUE,
            ActionType.VERIFY_ELEMENT_COUNT
    );

    private static final Set<ActionType> MEDIUM_RISK_ACTIONS = Set.of(
            ActionType.CLICK,
            ActionType.DOUBLE_CLICK,
            ActionType.RIGHT_CLICK,
            ActionType.DRAG_TO,
            ActionType.SET_TEXT,
            ActionType.CLEAR_TEXT,
            ActionType.SELECT_OPTION,
            ActionType.SELECT_CUSTOM_OPTION,
            ActionType.PRESS_KEY,
            ActionType.CHECK,
            ActionType.UNCHECK,
            ActionType.SET_CHECKED,
            ActionType.SELECT_RADIO,
            ActionType.SET_RANGE_VALUE,
            ActionType.SET_COLOR,
            ActionType.SET_DATE_TIME,
            ActionType.SET_CONTENTEDITABLE_TEXT,
            ActionType.FORMAT_RICH_TEXT,
            ActionType.SELECT_COMBOBOX_OPTION,
            ActionType.SELECT_CALENDAR_DATE,
            ActionType.SET_SLIDER_VALUE,
            ActionType.INTERACT_TABLE_CELL,
            ActionType.EXPAND_TREE_NODE,
            ActionType.SELECT_TREE_NODE,
            ActionType.SCROLL_TO_VIRTUAL_ITEM
    );

    private static final Pattern HIGH_RISK_SEMANTIC_PATTERN = Pattern.compile(
            "(?i)\\b(delete|remove|destroy|drop|purge|terminate|revoke|pay|purchase|checkout|transfer|wire|refund|approve|grant|admin)\\b"
    );

    private ActionRiskClassifier() {
    }

    public static ActionRisk classify(ActionType action, ElementFingerprint referenceFingerprint) {
        if (action == null) {
            return ActionRisk.HIGH;
        }
        if (isDestructiveTarget(referenceFingerprint)) {
            return ActionRisk.HIGH;
        }
        if (LOW_RISK_ACTIONS.contains(action)) {
            return ActionRisk.LOW;
        }
        if (MEDIUM_RISK_ACTIONS.contains(action)) {
            return ActionRisk.MEDIUM;
        }
        // Unknown or high-impact actions (UPLOAD_FILE, DOWNLOAD_FILE, CLOSE_TAB, GRANT_PERMISSIONS, etc.)
        return ActionRisk.HIGH;
    }

    private static boolean isDestructiveTarget(ElementFingerprint fp) {
        if (fp == null) return false;
        StringBuilder sb = new StringBuilder();
        if (fp.identity() != null) {
            if (fp.identity().testId() != null) sb.append(fp.identity().testId()).append(' ');
            if (fp.identity().id() != null) sb.append(fp.identity().id()).append(' ');
            if (fp.identity().name() != null) sb.append(fp.identity().name()).append(' ');
        }
        if (fp.semantic() != null) {
            if (fp.semantic().accessibleName() != null) sb.append(fp.semantic().accessibleName()).append(' ');
            if (fp.semantic().textPreview() != null) sb.append(fp.semantic().textPreview()).append(' ');
        }
        String combined = sb.toString().toLowerCase(Locale.ROOT);
        return HIGH_RISK_SEMANTIC_PATTERN.matcher(combined).find();
    }
}
