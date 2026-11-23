package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Page;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.assertion.*;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.net.URI;
import java.util.Map;

/**
 * Evaluates page URL assertions: VERIFY_URL.
 */
public class PageUrlAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();

        Page page = context.getPage();
        if (page == null || page.isClosed()) {
            throw new IllegalStateException("Target page is closed or unavailable for VERIFY_URL");
        }

        Map<String, Object> params = stepContext.resolvedParameters();
        Object rawExpected = params.get("expectedUrl");
        if (rawExpected == null) {
            throw new IllegalArgumentException("expectedUrl parameter is required for VERIFY_URL");
        }
        String expectedUrl = String.valueOf(rawExpected);

        AssertionComparisonMode mode = AssertionComparisonMode.fromString(
                params.get("comparisonMode") != null ? String.valueOf(params.get("comparisonMode")) : null,
                AssertionComparisonMode.EQUALS
        );
        boolean ignoreCase = Boolean.parseBoolean(String.valueOf(params.get("ignoreCase")));
        boolean normalize = params.get("normalize") == null || Boolean.parseBoolean(String.valueOf(params.get("normalize")));

        String actual = page.url();

        if (normalize && mode != AssertionComparisonMode.MATCHES_REGEX) {
            actual = normalizeUrl(actual);
            expectedUrl = normalizeUrl(expectedUrl);
        }

        boolean matched = StringComparisonHelper.compare(actual, expectedUrl, mode, ignoreCase, false);
        if (matched) {
            return AssertionResult.pass();
        }

        return AssertionResult.fail(
                "ASSERTION_URL_MISMATCH",
                expectedUrl,
                actual,
                mode.name(),
                String.format("Page URL did not match expected criteria. Expected: '%s', Actual: '%s' (mode=%s)",
                        expectedUrl, actual != null ? actual : "", mode),
                "expectedUrl"
        );
    }

    private String normalizeUrl(String url) {
        if (url == null || url.isBlank()) return url;
        String trimmed = url.trim();
        try {
            URI uri = URI.create(trimmed);
            String path = uri.getPath();
            if (path != null && path.endsWith("/") && path.length() > 1) {
                path = path.substring(0, path.length() - 1);
            }
            URI normalized = new URI(
                    uri.getScheme() != null ? uri.getScheme().toLowerCase() : null,
                    uri.getUserInfo(),
                    uri.getHost() != null ? uri.getHost().toLowerCase() : null,
                    uri.getPort(),
                    path,
                    uri.getQuery(),
                    uri.getFragment()
            );
            return normalized.toString();
        } catch (Exception e) {
            // Fallback: strip single trailing slash if longer than 1 char
            if (trimmed.endsWith("/") && trimmed.length() > 1) {
                return trimmed.substring(0, trimmed.length() - 1);
            }
            return trimmed;
        }
    }
}
