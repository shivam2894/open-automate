package com.openautomate.service.execution;

import com.microsoft.playwright.FileChooser;
import com.microsoft.playwright.Keyboard;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.MouseButton;
import com.microsoft.playwright.options.SelectOption;
import com.microsoft.playwright.options.WaitForSelectorState;
import com.microsoft.playwright.options.WaitUntilState;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TargetScope;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.DownloadArtifact;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserDialogManager.ArmedDialogExpectation;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import com.openautomate.service.execution.wait.WaitExecutionException;
import com.openautomate.service.execution.wait.WaitFailureReason;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.nio.file.Path;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Executes a single declarative TestStep using Playwright.
 */
@Component
public class StepExecutor {

    private static final Logger log = LoggerFactory.getLogger(StepExecutor.class);

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9a-fA-F]{6}$");

    public enum StepExecutionPhase {
        PREPARING,
        RESOLVING,
        AWAITING_ACTIONABILITY,
        DISPATCHED_IN_FLIGHT,
        COMPLETED
    }

    private final ThreadLocal<BrowserSessionContext> currentSessionContext = new ThreadLocal<>();
    private final ThreadLocal<StepExecutionPhase> currentPhase = new ThreadLocal<>();

    public StepExecutionPhase getCurrentPhase() {
        StepExecutionPhase p = currentPhase.get();
        return p != null ? p : StepExecutionPhase.PREPARING;
    }

    public boolean isNonIdempotent(TestStep step) {
        if (step == null || step.getAction() == null) return false;
        ActionType action = step.getAction();
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();

        switch (action) {
            case CLICK:
            case DOUBLE_CLICK:
            case RIGHT_CLICK:
            case PRESS_KEY:
            case DRAG_TO:
            case UPLOAD_FILE:
            case SELECT_FILE_CHOOSER:
            case DOWNLOAD_FILE:
            case CLOSE_TAB:
            case SWITCH_FRAME:
            case SWITCH_TO_PARENT_FRAME:
            case SELECT_CUSTOM_OPTION:
            case HANDLE_DIALOG:
                return true;

            case SCROLL_PAGE: {
                // scrollIntoViewIfNeeded or absolute scrollTo are idempotent;
                // default cumulative relative scrollBy is non-idempotent.
                boolean scrollIntoView = Boolean.parseBoolean(String.valueOf(params.get("scrollIntoView")));
                if (scrollIntoView) {
                    return false;
                }
                Object mode = params.get("mode");
                if (mode != null && "ABSOLUTE".equalsIgnoreCase(String.valueOf(mode).trim())) {
                    return false;
                }
                return true;
            }

            case SET_TEXT: {
                // fill(text) overwrite is final-state idempotent.
                // append: true or typingDelayMs > 0 (sequential keystroke events) is cumulative / non-idempotent.
                boolean append = Boolean.parseBoolean(String.valueOf(params.get("append")));
                int typingDelayMs = 0;
                if (params.get("typingDelayMs") != null) {
                    try {
                        typingDelayMs = Integer.parseInt(String.valueOf(params.get("typingDelayMs")));
                    } catch (NumberFormatException ignored) {}
                }
                return append || typingDelayMs > 0;
            }

            default:
                return false;
        }
    }

    public boolean isNonIdempotent(ActionType action) {
        if (action == null) return false;
        return isNonIdempotent(new TestStep(null, null, action, null, Collections.emptyMap()));
    }
    private static final DateTimeFormatter STRICT_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_TIME_HM = DateTimeFormatter.ofPattern("HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_TIME_HMS = DateTimeFormatter.ofPattern("HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_DATETIME_HM = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter STRICT_DATETIME_HMS = DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    public static boolean isValidStrictDate(String value) {
        if (value == null)
            return false;
        try {
            LocalDate.parse(value, STRICT_DATE);
            return true;
        } catch (DateTimeParseException e) {
            return false;
        }
    }

    public static boolean isValidStrictTime(String value) {
        if (value == null)
            return false;
        try {
            LocalTime.parse(value, STRICT_TIME_HM);
            return true;
        } catch (DateTimeParseException e) {
            try {
                LocalTime.parse(value, STRICT_TIME_HMS);
                return true;
            } catch (DateTimeParseException ex) {
                return false;
            }
        }
    }

    public static boolean isValidStrictDateTime(String value) {
        if (value == null)
            return false;
        try {
            LocalDateTime.parse(value, STRICT_DATETIME_HM);
            return true;
        } catch (DateTimeParseException e) {
            try {
                LocalDateTime.parse(value, STRICT_DATETIME_HMS);
                return true;
            } catch (DateTimeParseException ex) {
                return false;
            }
        }
    }

    private final PlaywrightLocatorResolver locatorResolver;
    private final NetworkSafetyValidator networkSafetyValidator;
    private final ProjectResourcePathValidator pathValidator;
    private final ProjectResourceResolver projectResourceResolver;
    private final WaitActionHandler waitActionHandler;

    public StepExecutor(PlaywrightLocatorResolver locatorResolver,
            NetworkSafetyValidator networkSafetyValidator) {
        this(locatorResolver, networkSafetyValidator, new ProjectResourcePathValidator(), null, null);
    }

    public StepExecutor(PlaywrightLocatorResolver locatorResolver,
            NetworkSafetyValidator networkSafetyValidator,
            ProjectResourcePathValidator pathValidator,
            ProjectResourceResolver projectResourceResolver) {
        this(locatorResolver, networkSafetyValidator, pathValidator, projectResourceResolver, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public StepExecutor(PlaywrightLocatorResolver locatorResolver,
            NetworkSafetyValidator networkSafetyValidator,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectResourcePathValidator pathValidator,
            @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectResourceResolver projectResourceResolver,
            @org.springframework.beans.factory.annotation.Autowired(required = false) WaitActionHandler waitActionHandler) {
        this.locatorResolver = locatorResolver;
        this.networkSafetyValidator = networkSafetyValidator;
        this.pathValidator = pathValidator != null ? pathValidator : new ProjectResourcePathValidator();
        this.projectResourceResolver = projectResourceResolver;
        this.waitActionHandler = waitActionHandler != null ? waitActionHandler : new WaitActionHandler(new WaitConditionEvaluator(), locatorResolver);
    }

    public ProjectResourcePathValidator getPathValidator() {
        return pathValidator;
    }

    /**
     * Executes a single test step against the given browser session context within the timeout budget.
     *
     * @param sessionContext   the active BrowserSessionContext
     * @param projectId        the project containing referenced test objects
     * @param step             the test step definition
     * @param stepIndex        1-based index of the step in the test case
     * @param timeoutMs        bounded timeout in milliseconds
     * @param objectResolver   resolver for referenced test objects
     * @param resourceBaseDir  base directory for local project resources / staging
     * @return StepExecutionResult containing outcome, timing, and diagnostic details
     */
    public StepExecutionResult executeStep(BrowserSessionContext sessionContext, String projectId, TestStep step,
            int stepIndex, int timeoutMs, TestObjectResolver objectResolver, Path resourceBaseDir) {
        if (sessionContext == null) {
            throw new IllegalArgumentException("BrowserSessionContext cannot be null");
        }
        StepExecutionResult result = new StepExecutionResult(step.getId(), stepIndex, step.getName(), step.getAction());
        long startTime = System.currentTimeMillis();
        currentSessionContext.set(sessionContext);
        currentPhase.set(StepExecutionPhase.PREPARING);

        int effectiveTimeoutMs = timeoutMs;
        if (step.getParameters() != null && step.getParameters().get("timeoutMs") != null) {
            try {
                int custom = Integer.parseInt(String.valueOf(step.getParameters().get("timeoutMs")).trim());
                if (custom > 0) {
                    effectiveTimeoutMs = custom;
                }
            } catch (NumberFormatException ignored) {}
        }
        if (sessionContext.getTestCaseDeadlineNano() > 0) {
            long remainingTestCaseMs = (sessionContext.getTestCaseDeadlineNano() - System.nanoTime()) / 1_000_000L;
            if (remainingTestCaseMs <= 0) {
                throw new WaitExecutionException(WaitFailureReason.WAIT_TIMEOUT,
                        "Overall test case execution deadline exhausted before starting step " + stepIndex);
            }
            effectiveTimeoutMs = (int) Math.min((long) effectiveTimeoutMs, remainingTestCaseMs);
        }
        timeoutMs = effectiveTimeoutMs;

        log.debug("Executing step {} ('{}', action={}, timeout={}ms) in project {}", stepIndex, step.getName(), step.getAction(),
                timeoutMs, projectId);

        BrowserDialogManager dialogManager = sessionContext.getDialogManager();
        ArmedDialogExpectation armedExp = dialogManager.getArmedExpectation();
        boolean isArmedForThisStep = (armedExp != null && armedExp.getTargetStepIndex() != null
                && armedExp.getTargetStepIndex() == stepIndex);

        if (isArmedForThisStep) {
            String activePageId = sessionContext.getActivePageId();
            if (!armedExp.appliesToPage(activePageId)) {
                dialogManager.disarmExpectation();
                throw new DialogExecutionException("EXPECTATION_PAGE_MISMATCH",
                        "Dialog expectation was armed on page '" + armedExp.getExpectedPageId() +
                                "' but step " + stepIndex + " executed on page '" + activePageId + "'");
            }
        }

        try {
            ActionType action = step.getAction();
            if (action == null) {
                throw new IllegalArgumentException("Step action cannot be null.");
            }

            try {
                Page activePage = (action == ActionType.SWITCH_TAB || action == ActionType.CLOSE_TAB
                        || action == ActionType.SWITCH_TO_MAIN_TAB)
                        ? null
                        : sessionContext.getActivePage();

                switch (action) {
                    case OPEN_URL:
                        executeOpenUrl(activePage, step, timeoutMs);
                        break;

                    case CLICK:
                        executeClick(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case DOUBLE_CLICK:
                        executeDoubleClick(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case RIGHT_CLICK:
                        executeRightClick(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case HOVER:
                        executeHover(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case DRAG_TO:
                        executeDragTo(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SCROLL_PAGE:
                        executeScrollPage(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SET_TEXT:
                        executeSetText(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case CLEAR_TEXT:
                        executeClearText(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SELECT_OPTION:
                        executeSelectOption(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SELECT_CUSTOM_OPTION:
                        executeSelectCustomOption(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case PRESS_KEY:
                        executePressKey(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case CHECK:
                        executeCheck(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case UNCHECK:
                        executeUncheck(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SET_CHECKED:
                        executeSetChecked(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SELECT_RADIO:
                        executeSelectRadio(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SET_RANGE_VALUE:
                        executeSetRangeValue(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SET_COLOR:
                        executeSetColor(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SET_DATE_TIME:
                        executeSetDateTime(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_ELEMENT_VISIBLE:
                        executeVerifyElementVisible(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_TEXT:
                        executeVerifyText(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_TEXT_EQUALS:
                        executeVerifyTextEquals(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_CHECKED:
                        executeVerifyChecked(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_NOT_CHECKED:
                        executeVerifyNotChecked(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_RADIO_SELECTED:
                        executeVerifyRadioSelected(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_RADIO_NOT_SELECTED:
                        executeVerifyRadioNotSelected(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case VERIFY_SELECTED_OPTION:
                        executeVerifySelectedOption(activePage, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case UPLOAD_FILE:
                        executeUploadFile(activePage, projectId, step, result, timeoutMs, objectResolver, resourceBaseDir);
                        break;

                    case HANDLE_DIALOG:
                        executeHandleDialog(sessionContext, projectId, step, stepIndex, result, timeoutMs, objectResolver);
                        break;

                    case SELECT_FILE_CHOOSER:
                        executeSelectFileChooser(sessionContext, projectId, step, result, timeoutMs, objectResolver, resourceBaseDir);
                        break;

                    case SWITCH_TAB:
                        executeSwitchTab(sessionContext, step, result, timeoutMs);
                        break;

                    case CLOSE_TAB:
                        executeCloseTab(sessionContext, step, result);
                        break;

                    case SWITCH_TO_MAIN_TAB:
                        executeSwitchToMainTab(sessionContext, result);
                        break;

                    case DOWNLOAD_FILE:
                        executeDownloadFile(sessionContext, projectId, step, stepIndex, result, timeoutMs, objectResolver);
                        break;

                    case SWITCH_FRAME:
                        executeSwitchFrame(sessionContext, projectId, step, result, timeoutMs, objectResolver);
                        break;

                    case SWITCH_TO_PARENT_FRAME:
                        executeSwitchToParentFrame(sessionContext, result);
                        break;

                    case WAIT_FOR_ELEMENT_VISIBLE:
                    case WAIT_FOR_ELEMENT_HIDDEN:
                    case WAIT_FOR_ELEMENT_PRESENT:
                    case WAIT_FOR_ELEMENT_ABSENT:
                    case WAIT_FOR_ELEMENT_ENABLED:
                    case WAIT_FOR_ELEMENT_DISABLED:
                    case WAIT_FOR_ELEMENT_STABLE:
                    case WAIT_FOR_TEXT:
                    case WAIT_FOR_ATTRIBUTE:
                    case WAIT_FOR_URL:
                    case WAIT_FOR_PAGE_READINESS:
                    case WAIT_FOR_FUNCTION:
                    case WAIT_FOR_NETWORK_RESPONSE:
                        waitActionHandler.executeWaitStep(sessionContext, projectId, step, stepIndex, result, timeoutMs, objectResolver);
                        break;

                    default:
                        throw new UnsupportedOperationException(
                                "Action type '" + action + "' is not supported by the execution engine.");
                }

                if (isArmedForThisStep) {
                    dialogManager.awaitExpectation(armedExp, armedExp.getTimeoutMs());
                }
            } finally {
                if (isArmedForThisStep) {
                    dialogManager.disarmExpectation();
                }
            }

            currentPhase.set(StepExecutionPhase.COMPLETED);
            result.setStatus(StepExecutionStatus.PASSED);

        } catch (WaitExecutionException wee) {
            log.warn("Step {} wait execution failed: reason={}, message={}", stepIndex, wee.getReason(), wee.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(wee.getMessage());
            result.setDiagnostic(wee.getDiagnosticCode() + " " + wee.getMessage());
            if (wee.getElapsedDurationMs() > 0) {
                result.setDurationMs(wee.getElapsedDurationMs());
            }

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory(wee.getReason() != null ? wee.getReason().name() : "WAIT_FAILED");
            failure.setMessage(wee.getMessage());
            failure.setExpectedValue(wee.getExpectedValue() != null ? String.valueOf(wee.getExpectedValue()) : null);
            failure.setActualValue(wee.getActualValue() != null ? String.valueOf(wee.getActualValue()) : null);
            failure.setTechnicalDetails(wee.getDiagnosticCode() + " Frame: " + wee.getFramePath() + "; Duration: " + wee.getElapsedDurationMs() + "ms");
            failure.setDiagnosticCode(wee.getDiagnosticCode());
            result.setFailureDetails(failure);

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

        } catch (DialogExecutionException dee) {
            log.warn("Step {} dialog execution failed: category={}, message={}", stepIndex, dee.getErrorCategory(), dee.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(dee.getMessage());
            result.setDiagnostic(dee.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory(dee.getErrorCategory());
            failure.setMessage(dee.getMessage());
            failure.setTechnicalDetails(dee.getMessage());
            result.setFailureDetails(failure);

        } catch (DownloadExecutionException dee) {
            log.warn("Step {} download execution failed: category={}, message={}", stepIndex, dee.getErrorCategory(), dee.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(dee.getMessage());
            result.setDiagnostic(dee.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory(dee.getErrorCategory());
            failure.setMessage(dee.getMessage());
            failure.setTechnicalDetails(dee.getMessage());
            result.setFailureDetails(failure);

        } catch (ResourceSecurityException rse) {
            log.error("Step {} resource security violation: {}", stepIndex, rse.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(rse.getMessage());
            result.setDiagnostic("Resource path security check failed: " + rse.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            String reason = rse.getSecurityReason();
            if ("FILE_NOT_FOUND".equals(reason)) {
                failure.setErrorCategory("RESOURCE_NOT_FOUND");
            } else if ("DIRECTORY_TARGET".equals(reason) || "UNREADABLE_FILE".equals(reason)) {
                failure.setErrorCategory("RESOURCE_UNAVAILABLE");
            } else if ("UNRESOLVED_VARIABLE".equals(reason) || "BLANK_PATH".equals(reason)) {
                result.setStatus(StepExecutionStatus.ERROR);
                failure.setErrorCategory("INVALID_ARGUMENT");
            } else {
                failure.setErrorCategory("SECURITY_VIOLATION");
            }
            failure.setMessage(rse.getMessage());
            failure.setTechnicalDetails(
                    rse.getAttemptedPath() != null ? "Path: " + rse.getAttemptedPath() + "; Reason: " + reason
                            : reason);
            result.setFailureDetails(failure);

        } catch (IllegalArgumentException iae) {
            log.warn("Step {} invalid argument or element constraint: {}", stepIndex, iae.getMessage());
            result.setStatus(StepExecutionStatus.ERROR);
            result.setErrorMessage(iae.getMessage());
            result.setDiagnostic(iae.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            String msg = iae.getMessage() != null ? iae.getMessage() : "";
            if (msg.contains("Target element is not a file input") || msg.contains("does not allow multiple files")) {
                failure.setErrorCategory("INVALID_TARGET_ELEMENT");
            } else {
                failure.setErrorCategory("INVALID_ARGUMENT");
            }
            failure.setMessage(msg);
            failure.setTechnicalDetails(msg);
            result.setFailureDetails(failure);

        } catch (LocatorResolutionException lre) {
            log.warn("Step {} locator resolution failed: {}", stepIndex, lre.getMessage());
            result.setStatus(StepExecutionStatus.FAILED);

            String targetName = lre.getObjectName() != null ? lre.getObjectName()
                    : (step.getObjectId() != null ? step.getObjectId() : "element");
            String shortMsg = String.format("The target element '%s' could not be located on the page.", targetName);
            result.setErrorMessage(shortMsg);
            result.setDiagnostic(lre.getMessage());

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory(lre.getCategory() != null ? lre.getCategory().name() : "LOCATOR_RESOLUTION_FAILED");
            failure.setMessage(shortMsg);
            failure.setTargetObjectId(lre.getObjectId());
            failure.setTargetObjectName(lre.getObjectName());
            failure.setFrameLevel(lre.getFrameLevel());
            failure.setFramePath(lre.getFramePath());
            failure.setDiagnosticCode(lre.getDiagnosticCode());
            failure.setAttemptedLocatorCount(lre.getLocatorAttempts() != null && !lre.getLocatorAttempts().isEmpty()
                    ? lre.getLocatorAttempts().size()
                    : (lre.getAttemptedStrategies() != null ? lre.getAttemptedStrategies().size() : 0));
            failure.setLocatorAttempts(lre.getLocatorAttempts());
            failure.setTechnicalDetails(lre.getMessage());
            failure.setUncertain(lre.isUncertain());
            result.setFailureDetails(failure);
            result.setUncertain(lre.isUncertain());

        } catch (NoSuchElementException nse) {
            String msg = nse.getMessage() != null ? nse.getMessage() : "";
            log.warn("Step {} element or tab not found: {}", stepIndex, msg);
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(msg);
            result.setDiagnostic(msg);

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            if (msg.contains("TAB_NOT_FOUND")) {
                failure.setErrorCategory("TAB_NOT_FOUND");
            } else {
                failure.setErrorCategory("ELEMENT_NOT_FOUND");
            }
            failure.setMessage(msg);
            failure.setTechnicalDetails(msg);
            result.setFailureDetails(failure);

        } catch (IllegalStateException ise) {
            String msg = ise.getMessage() != null ? ise.getMessage() : "";
            log.warn("Step {} illegal state: {}", stepIndex, msg);
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(msg);
            result.setDiagnostic(msg);

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            if (msg.contains("TAB_ALREADY_CLOSED")) {
                failure.setErrorCategory("TAB_ALREADY_CLOSED");
            } else if (msg.contains("AMBIGUOUS_TAB_SELECTION")) {
                failure.setErrorCategory("AMBIGUOUS_TAB_SELECTION");
            } else if (msg.contains("all browser tabs have been closed")) {
                failure.setErrorCategory("NO_ACTIVE_TAB");
            } else {
                failure.setErrorCategory("ILLEGAL_STATE");
            }
            failure.setMessage(msg);
            failure.setTechnicalDetails(msg);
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

        } catch (com.microsoft.playwright.PlaywrightException pe) {
            boolean inFlight = currentPhase.get() == StepExecutionPhase.DISPATCHED_IN_FLIGHT;
            Page page = sessionContext != null ? sessionContext.getActivePage() : null;
            LocatorResolutionException.Category cat = PlaywrightErrorClassifier.classify(pe, page, inFlight);
            boolean isUncertain = (inFlight && isNonIdempotent(step)) || cat == LocatorResolutionException.Category.ACTION_INTERRUPTED_NAVIGATION;

            String rawMsg = pe.getMessage() != null ? pe.getMessage() : pe.getClass().getSimpleName();
            String sanitizedMsg = sanitizeSensitiveStepOutput(rawMsg, step);
            log.error("Step {} Playwright execution exception: {} (category={}, inFlight={}, uncertain={})",
                    stepIndex, sanitizedMsg, cat, inFlight, isUncertain, pe);

            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(pe.getClass().getSimpleName() + ": " + sanitizedMsg);
            result.setDiagnostic(sanitizedMsg);
            result.setUncertain(isUncertain);

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory(cat != null ? cat.name() : "EXECUTION_ERROR");
            failure.setMessage(pe.getClass().getSimpleName() + ": " + sanitizedMsg);
            failure.setTechnicalDetails(sanitizedMsg);
            failure.setUncertain(isUncertain);
            result.setFailureDetails(failure);

        } catch (Exception ex) {
            boolean inFlight = currentPhase.get() == StepExecutionPhase.DISPATCHED_IN_FLIGHT;
            Page page = sessionContext != null ? sessionContext.getActivePage() : null;
            LocatorResolutionException.Category cat = PlaywrightErrorClassifier.classify(ex, page, inFlight);
            boolean isUncertain = (inFlight && isNonIdempotent(step)) || (cat != null && cat == LocatorResolutionException.Category.ACTION_INTERRUPTED_NAVIGATION);

            String rawMsg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            String sanitizedMsg = sanitizeSensitiveStepOutput(rawMsg, step);
            log.error("Step {} execution error: {} (inFlight={}, uncertain={})", stepIndex, sanitizedMsg, inFlight, isUncertain, ex);
            result.setStatus(StepExecutionStatus.ERROR);
            result.setErrorMessage(ex.getClass().getSimpleName() + ": " + sanitizedMsg);
            result.setDiagnostic(sanitizedMsg);
            result.setUncertain(isUncertain);

            com.openautomate.model.execution.StepFailureDetails failure = new com.openautomate.model.execution.StepFailureDetails();
            failure.setErrorCategory(cat != null ? cat.name() : "ERROR");
            failure.setMessage(ex.getClass().getSimpleName() + ": " + sanitizedMsg);
            failure.setTechnicalDetails(sanitizedMsg);
            failure.setUncertain(isUncertain);
            result.setFailureDetails(failure);
        } finally {
            currentSessionContext.remove();
            currentPhase.remove();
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

        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        page.navigate(url.trim(), new Page.NavigateOptions()
                .setTimeout(timeoutMs)
                .setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
    }

    private void executeClick(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        resolved.getLocator().click(new Locator.ClickOptions().setTimeout(timeoutMs));
    }

    private void executeSetText(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String text = params.get("text") != null ? String.valueOf(params.get("text")) : "";

        boolean append = false;
        if (params.get("append") != null) {
            append = Boolean.parseBoolean(String.valueOf(params.get("append")));
        }

        int typingDelayMs = 0;
        if (params.get("typingDelayMs") != null) {
            try {
                typingDelayMs = Integer.parseInt(String.valueOf(params.get("typingDelayMs")));
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException(
                        "Parameter 'typingDelayMs' must be a valid integer: " + params.get("typingDelayMs"));
            }
        }
        if (typingDelayMs < 0) {
            throw new IllegalArgumentException("Parameter 'typingDelayMs' cannot be negative: " + typingDelayMs);
        }

        boolean isSensitive = isSensitiveTarget(step, resolved);
        log.debug("Setting text (append={}, delay={}ms, sensitive={}) in element '{}' for step {}",
                append, typingDelayMs, isSensitive, resolved.getTestObject().getName(), result.getStepIndex());

        Locator locator = resolved.getLocator();
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        if (append) {
            locator.focus(new Locator.FocusOptions().setTimeout(timeoutMs));
            try {
                locator.press("End", new Locator.PressOptions().setTimeout(Math.min(timeoutMs, 2000)));
            } catch (Exception ignored) {
            }
            if (typingDelayMs > 0) {
                locator.pressSequentially(text,
                        new Locator.PressSequentiallyOptions().setDelay(typingDelayMs).setTimeout(timeoutMs));
            } else {
                locator.pressSequentially(text, new Locator.PressSequentiallyOptions().setTimeout(timeoutMs));
            }
        } else {
            if (typingDelayMs > 0) {
                locator.fill("", new Locator.FillOptions().setTimeout(timeoutMs));
                locator.pressSequentially(text,
                        new Locator.PressSequentiallyOptions().setDelay(typingDelayMs).setTimeout(timeoutMs));
            } else {
                locator.fill(text, new Locator.FillOptions().setTimeout(timeoutMs));
            }
        }
    }

    private boolean isSensitiveTarget(TestStep step, ResolvedLocator resolved) {
        if (step.getName() != null && VariableInterpolator.isSensitiveKey(step.getName())) {
            return true;
        }
        if (step.getParameters() != null) {
            for (String key : step.getParameters().keySet()) {
                if (VariableInterpolator.isSensitiveKey(key))
                    return true;
            }
        }
        try {
            String typeAttr = resolved.getLocator().first().getAttribute("type");
            return "password".equalsIgnoreCase(typeAttr);
        } catch (Exception ignored) {
            return false;
        }
    }

    private void executeClearText(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        resolved.getLocator().clear(new Locator.ClearOptions().setTimeout(timeoutMs));
    }

    private void executeVerifyElementVisible(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        boolean isVisible = resolved.getLocator().first()
                .isVisible(new Locator.IsVisibleOptions().setTimeout(timeoutMs));
        if (!isVisible) {
            throw new AssertionFailureException(
                    "Element '" + resolved.getTestObject().getName() + "' is not visible on page.");
        }
    }

    private void executeVerifyText(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        String expectedText = step.getParameters() != null && step.getParameters().get("expectedText") != null
                ? String.valueOf(step.getParameters().get("expectedText"))
                : "";

        String actualText = resolved.getLocator().first()
                .innerText(new Locator.InnerTextOptions().setTimeout(timeoutMs));
        if (actualText == null || !actualText.contains(expectedText)) {
            throw new AssertionFailureException(
                    String.format("Expected text containing '%s', but element '%s' displayed '%s'",
                            expectedText, resolved.getTestObject().getName(), actualText != null ? actualText : ""),
                    expectedText,
                    actualText != null ? actualText : "");
        }
    }

    private void executeVerifyTextEquals(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        String expectedText = step.getParameters() != null && step.getParameters().get("expectedText") != null
                ? String.valueOf(step.getParameters().get("expectedText"))
                : "";

        String actualText = resolved.getLocator().first()
                .innerText(new Locator.InnerTextOptions().setTimeout(timeoutMs));
        String trimmedActual = actualText != null ? actualText.trim() : "";
        String trimmedExpected = expectedText.trim();

        if (!trimmedActual.equals(trimmedExpected)) {
            throw new AssertionFailureException(
                    String.format("Expected exact text '%s', but element '%s' displayed '%s'",
                            trimmedExpected, resolved.getTestObject().getName(), trimmedActual),
                    trimmedExpected,
                    trimmedActual);
        }
    }

    private void executeSelectOption(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Locator locator = resolved.getLocator();

        // 1. Verify element is a native <select>
        String tagName;
        try {
            tagName = (String) locator.evaluate("el => el.tagName.toLowerCase()");
        } catch (Exception ex) {
            throw new LocatorResolutionException(step.getObjectId(), resolved.getTestObject().getName(),
                    "Failed to evaluate tagName on target element: " + ex.getMessage(), java.util.List.of());
        }
        if (!"select".equals(tagName)) {
            throw new IllegalArgumentException("Cannot execute SELECT_OPTION on non-select element <" + tagName + ">.");
        }

        // 2. Check if <select> is disabled
        boolean isDisabled = false;
        try {
            isDisabled = Boolean.TRUE.equals(locator.evaluate("el => el.disabled"));
        } catch (Exception ignored) {
        }
        if (isDisabled) {
            throw new com.microsoft.playwright.PlaywrightException(
                    "Cannot select option: target <select> element is disabled.");
        }

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();

        List<String> values = parseStringList(params.get("optionValues"));
        List<String> labels = parseStringList(params.get("optionLabels"));
        List<Integer> indexes = parseIntegerList(params.get("optionIndexes"));

        String value = params.get("optionValue") != null ? String.valueOf(params.get("optionValue")) : null;
        String label = params.get("optionLabel") != null ? String.valueOf(params.get("optionLabel")) : null;
        Integer index = null;
        if (params.get("optionIndex") != null && !String.valueOf(params.get("optionIndex")).isBlank()) {
            try {
                index = Integer.parseInt(String.valueOf(params.get("optionIndex")).trim());
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException(
                        "Parameter 'optionIndex' must be a valid integer: " + params.get("optionIndex"));
            }
        }

        // Multi-select handling
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        if (!values.isEmpty()) {
            SelectOption[] options = values.stream().map(v -> new SelectOption().setValue(v))
                    .toArray(SelectOption[]::new);
            locator.selectOption(options, new Locator.SelectOptionOptions().setTimeout(timeoutMs));
            return;
        }
        if (!labels.isEmpty()) {
            SelectOption[] options = labels.stream().map(l -> new SelectOption().setLabel(l))
                    .toArray(SelectOption[]::new);
            locator.selectOption(options, new Locator.SelectOptionOptions().setTimeout(timeoutMs));
            return;
        }
        if (!indexes.isEmpty()) {
            SelectOption[] options = indexes.stream().map(i -> new SelectOption().setIndex(i))
                    .toArray(SelectOption[]::new);
            locator.selectOption(options, new Locator.SelectOptionOptions().setTimeout(timeoutMs));
            return;
        }

        // Single select by index
        if (index != null) {
            locator.selectOption(new SelectOption().setIndex(index),
                    new Locator.SelectOptionOptions().setTimeout(timeoutMs));
            return;
        }

        // Single select by value or label
        if ((value == null || value.isBlank()) && (label == null || label.isBlank())) {
            throw new IllegalArgumentException(
                    "Action SELECT_OPTION requires a valid selection parameter ('optionValue', 'optionLabel', 'optionIndex', 'optionValues', 'optionLabels', or 'optionIndexes').");
        }

        if (value != null && !value.isBlank()) {
            try {
                locator.selectOption(new SelectOption().setValue(value),
                        new Locator.SelectOptionOptions().setTimeout(timeoutMs));
                return;
            } catch (com.microsoft.playwright.PlaywrightException pe) {
                if (label == null || label.isBlank()) {
                    throw new LocatorResolutionException(step.getObjectId(), resolved.getTestObject().getName(),
                            "Option with value '" + value + "' not found in <select> element: " + pe.getMessage(),
                            java.util.List.of());
                }
                log.debug("Option value '{}' not found in <select>, evaluating fallback to optionLabel '{}'", value,
                        label);
            }
        }

        if (label != null && !label.isBlank()) {
            String trimmedLabel = label.trim();
            locator.selectOption(new SelectOption().setLabel(trimmedLabel),
                    new Locator.SelectOptionOptions().setTimeout(timeoutMs));
        }
    }

    @SuppressWarnings("unchecked")
    private void executeVerifySelectedOption(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        Locator locator = resolved.getLocator();

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String expectedValue = params.get("expectedValue") != null ? String.valueOf(params.get("expectedValue")) : null;
        String expectedLabel = params.get("expectedLabel") != null ? String.valueOf(params.get("expectedLabel")) : null;
        boolean hasExpectedValues = params.containsKey("expectedValues");
        boolean hasExpectedLabels = params.containsKey("expectedLabels");
        List<String> expectedValues = parseStringList(params.get("expectedValues"));
        List<String> expectedLabels = parseStringList(params.get("expectedLabels"));
        boolean matchExactOrder = params.get("matchExactOrder") != null
                && Boolean.parseBoolean(String.valueOf(params.get("matchExactOrder")));

        int modeCount = 0;
        if (expectedValue != null)
            modeCount++;
        if (expectedLabel != null)
            modeCount++;
        if (hasExpectedValues)
            modeCount++;
        if (hasExpectedLabels)
            modeCount++;

        if (modeCount != 1) {
            throw new IllegalArgumentException(
                    "Action VERIFY_SELECTED_OPTION requires exactly one assertion target parameter: choose exactly one of 'expectedValue', 'expectedLabel', 'expectedValues', or 'expectedLabels'. Found: "
                            + modeCount);
        }

        // Validate duplicates in multi-select parameters
        if (hasExpectedValues) {
            Set<String> unique = new HashSet<>(expectedValues);
            if (unique.size() < expectedValues.size()) {
                throw new IllegalArgumentException(
                        "Action VERIFY_SELECTED_OPTION parameter 'expectedValues' contains duplicate entries: "
                                + expectedValues);
            }
        }
        if (hasExpectedLabels) {
            Set<String> unique = new HashSet<>(expectedLabels);
            if (unique.size() < expectedLabels.size()) {
                throw new IllegalArgumentException(
                        "Action VERIFY_SELECTED_OPTION parameter 'expectedLabels' contains duplicate entries: "
                                + expectedLabels);
            }
        }

        List<Map<String, Object>> actualSelected;
        try {
            actualSelected = (List<Map<String, Object>>) locator.first().evaluate(
                    """
                                el => {
                                    if (el.tagName.toLowerCase() !== 'select') {
                                        throw new Error('Target is not a native <select> element: <' + el.tagName.toLowerCase() + '>');
                                    }
                                    return Array.from(el.selectedOptions).map(opt => ({
                                        value: opt.value,
                                        label: opt.text.trim(),
                                        index: opt.index
                                    }));
                                }
                            """);
        } catch (Exception ex) {
            throw new AssertionFailureException("Failed to read selected options on '"
                    + resolved.getTestObject().getName() + "': " + ex.getMessage());
        }

        if (actualSelected == null) {
            actualSelected = Collections.emptyList();
        }

        // 1. Single expected value
        if (expectedValue != null) {
            if (actualSelected.isEmpty()) {
                throw new AssertionFailureException(
                        String.format("Expected selected option value '%s', but no option was selected in '%s'",
                                expectedValue, resolved.getTestObject().getName()),
                        expectedValue,
                        "<none>");
            }
            if (actualSelected.size() > 1) {
                List<String> allActual = actualSelected.stream().map(m -> String.valueOf(m.get("value"))).toList();
                throw new AssertionFailureException(
                        String.format(
                                "Expected single selected option value '%s', but multiple options were selected %s in '%s'",
                                expectedValue, allActual, resolved.getTestObject().getName()),
                        expectedValue,
                        allActual.toString());
            }
            String actualVal = String.valueOf(actualSelected.get(0).get("value"));
            if (!Objects.equals(expectedValue, actualVal)) {
                throw new AssertionFailureException(
                        String.format("Expected selected option value '%s', but actual was '%s' in '%s'",
                                expectedValue, actualVal, resolved.getTestObject().getName()),
                        expectedValue,
                        actualVal);
            }
            return;
        }

        // 2. Single expected label
        if (expectedLabel != null) {
            if (actualSelected.isEmpty()) {
                throw new AssertionFailureException(
                        String.format("Expected selected option label '%s', but no option was selected in '%s'",
                                expectedLabel, resolved.getTestObject().getName()),
                        expectedLabel,
                        "<none>");
            }
            if (actualSelected.size() > 1) {
                List<String> allActual = actualSelected.stream().map(m -> String.valueOf(m.get("label")).trim())
                        .toList();
                throw new AssertionFailureException(
                        String.format(
                                "Expected single selected option label '%s', but multiple options were selected %s in '%s'",
                                expectedLabel, allActual, resolved.getTestObject().getName()),
                        expectedLabel,
                        allActual.toString());
            }
            String actualLbl = String.valueOf(actualSelected.get(0).get("label")).trim();
            if (!Objects.equals(expectedLabel.trim(), actualLbl)) {
                throw new AssertionFailureException(
                        String.format("Expected selected option label '%s', but actual was '%s' in '%s'",
                                expectedLabel.trim(), actualLbl, resolved.getTestObject().getName()),
                        expectedLabel.trim(),
                        actualLbl);
            }
            return;
        }

        // 3. Multi expected values
        if (hasExpectedValues) {
            List<String> actualVals = actualSelected.stream()
                    .map(m -> String.valueOf(m.get("value")))
                    .collect(Collectors.toList());

            if (expectedValues.isEmpty()) {
                if (!actualVals.isEmpty()) {
                    throw new AssertionFailureException(
                            String.format("Expected no options selected, but actual selected values were %s in '%s'",
                                    actualVals, resolved.getTestObject().getName()),
                            "[]",
                            actualVals.toString());
                }
                return;
            }

            if (matchExactOrder) {
                if (!expectedValues.equals(actualVals)) {
                    throw new AssertionFailureException(
                            String.format("Expected selected values in exact order %s, but actual was %s in '%s'",
                                    expectedValues, actualVals, resolved.getTestObject().getName()),
                            expectedValues.toString(),
                            actualVals.toString());
                }
            } else {
                Set<String> expectedSet = new LinkedHashSet<>(expectedValues);
                Set<String> actualSet = new LinkedHashSet<>(actualVals);
                if (!expectedSet.equals(actualSet) || expectedValues.size() != actualVals.size()) {
                    List<String> missing = expectedValues.stream().filter(v -> !actualSet.contains(v)).toList();
                    List<String> unexpected = actualVals.stream().filter(v -> !expectedSet.contains(v)).toList();
                    throw new AssertionFailureException(
                            String.format(
                                    "Expected selected values set %s, but actual was %s in '%s' (missing: %s, unexpected: %s)",
                                    expectedValues, actualVals, resolved.getTestObject().getName(), missing,
                                    unexpected),
                            expectedValues.toString(),
                            actualVals.toString());
                }
            }
            return;
        }

        // 4. Multi expected labels
        if (hasExpectedLabels) {
            List<String> actualLbls = actualSelected.stream()
                    .map(m -> String.valueOf(m.get("label")).trim())
                    .collect(Collectors.toList());

            List<String> trimmedExpected = expectedLabels.stream().map(String::trim).collect(Collectors.toList());

            if (trimmedExpected.isEmpty()) {
                if (!actualLbls.isEmpty()) {
                    throw new AssertionFailureException(
                            String.format("Expected no options selected, but actual selected labels were %s in '%s'",
                                    actualLbls, resolved.getTestObject().getName()),
                            "[]",
                            actualLbls.toString());
                }
                return;
            }

            if (matchExactOrder) {
                if (!trimmedExpected.equals(actualLbls)) {
                    throw new AssertionFailureException(
                            String.format("Expected selected labels in exact order %s, but actual was %s in '%s'",
                                    trimmedExpected, actualLbls, resolved.getTestObject().getName()),
                            trimmedExpected.toString(),
                            actualLbls.toString());
                }
            } else {
                Set<String> expectedSet = new LinkedHashSet<>(trimmedExpected);
                Set<String> actualSet = new LinkedHashSet<>(actualLbls);
                if (!expectedSet.equals(actualSet) || trimmedExpected.size() != actualLbls.size()) {
                    List<String> missing = trimmedExpected.stream().filter(l -> !actualSet.contains(l)).toList();
                    List<String> unexpected = actualLbls.stream().filter(l -> !expectedSet.contains(l)).toList();
                    throw new AssertionFailureException(
                            String.format(
                                    "Expected selected labels set %s, but actual was %s in '%s' (missing: %s, unexpected: %s)",
                                    trimmedExpected, actualLbls, resolved.getTestObject().getName(), missing,
                                    unexpected),
                            trimmedExpected.toString(),
                            actualLbls.toString());
                }
            }
        }
    }

    private void executeSelectCustomOption(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        Object trigObj = params.get("triggerObjectId");
        if (trigObj == null || String.valueOf(trigObj).isBlank()) {
            throw new IllegalArgumentException(
                    "Action SELECT_CUSTOM_OPTION requires a valid 'triggerObjectId' parameter.");
        }
        String triggerObjectId = String.valueOf(trigObj).trim();

        String optionObjectId = params.get("optionObjectId") != null
                ? String.valueOf(params.get("optionObjectId")).trim()
                : null;
        String optionText = params.get("optionText") != null ? String.valueOf(params.get("optionText")).trim() : null;

        if ((optionObjectId == null || optionObjectId.isBlank()) && (optionText == null || optionText.isBlank())) {
            throw new IllegalArgumentException(
                    "Action SELECT_CUSTOM_OPTION requires exactly one target option: either 'optionObjectId' or 'optionText'.");
        }
        if (optionObjectId != null && !optionObjectId.isBlank() && optionText != null && !optionText.isBlank()) {
            throw new IllegalArgumentException(
                    "Action SELECT_CUSTOM_OPTION cannot specify both 'optionObjectId' and 'optionText'. Choose exactly one.");
        }

        String searchQuery = params.get("searchQuery") != null ? String.valueOf(params.get("searchQuery")) : null;
        String portalRoot = params.get("portalRoot") != null ? String.valueOf(params.get("portalRoot")).trim() : null;

        int stepTimeout = timeoutMs;
        if (params.get("timeoutMs") != null) {
            try {
                stepTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {
            }
        }

        // 1. Resolve trigger object
        ResolvedLocator resolvedTrigger;
        try {
            resolvedTrigger = resolveObjectById(page, projectId, triggerObjectId, result, true, stepTimeout,
                    objectResolver);
        } catch (Exception ex) {
            throw new LocatorResolutionException(triggerObjectId, triggerObjectId,
                    "Custom dropdown trigger element '" + triggerObjectId + "' could not be resolved: "
                            + ex.getMessage(),
                    Collections.emptyList());
        }

        result.setResolvedObjectId(resolvedTrigger.getTestObject().getId());
        result.setResolvedObjectName(resolvedTrigger.getTestObject().getName());

        // Check if dropdown is ALREADY open (e.g. multi-select that stayed open, or
        // aria-expanded=true)
        boolean isAlreadyOpen = false;
        try {
            Object openEval = resolvedTrigger.getLocator().first().evaluate(
                    """
                                el => {
                                    const aria = el.getAttribute('aria-expanded');
                                    if (aria !== null && aria.toLowerCase() === 'true') return true;
                                    if (el.classList.contains('ant-select-open') || el.classList.contains('Mui-expanded') || el.classList.contains('open')) return true;
                                    return false;
                                }
                            """);
            isAlreadyOpen = Boolean.TRUE.equals(openEval);
        } catch (Exception ignored) {
        }

        if (!isAlreadyOpen) {
            log.debug("Opening custom dropdown trigger '{}'", resolvedTrigger.getTestObject().getName());
            resolvedTrigger.getLocator().click(new Locator.ClickOptions().setTimeout(stepTimeout));
        } else {
            log.debug("Custom dropdown trigger '{}' is already open; skipping opening click.",
                    resolvedTrigger.getTestObject().getName());
        }

        // 2. Handle optional search query
        if (searchQuery != null && !searchQuery.isBlank()) {
            try {
                Locator searchInput = null;
                if (portalRoot != null && !portalRoot.isBlank()) {
                    searchInput = page.locator(portalRoot)
                            .locator("input:not([type='hidden']), [role='searchbox'], [role='combobox']").first();
                }
                if (searchInput == null || searchInput.count() == 0) {
                    searchInput = resolvedTrigger.getLocator().locator("input:not([type='hidden']), [role='searchbox']")
                            .first();
                }
                if (searchInput == null || searchInput.count() == 0) {
                    searchInput = page.locator(
                            "input:focus, [role='combobox']:focus, .ant-select-selection-search-input:visible, .MuiAutocomplete-input:visible")
                            .first();
                }

                if (searchInput != null && searchInput.count() > 0) {
                    searchInput.fill(searchQuery, new Locator.FillOptions().setTimeout(Math.min(stepTimeout, 3000)));
                }
            } catch (Exception ex) {
                log.warn("Failed to enter search query '{}' in custom dropdown: {}", searchQuery, ex.getMessage());
            }
        }

        // 3. Resolve and click target option
        Locator optionLocator;
        String optionDescription;
        if (optionObjectId != null && !optionObjectId.isBlank()) {
            ResolvedLocator resolvedOption;
            try {
                resolvedOption = resolveObjectById(page, projectId, optionObjectId, result, true, stepTimeout,
                        objectResolver);
            } catch (Exception ex) {
                throw new LocatorResolutionException(optionObjectId, optionObjectId,
                        "Custom dropdown target option object '" + optionObjectId + "' could not be resolved: "
                                + ex.getMessage(),
                        Collections.emptyList());
            }
            optionLocator = resolvedOption.getLocator();
            optionDescription = resolvedOption.getTestObject().getName();
        } else {
            optionDescription = "'" + optionText + "'";
            Locator scope = (portalRoot != null && !portalRoot.isBlank()) ? page.locator(portalRoot)
                    : page.locator("body");
            Locator roleOption = scope
                    .locator("[role='option'], li, .ant-select-item-option, .MuiAutocomplete-option, .custom-opt")
                    .filter(new Locator.FilterOptions().setHasText(optionText)).first();
            if (roleOption.count() > 0) {
                optionLocator = roleOption;
            } else {
                optionLocator = scope.getByText(optionText, new Locator.GetByTextOptions().setExact(false)).first();
            }
        }

        try {
            optionLocator.waitFor(
                    new Locator.WaitForOptions().setState(WaitForSelectorState.VISIBLE).setTimeout(stepTimeout));
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            optionLocator.click(new Locator.ClickOptions().setTimeout(stepTimeout));
            log.debug("Successfully selected custom option {}", optionDescription);
        } catch (Exception ex) {
            String availableMsg = "";
            try {
                Locator scope = (portalRoot != null && !portalRoot.isBlank()) ? page.locator(portalRoot)
                        : page.locator("body");
                List<String> found = scope
                        .locator("[role='option'], .ant-select-item-option, .MuiAutocomplete-option, .custom-opt")
                        .allInnerTexts();
                if (found != null && !found.isEmpty()) {
                    List<String> trimmed = found.stream().map(String::trim).filter(s -> !s.isBlank()).distinct()
                            .limit(10).toList();
                    availableMsg = " Available options were: " + trimmed;
                }
            } catch (Exception ignored) {
            }
            throw new LocatorResolutionException(
                    optionObjectId != null ? optionObjectId : "optionText:" + optionText,
                    optionDescription,
                    "Failed to select custom dropdown option " + optionDescription + ": " + ex.getMessage() + "."
                            + availableMsg,
                    Collections.emptyList());
        }
    }

    private void executeCheck(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Locator locator = resolved.getLocator();
        if (isElementChecked(locator)) {
            log.debug("Element '{}' is already checked; CHECK is a no-op.", resolved.getTestObject().getName());
            return;
        }
        applyCheckState(locator, true, timeoutMs);
        if (!isElementChecked(locator)) {
            throw new IllegalArgumentException(
                    "Failed to set element '" + resolved.getTestObject().getName() + "' to checked state.");
        }
    }

    private void executeUncheck(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Locator locator = resolved.getLocator();
        if (!isElementChecked(locator)) {
            log.debug("Element '{}' is already unchecked; UNCHECK is a no-op.", resolved.getTestObject().getName());
            return;
        }
        applyCheckState(locator, false, timeoutMs);
        if (isElementChecked(locator)) {
            throw new IllegalArgumentException(
                    "Failed to set element '" + resolved.getTestObject().getName() + "' to unchecked state.");
        }
    }

    private void executeSetChecked(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        if (!params.containsKey("checked")) {
            throw new IllegalArgumentException("Action SET_CHECKED requires a boolean parameter 'checked'.");
        }
        boolean desired = Boolean.parseBoolean(String.valueOf(params.get("checked")));
        if (desired) {
            executeCheck(page, projectId, step, result, timeoutMs, objectResolver);
        } else {
            executeUncheck(page, projectId, step, result, timeoutMs, objectResolver);
        }
    }

    private boolean isElementChecked(Locator locator) {
        Object res = locator.first().evaluate("""
                    el => {
                        if (el instanceof HTMLInputElement && (el.type === 'checkbox' || el.type === 'radio')) {
                            return el.checked;
                        }
                        const aria = el.getAttribute('aria-checked');
                        if (aria !== null) {
                            return aria.trim().toLowerCase() === 'true';
                        }
                        if (el.hasAttribute('checked')) {
                            return true;
                        }
                        return false;
                    }
                """);
        return Boolean.TRUE.equals(res);
    }

    private void applyCheckState(Locator locator, boolean targetChecked, int timeoutMs) {
        boolean isNativeInput = Boolean.TRUE.equals(locator.first().evaluate("""
                    el => el instanceof HTMLInputElement && (el.type === 'checkbox' || el.type === 'radio')
                """));
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        if (isNativeInput) {
            if (targetChecked) {
                locator.first().check(new Locator.CheckOptions().setTimeout(timeoutMs));
            } else {
                locator.first().uncheck(new Locator.UncheckOptions().setTimeout(timeoutMs));
            }
        } else {
            locator.first().click(new Locator.ClickOptions().setTimeout(timeoutMs));
            if (isElementChecked(locator) != targetChecked) {
                locator.first().press("Space");
            }
        }
    }

    private void executeVerifyChecked(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        boolean checked = isElementChecked(resolved.getLocator());
        if (!checked) {
            throw new AssertionFailureException(
                    "Expected element '" + resolved.getTestObject().getName()
                            + "' to be checked, but it was unchecked.",
                    "checked (true)",
                    "unchecked (false)");
        }
    }

    private void executeVerifyNotChecked(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        boolean checked = isElementChecked(resolved.getLocator());
        if (checked) {
            throw new AssertionFailureException(
                    "Expected element '" + resolved.getTestObject().getName()
                            + "' to be unchecked, but it was checked.",
                    "unchecked (false)",
                    "checked (true)");
        }
    }

    private void executeSelectRadio(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Locator locator = resolved.getLocator();
        if (isElementChecked(locator)) {
            log.debug("Radio button '{}' is already selected.", resolved.getTestObject().getName());
            return;
        }
        applyCheckState(locator, true, timeoutMs);
        if (!isElementChecked(locator)) {
            throw new IllegalArgumentException(
                    "Failed to select radio button '" + resolved.getTestObject().getName() + "'.");
        }
    }

    private void executeVerifyRadioSelected(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        boolean checked = isElementChecked(resolved.getLocator());
        if (!checked) {
            throw new AssertionFailureException(
                    "Expected radio button '" + resolved.getTestObject().getName()
                            + "' to be selected, but it was not selected.",
                    "selected (true)",
                    "unselected (false)");
        }
    }

    private void executeVerifyRadioNotSelected(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, false, timeoutMs,
                objectResolver);
        boolean checked = isElementChecked(resolved.getLocator());
        if (checked) {
            throw new AssertionFailureException(
                    "Expected radio button '" + resolved.getTestObject().getName()
                            + "' to not be selected, but it was selected.",
                    "unselected (false)",
                    "selected (true)");
        }
    }

    private void executeSetRangeValue(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        Object valObj = params.get("value");
        if (valObj == null || String.valueOf(valObj).isBlank()) {
            throw new IllegalArgumentException("Action SET_RANGE_VALUE requires a numeric 'value' parameter.");
        }
        double targetValue;
        try {
            targetValue = Double.parseDouble(String.valueOf(valObj).trim());
        } catch (NumberFormatException nfe) {
            throw new IllegalArgumentException("Invalid numeric value for SET_RANGE_VALUE: '" + valObj + "'");
        }

        Locator locator = resolved.getLocator();
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        try {
            Object readBackVal = locator.evaluate(
                    """
                                (el, val) => {
                                    if (el.tagName.toLowerCase() !== 'input' || el.type !== 'range') {
                                        throw new Error('Target element is not <input type="range">, found <' + el.tagName.toLowerCase() + ' type="' + el.type + '">');
                                    }
                                    const min = el.min !== "" ? parseFloat(el.min) : 0;
                                    const max = el.max !== "" ? parseFloat(el.max) : 100;
                                    if (val < min || val > max) {
                                        throw new Error('Value ' + val + ' is out of range [' + min + ', ' + max + ']');
                                    }
                                    const stepAttr = (el.step !== "" && el.step !== "any") ? parseFloat(el.step) : null;
                                    if (stepAttr !== null && stepAttr > 0) {
                                        const remainder = Math.abs((val - min) % stepAttr);
                                        if (remainder > 0.0001 && Math.abs(remainder - stepAttr) > 0.0001) {
                                            throw new Error('Value ' + val + ' violates step constraint ' + stepAttr + ' (min ' + min + ')');
                                        }
                                    }
                                    el.value = val;
                                    el.dispatchEvent(new Event('input', { bubbles: true }));
                                    el.dispatchEvent(new Event('change', { bubbles: true }));
                                    return el.value;
                                }
                            """,
                    targetValue);
            log.debug("Set range value on '{}' to {} (read-back={})", resolved.getTestObject().getName(), targetValue,
                    readBackVal);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to set range value on element '"
                    + resolved.getTestObject().getName() + "': " + ex.getMessage(), ex);
        }
    }

    private void executeSetColor(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        Object valObj = params.get("value") != null ? params.get("value") : params.get("color");
        if (valObj == null || String.valueOf(valObj).isBlank()) {
            throw new IllegalArgumentException(
                    "Action SET_COLOR requires a valid hexadecimal 'value' or 'color' parameter (e.g. #ff0000).");
        }
        String color = String.valueOf(valObj).trim().toLowerCase();
        if (!HEX_COLOR_PATTERN.matcher(color).matches()) {
            throw new IllegalArgumentException("Invalid hex color format for SET_COLOR: '" + valObj
                    + "'. Expected format: #rrggbb (e.g. #3b82f6).");
        }

        Locator locator = resolved.getLocator();
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        try {
            Object readBack = locator.evaluate(
                    """
                                (el, color) => {
                                    if (el.tagName.toLowerCase() !== 'input' || el.type !== 'color') {
                                        throw new Error('Target element is not <input type="color">, found <' + el.tagName.toLowerCase() + ' type="' + el.type + '">');
                                    }
                                    el.value = color;
                                    el.dispatchEvent(new Event('input', { bubbles: true }));
                                    el.dispatchEvent(new Event('change', { bubbles: true }));
                                    if (el.value.toLowerCase() !== color.toLowerCase()) {
                                        throw new Error('Color input rejected value "' + color + '", read-back was "' + el.value + '"');
                                    }
                                    return el.value;
                                }
                            """,
                    color);
            log.debug("Set color on '{}' to {} (read-back={})", resolved.getTestObject().getName(), color, readBack);
        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Failed to set color on element '" + resolved.getTestObject().getName() + "': " + ex.getMessage(),
                    ex);
        }
    }

    private void executeSetDateTime(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        Object valObj = params.get("value");
        if (valObj == null || String.valueOf(valObj).isBlank()) {
            throw new IllegalArgumentException("Action SET_DATE_TIME requires a formatted 'value' parameter.");
        }
        String value = String.valueOf(valObj).trim();

        Locator locator = resolved.getLocator();
        String type;
        try {
            type = (String) locator.evaluate("el => el.getAttribute('type') || ''");
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to inspect input type for SET_DATE_TIME: " + ex.getMessage());
        }

        String lowerType = type != null ? type.toLowerCase().trim() : "";
        if ("date".equals(lowerType)) {
            if (!isValidStrictDate(value)) {
                throw new IllegalArgumentException("Invalid date format for <input type='date'>: '" + value
                        + "'. Expected valid calendar date in YYYY-MM-DD format (e.g. 2026-11-18).");
            }
        } else if ("time".equals(lowerType)) {
            if (!isValidStrictTime(value)) {
                throw new IllegalArgumentException("Invalid time format for <input type='time'>: '" + value
                        + "'. Expected valid clock time in HH:mm or HH:mm:ss format (e.g. 14:30).");
            }
        } else if ("datetime-local".equals(lowerType)) {
            if (!isValidStrictDateTime(value)) {
                throw new IllegalArgumentException("Invalid datetime-local format for <input type='datetime-local'>: '"
                        + value
                        + "'. Expected valid calendar datetime in YYYY-MM-DDTHH:mm[:ss] format (e.g. 2026-11-18T14:30).");
            }
        } else {
            if (!isValidStrictDate(value) && !isValidStrictTime(value) && !isValidStrictDateTime(value)) {
                throw new IllegalArgumentException("Invalid ISO-8601 date/time for SET_DATE_TIME: '" + value + "'");
            }
            log.warn("Target element is not a standard date/time input (type='{}'), attempting value assignment.",
                    lowerType);
        }

        try {
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            Object readBack = locator.evaluate(
                    """
                                (el, val) => {
                                    el.value = val;
                                    el.dispatchEvent(new Event('input', { bubbles: true }));
                                    el.dispatchEvent(new Event('change', { bubbles: true }));
                                    if (el.value !== val) {
                                        throw new Error('Input of type "' + el.type + '" rejected value "' + val + '", read-back was "' + el.value + '"');
                                    }
                                    return el.value;
                                }
                            """,
                    value);
            log.debug("Set date/time on '{}' to {} (read-back={})", resolved.getTestObject().getName(), value,
                    readBack);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Failed to set date/time on element '"
                    + resolved.getTestObject().getName() + "': " + ex.getMessage(), ex);
        }
    }

    private static String sanitizeSensitiveStepOutput(String text, TestStep step) {
        if (text == null || step == null || step.getParameters() == null)
            return text;
        String sanitized = text;
        boolean isStepSensitive = (step.getName() != null && VariableInterpolator.isSensitiveKey(step.getName()))
                || (step.getObjectId() != null && VariableInterpolator.isSensitiveKey(step.getObjectId()));
        for (Map.Entry<String, Object> entry : step.getParameters().entrySet()) {
            if ((isStepSensitive || VariableInterpolator.isSensitiveKey(entry.getKey())) && entry.getValue() != null) {
                String val = String.valueOf(entry.getValue());
                if (!val.isBlank() && val.length() >= 3) {
                    sanitized = sanitized.replace(val, "[REDACTED]");
                }
            }
        }
        return sanitized;
    }

    private void executeDoubleClick(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        resolved.getLocator().dblclick(new Locator.DblclickOptions().setTimeout(timeoutMs));
    }

    private void executeRightClick(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        resolved.getLocator().click(new Locator.ClickOptions().setButton(MouseButton.RIGHT).setTimeout(timeoutMs));
    }

    private void executeHover(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        resolved.getLocator().hover(new Locator.HoverOptions().setTimeout(timeoutMs));
    }

    private void executeDragTo(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        ResolvedLocator sourceResolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String destinationObjectId = params.get("destinationObjectId") != null
                ? String.valueOf(params.get("destinationObjectId")).trim()
                : null;
        if (destinationObjectId == null || destinationObjectId.isBlank()) {
            throw new IllegalArgumentException("Action DRAG_TO requires a non-empty 'destinationObjectId' parameter.");
        }
        if (destinationObjectId.equals(step.getObjectId())) {
            throw new IllegalArgumentException("Action DRAG_TO cannot specify the same element as both source and destination: " + destinationObjectId);
        }

        ResolvedLocator destResolved = resolveObject(page, projectId, destinationObjectId, result, true, timeoutMs,
                objectResolver);

        boolean force = false;
        if (params.get("force") != null) {
            force = Boolean.parseBoolean(String.valueOf(params.get("force")));
        }

        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        sourceResolved.getLocator().dragTo(destResolved.getLocator(),
                new Locator.DragToOptions().setForce(force).setTimeout(timeoutMs));
    }

    private void executeScrollPage(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String direction = params.get("direction") != null
                ? String.valueOf(params.get("direction")).trim().toUpperCase(Locale.ROOT)
                : null;
        int amount = 500;
        if (params.get("amount") != null) {
            try {
                amount = Integer.parseInt(String.valueOf(params.get("amount")));
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Parameter 'amount' must be a valid integer: " + params.get("amount"));
            }
            if (amount < 0) {
                throw new IllegalArgumentException("Parameter 'amount' cannot be negative: " + amount);
            }
        }

        Integer explicitDeltaX = null;
        if (params.get("deltaX") != null) {
            try {
                explicitDeltaX = Integer.parseInt(String.valueOf(params.get("deltaX")));
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Parameter 'deltaX' must be a valid integer: " + params.get("deltaX"));
            }
        }

        Integer explicitDeltaY = null;
        if (params.get("deltaY") != null) {
            try {
                explicitDeltaY = Integer.parseInt(String.valueOf(params.get("deltaY")));
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Parameter 'deltaY' must be a valid integer: " + params.get("deltaY"));
            }
        }

        if (direction != null && !direction.isBlank()) {
            if (!Set.of("DOWN", "UP", "LEFT", "RIGHT").contains(direction)) {
                throw new IllegalArgumentException("Invalid scroll direction '" + direction + "'. Supported: DOWN, UP, LEFT, RIGHT");
            }
        }

        int dx = 0;
        int dy = 0;

        if (explicitDeltaX != null || explicitDeltaY != null) {
            dx = explicitDeltaX != null ? explicitDeltaX : 0;
            dy = explicitDeltaY != null ? explicitDeltaY : 0;
        } else if (direction != null) {
            switch (direction) {
                case "UP" -> dy = -amount;
                case "DOWN" -> dy = amount;
                case "LEFT" -> dx = -amount;
                case "RIGHT" -> dx = amount;
            }
        } else {
            // Default when neither direction nor explicit deltas provided
            dy = amount;
        }

        boolean scrollIntoView = Boolean.parseBoolean(String.valueOf(params.get("scrollIntoView")));
        Object modeObj = params.get("mode");
        boolean isAbsolute = modeObj != null && "ABSOLUTE".equalsIgnoreCase(String.valueOf(modeObj).trim());

        if (step.getObjectId() != null && !step.getObjectId().isBlank()) {
            // Container or element scrolling on the resolved element
            ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                    objectResolver);
            Locator container = resolved.getLocator();
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            if (scrollIntoView) {
                container.scrollIntoViewIfNeeded(new Locator.ScrollIntoViewIfNeededOptions().setTimeout(timeoutMs));
            } else if (isAbsolute) {
                container.evaluate("(el, coords) => el.scrollTo({ left: coords[0], top: coords[1], behavior: 'instant' })",
                        List.of(dx, dy));
            } else {
                container.evaluate("(el, delta) => el.scrollBy({ left: delta[0], top: delta[1], behavior: 'instant' })",
                        List.of(dx, dy));
            }
        } else {
            // Document / Viewport page scrolling
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            if (isAbsolute) {
                page.evaluate("coords => window.scrollTo({ left: coords[0], top: coords[1], behavior: 'instant' })",
                        List.of(dx, dy));
            } else {
                page.evaluate("delta => window.scrollBy({ left: delta[0], top: delta[1], behavior: 'instant' })",
                        List.of(dx, dy));
            }
        }
    }

    private void executePressKey(Page page, String projectId, TestStep step, StepExecutionResult result, int timeoutMs,
            TestObjectResolver objectResolver) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String rawKey = params.get("key") != null ? String.valueOf(params.get("key")).trim() : null;

        String canonicalKey = KeyboardKeyValidator.validateAndNormalizeKey(rawKey);

        boolean success = false;
        try {
            if (step.getObjectId() != null && !step.getObjectId().isBlank()) {
                ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                        objectResolver);
                currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
                resolved.getLocator().press(canonicalKey, new Locator.PressOptions().setTimeout(timeoutMs));
            } else {
                currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
                page.keyboard().press(canonicalKey);
            }
            success = true;
        } finally {
            if (!success) {
                KeyboardKeyValidator.releaseModifiers(page, canonicalKey);
            }
        }
    }

    private void executeUploadFile(Page page, String projectId, TestStep step, StepExecutionResult result,
            int timeoutMs, TestObjectResolver objectResolver, java.nio.file.Path resourceBaseDir) {
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, timeoutMs,
                objectResolver);
        Locator locator = resolved.getLocator();

        // 1. Verify target element is actually <input type="file">
        String tagName = (String) locator.evaluate("el => el.tagName ? el.tagName.toLowerCase() : ''");
        String typeAttr = (String) locator
                .evaluate("el => el.getAttribute('type') ? el.getAttribute('type').toLowerCase() : ''");

        if (!"input".equals(tagName) || !"file".equals(typeAttr)) {
            throw new IllegalArgumentException(String.format(
                    "Target element is not a file input (<input type=\"file\">). Found <%s%s>.",
                    tagName != null ? tagName : "unknown",
                    (typeAttr != null && !typeAttr.isEmpty()) ? " type=\"" + typeAttr + "\"" : ""));
        }

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();

        Object filePathObj = params.get("filePath");
        Object filePathsObj = params.get("filePaths");
        Object clearObj = params.get("clear");

        boolean isClear = Boolean.TRUE.equals(clearObj) || "true".equalsIgnoreCase(String.valueOf(clearObj));
        boolean hasFilePath = filePathObj != null && !String.valueOf(filePathObj).isBlank();
        boolean hasFilePaths = filePathsObj != null;

        int optionsCount = 0;
        if (isClear)
            optionsCount++;
        if (hasFilePath)
            optionsCount++;
        if (hasFilePaths)
            optionsCount++;

        if (optionsCount == 0) {
            throw new IllegalArgumentException(
                    "UPLOAD_FILE requires exactly one of 'filePath', 'filePaths', or 'clear: true'. None provided.");
        }
        if (optionsCount > 1) {
            throw new IllegalArgumentException(
                    "UPLOAD_FILE parameters are mutually exclusive: specify exactly one of 'filePath', 'filePaths', or 'clear: true'.");
        }

        if (isClear) {
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            locator.setInputFiles(new java.nio.file.Path[0]);
            result.setDiagnostic("Cleared file selection on <input type=\"file\">.");
            return;
        }

        java.nio.file.Path baseDir = resourceBaseDir;
        if (baseDir == null && projectResourceResolver != null) {
            baseDir = projectResourceResolver.resolveResourceRoot(projectId);
        }

        if (baseDir == null) {
            throw new ResourceSecurityException(
                    "Project resource directory could not be resolved for project: " + projectId, null,
                    "NO_RESOURCE_DIR");
        }

        if (hasFilePath) {
            String filePathStr = String.valueOf(filePathObj).trim();
            java.nio.file.Path validatedFile = pathValidator.validateAndResolve(baseDir, filePathStr);
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            locator.setInputFiles(validatedFile);
            result.setDiagnostic(String.format("Uploaded 1 file ('%s') to <input type=\"file\">.", filePathStr));
            return;
        }

        if (hasFilePaths) {
            boolean allowsMultiple = Boolean.TRUE.equals(locator.evaluate("el => el.hasAttribute('multiple')"));
            if (!allowsMultiple) {
                throw new IllegalArgumentException(
                        "Target <input type=\"file\"> does not allow multiple files (missing 'multiple' attribute).");
            }

            List<String> rawPaths = new ArrayList<>();
            if (filePathsObj instanceof List<?> list) {
                for (Object item : list) {
                    if (item != null) {
                        rawPaths.add(String.valueOf(item));
                    }
                }
            } else {
                throw new IllegalArgumentException("Parameter 'filePaths' must be a list of strings.");
            }

            if (rawPaths.isEmpty()) {
                throw new IllegalArgumentException("Parameter 'filePaths' must not be empty.");
            }

            List<java.nio.file.Path> validatedFiles = pathValidator.validateAndResolveAll(baseDir, rawPaths);
            currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
            locator.setInputFiles(validatedFiles.toArray(new java.nio.file.Path[0]));
            result.setDiagnostic(String.format("Uploaded %d files to <input type=\"file\">.", validatedFiles.size()));
        }
    }

    private ResolvedLocator resolveObject(Page page, String projectId, String objectId, StepExecutionResult result,
            boolean requireUnique, int timeoutMs, TestObjectResolver objectResolver) {
        ResolvedLocator resolved = resolveObjectById(page, projectId, objectId, result, requireUnique, timeoutMs,
                objectResolver);
        result.setResolvedObjectId(resolved.getTestObject().getId());
        result.setResolvedObjectName(resolved.getTestObject().getName());
        result.setFrameLevel(resolved.getFrameLevel());
        result.setFramePath(resolved.getFramePath());

        if (resolved.getMatchedLocator() != null) {
            result.setMatchedLocatorStrategy(resolved.getMatchedLocator().getStrategy());
            result.setMatchedLocatorValue(resolved.getMatchedLocator().getValue());
        }

        return resolved;
    }

    private ResolvedLocator resolveObjectById(Page page, String projectId, String objectId, StepExecutionResult result,
            boolean requireUnique, int timeoutMs, TestObjectResolver objectResolver) {
        if (objectId == null || objectId.trim().isEmpty()) {
            throw new IllegalArgumentException("Step action requires a valid referenced objectId.");
        }

        if (objectResolver == null) {
            throw new IllegalArgumentException("TestObjectResolver cannot be null when resolving step objects.");
        }

        TestObject testObject = objectResolver.resolveObject(objectId);
        if (testObject == null) {
            throw new LocatorResolutionException(objectId, objectId,
                    "Target object '" + objectId + "' could not be resolved from repository.", Collections.emptyList());
        }

        long stepResultId = result != null ? (long) result.getStepIndex() : 0L;

        if (testObject.isIframeContainer()) {
            throw new LocatorResolutionException(
                    testObject.getId(),
                    testObject.getName(),
                    "TestObject '" + testObject.getName() + "' is configured as an iframe container and cannot be used as an interaction target. Container objects may only be used with SWITCH_FRAME.",
                    LocatorResolutionException.Category.UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT,
                    stepResultId,
                    0,
                    "root",
                    "[UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT]"
            );
        }

        currentPhase.set(StepExecutionPhase.RESOLVING);
        BrowserSessionContext ctx = currentSessionContext.get();
        return locatorResolver.resolve(page, ctx, testObject, requireUnique, timeoutMs, stepResultId);
    }

    @SuppressWarnings("unchecked")
    private List<String> parseStringList(Object obj) {
        if (obj == null)
            return Collections.emptyList();
        if (obj instanceof List<?>) {
            return ((List<?>) obj).stream().map(String::valueOf).collect(Collectors.toList());
        }
        if (obj instanceof String str && !str.isBlank()) {
            return Arrays.stream(str.split(",")).map(String::trim).filter(s -> !s.isEmpty())
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }

    @SuppressWarnings("unchecked")
    private List<Integer> parseIntegerList(Object obj) {
        if (obj == null)
            return Collections.emptyList();
        if (obj instanceof List<?>) {
            return ((List<?>) obj).stream().map(i -> Integer.parseInt(String.valueOf(i).trim()))
                    .collect(Collectors.toList());
        }
        if (obj instanceof String str && !str.isBlank()) {
            return Arrays.stream(str.split(","))
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(Integer::parseInt)
                    .collect(Collectors.toList());
        }
        return Collections.emptyList();
    }

    private void executeHandleDialog(BrowserSessionContext sessionContext, String projectId, TestStep step,
            int stepIndex, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String operation = params.get("operation") != null ? String.valueOf(params.get("operation")).trim() : "accept";
        String dialogType = params.get("dialogType") != null ? String.valueOf(params.get("dialogType")).trim() : null;
        String expectedMessage = params.get("expectedMessage") != null ? String.valueOf(params.get("expectedMessage")) : null;
        String messageMatchMode = params.get("messageMatchMode") != null ? String.valueOf(params.get("messageMatchMode")).trim() : "CONTAINS";
        String promptText = params.get("promptText") != null ? String.valueOf(params.get("promptText")) : null;

        boolean sensitive = false;
        if (params.get("isSensitive") != null) {
            sensitive = Boolean.parseBoolean(String.valueOf(params.get("isSensitive")));
        }

        int effectiveTimeout = timeoutMs > 0 ? timeoutMs : 5000;
        if (params.get("timeoutMs") != null) {
            try {
                effectiveTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {
            }
        }

        BrowserDialogManager dialogManager = sessionContext.getDialogManager();

        if (step.getObjectId() != null && !step.getObjectId().isBlank()) {
            // Pattern A: Atomic Dialog
            String activePageId = sessionContext.getActivePageId();
            ArmedDialogExpectation exp = dialogManager.armAtomicExpectation(
                    activePageId, operation, dialogType, expectedMessage, messageMatchMode, promptText, sensitive, effectiveTimeout);
            try {
                Page page = sessionContext.getActivePage();
                ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, effectiveTimeout, objectResolver);
                resolved.getLocator().click(new Locator.ClickOptions().setTimeout(effectiveTimeout));
                dialogManager.awaitExpectation(exp, effectiveTimeout);
                result.setDiagnostic("Atomically triggered and handled dialog on element '" + step.getObjectId() + "' with operation '" + operation + "'");
            } finally {
                dialogManager.disarmExpectation();
            }
        } else {
            // Pattern B: Pre-Armed Expectation for stepIndex + 1
            String activePageId = sessionContext.getActivePageId();
            dialogManager.armPreArmedExpectation(
                    stepIndex + 1, activePageId, operation, dialogType, expectedMessage, messageMatchMode, promptText, sensitive, effectiveTimeout);
            result.setDiagnostic("Armed expected dialog policy for step " + (stepIndex + 1));
        }
    }

    private void executeSelectFileChooser(BrowserSessionContext sessionContext, String projectId, TestStep step,
            StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver, Path resourceBaseDir) {
        if (step.getObjectId() == null || step.getObjectId().isBlank()) {
            throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER requires an 'objectId' to trigger the file chooser.");
        }

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        Object filePathObj = params.get("filePath");
        Object filePathsObj = params.get("filePaths");

        if (filePathObj == null && filePathsObj == null) {
            throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER requires either 'filePath' or 'filePaths' parameter.");
        }
        if (filePathObj != null && filePathsObj != null) {
            throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER: 'filePath' and 'filePaths' are mutually exclusive.");
        }

        List<String> rawPaths = new ArrayList<>();
        if (filePathObj != null) {
            String p = String.valueOf(filePathObj).trim();
            if (p.isEmpty()) {
                throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER: 'filePath' cannot be blank.");
            }
            rawPaths.add(p);
        } else {
            if (filePathsObj instanceof List<?> list) {
                if (list.isEmpty()) {
                    throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER: 'filePaths' list cannot be empty.");
                }
                for (Object item : list) {
                    if (item == null || String.valueOf(item).trim().isEmpty()) {
                        throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER: 'filePaths' contains empty path.");
                    }
                    rawPaths.add(String.valueOf(item).trim());
                }
            } else {
                throw new IllegalArgumentException("Action SELECT_FILE_CHOOSER: 'filePaths' must be a List of strings.");
            }
        }

        java.nio.file.Path baseDir = resourceBaseDir;
        if (baseDir == null && projectResourceResolver != null) {
            baseDir = projectResourceResolver.resolveResourceRoot(projectId);
        }

        if (baseDir == null) {
            throw new ResourceSecurityException(
                    "Project resource directory could not be resolved for project: " + projectId, null,
                    "NO_RESOURCE_DIR");
        }

        List<Path> validatedFiles = pathValidator.validateAndResolveAll(baseDir, rawPaths);
        Path[] resolvedPaths = validatedFiles.toArray(new Path[0]);

        Page page = sessionContext.getActivePage();
        int effectiveTimeout = timeoutMs > 0 ? timeoutMs : 10000;
        if (params.get("timeoutMs") != null) {
            try {
                effectiveTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {
            }
        }
        final int clickTimeout = effectiveTimeout;

        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, clickTimeout, objectResolver);

        FileChooser fileChooser = page.waitForFileChooser(
                new Page.WaitForFileChooserOptions().setTimeout(clickTimeout),
                () -> resolved.getLocator().click(new Locator.ClickOptions().setTimeout(clickTimeout))
        );

        if (resolvedPaths.length > 1 && !fileChooser.isMultiple()) {
            throw new IllegalArgumentException("Target file chooser does not allow multiple files");
        }

        fileChooser.setFiles(resolvedPaths);
        result.setDiagnostic("Selected " + resolvedPaths.length + " file(s) via file chooser");
    }

    private void executeSwitchTab(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result, int timeoutMs) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String tabId = params.get("tabId") != null ? String.valueOf(params.get("tabId")).trim() : null;
        Integer tabIndex = null;
        if (params.get("tabIndex") != null) {
            try {
                tabIndex = Integer.parseInt(String.valueOf(params.get("tabIndex")).trim());
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Invalid integer value for tabIndex: " + params.get("tabIndex"), nfe);
            }
        }
        String title = params.get("title") != null ? String.valueOf(params.get("title")).trim() : null;
        String urlPattern = params.get("urlPattern") != null ? String.valueOf(params.get("urlPattern")).trim() : null;

        if ((tabId == null || tabId.isBlank()) && tabIndex == null
                && (title == null || title.isBlank()) && (urlPattern == null || urlPattern.isBlank())) {
            throw new IllegalArgumentException("Action SWITCH_TAB requires at least one selector criterion ('tabId', 'tabIndex', 'title', or 'urlPattern').");
        }

        int effectiveTimeout = timeoutMs > 0 ? timeoutMs : 5000;
        if (params.get("timeoutMs") != null) {
            try {
                effectiveTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {
            }
        }

        Page newActivePage = sessionContext.getTabManager().switchTab(tabId, tabIndex, title, urlPattern, effectiveTimeout);
        result.setDiagnostic("Switched active tab to '" + sessionContext.getActivePageId() +
                "' (title: '" + newActivePage.title() + "', url: '" + newActivePage.url() + "')");
    }

    private void executeCloseTab(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result) {
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String tabId = params.get("tabId") != null ? String.valueOf(params.get("tabId")).trim() : null;
        sessionContext.getTabManager().closeTab(tabId);
        result.setDiagnostic("Closed tab '" + (tabId != null && !tabId.isBlank() ? tabId : "active") + "'");
    }

    private void executeSwitchToMainTab(BrowserSessionContext sessionContext, StepExecutionResult result) {
        Page mainPage = sessionContext.getTabManager().switchToMainTab();
        result.setDiagnostic("Switched active tab to 'main' (url: '" + mainPage.url() + "')");
    }

    private void executeDownloadFile(BrowserSessionContext sessionContext, String projectId, TestStep step,
            int stepIndex, StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        if (step.getObjectId() == null || step.getObjectId().isBlank()) {
            throw new IllegalArgumentException("Action DOWNLOAD_FILE requires an 'objectId' for the trigger element.");
        }

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String expectedFileName = params.get("expectedFileName") != null ? String.valueOf(params.get("expectedFileName")).trim() : null;
        String expectedExtension = params.get("expectedExtension") != null ? String.valueOf(params.get("expectedExtension")).trim() : null;

        Boolean verifyNotEmpty = true;
        if (params.get("verifyNotEmpty") != null) {
            verifyNotEmpty = Boolean.parseBoolean(String.valueOf(params.get("verifyNotEmpty")));
        }

        Long minSizeBytes = null;
        if (params.get("minSizeBytes") != null) {
            try {
                minSizeBytes = Long.parseLong(String.valueOf(params.get("minSizeBytes")).trim());
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Invalid long value for minSizeBytes: " + params.get("minSizeBytes"), nfe);
            }
        }

        Long maxSizeBytes = null;
        if (params.get("maxSizeBytes") != null) {
            try {
                maxSizeBytes = Long.parseLong(String.valueOf(params.get("maxSizeBytes")).trim());
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Invalid long value for maxSizeBytes: " + params.get("maxSizeBytes"), nfe);
            }
        }

        int effectiveTimeout = timeoutMs > 0 ? timeoutMs : 30000;
        if (params.get("timeoutMs") != null) {
            try {
                effectiveTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {
            }
        }
        final int clickTimeout = effectiveTimeout;

        Page page = sessionContext.getActivePage();
        ResolvedLocator resolved = resolveObject(page, projectId, step.getObjectId(), result, true, clickTimeout, objectResolver);

        DownloadArtifact artifact = sessionContext.getDownloadSink().handleDownload(
                page,
                () -> resolved.getLocator().click(new Locator.ClickOptions().setTimeout(clickTimeout)),
                stepIndex,
                sessionContext.getExecutionId(),
                clickTimeout,
                expectedFileName,
                expectedExtension,
                verifyNotEmpty,
                minSizeBytes,
                maxSizeBytes
        );

        sessionContext.recordDownload(artifact);
        result.setDownloadArtifact(artifact);
        result.setDiagnostic("Captured download: " + artifact.getSanitizedFilename() +
                " (" + artifact.getFileSizeBytes() + " bytes, sha256: " + artifact.getSha256Hash() + ")");
    }

    private void executeSwitchFrame(BrowserSessionContext sessionContext, String projectId, TestStep step,
                                    StepExecutionResult result, int timeoutMs, TestObjectResolver objectResolver) {
        Page page = sessionContext.getActivePage();
        String pageId = sessionContext.getActivePageId();
        long generation = sessionContext.getTabManager().getPageGeneration(pageId);

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        String objectId = step.getObjectId() != null && !step.getObjectId().isBlank() ? step.getObjectId().trim() : null;
        Object rawIndex = params.get("frameIndex");
        String frameName = params.get("frameName") != null ? String.valueOf(params.get("frameName")).trim() : null;
        String urlPattern = params.get("urlPattern") != null ? String.valueOf(params.get("urlPattern")).trim() : null;

        // Count non-empty selector criteria
        int selectorCount = 0;
        if (objectId != null) selectorCount++;
        if (rawIndex != null && !String.valueOf(rawIndex).isBlank()) selectorCount++;
        if (frameName != null && !frameName.isBlank()) selectorCount++;
        if (urlPattern != null && !urlPattern.isBlank()) selectorCount++;

        if (selectorCount == 0) {
            throw new IllegalArgumentException("Action SWITCH_FRAME requires one of 'objectId', 'frameIndex', 'frameName', or 'urlPattern'.");
        }
        if (selectorCount > 1) {
            throw new IllegalArgumentException("Action SWITCH_FRAME criteria ('objectId', 'frameIndex', 'frameName', 'urlPattern') are mutually exclusive.");
        }

        int effectiveTimeout = timeoutMs > 0 ? timeoutMs : 10000;
        if (params.get("timeoutMs") != null) {
            try {
                effectiveTimeout = Integer.parseInt(String.valueOf(params.get("timeoutMs")));
            } catch (NumberFormatException ignored) {}
        }
        final int resolvedTimeout = effectiveTimeout;

        long stepResultId = result != null ? (long) result.getStepIndex() : 0L;
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);

        sessionContext.getFrameManager().executeFrameSwitch(pageId, generation, currentStack -> {
            int newLevel = currentStack.size() + 1;
            if (newLevel > PlaywrightLocatorResolver.MAX_FRAME_ANCESTRY_DEPTH) {
                throw new LocatorResolutionException(
                        "Frame switch exceeds maximum depth (" + PlaywrightLocatorResolver.MAX_FRAME_ANCESTRY_DEPTH + ")",
                        LocatorResolutionException.Category.INVALID_FRAME_ANCESTRY,
                        stepResultId, newLevel, "frame", "[MAX_DEPTH_EXCEEDED]"
                );
            }

            if (objectId != null) {
                TestObject testObject = objectResolver.resolveObject(objectId);
                if (testObject == null) {
                    throw new LocatorResolutionException(objectId, objectId,
                            "Target container object '" + objectId + "' could not be resolved from repository.", Collections.emptyList());
                }
                if (!testObject.isIframeContainer()) {
                    throw new LocatorResolutionException(testObject.getId(), testObject.getName(),
                            "TestObject '" + testObject.getName() + "' is not configured as an iframe container (isIframeContainer must be true).",
                            LocatorResolutionException.Category.INVALID_CONTAINER_OBJECT,
                            stepResultId, newLevel, testObject.getName(), "[INVALID_CONTAINER_OBJECT]");
                }

                TestObjectLocator resolvedLoc = locatorResolver.resolveUniqueFrameContainerLocator(page, testObject, resolvedTimeout, stepResultId);
                String selector = PlaywrightLocatorResolver.toSelectorString(resolvedLoc);
                return new BrowserFrameManager.FrameScopeEntry(newLevel, testObject.getName(), selector, null, testObject.getLocators(), testObject.getTransientDomToken());
            } else if (rawIndex != null && !String.valueOf(rawIndex).isBlank()) {
                int frameIndex;
                try {
                    frameIndex = Integer.parseInt(String.valueOf(rawIndex).trim());
                } catch (NumberFormatException nfe) {
                    throw new IllegalArgumentException("Parameter 'frameIndex' must be a valid integer: " + rawIndex, nfe);
                }
                TestObject derived = locatorResolver.resolveByFrameIndex(page, sessionContext, frameIndex, resolvedTimeout, stepResultId);
                TestObjectLocator primaryLoc = PlaywrightLocatorResolver.getPrimaryLocator(derived.getLocators());
                String selector = primaryLoc != null ? PlaywrightLocatorResolver.toSelectorString(primaryLoc) : "iframe";
                PlaywrightLocatorResolver.verifyFrameElementIdentity(page, selector, derived.getTransientDomToken());
                return new BrowserFrameManager.FrameScopeEntry(newLevel, derived.getName(), selector, null, derived.getLocators(), derived.getTransientDomToken());
            } else if (frameName != null && !frameName.isBlank()) {
                String cssSelector = "iframe[name=\"" + SelectorEscapeUtils.escapeCssString(frameName) + "\"], frame[name=\"" + SelectorEscapeUtils.escapeCssString(frameName) + "\"], iframe#" + SelectorEscapeUtils.escapeCssIdentifier(frameName);
                List<TestObjectLocator> locs = List.of(new TestObjectLocator(null, LocatorStrategy.CSS, cssSelector, 1, true, false));
                return new BrowserFrameManager.FrameScopeEntry(newLevel, frameName, cssSelector, null, locs);
            } else {
                String patternStr = urlPattern;
                Pattern regex;
                try {
                    regex = Pattern.compile(patternStr);
                } catch (Exception ex) {
                    throw new IllegalArgumentException("Invalid regex in 'urlPattern': " + patternStr, ex);
                }

                com.microsoft.playwright.Frame matchedFrame = null;
                int matches = 0;
                for (com.microsoft.playwright.Frame f : page.frames()) {
                    if (f == page.mainFrame()) continue;
                    if (regex.matcher(f.url()).find()) {
                        matchedFrame = f;
                        matches++;
                    }
                }
                if (matches == 0) {
                    throw new LocatorResolutionException(
                            "No frame matched urlPattern: " + patternStr,
                            LocatorResolutionException.Category.FRAME_URL_MISMATCH,
                            stepResultId, newLevel, patternStr, "[FRAME_URL_MISMATCH]"
                    );
                }
                if (matches > 1) {
                    throw new LocatorResolutionException(
                            "Multiple frames matched urlPattern '" + patternStr + "' (" + matches + " matches, ambiguous)",
                            LocatorResolutionException.Category.FRAME_AMBIGUOUS,
                            stepResultId, newLevel, patternStr, "[AMBIGUOUS_FRAME]"
                    );
                }

                String fName = matchedFrame.name() != null && !matchedFrame.name().isBlank() ? matchedFrame.name() : patternStr;
                String cssSelector = "iframe[src*=\"" + SelectorEscapeUtils.escapeCssString(matchedFrame.url()) + "\"]";
                List<TestObjectLocator> locs = List.of(new TestObjectLocator(null, LocatorStrategy.CSS, cssSelector, 1, true, false));
                return new BrowserFrameManager.FrameScopeEntry(newLevel, fName, cssSelector, patternStr, locs);
            }
        }, () -> !page.isClosed(), effectiveTimeout);

        List<BrowserFrameManager.FrameScopeEntry> stack = sessionContext.getFrameManager().getFrameStackSnapshot(pageId, generation);
        String currentPath = sessionContext.getFrameManager().getFramePathString(pageId, generation);
        result.setFrameLevel(stack.size());
        result.setFramePath(currentPath);
        result.setDiagnostic("Switched active frame to path '" + currentPath + "'");
    }

    private void executeSwitchToParentFrame(BrowserSessionContext sessionContext, StepExecutionResult result) {
        currentPhase.set(StepExecutionPhase.DISPATCHED_IN_FLIGHT);
        String pageId = sessionContext.getActivePageId();
        long generation = sessionContext.getTabManager().getPageGeneration(pageId);
        boolean popped = sessionContext.getFrameManager().switchToParentFrame(pageId, generation);
        List<BrowserFrameManager.FrameScopeEntry> stack = sessionContext.getFrameManager().getFrameStackSnapshot(pageId, generation);
        String currentPath = sessionContext.getFrameManager().getFramePathString(pageId, generation);
        result.setFrameLevel(stack.size());
        result.setFramePath(currentPath);
        if (popped) {
            result.setDiagnostic("Switched to parent frame. Active frame path: '" + currentPath + "'");
        } else {
            result.setDiagnostic("Frame stack was already at root document. Active frame path: 'root'");
        }
    }
}
