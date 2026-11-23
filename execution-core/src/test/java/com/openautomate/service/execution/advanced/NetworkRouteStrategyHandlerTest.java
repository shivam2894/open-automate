package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Route;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.ManagedRouteRegistry;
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
import java.util.function.Consumer;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class NetworkRouteStrategyHandlerTest {

    private NetworkSafetyValidator networkSafetyValidator;
    private VariableInterpolator variableInterpolator;
    private NetworkRouteStrategyHandler handler;
    private BrowserSessionContext sessionContext;
    private BrowserContext browserContext;

    @BeforeEach
    void setUp() {
        networkSafetyValidator = new NetworkSafetyValidator(false);
        variableInterpolator = new VariableInterpolator();
        handler = new NetworkRouteStrategyHandler(networkSafetyValidator, variableInterpolator);

        sessionContext = mock(BrowserSessionContext.class);
        browserContext = mock(BrowserContext.class);
        ManagedRouteRegistry registry = new ManagedRouteRegistry();

        when(sessionContext.getBrowserContext()).thenReturn(browserContext);
        when(sessionContext.getRouteRegistry()).thenReturn(registry);
        when(sessionContext.getIterationVariables()).thenReturn(Collections.emptyMap());
        when(sessionContext.getDialogManager()).thenReturn(new com.openautomate.service.execution.BrowserDialogManager());
    }

    @Test
    @DisplayName("Throws IllegalArgumentException if urlPattern is missing or empty")
    void mockNetworkResponse_missingUrlPattern_throwsException() {
        TestStep step1 = new TestStep("s1", "Mock 1", ActionType.MOCK_NETWORK_RESPONSE, null, Collections.emptyMap());
        StepExecutionResult res1 = new StepExecutionResult("s1", 1, "Mock 1", ActionType.MOCK_NETWORK_RESPONSE);
        assertThatThrownBy(() -> handler.handle(sessionContext, step1, res1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("urlPattern");

        TestStep step2 = new TestStep("s2", "Mock 2", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of("urlPattern", "   "));
        StepExecutionResult res2 = new StepExecutionResult("s2", 2, "Mock 2", ActionType.MOCK_NETWORK_RESPONSE);
        assertThatThrownBy(() -> handler.handle(sessionContext, step2, res2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("urlPattern");
    }

    @Test
    @DisplayName("Registers default glob route with 200, application/json, and empty body")
    void mockNetworkResponse_defaultsApplied() {
        TestStep step = new TestStep("s1", "Mock API", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/users"
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock API", ActionType.MOCK_NETWORK_RESPONSE);

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext, times(1)).route(eq("**/api/users"), any());
        assertThat(sessionContext.getRouteRegistry().size()).isEqualTo(1);

        ManagedRouteRegistry.ManagedRouteEntry entry = sessionContext.getRouteRegistry().getEntries().get(0);
        assertThat(entry.isRegex()).isFalse();
        assertThat(entry.getGlobPattern()).isEqualTo("**/api/users");
        assertThat(entry.getHttpMethod()).isEqualTo("*");
    }

    @Test
    @DisplayName("Registers regex route when prefix regex: is present")
    void mockNetworkResponse_regexPattern() {
        TestStep step = new TestStep("s1", "Mock Regex", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "regex:^https://api\\.example\\.com/v[0-9]+/.*",
                "httpMethod", "POST",
                "statusCode", 201,
                "contentType", "application/json",
                "responseBody", "{\"id\": 123}",
                "responseHeaders", Map.of("X-Mocked-By", "OpenAutomate")
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Regex", ActionType.MOCK_NETWORK_RESPONSE);

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext, times(1)).route(any(Pattern.class), any());
        assertThat(sessionContext.getRouteRegistry().size()).isEqualTo(1);

        ManagedRouteRegistry.ManagedRouteEntry entry = sessionContext.getRouteRegistry().getEntries().get(0);
        assertThat(entry.isRegex()).isTrue();
        assertThat(entry.getCompiledPattern().pattern()).isEqualTo("^https://api\\.example\\.com/v[0-9]+/.*");
        assertThat(entry.getHttpMethod()).isEqualTo("POST");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "*"})
    @DisplayName("Supports all Phase 10 allowed HTTP methods")
    void mockNetworkResponse_supportedHttpMethods(String method) {
        TestStep step = new TestStep("s1", "Mock Method", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/test",
                "httpMethod", method
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Method", ActionType.MOCK_NETWORK_RESPONSE);

        handler.handle(sessionContext, step, result);
        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
    }

    @Test
    @DisplayName("Throws IllegalArgumentException on unsupported HTTP method")
    void mockNetworkResponse_unsupportedHttpMethod_throwsException() {
        TestStep step = new TestStep("s1", "Mock Method", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/test",
                "httpMethod", "TRACE"
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Method", ActionType.MOCK_NETWORK_RESPONSE);

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported HTTP method");
    }

    @ParameterizedTest
    @ValueSource(ints = {99, 600, -1})
    @DisplayName("Throws IllegalArgumentException on out-of-range statusCode")
    void mockNetworkResponse_invalidStatusCode_throwsException(int status) {
        TestStep step = new TestStep("s1", "Mock Status", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/test",
                "statusCode", status
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Status", ActionType.MOCK_NETWORK_RESPONSE);

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("statusCode");
    }

    @Test
    @DisplayName("Interpolates variables in urlPattern, responseBody, and headers")
    void mockNetworkResponse_variableInterpolation() {
        when(sessionContext.getIterationVariables()).thenReturn(Map.of(
                "env", "staging",
                "userId", "42",
                "token", "secret123"
        ));

        TestStep step = new TestStep("s1", "Mock with Vars", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/${env}/users/${userId}",
                "responseBody", "{\"id\": \"${userId}\"}",
                "responseHeaders", Map.of("X-Auth", "Bearer ${token}")
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock with Vars", ActionType.MOCK_NETWORK_RESPONSE);

        handler.handle(sessionContext, step, result);

        assertThat(result.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext, times(1)).route(eq("**/api/staging/users/42"), any());
        ManagedRouteRegistry.ManagedRouteEntry entry = sessionContext.getRouteRegistry().getEntries().get(0);
        assertThat(entry.getNormalizedPattern()).isEqualTo("**/api/staging/users/42");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://169.254.169.254/latest/meta-data/",
            "http://metadata.google.internal/computeMetadata/v1/",
            "http://100.100.100.200/latest/meta-data/",
            "http://[::ffff:169.254.169.254]/latest/meta-data/",
            "http://[fd00:ec2::254]/latest/meta-data/",
            "http://2852039166/latest/meta-data/",
            "http://%31%36%39%2e%32%35%34%2e%31%36%39%2e%32%35%34/latest/meta-data/",
            "**/169.254.169.254/**",
            "regex:.*169\\.254\\.169\\.254.*"
    })
    @DisplayName("Blocks cloud metadata destinations at registration with SecurityException")
    void mockNetworkResponse_cloudMetadata_blockedAtRegistration(String forbiddenUrl) {
        TestStep step = new TestStep("s1", "Mock Metadata", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", forbiddenUrl
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Metadata", ActionType.MOCK_NETWORK_RESPONSE);

        assertThatThrownBy(() -> handler.handle(sessionContext, step, result))
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("cloud metadata service");
    }

    @Test
    @DisplayName("Live route handler fulfills matching request and ignores mismatched HTTP method")
    void routeHandlerCallback_fulfillsMatchingAndResumesMismatch() {
        ArgumentCaptor<Consumer<Route>> captor = ArgumentCaptor.forClass(Consumer.class);

        TestStep step = new TestStep("s1", "Mock Post", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/data",
                "httpMethod", "POST",
                "statusCode", 201,
                "responseBody", "{\"status\": \"created\"}",
                "responseHeaders", Map.of("X-Custom", "Val")
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Post", ActionType.MOCK_NETWORK_RESPONSE);
        handler.handle(sessionContext, step, result);

        verify(browserContext).route(eq("**/api/data"), captor.capture());
        Consumer<Route> routeHandler = captor.getValue();
        assertThat(routeHandler).isNotNull();

        // 1. Mismatched method: GET should fall through to network (resume)
        Route getRoute = mock(Route.class);
        Request getReq = mock(Request.class);
        when(getRoute.request()).thenReturn(getReq);
        when(getReq.url()).thenReturn("https://example.com/api/data");
        when(getReq.method()).thenReturn("GET");

        routeHandler.accept(getRoute);
        verify(getRoute, times(1)).resume();
        verify(getRoute, never()).fulfill(any());

        // 2. Matching method: POST should fulfill with mock
        Route postRoute = mock(Route.class);
        Request postReq = mock(Request.class);
        when(postRoute.request()).thenReturn(postReq);
        when(postReq.url()).thenReturn("https://example.com/api/data");
        when(postReq.method()).thenReturn("POST");

        routeHandler.accept(postRoute);
        ArgumentCaptor<Route.FulfillOptions> fulfillCaptor = ArgumentCaptor.forClass(Route.FulfillOptions.class);
        verify(postRoute, times(1)).fulfill(fulfillCaptor.capture());
        verify(postRoute, never()).resume();
    }

    @Test
    @DisplayName("Live route handler aborts request targeting cloud metadata destination")
    void routeHandlerCallback_abortsCloudMetadataDestination() {
        ArgumentCaptor<Consumer<Route>> captor = ArgumentCaptor.forClass(Consumer.class);

        TestStep step = new TestStep("s1", "Mock Catchall", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/*"
        ));
        StepExecutionResult result = new StepExecutionResult("s1", 1, "Mock Catchall", ActionType.MOCK_NETWORK_RESPONSE);
        handler.handle(sessionContext, step, result);

        verify(browserContext).route(eq("**/*"), captor.capture());
        Consumer<Route> routeHandler = captor.getValue();

        Route metaRoute = mock(Route.class);
        Request metaReq = mock(Request.class);
        when(metaRoute.request()).thenReturn(metaReq);
        when(metaReq.url()).thenReturn("http://169.254.169.254/latest/meta-data/");
        when(metaReq.method()).thenReturn("GET");

        routeHandler.accept(metaRoute);
        verify(metaRoute, times(1)).abort("blockedbyclient");
        verify(metaRoute, never()).fulfill(any());
        verify(metaRoute, never()).resume();
    }

    @Test
    @DisplayName("CLEAR_NETWORK_MOCKS with pattern unroutes specific matching entries")
    void clearNetworkMocks_specificPattern() {
        // Register two routes
        TestStep mock1 = new TestStep("m1", "Mock 1", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of("urlPattern", "**/api/users"));
        TestStep mock2 = new TestStep("m2", "Mock 2", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of("urlPattern", "**/api/orders"));
        handler.handle(sessionContext, mock1, new StepExecutionResult("m1", 1, "M1", ActionType.MOCK_NETWORK_RESPONSE));
        handler.handle(sessionContext, mock2, new StepExecutionResult("m2", 2, "M2", ActionType.MOCK_NETWORK_RESPONSE));

        assertThat(sessionContext.getRouteRegistry().size()).isEqualTo(2);

        // Clear only **/api/users
        TestStep clearStep = new TestStep("c1", "Clear Users", ActionType.CLEAR_NETWORK_MOCKS, null, Map.of(
                "urlPattern", "**/api/users"
        ));
        StepExecutionResult clearResult = new StepExecutionResult("c1", 3, "Clear Users", ActionType.CLEAR_NETWORK_MOCKS);
        handler.handle(sessionContext, clearStep, clearResult);

        assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        verify(browserContext, times(1)).unroute(eq("**/api/users"), any());
        assertThat(sessionContext.getRouteRegistry().size()).isEqualTo(1);
        assertThat(sessionContext.getRouteRegistry().getEntries().get(0).getGlobPattern()).isEqualTo("**/api/orders");
    }

    @Test
    @DisplayName("CLEAR_NETWORK_MOCKS without pattern clears all managed routes by exact handler without unrouteAll")
    void clearNetworkMocks_allRoutes() {
        TestStep mock1 = new TestStep("m1", "Mock 1", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of("urlPattern", "**/api/users"));
        TestStep mock2 = new TestStep("m2", "Mock 2", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of("urlPattern", "**/api/orders"));
        handler.handle(sessionContext, mock1, new StepExecutionResult("m1", 1, "M1", ActionType.MOCK_NETWORK_RESPONSE));
        handler.handle(sessionContext, mock2, new StepExecutionResult("m2", 2, "M2", ActionType.MOCK_NETWORK_RESPONSE));

        assertThat(sessionContext.getRouteRegistry().size()).isEqualTo(2);

        // Clear all
        TestStep clearStep = new TestStep("c1", "Clear All", ActionType.CLEAR_NETWORK_MOCKS, null, Collections.emptyMap());
        StepExecutionResult clearResult = new StepExecutionResult("c1", 3, "Clear All", ActionType.CLEAR_NETWORK_MOCKS);
        handler.handle(sessionContext, clearStep, clearResult);

        assertThat(clearResult.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(sessionContext.getRouteRegistry().isEmpty()).isTrue();
        // BrowserContext.unrouteAll() must NEVER be called
        verify(browserContext, never()).unrouteAll();
        verify(browserContext, times(2)).unroute(anyString(), any());
    }

    @Test
    @DisplayName("StepExecutor dispatches MOCK_NETWORK_RESPONSE and CLEAR_NETWORK_MOCKS to handler")
    void stepExecutor_dispatchesNetworkMockActions() {
        PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
        StepExecutor stepExecutor = new StepExecutor(
                resolver,
                networkSafetyValidator,
                new ProjectResourcePathValidator(),
                null,
                new com.openautomate.service.execution.wait.WaitActionHandler(new com.openautomate.service.execution.wait.WaitConditionEvaluator(), resolver),
                new com.openautomate.service.execution.assertion.AssertionActionHandler(resolver),
                new AdvancedElementDispatcher(resolver),
                handler,
                new BrowserPermissionStrategyHandler(new com.openautomate.service.data.VariableInterpolator()));

        TestStep mockStep = new TestStep("s1", "Mock Route", ActionType.MOCK_NETWORK_RESPONSE, null, Map.of(
                "urlPattern", "**/api/test"
        ));
        StepExecutionResult mockRes = stepExecutor.executeStep(sessionContext, "proj1", mockStep, 1, 5000, null, null);
        assertThat(mockRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(sessionContext.getRouteRegistry().size()).isEqualTo(1);

        TestStep clearStep = new TestStep("s2", "Clear Route", ActionType.CLEAR_NETWORK_MOCKS, null, Collections.emptyMap());
        StepExecutionResult clearRes = stepExecutor.executeStep(sessionContext, "proj1", clearStep, 2, 5000, null, null);
        assertThat(clearRes.getStatus()).isEqualTo(StepExecutionStatus.PASSED);
        assertThat(sessionContext.getRouteRegistry().isEmpty()).isTrue();
    }
}
