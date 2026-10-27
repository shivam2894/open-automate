package com.openautomate.service.execution;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitUntilState;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.ObjectRepositoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Executes a single declarative TestStep using Playwright.
 */
@Component
public class StepExecutor {

    private static final Logger log = LoggerFactory.getLogger(StepExecutor.class);

    private final PlaywrightLocatorResolver locatorResolver;
    private final ObjectRepositoryService objectRepositoryService;
    private final NetworkSafetyValidator networkSafetyValidator;

    public StepExecutor(PlaywrightLocatorResolver locatorResolver,
                        ObjectRepositoryService objectRepositoryService,
                        NetworkSafetyValidator networkSafetyValidator) {
        this.locatorResolver = locatorResolver;
        this.objectRepositoryService = objectRepositoryService;
        this.networkSafetyValidator = networkSafetyValidator;
    }

    /**
     * Executes a single test step against the given page within the timeout budget.
     *
     * @param page      the active Playwright page
     * @param projectId the project containing referenced test objects
     * @param step      the test step definition
     * @param stepIndex 1-based index of the step in the test case
     * @param timeoutMs bounded timeout in milliseconds
     * @return StepExecutionResult containing outcome, timing, and diagnostic details
     */
    public StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex, int timeoutMs) {
        return executeStep(page, projectId, step, stepIndex, timeoutMs, null);
    }

    public StepExecutionResult executeStep(Page page, String projectId, TestStep step, int stepIndex, int timeoutMs, TestObjectResolver objectResolver) {
        StepExecutionResult result = new StepExecutionResult(step.getId(), stepIndex, step.getName(), step.getAction());
        long startTime = System.currentTimeMillis();
        log.debug("Executing step {} ('{}', action={}) in project {}", stepIndex, step.getName(), step.getAction(), projectId);

        try {
            ActionType action = step.getAction();
            if (action == null) {
                throw new IllegalArgumentException("Step action cannot be null.");
            }

            switch (action) {
                case OPEN_URL:
                    executeOpenUrl(page, step, timeoutMs);
                    break;

                case CLICK:
                    executeClick(page, projectId, step, result, timeoutMs, objectResolver);
                    break;

                case SET_TEXT:
                    executeSetText(page, projectId, step, result, timeoutMs, objectResolver);
                    break;

                case CLEAR_TEXT:
                    executeClearText(page, projectId, step, result, timeoutMs, objectResolver);
                    break;

                case VERIFY_ELEMENT_VISIBLE:
                    executeVerifyElementVisible(page, projectId, step, result, timeoutMs, objectResolver);
                    break;

                case VERIFY_TEXT:
                    executeVerifyText(page, projectId, step, result, timeoutMs, objectResolver);
                    break;

                case VERIFY_TEXT_EQUALS:
                    executeVerifyTextEquals(page, projectId, step, result, timeoutMs, objectResolver);
                    break;

                default:
                    throw new UnsupportedOperationException("Action type '" + action + "' is not supported by the execution engine.");
            }

            result.setStatus(StepExecutionStatus.PASSED);

        } catch (AssertionFailureException afe) {
            log.warn("Step {} assertion failed: {}", stepIndex, afe.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(afe.getMessage());
            result.setDiagnostic(String.format("Assertion Failed. Expected: '%s', Actual: '%s'",
                    afe.getExpectedValue() != null ? afe.getExpectedValue() : "<none>",
                    afe.getActualValue() != null ? afe.getActualValue() : "<none>"));

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory("ASSERTION_FAILED");
            failure.setMessage(afe.getMessage());
            failure.setExpectedValue(afe.getExpectedValue());
            failure.setActualValue(afe.getActualValue());
            failure.setTechnicalDetails(result.getDiagnostic());
            result.setFailureDetails(failure);

        } catch (LocatorResolutionException lre) {
            log.warn("Step {} locator resolution failed: {}", stepIndex, lre.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);

            String targetName = lre.getObjectName() != null ? lre.getObjectName() : (step.getObjectId() != null ? step.getObjectId() : "element");
            String shortMsg = String.format("The target element '%s' could not be located on the page.", targetName);
            result.setErrorMessage(shortMsg);
            result.setDiagnostic(lre.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory("LOCATOR_RESOLUTION_FAILED");
            failure.setMessage(shortMsg);
            failure.setTargetObjectId(lre.getObjectId());
            failure.setTargetObjectName(lre.getObjectName());
            failure.setAttemptedLocatorCount(lre.getLocatorAttempts() != null && !lre.getLocatorAttempts().isEmpty()
                    ? lre.getLocatorAttempts().size()
                    : (lre.getAttemptedStrategies() != null ? lre.getAttemptedStrategies().size() : 0));
            failure.setLocatorAttempts(lre.getLocatorAttempts());
            failure.setTechnicalDetails(lre.getMessage());
            result.setFailureDetails(failure);

        } catch (SecurityException se) {
            log.error("Step {} security validation failed: {}", stepIndex, se.getMessage());
            result.setStatus(StepExecutionStatus.ERROR);
            result.setErrorMessage("Security Error: " + se.getMessage());
            result.setDiagnostic("Execution blocked by network safety policy: " + se.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory("SECURITY");
            failure.setMessage("Execution blocked by network safety policy: " + se.getMessage());
            failure.setTechnicalDetails(se.getMessage());
            result.setFailureDetails(failure);

        } catch (Exception ex) {
            log.error("Step {} execution error: {}", stepIndex, ex.getMessage(), ex);
            result.setStatus(StepExecutionStatus.ERROR);
            result.setErrorMessage(ex.getClass().getSimpleName() + ": " + ex.getMessage());
            result.setDiagnostic(ex.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory("ERROR");
            failure.setMessage(ex.getClass().getSimpleName() + ": " + ex.getMessage());
            failure.setTechnicalDetails(ex.getMessage());
            result.setFailureDetails(failure);
        } finally {
            long duration = Math.max(0, System.currentTimeMillis() - startTime);
            result.setDurationMs(duration);
            log.debug("Completed step {} ('{}', action={}) in {}ms with status={}",
                    stepIndex, step.getName(), step.getAction(), duration, result.getStatus());
        }

        return result;
    }

    private void executeOpenUrl(Page page, TestStep step, int timeoutMs) {
        String url = step.getParameters() != null ? (String) step.getParameters().get("url") : null;
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("Action OPEN_URL requires a non-empty 'url' parameter.");
        }

        networkSafetyValidator.validateUrl(url);

        page.navigate(url.trim(), new Page.NavigateOptions()
                .setTimeout(timeoutMs)
                .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
    }

    private void executeClick(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs, objectResolver);
        resolved.getLocator().click(new Locator.ClickOptions().setTimeout(timeoutMs));
    }

    private void executeSetText(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs, objectResolver);
        String text = step.getParameters() != null && step.getParameters().get("text") != null
                ? String.valueOf(step.getParameters().get("text"))
                : "";
        log.debug("Filling text in element '{}' for step {}", resolved.getTestObject().getName(), result.getStepIndex());
        resolved.getLocator().fill(text, new Locator.FillOptions().setTimeout(timeoutMs));
    }

    private void executeClearText(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs, objectResolver);
        resolved.getLocator().clear(new Locator.ClearOptions().setTimeout(timeoutMs));
    }

    private void executeVerifyElementVisible(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs, objectResolver);
        boolean isVisible = resolved.getLocator().first().isVisible(new Locator.IsVisibleOptions().setTimeout(timeoutMs));
        if (!isVisible) {
            throw new AssertionFailureException("Element '" + resolved.getTestObject().getName() + "' is not visible on page.");
        }
    }

    private void executeVerifyText(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs, objectResolver);
        String expectedText = step.getParameters() != null && step.getParameters().get("expectedText") != null
                ? String.valueOf(step.getParameters().get("expectedText"))
                : "";

        String actualText = resolved.getLocator().first().innerText(new Locator.InnerTextOptions().setTimeout(timeoutMs));
        if (actualText == null || !actualText.contains(expectedText)) {
            throw new AssertionFailureException(
                    String.format("Expected text containing '%s', but element '%s' displayed '%s'",
                            expectedText, resolved.getTestObject().getName(), actualText != null ? actualText : ""),
                    expectedText,
                    actualText != null ? actualText : ""
            );
        }
    }

    private void executeVerifyTextEquals(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs, objectResolver);
        String expectedText = step.getParameters() != null && step.getParameters().get("expectedText") != null
                ? String.valueOf(step.getParameters().get("expectedText"))
                : "";

        String actualText = resolved.getLocator().first().innerText(new Locator.InnerTextOptions().setTimeout(timeoutMs));
        String trimmedActual = actualText != null ? actualText.trim() : "";
        String trimmedExpected = expectedText.trim();

        if (!trimmedActual.equals(trimmedExpected)) {
            throw new AssertionFailureException(
                    String.format("Expected exact text '%s', but element '%s' displayed '%s'",
                            trimmedExpected, resolved.getTestObject().getName(), trimmedActual),
                    trimmedExpected,
                    trimmedActual
            );
        }
    }

    private ResolvedLocator resolveObject(Page page, String projectId, String objectId, StepExecutionResult result, boolean requireUnique, int timeoutMs, TestObjectResolver objectResolver) {
        if (objectId == null || objectId.trim().isEmpty()) {
            throw new IllegalArgumentException("Step action requires a valid referenced objectId.");
        }

        TestObject testObject = (objectResolver != null)
                ? objectResolver.resolveObject(objectId)
                : objectRepositoryService.getObjectEntity(projectId, objectId);

        result.setResolvedObjectId(testObject.getId());
        result.setResolvedObjectName(testObject.getName());

        ResolvedLocator resolved = locatorResolver.resolve(page, testObject, requireUnique, timeoutMs);
        if (resolved.getMatchedLocator() != null) {
            result.setMatchedLocatorStrategy(resolved.getMatchedLocator().getStrategy());
            result.setMatchedLocatorValue(resolved.getMatchedLocator().getValue());
        }

        return resolved;
    }
}
