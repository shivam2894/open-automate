package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Route;
import com.openautomate.dto.browser.MockNetworkResponseParamsDto;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.ManagedRouteRegistry;
import com.openautomate.service.execution.NetworkSafetyValidator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * Strategy handler executing declarative Phase 10 network mocking actions:
 * MOCK_NETWORK_RESPONSE and CLEAR_NETWORK_MOCKS.
 *
 * Enforces Playwright BrowserContext-level route interception, exact-handler managed unrouting,
 * variable interpolation (${var}), HTTP method filtering, and Layer-2/3 network safety controls.
 */
@Component
public class NetworkRouteStrategyHandler {

    private static final Logger log = LoggerFactory.getLogger(NetworkRouteStrategyHandler.class);

    private static final Set<String> PHASE10_ALLOWED_HTTP_METHODS = Set.of(
            "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS", "*"
    );

    private final NetworkSafetyValidator networkSafetyValidator;
    private final VariableInterpolator variableInterpolator;

    public NetworkRouteStrategyHandler() {
        this(new NetworkSafetyValidator(false), new VariableInterpolator());
    }

    public NetworkRouteStrategyHandler(NetworkSafetyValidator networkSafetyValidator) {
        this(networkSafetyValidator, new VariableInterpolator());
    }

    @Autowired
    public NetworkRouteStrategyHandler(
            @Autowired(required = false) NetworkSafetyValidator networkSafetyValidator,
            @Autowired(required = false) VariableInterpolator variableInterpolator) {
        this.networkSafetyValidator = networkSafetyValidator != null
                ? networkSafetyValidator
                : new NetworkSafetyValidator(false);
        this.variableInterpolator = variableInterpolator != null
                ? variableInterpolator
                : new VariableInterpolator();
    }

