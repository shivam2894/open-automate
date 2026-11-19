package com.openautomate.service.execution.wait.condition;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.TimeoutError;
import com.openautomate.service.execution.wait.*;

import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Condition evaluator for WAIT_FOR_NETWORK_RESPONSE.
 * Supports both standalone window listening and coordinated trigger-and-wait dispatch.
 */
public class NetworkResponseCondition implements WaitCondition {

    private final String urlPattern;
    private final String httpMethod;
    private final Integer expectedStatus;
    private final Runnable triggerAction; // Optional trigger action to execute after listener is armed
    private final Pattern compiledPattern;

    public NetworkResponseCondition(String urlPattern, String httpMethod, Integer expectedStatus, Runnable triggerAction) {
        this.urlPattern = urlPattern != null ? urlPattern.trim() : "";
        this.httpMethod = httpMethod != null && !httpMethod.isBlank() ? httpMethod.trim().toUpperCase() : null;
        this.expectedStatus = expectedStatus;
        this.triggerAction = triggerAction;

        Pattern p = null;
        if (!this.urlPattern.isEmpty()) {
            try {
                // If contains regex metacharacters, attempt compilation
                if (this.urlPattern.contains("*") || this.urlPattern.contains("?") || this.urlPattern.contains(".*")) {
                    String regex = toRegexPattern(this.urlPattern);
                    p = Pattern.compile(regex, Pattern.CASE_INSENSITIVE);
                }
            } catch (PatternSyntaxException ignored) {
            }
        }
        this.compiledPattern = p;
    }

    @Override
    public WaitResult evaluate(WaitExecutionContext context) {
        if (urlPattern.isEmpty()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_INVALID_CONFIGURATION,
                    "Action WAIT_FOR_NETWORK_RESPONSE requires a non-empty 'urlPattern' parameter",
                    context.getElapsedDurationMs(),
                    "non-empty urlPattern",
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

        context.checkCancelled();
        int remainingMs = context.getRemainingTimeoutMs();
        if (remainingMs <= 0) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_TIMEOUT,
                    "Timeout budget exhausted before awaiting network response",
                    context.getElapsedDurationMs(),
                    urlPattern,
                    "timeout",
                    "root"
            );
        }

        Predicate<Response> predicate = response -> {
            if (response == null) {
                return false;
            }
            // 1. URL pattern match
            String responseUrl = response.url();
            if (!matchesUrl(responseUrl)) {
                return false;
            }
            // 2. HTTP method match
            if (httpMethod != null) {
                try {
                    String method = response.request() != null ? response.request().method() : null;
                    if (method == null || !method.equalsIgnoreCase(httpMethod)) {
                        return false;
                    }
                } catch (Exception ignored) {
                    return false;
                }
            }
            // 3. Expected status code match
            if (expectedStatus != null) {
                if (response.status() != expectedStatus) {
                    return false;
                }
            }
            return true;
        };

        try {
            Runnable action = triggerAction != null ? triggerAction : () -> {};
            Response captured = page.waitForResponse(
                    predicate,
                    new Page.WaitForResponseOptions().setTimeout(remainingMs),
                    action
            );

            String summary = String.format("HTTP %d %s [%s]",
                    captured.status(),
                    captured.request() != null ? captured.request().method() : "",
                    captured.url()
            );

            return WaitResult.satisfied(
                    context.getElapsedDurationMs(),
                    "Captured matching network response: " + summary,
                    captured.url()
            );

        } catch (TimeoutError te) {
            String expectedDesc = String.format("%s %s (status %s)",
                    httpMethod != null ? httpMethod : "ANY",
                    urlPattern,
                    expectedStatus != null ? String.valueOf(expectedStatus) : "any"
            );
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_TIMEOUT,
                    "Timed out after " + context.getTimeoutMs() + "ms waiting for network response matching: " + expectedDesc,
                    context.getElapsedDurationMs(),
                    expectedDesc,
                    "no matching response",
                    "root",
                    te
            );
        } catch (PlaywrightException pe) {
            String msg = pe.getMessage() != null ? pe.getMessage().toLowerCase() : "";
            if (msg.contains("target page, context or browser has been closed")) {
                throw new WaitExecutionException(
                        WaitFailureReason.WAIT_PAGE_CLOSED,
                        "Page or browser closed while awaiting network response",
                        context.getElapsedDurationMs(),
                        "page open",
                        "page closed",
                        "root",
                        pe
                );
            }
            throw pe;
        }
    }

    private boolean matchesUrl(String responseUrl) {
        if (responseUrl == null) {
            return false;
        }
        if (compiledPattern != null) {
            return compiledPattern.matcher(responseUrl).find();
        }
        return responseUrl.contains(urlPattern);
    }

    private String toRegexPattern(String globOrPattern) {
        if (globOrPattern.startsWith("^") || globOrPattern.endsWith("$")) {
            return globOrPattern;
        }
        // Convert simple glob: * -> .*
        return globOrPattern
                .replace(".", "\\.")
                .replace("?", ".")
                .replace("**", ".*")
                .replace("*", "[^/]*");
    }

    @Override
    public String getDescription() {
        return "WAIT_FOR_NETWORK_RESPONSE [" + (httpMethod != null ? httpMethod + " " : "") + urlPattern +
                (expectedStatus != null ? " status=" + expectedStatus : "") + "]";
    }
}
