package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.service.execution.wait.*;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Condition evaluator for WAIT_FOR_URL.
 * Supports traditional page navigation and modern client-side SPA routing (History API).
 */
public class UrlCondition implements WaitCondition {

    private final String targetUrl;
    private final String matchType; // "CONTAINS" (default), "EQUALS", "REGEX"
    private final Pattern compiledPattern;

    public UrlCondition(String targetUrl, String matchType) {
        this.targetUrl = targetUrl != null ? targetUrl.trim() : "";
        this.matchType = matchType != null ? matchType.toUpperCase().trim() : "CONTAINS";

        if (this.targetUrl.isEmpty()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "Action WAIT_FOR_URL requires a non-empty 'url' parameter",
                    0L,
                    "non-empty url",
                    "empty/null",
                    "root"
            );
        }

        if ("REGEX".equals(this.matchType)) {
            try {
                this.compiledPattern = Pattern.compile(this.targetUrl);
            } catch (PatternSyntaxException pse) {
                throw new WaitExecutionException(
                        WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                        "Invalid regular expression in url parameter: " + pse.getMessage(),
                        0L,
                        "valid regex",
                        this.targetUrl,
                        "root",
                        pse
                );
            }
        } else {
            this.compiledPattern = null;
        }
    }

    @Override
    public WaitResult evaluate(WaitExecutionContext context) {
        if (targetUrl.isEmpty()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "Action WAIT_FOR_URL requires a non-empty 'url' parameter",
                    context.getElapsedDurationMs(),
                    "non-empty url",
                    "empty/null",
                    "root"
            );
        }

        Page page = context.getPage();
        if (page == null || page.isClosed()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_PAGE_CLOSED,
                    "Target page is closed or null",
                    context.getElapsedDurationMs(),
                    "page open",
                    "page closed",
                    "root"
            );
        }

        String lastUrl = "";

        while (!context.isDeadlineExhausted()) {
            context.checkCancelled();

            try {
                String currentUrl = page.url();
                lastUrl = currentUrl != null ? currentUrl : "";

                if (matches(currentUrl)) {
                    return WaitResult.satisfied(
                            context.getElapsedDurationMs(),
                            "Page URL matched expected (" + matchType + " '" + targetUrl + "')",
                            currentUrl
                    );
                }

                // Check live window.location.href for immediate SPA pushState detection
                try {
                    Object jsUrl = page.evaluate("() => window.location.href");
                    if (jsUrl != null) {
                        String domUrl = String.valueOf(jsUrl);
                        if (!domUrl.equals(currentUrl)) {
                            lastUrl = domUrl;
                            if (matches(domUrl)) {
                                return WaitResult.satisfied(
                                        context.getElapsedDurationMs(),
                                        "Page URL matched expected via client-side routing (" + matchType + " '" + targetUrl + "')",
                                        domUrl
                                );
                            }
                        }
                    }
                } catch (Exception ignored) {
                    // Ignore transient JS evaluation errors during navigation
                }
            } catch (PlaywrightException pe) {
                String msg = pe.getMessage() != null ? pe.getMessage().toLowerCase() : "";
                if (msg.contains("target page, context or browser has been closed")) {
                    throw new WaitExecutionException(
                            WaitFailureReason.WAIT_PAGE_CLOSED,
                            "Page or browser closed during wait evaluation",
                            context.getElapsedDurationMs(),
                            "page open",
                            "page closed",
                            "root",
                            pe
                    );
                }
                throw pe;
            }

            context.pollPause(50);
        }

        throw new WaitExecutionException(
                WaitFailureReason.WAIT_TIMEOUT,
                "Timed out after " + context.getTimeoutMs() + "ms waiting for page URL to " +
                        matchType.toLowerCase() + " '" + targetUrl + "' (final URL: '" + lastUrl + "')",
                context.getElapsedDurationMs(),
                targetUrl,
                lastUrl,
                "root"
        );
    }

    private boolean matches(String currentUrl) {
        if (currentUrl == null) {
            return false;
        }
        if ("REGEX".equals(matchType) && compiledPattern != null) {
            return compiledPattern.matcher(currentUrl).find();
        }
        if ("EQUALS".equals(matchType)) {
            String normCurrent = normalizeUrl(currentUrl);
            String normTarget = normalizeUrl(targetUrl);
            return normCurrent.equals(normTarget);
        }
        return currentUrl.contains(targetUrl);
    }

    private String normalizeUrl(String url) {
        if (url == null) return "";
        String s = url.trim();
        if (s.endsWith("/") && s.length() > 1) {
            return s.substring(0, s.length() - 1);
        }
        return s;
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_URL [" + matchType + " '" + targetUrl + "']";
    }
}