    /**
     * Dispatches and handles a Phase 10 network mock action.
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

        switch (action) {
            case MOCK_NETWORK_RESPONSE:
                executeMockNetworkResponse(sessionContext, step, result);
                break;
            case CLEAR_NETWORK_MOCKS:
                executeClearNetworkMocks(sessionContext, step, result);
                break;
            default:
                throw new UnsupportedOperationException(
                        "Action '" + action + "' is not supported by NetworkRouteStrategyHandler.");
        }
    }

    private void executeMockNetworkResponse(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result) {
        BrowserContext browserContext = sessionContext.getBrowserContext();
        if (browserContext == null) {
            throw new IllegalStateException("BrowserContext is not available in the active session context.");
        }

        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();

        // 1. Validate required urlPattern
        Object urlPatternObj = params.get("urlPattern");
        if (urlPatternObj == null || String.valueOf(urlPatternObj).isBlank()) {
            throw new IllegalArgumentException("Action MOCK_NETWORK_RESPONSE requires a non-empty 'urlPattern' parameter.");
        }
        String rawPattern = String.valueOf(urlPatternObj).trim();

        // 2. Variable interpolation for urlPattern
        Map<String, String> variables = sessionContext.getIterationVariables() != null
                ? sessionContext.getIterationVariables()
                : Collections.emptyMap();

        String interpolatedPattern = variableInterpolator.interpolate(rawPattern, variables, null);

        // 3. Mandatory Layer-2 Cloud Metadata Security Check
        if (isMetadataPattern(interpolatedPattern) || NetworkSafetyValidator.isCloudMetadataHost(extractHost(interpolatedPattern))) {
            throw new SecurityException("Targeting cloud metadata service ('" + interpolatedPattern + "') is strictly prohibited.");
        }

        // 4. HTTP Method extraction & normalization
        String rawHttpMethod = params.get("httpMethod") != null ? String.valueOf(params.get("httpMethod")).trim() : "*";
        String normalizedHttpMethod = rawHttpMethod.toUpperCase();
        if (!PHASE10_ALLOWED_HTTP_METHODS.contains(normalizedHttpMethod)) {
            throw new IllegalArgumentException("Unsupported HTTP method: '" + rawHttpMethod + "'. Allowed methods: " + PHASE10_ALLOWED_HTTP_METHODS);
        }

        // 5. Status code extraction
        int statusCode = 200;
        if (params.get("statusCode") != null) {
            try {
                statusCode = Integer.parseInt(String.valueOf(params.get("statusCode")).trim());
                if (statusCode < 100 || statusCode > 599) {
                    throw new IllegalArgumentException("Parameter 'statusCode' must be between 100 and 599; got: " + statusCode);
                }
            } catch (NumberFormatException nfe) {
                throw new IllegalArgumentException("Invalid statusCode format: " + params.get("statusCode"));
            }
        }

        // 6. Content type extraction & interpolation
        String rawContentType = params.get("contentType") != null ? String.valueOf(params.get("contentType")).trim() : "application/json";
        String contentType = variableInterpolator.interpolate(rawContentType, variables, null);

        // 7. Response body extraction & interpolation
        String rawResponseBody = params.get("responseBody") != null ? String.valueOf(params.get("responseBody")) : "";
        String responseBody = variableInterpolator.interpolate(rawResponseBody, variables, null);

        // 8. Response headers extraction & interpolation
        Map<String, String> responseHeaders = new LinkedHashMap<>();
        if (params.get("responseHeaders") instanceof Map<?, ?> rawHeaders) {
            for (Map.Entry<?, ?> entry : rawHeaders.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    String headerKey = String.valueOf(entry.getKey()).trim();
                    String headerVal = variableInterpolator.interpolate(String.valueOf(entry.getValue()), variables, null);
                    responseHeaders.put(headerKey, headerVal);
                }
            }
        }

        // 9. Pattern compilation: Glob vs Regex
        boolean isRegex = interpolatedPattern.startsWith("regex:");
        Pattern compiledPattern = null;
        String globPattern = null;

        if (isRegex) {
            String rawRegex = interpolatedPattern.substring(6).trim();
            compiledPattern = Pattern.compile(rawRegex);
        } else {
            globPattern = interpolatedPattern;
        }

        // 10. Construct Route Handler
        final int finalStatus = statusCode;
        final String finalContentType = contentType;
        final String finalBody = responseBody;
        final Map<String, String> finalHeaders = Collections.unmodifiableMap(responseHeaders);
        final String expectedMethod = normalizedHttpMethod;

        Consumer<Route> routeHandler = route -> {
            Request request = route.request();
            String reqUrl = request.url();
            String reqMethod = request.method().toUpperCase();

            // Layer-2 live runtime metadata block
            String reqHost = extractHost(reqUrl);
            if (NetworkSafetyValidator.isCloudMetadataHost(reqHost)) {
                log.warn("Blocked live request targeting cloud metadata destination: {}", reqUrl);
                route.abort("blockedbyclient");
                return;
            }

            // HTTP method matching
            if (!"*".equals(expectedMethod) && !reqMethod.equalsIgnoreCase(expectedMethod)) {
                log.debug("HTTP method mismatch for {} (expected {}, was {}); falling through to network",
                        reqUrl, expectedMethod, reqMethod);
                route.resume();
                return;
            }

            // Fulfill mock response
            try {
                Route.FulfillOptions fulfillOptions = new Route.FulfillOptions()
                        .setStatus(finalStatus)
                        .setContentType(finalContentType)
                        .setBody(finalBody);

                if (!finalHeaders.isEmpty()) {
                    fulfillOptions.setHeaders(finalHeaders);
                }

                route.fulfill(fulfillOptions);
                log.debug("Mocked network response fulfilled for {} [{}] -> status {}", reqUrl, reqMethod, finalStatus);
            } catch (Exception ex) {
                log.error("Failed to fulfill mocked response for {}: {}", reqUrl, ex.getMessage(), ex);
                route.abort("failed");
            }
        };

        // 11. Register in Managed Route Registry
        ManagedRouteRegistry.ManagedRouteEntry entry = new ManagedRouteRegistry.ManagedRouteEntry(
                interpolatedPattern, isRegex, compiledPattern, globPattern, expectedMethod, routeHandler
        );
        sessionContext.getRouteRegistry().register(browserContext, entry);
        result.setStatus(StepExecutionStatus.PASSED);
    }

    private void executeClearNetworkMocks(BrowserSessionContext sessionContext, TestStep step, StepExecutionResult result) {
        BrowserContext browserContext = sessionContext.getBrowserContext();
        Map<String, Object> params = step.getParameters() != null ? step.getParameters() : Collections.emptyMap();
        Object patternObj = params.get("urlPattern");

        if (patternObj != null && !String.valueOf(patternObj).isBlank()) {
            String pattern = String.valueOf(patternObj).trim();
            Map<String, String> variables = sessionContext.getIterationVariables() != null
                    ? sessionContext.getIterationVariables()
                    : Collections.emptyMap();
            pattern = variableInterpolator.interpolate(pattern, variables, null);

            int removed = sessionContext.getRouteRegistry().unroutePattern(browserContext, pattern);
            log.info("Cleared {} managed route(s) matching pattern '{}'", removed, pattern);
        } else {
            int removed = sessionContext.getRouteRegistry().clearAll(browserContext);
            log.info("Cleared all {} managed route(s)", removed);
        }
        result.setStatus(StepExecutionStatus.PASSED);
    }

    /**
     * Extracts hostname from a URL, glob, or regex pattern.
     */
    public static String extractHost(String urlOrPattern) {
        if (urlOrPattern == null || urlOrPattern.isBlank()) return null;
        String toParse = urlOrPattern.trim();
        if (toParse.startsWith("regex:")) {
            toParse = toParse.substring(6).trim();
        }
        if (toParse.startsWith("**/") || toParse.startsWith("*/")) {
            toParse = toParse.substring(toParse.indexOf('/') + 1);
        }
        try {
            URI uri = URI.create(toParse);
            if (uri.getHost() != null) {
                return uri.getHost();
            }
        } catch (Exception ignored) {
        }

        String lower = toParse.toLowerCase();
        int schemeIdx = lower.indexOf("://");
        if (schemeIdx != -1) {
            String rest = lower.substring(schemeIdx + 3);
            int nextSlash = rest.indexOf('/');
            int nextColon = rest.indexOf(':');
            int end = rest.length();
            if (nextSlash != -1) end = Math.min(end, nextSlash);
            if (nextColon != -1) end = Math.min(end, nextColon);
            return rest.substring(0, end);
        }
        return null;
    }

