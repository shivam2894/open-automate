package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Page;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.assertion.*;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.Map;

/**
 * Evaluates page title assertions: VERIFY_PAGE_TITLE.
 */
public class PageTitleAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        Page page = context.getPage();
        if (page == null || page.isClosed()) {
            throw new IllegalStateException("Target page is closed or unavailable for VERIFY_PAGE_TITLE");
        }

        Map<String, Object> params = stepContext.resolvedParameters();
        Object rawExpected = params.get("expectedTitle");
        if (rawExpected == null) {
            throw new IllegalArgumentException("expectedTitle parameter is required for VERIFY_PAGE_TITLE");
        }
        String expectedTitle = String.valueOf(rawExpected);

        AssertionComparisonMode mode = AssertionComparisonMode.fromString(
                params.get("comparisonMode") != null ? String.valueOf(params.get("comparisonMode")) : null,
                AssertionComparisonMode.EQUALS
        );
        boolean ignoreCase = Boolean.parseBoolean(String.valueOf(params.get("ignoreCase")));
        boolean trimWhitespace = params.get("trimWhitespace") == null
                || Boolean.parseBoolean(String.valueOf(params.get("trimWhitespace")));

        String actual = page.title();

        boolean matched = StringComparisonHelper.compare(actual, expectedTitle, mode, ignoreCase, trimWhitespace);
        if (matched) {
            return AssertionResult.pass();
        }

        return AssertionResult.fail(
                "ASSERTION_TITLE_MISMATCH",
                expectedTitle,
                actual,
                mode.name(),
                String.format("Page title did not match expected criteria. Expected: '%s', Actual: '%s' (mode=%s)",
                        expectedTitle, actual != null ? actual : "", mode),
                "expectedTitle"
        );
    }
}
