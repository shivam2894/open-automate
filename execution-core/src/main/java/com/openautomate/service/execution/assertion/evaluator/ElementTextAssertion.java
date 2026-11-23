package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Locator;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.assertion.*;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.List;
import java.util.Map;

/**
 * Evaluates element text assertions: VERIFY_TEXT.
 */
public class ElementTextAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for VERIFY_TEXT",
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
                    "Element not found in DOM for VERIFY_TEXT",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        if (count > 1) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Expected unique element for VERIFY_TEXT but found " + count + " matches.",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
            );
        }

        Map<String, Object> params = stepContext.resolvedParameters();
        Object rawExpected = params.get("expectedText");
        if (rawExpected == null) {
            throw new IllegalArgumentException("expectedText parameter is required for VERIFY_TEXT");
        }
        String expectedText = String.valueOf(rawExpected);

        AssertionComparisonMode mode = AssertionComparisonMode.fromString(
                params.get("comparisonMode") != null ? String.valueOf(params.get("comparisonMode")) : null,
                AssertionComparisonMode.CONTAINS
        );
        TextSource textSource = TextSource.fromString(
                params.get("textSource") != null ? String.valueOf(params.get("textSource")) : null,
                TextSource.INNER_TEXT
        );
        boolean ignoreCase = Boolean.parseBoolean(String.valueOf(params.get("ignoreCase")));
        boolean trimWhitespace = params.get("trimWhitespace") == null
                || Boolean.parseBoolean(String.valueOf(params.get("trimWhitespace")));

        String actual;
        if (textSource == TextSource.TEXT_CONTENT) {
            actual = locator.textContent(new Locator.TextContentOptions().setTimeout(0));
        } else {
            actual = locator.innerText(new Locator.InnerTextOptions().setTimeout(0));
        }

        boolean matched = StringComparisonHelper.compare(actual, expectedText, mode, ignoreCase, trimWhitespace);
        if (matched) {
            return AssertionResult.pass();
        }

        return AssertionResult.fail(
                "ASSERTION_TEXT_MISMATCH",
                expectedText,
                actual,
                mode.name(),
                String.format("Element text did not match expected criteria. Expected: '%s', Actual: '%s' (mode=%s)",
                        expectedText, actual != null ? actual : "", mode),
                "expectedText"
        );
    }
}
