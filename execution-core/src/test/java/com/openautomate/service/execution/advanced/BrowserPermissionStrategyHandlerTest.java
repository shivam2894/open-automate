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
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.StepExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BrowserPermissionStrategyHandlerTest {

    private BrowserContext browserContext;
    private BrowserSessionContext sessionContext;
    private VariableInterpolator variableInterpolator;
    private BrowserPermissionStrategyHandler handler;

    @BeforeEach
    void setUp() {
        browserContext = mock(BrowserContext.class);
        sessionContext = mock(BrowserSessionContext.class);
        when(sessionContext.getBrowserContext()).thenReturn(browserContext);

        variableInterpolator = new VariableInterpolator();
        handler = new BrowserPermissionStrategyHandler(variableInterpolator);
    }

    @Test
    @DisplayName("grantPermissions: context-wide invocation passes normalized permissions to BrowserContext")
    void grantPermissions_contextWide_invokesBrowserContext() {
        TestStep step = new TestStep("step-1", "Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("GEOLOCATION")
        ));
        StepExecutionResult result = new StepExecutionResult("step-1", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext).grantPermissions(List.of("geolocation"));
    }

    @Test
    @DisplayName("grantPermissions: origin-scoped grant passes GrantPermissionsOptions with origin")
    void grantPermissions_withOrigin_invokesBrowserContextWithOptions() {
        TestStep step = new TestStep("step-2", "Grant Geolocation and Notifications", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("geolocation", "notifications"),
                "origin", "https://app.openautomate.io"
        ));
        StepExecutionResult result = new StepExecutionResult("step-2", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        ArgumentCaptor<BrowserContext.GrantPermissionsOptions> optionsCaptor =
                ArgumentCaptor.forClass(BrowserContext.GrantPermissionsOptions.class);
        verify(browserContext).grantPermissions(eq(List.of("geolocation", "notifications")), optionsCaptor.capture());
        assertThat(optionsCaptor.getValue().origin).isEqualTo("https://app.openautomate.io");
    }

    @Test
    @DisplayName("grantPermissions: interpolates variable placeholders in origin parameter")
    void grantPermissions_variableInterpolationInOrigin() {
        when(sessionContext.getIterationVariables()).thenReturn(Map.of("tenant", "acme"));
        TestStep step = new TestStep("step-3", "Grant with Interpolated Origin", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("geolocation"),
                "origin", "https://${tenant}.openautomate.io"
        ));
        StepExecutionResult result = new StepExecutionResult("step-3", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        ArgumentCaptor<BrowserContext.GrantPermissionsOptions> optionsCaptor =
                ArgumentCaptor.forClass(BrowserContext.GrantPermissionsOptions.class);
        verify(browserContext).grantPermissions(eq(List.of("geolocation")), optionsCaptor.capture());
        assertThat(optionsCaptor.getValue().origin).isEqualTo("https://acme.openautomate.io");
    }

    @Test
    @DisplayName("grantPermissions: all 7 canonical tokens are recognized and passed")
    void grantPermissions_allCanonicalTokensSupported() {
        List<String> allTokens = List.of(
                "geolocation", "notifications", "camera", "microphone",
                "clipboard-read", "clipboard-write", "midi"
        );
        TestStep step = new TestStep("step-4", "Grant All Tokens", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", allTokens
        ));
        StepExecutionResult result = new StepExecutionResult("step-4", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext).grantPermissions(allTokens);
    }

    @Test
    @DisplayName("grantPermissions: rejects missing or null permissions parameter")
    void grantPermissions_missingPermissions_throwsException() {
        TestStep step = new TestStep("step-err", "Missing Perms", ActionType.GRANT_PERMISSIONS, null, Collections.emptyMap());
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Action GRANT_PERMISSIONS requires a non-empty 'permissions' list parameter.");
    }

    @Test
    @DisplayName("grantPermissions: rejects empty permissions list")
    void grantPermissions_emptyPermissions_throwsException() {
        TestStep step = new TestStep("step-err", "Empty Perms", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", Collections.emptyList()
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Action GRANT_PERMISSIONS requires a non-empty 'permissions' list parameter.");
    }

    @Test
    @DisplayName("grantPermissions: rejects null or blank token in permissions list")
    void grantPermissions_nullOrBlankToken_throwsException() {
        List<Object> permsWithBlank = new ArrayList<>();
        permsWithBlank.add("geolocation");
        permsWithBlank.add("   ");

        TestStep step = new TestStep("step-err", "Blank Token", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", permsWithBlank
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Permission token cannot be empty or null.");
    }

    @ParameterizedTest
    @ValueSource(strings = {"bluetooth", "storage", "sensors", "invalid_perm", "push_messaging"})
    @DisplayName("grantPermissions: rejects non-canonical or unsupported permission tokens")
    void grantPermissions_invalidToken_throwsException(String invalidToken) {
        TestStep step = new TestStep("step-err", "Invalid Token", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of(invalidToken)
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unrecognized or invalid permission token: '" + invalidToken + "'");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://example.com", "file:///etc/passwd", "javascript:void(0)", "ws://example.com"})
    @DisplayName("grantPermissions: rejects non-http/https origin schemes")
    void grantPermissions_invalidOriginScheme_throwsException(String invalidOrigin) {
        TestStep step = new TestStep("step-err", "Invalid Origin", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("geolocation"),
                "origin", invalidOrigin
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Origin URL must use http or https scheme");
    }

    @Test
    @DisplayName("grantPermissions: strictly prohibits objectId (context-level action)")
    void grantPermissions_withObjectId_throwsException() {
        TestStep step = new TestStep("step-err", "With ObjectId", ActionType.GRANT_PERMISSIONS, "some-obj-id", Map.of(
                "permissions", List.of("geolocation")
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly prohibits 'objectId'");
    }

    @Test
    @DisplayName("grantPermissions: strictly prohibits targetLocator parameter")
    void grantPermissions_withTargetLocator_throwsException() {
        TestStep step = new TestStep("step-err", "With TargetLocator", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("geolocation"),
                "targetLocator", Map.of("strategy", "CSS", "value", "#btn")
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly prohibits 'targetLocator'");
    }

    @Test
    @DisplayName("grantPermissions: missing BrowserContext throws IllegalStateException")
    void grantPermissions_nullBrowserContext_throwsIllegalStateException() {
        when(sessionContext.getBrowserContext()).thenReturn(null);
        TestStep step = new TestStep("step-err", "No Context", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("geolocation")
        ));
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BrowserContext is not available in the active session context.");
    }

    @Test
    @DisplayName("clearPermissions: invokes BrowserContext.clearPermissions() and passes")
    void clearPermissions_invokesBrowserContext() {
        TestStep step = new TestStep("step-clear", "Clear Permissions", ActionType.CLEAR_PERMISSIONS, null, Collections.emptyMap());
        StepExecutionResult result = new StepExecutionResult("step-clear", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext).clearPermissions();
    }

    @Test
    @DisplayName("clearPermissions: strictly prohibits objectId")
    void clearPermissions_withObjectId_throwsException() {
        TestStep step = new TestStep("step-err", "Clear With ObjectId", ActionType.CLEAR_PERMISSIONS, "obj-123", Collections.emptyMap());
        StepExecutionResult result = new StepExecutionResult("step-err", 1, step.getName(), step.getAction());

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly prohibits 'objectId'");
    }

    @Test
    @DisplayName("Cross-Engine: PlaywrightException during grantPermissions maps to UNSUPPORTED_BROWSER_CAPABILITY")
    void grantPermissions_playwrightException_mapsToUnsupportedBrowserCapability() {
        doThrow(new PlaywrightException("Unknown permission: camera"))
                .when(browserContext).grantPermissions(any());

        TestStep step = new TestStep("step-wk", "Grant Camera on WebKit", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("camera")
        ));
        StepExecutionResult result = new StepExecutionResult("step-wk", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(result.getErrorMessage()).contains("Unknown permission: camera");
        assertThat(result.getDiagnostic()).contains("UNSUPPORTED_BROWSER_CAPABILITY");

        StepFailureDetails failure = result.getFailureDetails();
        assertThat(failure).isNotNull();
        assertThat(failure.getErrorCategory()).isEqualTo("UNSUPPORTED_BROWSER_CAPABILITY");
        assertThat(failure.getDiagnosticCode()).isEqualTo("UNSUPPORTED_BROWSER_CAPABILITY");
        assertThat(failure.getMessage()).contains("Unknown permission: camera");
    }

    @Test
    @DisplayName("clearPermissions: PlaywrightException maps to EXECUTION_ERROR")
    void clearPermissions_playwrightException_mapsToExecutionError() {
        doThrow(new PlaywrightException("Context destroyed"))
                .when(browserContext).clearPermissions();

        TestStep step = new TestStep("step-clear-err", "Clear Perms Err", ActionType.CLEAR_PERMISSIONS, null, Collections.emptyMap());
        StepExecutionResult result = new StepExecutionResult("step-clear-err", 1, step.getName(), step.getAction());

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.FAILED);
        assertThat(result.getFailureDetails()).isNotNull();
        assertThat(result.getFailureDetails().getErrorCategory()).isEqualTo("EXECUTION_ERROR");
    }

    @Test
    @DisplayName("StepExecutor: canonical constructor dispatches GRANT_PERMISSIONS and CLEAR_PERMISSIONS")
    void stepExecutor_dispatchesPermissionActions() {
        PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator safetyValidator = new NetworkSafetyValidator(true);
        StepExecutor stepExecutor = new StepExecutor(
                resolver,
                safetyValidator,
                new ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), resolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(resolver),
                new AdvancedElementDispatcher(resolver),
                new NetworkRouteStrategyHandler(safetyValidator),
                handler
        );

        TestStep grantStep = new TestStep("s-grant", "Grant Geolocation", ActionType.GRANT_PERMISSIONS, null, Map.of(
                "permissions", List.of("geolocation")
        ));
        StepExecutionResult grantRes = stepExecutor.executeStep(sessionContext, "proj1", grantStep, 1, 5000, null, null);
        assertThat(grantRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext).grantPermissions(List.of("geolocation"));

        TestStep clearStep = new TestStep("s-clear", "Clear All Permissions", ActionType.CLEAR_PERMISSIONS, null, Collections.emptyMap());
        StepExecutionResult clearRes = stepExecutor.executeStep(sessionContext, "proj1", clearStep, 2, 5000, null, null);
        assertThat(clearRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext).clearPermissions();
    }
}
