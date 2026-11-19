package com.openautomate.service.execution.wait;

import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.service.execution.*;
import com.openautomate.service.execution.wait.condition.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;

/**
 * Primary coordinator in execution-core for Phase 6 wait and synchronization actions.
 * Extracts parameters, constructs scoped locators, and evaluates condition pipelines.
 */
@Component
public class WaitActionHandler {

    private static final Logger log = LoggerFactory.getLogger(WaitActionHandler.class);

    private final WaitConditionEvaluator evaluator;
    private final PlaywrightLocatorResolver locatorResolver;

    public WaitActionHandler(WaitConditionEvaluator evaluator, PlaywrightLocatorResolver locatorResolver) {
        this.evaluator = evaluator;
        this.locatorResolver = locatorResolver;
    }

    public void executeWaitStep(
            BrowserSessionContext sessionContext,
            String projectId,
            TestStep step,
            int stepIndex,
            StepExecutionResult result,
            int timeoutMs,
            TestObjectResolver objectResolver
    ) {
        if (sessionContext == null) {
            throw new IllegalArgumentException("BrowserSessionContext cannot be null");
        }
        if (step == null || step.getAction() == null) {
            throw new IllegalArgumentException("TestStep or Action cannot be null");
        }

        ActionType action = step.getAction();
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();

        int effectiveTimeout = extractTimeout(params, timeoutMs, action);
        long testCaseDeadlineNano = sessionContext.getTestCaseDeadlineNano();
        long stepResultId = result != null ? (long) result.getStepIndex() : (long) stepIndex;
        Page page = sessionContext.getActivePage();

        if (page == null || page.isClosed()) {
            throw new WaitExecutionException(
                    WaitFailureReason.WAIT_PAGE_CLOSED,
                    "Target page is closed or null",
                    0L, "page open", "page closed", "root"
            );
        }

        WaitCondition condition;
        WaitExecutionContext waitContext;

        switch (action) {
            case WAIT_FOR_ELEMENT_VISIBLE: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                condition = new ElementVisibilityCondition(scopedLocator, true);
                break;
            }

            case WAIT_FOR_ELEMENT_HIDDEN: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                condition = new ElementVisibilityCondition(scopedLocator, false);
                break;
            }

