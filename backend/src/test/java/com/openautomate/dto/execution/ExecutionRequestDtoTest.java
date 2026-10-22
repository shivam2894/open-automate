package com.openautomate.dto.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.model.execution.TraceRecordingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionRequestDtoTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("ExecutionRequest provides default screenshot and trace settings")
    void testExecutionRequestDefaults() {
        ExecutionRequest request = new ExecutionRequest();
        assertThat(request.getScreenshotOnFailure()).isTrue();
        assertThat(request.getScreenshotBeforeStep()).isFalse();
        assertThat(request.getScreenshotAfterStep()).isFalse();
        assertThat(request.getFullPageScreenshot()).isFalse();
        assertThat(request.getTraceMode()).isEqualTo(TraceRecordingMode.ON_FAILURE);

        // Aliases match
        assertThat(request.getCaptureScreenshotsOnFailure()).isTrue();
        assertThat(request.getCaptureScreenshotsBeforeStep()).isFalse();
        assertThat(request.getCaptureScreenshotsAfterStep()).isFalse();
        assertThat(request.getCaptureFullPageScreenshots()).isFalse();
        assertThat(request.getTraceRecordingMode()).isEqualTo(TraceRecordingMode.ON_FAILURE);
    }

    @Test
    @DisplayName("ExecutionRequest deserializes from captureScreenshots* JSON aliases")
    void testExecutionRequestJsonAliases() throws Exception {
        String json = """
                {
                    "headless": true,
                    "captureScreenshotsOnFailure": false,
                    "captureScreenshotsBeforeStep": true,
                    "captureScreenshotsAfterStep": true,
                    "captureFullPageScreenshots": true,
                    "traceRecordingMode": "ALL"
                }
                """;

        ExecutionRequest request = mapper.readValue(json, ExecutionRequest.class);
        assertThat(request.getScreenshotOnFailure()).isFalse();
        assertThat(request.getScreenshotBeforeStep()).isTrue();
        assertThat(request.getScreenshotAfterStep()).isTrue();
        assertThat(request.getFullPageScreenshot()).isTrue();
        assertThat(request.getTraceMode()).isEqualTo(TraceRecordingMode.ALL);
    }

    @Test
    @DisplayName("StartSuiteExecutionRequest provides defaults and deserializes aliases")
    void testStartSuiteExecutionRequest() throws Exception {
        StartSuiteExecutionRequest defaultReq = new StartSuiteExecutionRequest();
        assertThat(defaultReq.getScreenshotOnFailure()).isTrue();
        assertThat(defaultReq.getScreenshotBeforeStep()).isFalse();
        assertThat(defaultReq.getScreenshotAfterStep()).isFalse();
        assertThat(defaultReq.getFullPageScreenshot()).isFalse();
        assertThat(defaultReq.getTraceMode()).isEqualTo(TraceRecordingMode.ON_FAILURE);

        String json = """
                {
                    "headless": false,
                    "captureScreenshotsOnFailure": true,
                    "captureScreenshotsBeforeStep": false,
                    "captureScreenshotsAfterStep": false,
                    "captureFullPageScreenshots": false,
                    "traceRecordingMode": "OFF"
                }
                """;

        StartSuiteExecutionRequest request = mapper.readValue(json, StartSuiteExecutionRequest.class);
        assertThat(request.getScreenshotOnFailure()).isTrue();
        assertThat(request.getTraceMode()).isEqualTo(TraceRecordingMode.OFF);
    }
}
