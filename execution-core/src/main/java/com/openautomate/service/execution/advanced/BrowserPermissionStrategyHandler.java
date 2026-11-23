package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.*;

/**
 * Strategy handler executing declarative Phase 10 browser permission management actions:
 * GRANT_PERMISSIONS and CLEAR_PERMISSIONS.
 *
 * Enforces Playwright BrowserContext-level permission controls, input validation against canonical
 * permission tokens, origin scheme verification, runtime variable interpolation (${var}),
 * and cross-engine failure mapping to UNSUPPORTED_BROWSER_CAPABILITY.
 */
@Component
public class BrowserPermissionStrategyHandler {

    private static final Logger log = LoggerFactory.getLogger(BrowserPermissionStrategyHandler.class);

    public static final Set<String> CANONICAL_PERMISSIONS = Set.of(
            "geolocation",
            "notifications",
            "camera",
            "microphone",
            "clipboard-read",
            "clipboard-write",
            "midi"
    );

    private final VariableInterpolator variableInterpolator;

    @Autowired
    public BrowserPermissionStrategyHandler(VariableInterpolator variableInterpolator) {
        this.variableInterpolator = Objects.requireNonNull(variableInterpolator, "VariableInterpolator must not be null");
    }

    public VariableInterpolator getVariableInterpolator() {
        return variableInterpolator;
    }

    /**
     * Dispatches and handles a Phase 10 browser permission action.
     *
     * @param sessionContext the active BrowserSessionContext
     * @param step           the test step definition
     * @param result         the step execution result to populate
     */
    public void handle(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result) {
        Objects.requireNonNull(sessionContext, "BrowserSessionContext cannot be null");
        Objects.requireNonNull(step, "TestStep cannot be null");
        Objects.requireNonNull(result, "StepExecutionResult cannot be null");

        ActionType action = step.getAction();
        if (action == null) {
            throw new IllegalArgumentException("ActionType cannot be null");
        }

        // Context-level action validation: target object and locator are strictly prohibited
        if (step.getObjectId() != null && !step.getObjectId().isBlank()) {
            throw new IllegalArgumentException("Action '" + action + "' is a BrowserContext-level action and strictly prohibits 'objectId'.");
        }
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        if (params.containsKey("targetLocator") && params.get("targetLocator") != null) {
            throw new IllegalArgumentException("Action '" + action + "' is a BrowserContext-level action and strictly prohibits 'targetLocator'.");
        }

        switch (action) {
            case GRANT_PERMISSIONS:
                executeGrantPermissions(sessionContext, step, result);
                break;
            case CLEAR_PERMISSIONS:
                executeClearPermissions(sessionContext, step, result);
                break;
            default:
                throw new UnsupportedOperationException(
                        "Action '" + action + "' is not supported by BrowserPermissionStrategyHandler.");
        }
    }

    private void executeGrantPermissions(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result) {
        BrowserContext browserContext = sessionContext.getBrowserContext();
        if (browserContext == null) {
            throw new IllegalStateException("BrowserContext is not available in the active session context.");
        }

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();

        // 1. Validate required 'permissions' parameter
        Object permissionsObj = params.get("permissions");
        if (!(permissionsObj instanceof Collection<?>) || ((Collection<?>) permissionsObj).isEmpty()) {
            throw new IllegalArgumentException("Action GRANT_PERMISSIONS requires a non-empty 'permissions' list parameter.");
        }

        Collection<?> rawList = (Collection<?>) permissionsObj;
        List<String> normalizedPermissions = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (item == null || item.toString().isBlank()) {
                throw new IllegalArgumentException("Permission token cannot be empty or null.");
            }
            String token = item.toString().trim().toLowerCase();
            if (!CANONICAL_PERMISSIONS.contains(token)) {
                throw new IllegalArgumentException("Unrecognized or invalid permission token: '" + item + "'. Supported tokens: "
                        + String.join(", ", CANONICAL_PERMISSIONS));
            }
            normalizedPermissions.add(token);
        }

        // 2. Extract and validate optional 'origin' parameter
        String origin = null;
        Object originObj = params.get("origin");
        if (originObj != null && !String.valueOf(originObj).isBlank()) {
            String rawOrigin = String.valueOf(originObj).trim();
            Map<String, String> variables = sessionContext.getIterationVariables() != null
                    ? sessionContext.getIterationVariables()
                    : Collections.emptyMap();
            origin = variableInterpolator.interpolate(rawOrigin, variables, null);

            try {
                URI originUri = URI.create(origin);
                String scheme = originUri.getScheme();
                if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                    throw new IllegalArgumentException("Origin URL must use http or https scheme; got: " + origin);
                }
            } catch (IllegalArgumentException iae) {
                throw iae;
            } catch (Exception ex) {
                throw new IllegalArgumentException("Invalid origin URL syntax: " + ex.getMessage(), ex);
            }
        }

        // 3. Invoke Playwright BrowserContext.grantPermissions(...) with engine capability failure mapping
        try {
            if (origin != null && !origin.isBlank()) {
                BrowserContext.GrantPermissionsOptions options = new BrowserContext.GrantPermissionsOptions().setOrigin(origin);
                browserContext.grantPermissions(normalizedPermissions, options);
                log.info("Granted permissions {} for origin '{}'", normalizedPermissions, origin);
            } else {
                browserContext.grantPermissions(normalizedPermissions);
                log.info("Granted permissions {} context-wide", normalizedPermissions);
            }
            result.setStatus(StepExecutionStatus.PASSED);
        } catch (PlaywrightException pe) {
            log.warn("Browser engine rejected permission grant for permissions={}: {}", normalizedPermissions, pe.getMessage());
            String msg = pe.getMessage() != null ? pe.getMessage() : pe.getClass().getSimpleName();
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(msg);
            result.setDiagnostic("UNSUPPORTED_BROWSER_CAPABILITY: " + msg);

            StepFailureDetails failure = new StepFailureDetails();
            failure.setErrorCategory("UNSUPPORTED_BROWSER_CAPABILITY");
            failure.setDiagnosticCode("UNSUPPORTED_BROWSER_CAPABILITY");
            failure.setMessage(msg);
            failure.setTechnicalDetails(msg);
            result.setFailureDetails(failure);
        }
    }

    private void executeClearPermissions(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result) {
        BrowserContext browserContext = sessionContext.getBrowserContext();
        if (browserContext == null) {
            throw new IllegalStateException("BrowserContext is not available in the active session context.");
        }

        try {
            browserContext.clearPermissions();
            log.info("Cleared all context permissions across active BrowserContext");
            result.setStatus(StepExecutionStatus.PASSED);
        } catch (PlaywrightException pe) {
            log.error("Failed to clear browser permissions: {}", pe.getMessage(), pe);
            String msg = pe.getMessage() != null ? pe.getMessage() : pe.getClass().getSimpleName();
            result.setStatus(StepExecutionStatus.FAILED);
            result.setErrorMessage(msg);
            result.setDiagnostic("Failed to clear browser permissions: " + msg);

            StepFailureDetails failure = new StepFailureDetails();
            failure.setErrorCategory("EXECUTION_ERROR");
            failure.setMessage(msg);
            failure.setTechnicalDetails(msg);
            result.setFailureDetails(failure);
        }
    }
}
