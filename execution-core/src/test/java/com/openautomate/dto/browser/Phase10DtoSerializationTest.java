package com.openautomate.dto.browser;

import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.model.ActionType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class Phase10DtoSerializationTest {

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
    }

    @Test
    @DisplayName("MockNetworkResponseParamsDto defaults and round-trip serialization")
    void testMockNetworkResponseParamsDtoRoundTrip() throws Exception {
        MockNetworkResponseParamsDto dto = new MockNetworkResponseParamsDto();
        dto.setUrlPattern("**/api/v1/users/**");
        dto.setHttpMethod("get");
        dto.setStatusCode(200);
        dto.setContentType("application/json");
        dto.setResponseBody("{\"success\":true}");
        dto.setResponseHeaders(Map.of("X-Mocked-By", "OpenAutomate", "Cache-Control", "no-store"));

        assertThat(dto.getHttpMethod()).isEqualTo("GET");

        String json = objectMapper.writeValueAsString(dto);
        assertThat(json).contains("**/api/v1/users/**");
        assertThat(json).contains("\"httpMethod\":\"GET\"");
        assertThat(json).contains("\"statusCode\":200");
        assertThat(json).contains("\"contentType\":\"application/json\"");
        assertThat(json).contains("\"responseBody\":\"{\\\"success\\\":true}\"");
        assertThat(json).contains("X-Mocked-By");

        MockNetworkResponseParamsDto deserialized = objectMapper.readValue(json, MockNetworkResponseParamsDto.class);
        assertThat(deserialized.getUrlPattern()).isEqualTo("**/api/v1/users/**");
        assertThat(deserialized.getHttpMethod()).isEqualTo("GET");
        assertThat(deserialized.getStatusCode()).isEqualTo(200);
        assertThat(deserialized.getContentType()).isEqualTo("application/json");
        assertThat(deserialized.getResponseBody()).isEqualTo("{\"success\":true}");
        assertThat(deserialized.getResponseHeaders()).containsEntry("X-Mocked-By", "OpenAutomate");
        assertThat(deserialized.getResponseHeaders()).containsEntry("Cache-Control", "no-store");
    }

    @Test
    @DisplayName("MockNetworkResponseParamsDto defaults verification")
    void testMockNetworkResponseParamsDtoDefaults() {
        MockNetworkResponseParamsDto dto = new MockNetworkResponseParamsDto();
        assertThat(dto.getHttpMethod()).isEqualTo("*");
        assertThat(dto.getStatusCode()).isEqualTo(200);
        assertThat(dto.getContentType()).isEqualTo("application/json");
        assertThat(dto.getResponseBody()).isEqualTo("");
        assertThat(dto.getResponseHeaders()).isEmpty();
    }

    @Test
    @DisplayName("GrantPermissionsParamsDto round-trip serialization with and without origin")
    void testGrantPermissionsParamsDtoRoundTrip() throws Exception {
        GrantPermissionsParamsDto dto = new GrantPermissionsParamsDto(
                List.of("geolocation", "notifications"),
                "https://example.com"
        );

        String json = objectMapper.writeValueAsString(dto);
        assertThat(json).contains("\"permissions\":[\"geolocation\",\"notifications\"]");
        assertThat(json).contains("\"origin\":\"https://example.com\"");

        GrantPermissionsParamsDto deserialized = objectMapper.readValue(json, GrantPermissionsParamsDto.class);
        assertThat(deserialized.getPermissions()).containsExactly("geolocation", "notifications");
        assertThat(deserialized.getOrigin()).isEqualTo("https://example.com");

        // Context-wide grant (origin = null)
        GrantPermissionsParamsDto contextWideDto = new GrantPermissionsParamsDto(List.of("camera"), null);
        String contextWideJson = objectMapper.writeValueAsString(contextWideDto);
        assertThat(contextWideJson).doesNotContain("\"origin\"");

        GrantPermissionsParamsDto deserializedContextWide = objectMapper.readValue(contextWideJson, GrantPermissionsParamsDto.class);
        assertThat(deserializedContextWide.getPermissions()).containsExactly("camera");
        assertThat(deserializedContextWide.getOrigin()).isNull();
    }

    @Test
    @DisplayName("ConsoleMessageDto round-trip serialization and null stepIndex support")
    void testConsoleMessageDtoRoundTrip() throws Exception {
        Instant now = Instant.parse("2026-11-22T01:30:00.123Z");
        ConsoleMessageDto stepMessage = new ConsoleMessageDto(
                now,
                "ERROR",
                "Uncaught TypeError: Cannot read properties of undefined",
                "https://example.com/app.js:42:15",
                3
        );

        String json = objectMapper.writeValueAsString(stepMessage);
        assertThat(json).contains("\"level\":\"ERROR\"");
        assertThat(json).contains("\"stepIndex\":3");

        ConsoleMessageDto deserialized = objectMapper.readValue(json, ConsoleMessageDto.class);
        assertThat(deserialized.getTimestamp()).isEqualTo(now);
        assertThat(deserialized.getLevel()).isEqualTo("ERROR");
        assertThat(deserialized.getText()).isEqualTo("Uncaught TypeError: Cannot read properties of undefined");
        assertThat(deserialized.getLocation()).isEqualTo("https://example.com/app.js:42:15");
        assertThat(deserialized.getStepIndex()).isEqualTo(3);

        // Out-of-step event (stepIndex = null)
        ConsoleMessageDto outOfStepMessage = new ConsoleMessageDto(
                now,
                "INFO",
                "App initialized",
                null,
                null
        );
        String outOfStepJson = objectMapper.writeValueAsString(outOfStepMessage);
        assertThat(outOfStepJson).doesNotContain("\"stepIndex\"");

        ConsoleMessageDto deserializedOutOfStep = objectMapper.readValue(outOfStepJson, ConsoleMessageDto.class);
        assertThat(deserializedOutOfStep.getStepIndex()).isNull();
        assertThat(deserializedOutOfStep.getLocation()).isNull();
    }

    @Test
    @DisplayName("ActionType Phase 10 enum values, requiresObject, and isAdvancedBrowserCapability")
    void testPhase10ActionTypeSemantics() {
        ActionType[] phase10Actions = new ActionType[]{
                ActionType.MOCK_NETWORK_RESPONSE,
                ActionType.CLEAR_NETWORK_MOCKS,
                ActionType.GRANT_PERMISSIONS,
                ActionType.CLEAR_PERMISSIONS
        };

        for (ActionType action : phase10Actions) {
            assertThat(action.requiresObject())
                    .as("Action %s must NOT require an object repository target", action)
                    .isFalse();
            assertThat(action.isAdvancedBrowserCapability())
                    .as("Action %s must be recognized as an advanced browser capability", action)
                    .isTrue();
            assertThat(action.isAssertion())
                    .as("Action %s must NOT be an assertion", action)
                    .isFalse();
            assertThat(action.isAdvancedElement())
                    .as("Action %s must NOT be an advanced element interaction", action)
                    .isFalse();
        }

        // Verify non-Phase 10 actions return false for isAdvancedBrowserCapability
        assertThat(ActionType.CLICK.isAdvancedBrowserCapability()).isFalse();
        assertThat(ActionType.OPEN_URL.isAdvancedBrowserCapability()).isFalse();
        assertThat(ActionType.SET_TEXT.isAdvancedBrowserCapability()).isFalse();
        assertThat(ActionType.SCROLL_TO_VIRTUAL_ITEM.isAdvancedBrowserCapability()).isFalse();
        assertThat(ActionType.VERIFY_TEXT.isAdvancedBrowserCapability()).isFalse();
    }

    @Test
    @DisplayName("ExecutionConfigurationDto video and console telemetry configuration flags")
    void testExecutionConfigurationDtoTelemetryFlags() throws Exception {
        ExecutionAssignmentPackage.ExecutionConfigurationDto config =
                new ExecutionAssignmentPackage.ExecutionConfigurationDto();

        assertThat(config.isRecordVideo()).isFalse();
        assertThat(config.isCaptureConsoleLogs()).isFalse();

        config.setRecordVideo(true);
        config.setCaptureConsoleLogs(true);

        assertThat(config.isRecordVideo()).isTrue();
        assertThat(config.isCaptureConsoleLogs()).isTrue();

        String json = objectMapper.writeValueAsString(config);
        assertThat(json).contains("\"recordVideo\":true");
        assertThat(json).contains("\"captureConsoleLogs\":true");

        ExecutionAssignmentPackage.ExecutionConfigurationDto deserialized =
                objectMapper.readValue(json, ExecutionAssignmentPackage.ExecutionConfigurationDto.class);
        assertThat(deserialized.isRecordVideo()).isTrue();
        assertThat(deserialized.isCaptureConsoleLogs()).isTrue();
    }
}
