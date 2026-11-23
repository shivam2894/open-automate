package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.assertion.*;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.List;
import java.util.Map;

/**
 * Evaluates form control value assertions: VERIFY_INPUT_VALUE.
 */
public class ElementInputValueAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for VERIFY_INPUT_VALUE",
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
                    "Element not found in DOM for VERIFY_INPUT_VALUE",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        if (count > 1) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Expected unique element for VERIFY_INPUT_VALUE but found " + count + " matches.",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
            );
        }

        Map<String, Object> params = stepContext.resolvedParameters();
        Object rawExpected = params.get("expectedValue");
        if (rawExpected == null) {
            throw new IllegalArgumentException("expectedValue parameter is required for VERIFY_INPUT_VALUE");
        }
        String expectedValue = String.valueOf(rawExpected);

        AssertionComparisonMode mode = AssertionComparisonMode.fromString(
                params.get("comparisonMode") != null ? String.valueOf(params.get("comparisonMode")) : null,
                AssertionComparisonMode.EQUALS
        );
        boolean ignoreCase = Boolean.parseBoolean(String.valueOf(params.get("ignoreCase")));
        boolean trimWhitespace = params.get("trimWhitespace") == null
                || Boolean.parseBoolean(String.valueOf(params.get("trimWhitespace")));

        String actual;
        try {
            actual = locator.inputValue(new Locator.InputValueOptions().setTimeout(0));
        } catch (PlaywrightException pe) {
            throw new IllegalArgumentException("Target element is not an <input>, <textarea>, or <select> element: " + pe.getMessage(), pe);
        }

        boolean matched = StringComparisonHelper.compare(actual, expectedValue, mode, ignoreCase, trimWhitespace);
        if (matched) {
            return AssertionResult.pass();
        }

        return AssertionResult.fail(
                "ASSERTION_INPUT_VALUE_MISMATCH",
                expectedValue,
                actual,
                mode.name(),
                String.format("Input value did not match expected criteria. Expected: '%s', Actual: '%s' (mode=%s)",
                        expectedValue, actual != null ? actual : "", mode),
                "expectedValue"
        );
    }
}