            case WAIT_FOR_ELEMENT_PRESENT: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                condition = new ElementPresenceCondition(scopedLocator, true);
                break;
            }

            case WAIT_FOR_ELEMENT_ABSENT: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                condition = new ElementPresenceCondition(scopedLocator, false);
                break;
            }

            case WAIT_FOR_ELEMENT_ENABLED: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                condition = new ElementEnablementCondition(scopedLocator, true);
                break;
            }

            case WAIT_FOR_ELEMENT_DISABLED: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                condition = new ElementEnablementCondition(scopedLocator, false);
                break;
            }

            case WAIT_FOR_ELEMENT_STABLE: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                int stabilityWindow = parseInteger(params.get("stabilityWindowMs"), 200);
                condition = new ElementStabilityCondition(scopedLocator, stabilityWindow);
                break;
            }

            case WAIT_FOR_TEXT: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                String expectedText = parseString(params.get("expectedText"), "");
                String matchType = parseString(params.get("matchType"), "CONTAINS");
                boolean caseSensitive = parseBoolean(params.get("caseSensitive"), false);
                boolean trimWhitespace = parseBoolean(params.get("trimWhitespace"), true);
                condition = new ElementTextCondition(scopedLocator, expectedText, matchType, caseSensitive, trimWhitespace);
                break;
            }

            case WAIT_FOR_ATTRIBUTE: {
                TestObject testObject = requireTestObject(step, objectResolver);
                ScopedLocator scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, testObject, stepResultId);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, testObject.getName(), scopedLocator.getFramePath(), testCaseDeadlineNano);
                String attributeName = parseString(params.get("attributeName"), "");
                String expectedValue = params.get("expectedValue") != null ? String.valueOf(params.get("expectedValue")) : null;
                String matchType = parseString(params.get("matchType"), "EQUALS");
                boolean caseSensitive = parseBoolean(params.get("caseSensitive"), false);
                condition = new ElementAttributeCondition(scopedLocator, attributeName, expectedValue, matchType, caseSensitive);
                break;
            }

            case WAIT_FOR_URL: {
                String url = parseString(params.get("url"), "");
                if (url.isEmpty() && params.get("targetUrl") != null) {
                    url = String.valueOf(params.get("targetUrl")).trim();
                }
                String matchType = parseString(params.get("matchType"), "CONTAINS");
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, "Page", "root", testCaseDeadlineNano);
                condition = new UrlCondition(url, matchType);
                break;
            }

            case WAIT_FOR_PAGE_READINESS: {
                String state = parseString(params.get("state"), "DOMCONTENTLOADED");
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, "Page", "root", testCaseDeadlineNano);
                condition = new PageReadinessCondition(state);
                break;
            }

            case WAIT_FOR_FUNCTION: {
                String predicate = parseString(params.get("predicate"), "");
                int pollingInterval = parseInteger(params.get("pollingIntervalMs"), 100);
                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, "Page", "root", testCaseDeadlineNano);
                condition = new JavaScriptFunctionCondition(predicate, pollingInterval);
                break;
            }

            case WAIT_FOR_NETWORK_RESPONSE: {
                String urlPattern = parseString(params.get("urlPattern"), "");
                String httpMethod = parseString(params.get("httpMethod"), null);
                Integer expectedStatus = params.get("expectedStatus") != null
                        ? parseInteger(params.get("expectedStatus"), 0)
                        : null;
                if (expectedStatus != null && expectedStatus == 0) {
                    expectedStatus = null;
                }

                Runnable triggerAction = null;
                if (step.getObjectId() != null && !step.getObjectId().isBlank()) {
                    TestObject triggerObj = requireTestObject(step, objectResolver);
                    ResolvedLocator triggerResolved = locatorResolver.resolve(page, sessionContext, triggerObj, true, effectiveTimeout, stepResultId);
                    triggerAction = () -> triggerResolved.getLocator().click();
                }

                waitContext = new WaitExecutionContext(sessionContext, page, effectiveTimeout, "Network", "root", testCaseDeadlineNano);
                condition = new NetworkResponseCondition(urlPattern, httpMethod, expectedStatus, triggerAction);
                break;
            }

            default:
                throw new UnsupportedOperationException("Action type '" + action + "' is not a supported wait action.");
        }

        WaitResult waitResult = evaluator.evaluate(condition, waitContext);
        if (result != null) {
            result.setDiagnostic(waitResult.getDiagnostic());
            result.setDurationMs(waitResult.getElapsedDurationMs());
        }
    }

    private TestObject requireTestObject(TestStep step, TestObjectResolver objectResolver) {
        String objectId = step.getObjectId();
        if (objectId == null || objectId.isBlank()) {
            throw new IllegalArgumentException("Action '" + step.getAction() + "' requires a valid referenced objectId.");
        }
        if (objectResolver == null) {
            throw new IllegalArgumentException("TestObjectResolver cannot be null when resolving step objects.");
        }
        TestObject testObject = objectResolver.resolveObject(objectId);
        if (testObject == null) {
            throw new LocatorResolutionException(objectId, objectId,
                    "Target object '" + objectId + "' could not be resolved from repository.", Collections.emptyList());
        }
        return testObject;
    }

    private int extractTimeout(Map<String, Object> params, int executionTimeoutMs, ActionType action) {
        if (params.get("timeoutMs") != null) {
            try {
                int custom = Integer.parseInt(String.valueOf(params.get("timeoutMs")).trim());
                if (custom > 0) return custom;
            } catch (NumberFormatException ignored) {}
        }
        if (executionTimeoutMs > 0) {
            return executionTimeoutMs;
        }
        return switch (action) {
            case WAIT_FOR_PAGE_READINESS -> 30000;
            case WAIT_FOR_URL, WAIT_FOR_NETWORK_RESPONSE -> 15000;
            default -> 10000;
        };
    }

    private String parseString(Object obj, String defaultVal) {
        if (obj == null) return defaultVal;
        String s = String.valueOf(obj).trim();
        return s.isEmpty() ? defaultVal : s;
    }

    private int parseInteger(Object obj, int defaultVal) {
        if (obj == null) return defaultVal;
        try {
            return Integer.parseInt(String.valueOf(obj).trim());
        } catch (NumberFormatException e) {
            return defaultVal;
        }
    }

    private boolean parseBoolean(Object obj, boolean defaultVal) {
        if (obj == null) return defaultVal;
        return Boolean.parseBoolean(String.valueOf(obj).trim());
    }
}
