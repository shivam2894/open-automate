package com.openautomate.service.execution.assertion;

import com.microsoft.playwright.Locator;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.service.data.VariableInterpolator;

import java.util.Map;

/**
 * Authoritative and parameter-specific sensitivity classifier for test assertions.
 * Enforces two-tier classification with strict Tier 1 precedence, native DOM password inspection,
 * and action-aware filtering so non-sensitive state descriptions are never masked indiscriminately.
 */
public final class AssertionSensitivityClassifier {

    private AssertionSensitivityClassifier() {}

    /**
     * Determines whether the assertion evaluation on a specific parameter and target element is sensitive.
     */
    public static boolean isAssertionValueSensitive(
            ResolvedStepContext stepContext,
            String evaluatedParamKey,
            TestObject targetObject,
            Locator targetLocator) {
        if (stepContext == null) {
            return false;
        }

        ActionType action = stepContext.action();

        // 1. Action-Aware Filtering: State and existence assertions verify layout and state, not secret content.
        if (action == ActionType.VERIFY_ELEMENT_VISIBLE
                || action == ActionType.VERIFY_ELEMENT_NOT_VISIBLE
                || action == ActionType.VERIFY_ELEMENT_PRESENT
                || action == ActionType.VERIFY_ELEMENT_NOT_PRESENT
                || action == ActionType.VERIFY_ELEMENT_ENABLED
                || action == ActionType.VERIFY_ELEMENT_DISABLED
                || action == ActionType.VERIFY_ELEMENT_COUNT) {
            return false;
        }

        // 2. Tier 1: Explicit Parameter Sensitive Metadata (highest precedence)
        if (evaluatedParamKey != null && stepContext.isParameterExplicitlySensitive(evaluatedParamKey)) {
            return true;
        }

        // 3. Tier 1: Live DOM Password Inspection on Native Input
        // If the live DOM element is a password input, its value is always sensitive
        if (targetLocator != null) {
            try {
                Object result = targetLocator.evaluate(
                        "(el) => el instanceof HTMLInputElement && el.type === 'password'"
                );
                if (Boolean.TRUE.equals(result)) {
                    return true;
                }
            } catch (Exception ignored) {
                // If element is not in DOM or detached, continue to remaining checks
            }
        }

        // 4. Tier 1: Explicit Parameter Non-Sensitive Metadata (prevents heuristics from overriding)
        if (evaluatedParamKey != null && stepContext.isParameterExplicitlyNonSensitive(evaluatedParamKey)) {
            return false;
        }

        // 5. Tier 1: Authoritative Target Object Metadata (when parameter sensitivity is UNKNOWN)
        if (targetObject != null && Boolean.TRUE.equals(targetObject.getIsSensitive())) {
            return true;
        }

        // 6. Tier 2: Heuristic Fallback Safety Net (only when parameter sensitivity is UNKNOWN)
        if (evaluatedParamKey != null && VariableInterpolator.isSensitiveKey(evaluatedParamKey)) {
            return true;
        }
        if (evaluatedParamKey != null && stepContext.resolvedParameters() != null) {
            Object val = stepContext.resolvedParameters().get(evaluatedParamKey);
            if (val instanceof String strVal && isSensitiveExpression(strVal)) {
                return true;
            }
        }
        if (targetObject != null && targetObject.getName() != null && VariableInterpolator.isSensitiveKey(targetObject.getName())) {
            return true;
        }
        if (stepContext.name() != null && VariableInterpolator.isSensitiveKey(stepContext.name())) {
            return true;
        }
        if (stepContext.targetObjectId() != null && VariableInterpolator.isSensitiveKey(stepContext.targetObjectId())) {
            return true;
        }

        return false;
    }

    private static boolean isSensitiveExpression(String val) {
        if (val == null) return false;
        return val.toLowerCase().matches(".*\\$\\{.*(password|passwd|pwd|secret|token|apikey|credential).*\\}.*");
    }
}
