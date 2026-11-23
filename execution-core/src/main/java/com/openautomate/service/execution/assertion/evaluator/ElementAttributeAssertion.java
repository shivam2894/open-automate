package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.assertion.*;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.List;
import java.util.Map;

/**
 * Evaluates element attribute assertions: VERIFY_ATTRIBUTE.
 */
public class ElementAttributeAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for VERIFY_ATTRIBUTE",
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
                    "Element not found in DOM for VERIFY_ATTRIBUTE",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        if (count > 1) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Expected unique element for VERIFY_ATTRIBUTE but found " + count + " matches.",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
            );
        }

        Map<String, Object> params = stepContext.resolvedParameters();
        Object rawAttr = params.get("attributeName");
        if (rawAttr == null || String.valueOf(rawAttr).isBlank()) {
            throw new IllegalArgumentException("attributeName parameter is required for VERIFY_ATTRIBUTE");
        }
        String attributeName = String.valueOf(rawAttr).trim();

        AssertionComparisonMode mode = AssertionComparisonMode.fromString(
                params.get("comparisonMode") != null ? String.valueOf(params.get("comparisonMode")) : null,
                AssertionComparisonMode.EQUALS
        );
        boolean ignoreCase = Boolean.parseBoolean(String.valueOf(params.get("ignoreCase")));

        String expectedValue = params.get("expectedValue") != null ? String.valueOf(params.get("expectedValue")) : null;
        String actual = locator.getAttribute(attributeName, new Locator.GetAttributeOptions().setTimeout(0));

        if (mode == AssertionComparisonMode.EXISTS) {
            if (actual != null) {
                return AssertionResult.pass();
            }
            return AssertionResult.fail(
                    "ASSERTION_ATTRIBUTE_MISMATCH",
                    "attribute exists",
                    "attribute absent",
                    "EXISTS",
                    "Attribute '" + attributeName + "' was expected to exist, but was absent.",
                    "expectedValue"
            );
        }

        if (mode == AssertionComparisonMode.ABSENT) {
            if (actual == null) {
                return AssertionResult.pass();
            }
            return AssertionResult.fail(
                    "ASSERTION_ATTRIBUTE_MISMATCH",
                    "attribute absent",
                    "attribute present with value: " + actual,
                    "ABSENT",
                    "Attribute '" + attributeName + "' was expected to be absent, but was present with value '" + actual + "'.",
                    "expectedValue"
            );
        }

        if (actual == null) {
            return AssertionResult.fail(
                    "ASSERTION_ATTRIBUTE_MISMATCH",
                    expectedValue,
                    null,
                    mode.name(),
                    "Attribute '" + attributeName + "' was expected to have value '" + expectedValue + "', but attribute was absent.",
                    "expectedValue"
            );
        }

        boolean matched = StringComparisonHelper.compare(actual, expectedValue, mode, ignoreCase, false);
        if (matched) {
            return AssertionResult.pass();
        }

        return AssertionResult.fail(
                "ASSERTION_ATTRIBUTE_MISMATCH",
                expectedValue,
                actual,
                mode.name(),
                String.format("Attribute '%s' did not match expected criteria. Expected: '%s', Actual: '%s' (mode=%s)",
                        attributeName, expectedValue, actual, mode),
                "expectedValue"
        );
    }
}
