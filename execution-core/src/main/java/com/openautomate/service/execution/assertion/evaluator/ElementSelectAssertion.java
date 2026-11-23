package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.assertion.AssertionExecutionContext;
import com.openautomate.service.execution.assertion.AssertionEvaluator;
import com.openautomate.service.execution.assertion.AssertionResult;
import com.openautomate.service.execution.assertion.ResolvedStepContext;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.*;

/**
 * Evaluates select option assertions: VERIFY_SELECTED_OPTION on native &lt;select&gt; controls.
 */
public class ElementSelectAssertion implements AssertionEvaluator {

    @Override
    @SuppressWarnings("unchecked")
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for select assertion",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, 0, "root", "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        Locator locator = scopedLocator.getPrimaryLocator();
        int count = locator.count();

        if (count == 0) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Element not found in DOM for VERIFY_SELECTED_OPTION",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        if (count > 1) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Expected unique element for VERIFY_SELECTED_OPTION but found " + count + " matches.",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
            );
        }

        Map<?, ?> selectInfo = (Map<?, ?>) locator.evaluate(
                """
                (el) => {
                    if (el.tagName.toLowerCase() !== 'select') {
                        return { valid: false };
                    }
                    return {
                        valid: true,
                        isMultiple: Boolean(el.multiple),
                        options: Array.from(el.selectedOptions).map(opt => ({
                            value: opt.value,
                            label: opt.text ? opt.text.trim() : ''
                        }))
                    };
                }
                """
        );

        if (selectInfo == null || !Boolean.TRUE.equals(selectInfo.get("valid"))) {
            throw new IllegalArgumentException("Target element is not a <select> element");
        }

        List<Map<String, Object>> options = (List<Map<String, Object>>) selectInfo.get("options");
        List<String> actualValues = new ArrayList<>();
        List<String> actualLabels = new ArrayList<>();
        if (options != null) {
            for (Map<String, Object> opt : options) {
                actualValues.add(opt.get("value") != null ? String.valueOf(opt.get("value")) : "");
                actualLabels.add(opt.get("label") != null ? String.valueOf(opt.get("label")) : "");
            }
        }

        Map<String, Object> params = stepContext.resolvedParameters();
        String expectedValue = params.get("expectedValue") != null ? String.valueOf(params.get("expectedValue")) : null;
        String expectedLabel = params.get("expectedLabel") != null ? String.valueOf(params.get("expectedLabel")) : null;
        List<String> expectedValues = parseStringList(params.get("expectedValues"));
        List<String> expectedLabels = parseStringList(params.get("expectedLabels"));
        boolean matchExactOrder = Boolean.parseBoolean(String.valueOf(params.get("matchExactOrder")));

        int targetParamCount = 0;
        if (expectedValue != null) targetParamCount++;
        if (expectedLabel != null) targetParamCount++;
        if (expectedValues != null) targetParamCount++;
        if (expectedLabels != null) targetParamCount++;

        if (targetParamCount == 0) {
            throw new IllegalArgumentException("Action VERIFY_SELECTED_OPTION requires exactly one assertion target parameter: either expectedValue, expectedLabel, expectedValues, or expectedLabels");
        }
        if (targetParamCount > 1) {
            throw new IllegalArgumentException("Action VERIFY_SELECTED_OPTION requires exactly one assertion target parameter: cannot specify multiple of expectedValue, expectedLabel, expectedValues, or expectedLabels");
        }

        if (expectedValues != null) {
            if (new HashSet<>(expectedValues).size() != expectedValues.size()) {
                throw new IllegalArgumentException("Parameter 'expectedValues' contains duplicate values: " + expectedValues);
            }
        }
        if (expectedLabels != null) {
            if (new HashSet<>(expectedLabels).size() != expectedLabels.size()) {
                throw new IllegalArgumentException("Parameter 'expectedLabels' contains duplicate labels: " + expectedLabels);
            }
        }

        String targetName = targetObject != null ? targetObject.getName() : "select";
        if (expectedValue != null) {
            if (actualValues.isEmpty()) {
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedValue,
                        "<none>",
                        "EQUALS",
                        "Expected selected option value '" + expectedValue + "', but no option was selected in '" + targetName + "'",
                        "expectedValue"
                );
            }
            if (actualValues.size() > 1) {
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedValue,
                        actualValues,
                        "EQUALS",
                        "Expected single selected option value '" + expectedValue + "', but multiple options were selected " + actualValues + " in '" + targetName + "'",
                        "expectedValue"
                );
            }
            if (!Objects.equals(expectedValue, actualValues.get(0))) {
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedValue,
                        actualValues.get(0),
                        "EQUALS",
                        "Expected selected option value '" + expectedValue + "' but found '" + actualValues.get(0) + "' in '" + targetName + "'",
                        "expectedValue"
                );
            }
        }

        if (expectedLabel != null) {
            if (actualLabels.isEmpty()) {
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedLabel,
                        "<none>",
                        "EQUALS",
                        "Expected selected option label '" + expectedLabel + "', but no option was selected in '" + targetName + "'",
                        "expectedLabel"
                );
            }
            if (actualLabels.size() > 1) {
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedLabel,
                        actualLabels,
                        "EQUALS",
                        "Expected single selected option label '" + expectedLabel + "', but multiple options were selected " + actualLabels + " in '" + targetName + "'",
                        "expectedLabel"
                );
            }
            if (!Objects.equals(expectedLabel.trim(), actualLabels.get(0).trim())) {
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedLabel,
                        actualLabels.get(0),
                        "EQUALS",
                        "Expected selected option label '" + expectedLabel + "' but found '" + actualLabels.get(0) + "' in '" + targetName + "'",
                        "expectedLabel"
                );
            }
        }

        if (expectedValues != null) {
            boolean matched;
            if (matchExactOrder) {
                matched = actualValues.equals(expectedValues);
            } else {
                matched = new HashSet<>(actualValues).equals(new HashSet<>(expectedValues))
                        && actualValues.size() == expectedValues.size();
            }
            if (!matched) {
                List<String> missing = expectedValues.stream().filter(v -> !actualValues.contains(v)).toList();
                List<String> unexpected = actualValues.stream().filter(v -> !expectedValues.contains(v)).toList();
                String diffMsg = "";
                if (!missing.isEmpty() || !unexpected.isEmpty()) {
                    diffMsg = " (missing: " + missing + ", unexpected: " + unexpected + ")";
                }
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedValues,
                        actualValues,
                        matchExactOrder ? "EXACT_ORDER" : "EQUALS",
                        "Expected selected option values " + expectedValues + " but found " + actualValues + diffMsg,
                        "expectedValues"
                );
            }
        }

        if (expectedLabels != null) {
            boolean matched;
            if (matchExactOrder) {
                matched = actualLabels.equals(expectedLabels);
            } else {
                matched = new HashSet<>(actualLabels).equals(new HashSet<>(expectedLabels))
                        && actualLabels.size() == expectedLabels.size();
            }
            if (!matched) {
                List<String> missing = expectedLabels.stream().filter(l -> !actualLabels.contains(l)).toList();
                List<String> unexpected = actualLabels.stream().filter(l -> !expectedLabels.contains(l)).toList();
                String diffMsg = "";
                if (!missing.isEmpty() || !unexpected.isEmpty()) {
                    diffMsg = " (missing: " + missing + ", unexpected: " + unexpected + ")";
                }
                return AssertionResult.fail(
                        "ASSERTION_SELECT_OPTION_MISMATCH",
                        expectedLabels,
                        actualLabels,
                        matchExactOrder ? "EXACT_ORDER" : "EQUALS",
                        "Expected selected option labels " + expectedLabels + " but found " + actualLabels + diffMsg,
                        "expectedLabels"
                );
            }
        }

        return AssertionResult.pass();
    }

    @SuppressWarnings("unchecked")
    private List<String> parseStringList(Object obj) {
        if (obj == null) return null;
        if (obj instanceof List<?> list) {
            List<String> result = new ArrayList<>();
            for (Object item : list) {
                result.add(item != null ? String.valueOf(item) : "");
            }
            return result;
        }
        if (obj instanceof String str) {
            if (str.isBlank()) return null;
            return Arrays.stream(str.split(","))
                    .map(String::trim)
                    .toList();
        }
        return null;
    }
}
