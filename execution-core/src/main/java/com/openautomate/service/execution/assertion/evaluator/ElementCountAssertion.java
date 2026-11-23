package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.assertion.*;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.List;
import java.util.Map;

/**
 * Evaluates collection count assertions: VERIFY_ELEMENT_COUNT.
 */
public class ElementCountAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for VERIFY_ELEMENT_COUNT",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, 0, "root", "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        Locator locator = scopedLocator.getPrimaryLocator();
        int actualCount = locator.count();

        Map<String, Object> params = stepContext.resolvedParameters();
        Object rawExpected = params.get("expectedCount");
        if (rawExpected == null) {
            throw new IllegalArgumentException("expectedCount parameter is required for VERIFY_ELEMENT_COUNT");
        }

        int expectedCount;
        try {
            expectedCount = Integer.parseInt(String.valueOf(rawExpected).trim());
        } catch (NumberFormatException nfe) {
            throw new IllegalArgumentException("expectedCount must be a valid integer, received: " + rawExpected);
        }

        if (expectedCount < 0) {
            throw new IllegalArgumentException("expectedCount must be an integer >= 0 for VERIFY_ELEMENT_COUNT, but received: " + expectedCount);
        }

        AssertionComparisonMode mode = AssertionComparisonMode.fromString(
                params.get("comparisonMode") != null ? String.valueOf(params.get("comparisonMode")) : null,
                AssertionComparisonMode.EQUALS
        );

        boolean matched = switch (mode) {
            case EQUALS -> actualCount == expectedCount;
            case GREATER_THAN -> actualCount > expectedCount;
            case LESS_THAN -> actualCount < expectedCount;
            case AT_LEAST -> actualCount >= expectedCount;
            case AT_MOST -> actualCount <= expectedCount;
            default -> throw new IllegalArgumentException("Unsupported comparison mode for VERIFY_ELEMENT_COUNT: " + mode);
        };

        if (matched) {
            return AssertionResult.pass();
        }

        return AssertionResult.fail(
                "ASSERTION_COUNT_MISMATCH",
                expectedCount,
                actualCount,
                mode.name(),
                String.format("Element count did not match expected criteria. Expected: %d, Actual: %d (mode=%s)",
                        expectedCount, actualCount, mode),
                "expectedCount"
        );
    }
}
