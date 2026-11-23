package com.openautomate.dto.execution;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionRequestPhase10Test {

    @Test
    @DisplayName("ExecutionRequest recordVideo and captureConsoleLogs flags defaults and getters/setters")
    void testExecutionRequestPhase10Flags() {
        ExecutionRequest request = new ExecutionRequest();
        assertThat(request.getRecordVideo()).isFalse();
        assertThat(request.getCaptureConsoleLogs()).isFalse();

        request.setRecordVideo(true);
        request.setCaptureConsoleLogs(true);

        assertThat(request.getRecordVideo()).isTrue();
        assertThat(request.getCaptureConsoleLogs()).isTrue();

        request.setRecordVideo(null);
        request.setCaptureConsoleLogs(null);

        assertThat(request.getRecordVideo()).isFalse();
        assertThat(request.getCaptureConsoleLogs()).isFalse();
    }
}