    /**
     * Checks if a pattern contains prohibited cloud metadata destinations.
     */
    public static boolean isMetadataPattern(String pattern) {
        if (pattern == null || pattern.isBlank()) return false;
        String lower = pattern.toLowerCase();
        String normalized = lower.replace("\\.", ".").replace("[.]", ".");
        if (normalized.contains("169.254.169.254")
                || normalized.contains("metadata.google.internal")
                || normalized.contains("100.100.100.200")
                || normalized.contains("169.254.")
                || normalized.contains("::ffff:169.254")
                || normalized.contains("fd00:ec2::254")
                || normalized.contains("2852039166")
                || normalized.contains("0xa9fea9fe")
                || normalized.contains("0xa9.0xfe.")
                || normalized.contains("0251.0372.")) {
            return true;
        }
        try {
            String decoded = java.net.URLDecoder.decode(pattern, java.nio.charset.StandardCharsets.UTF_8);
            if (!decoded.equals(pattern)) {
                String decodedLower = decoded.toLowerCase();
                String decodedNorm = decodedLower.replace("\\.", ".").replace("[.]", ".");
                return decodedNorm.contains("169.254.169.254")
                        || decodedNorm.contains("metadata.google.internal")
                        || decodedNorm.contains("100.100.100.200")
                        || decodedNorm.contains("169.254.")
                        || decodedNorm.contains("::ffff:169.254")
                        || decodedNorm.contains("fd00:ec2::254")
                        || decodedNorm.contains("2852039166")
                        || decodedNorm.contains("0xa9fea9fe")
                        || decodedNorm.contains("0xa9.0xfe.")
                        || decodedNorm.contains("0251.0372.");
            }
        } catch (Exception ignored) {
        }
        return false;
    }
}
