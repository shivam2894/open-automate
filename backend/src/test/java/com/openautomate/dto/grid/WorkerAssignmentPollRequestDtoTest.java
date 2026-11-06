package com.openautomate.dto.grid;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerAssignmentPollRequestDtoTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("Deserializes worker poll request when labels is a JSON array")
    void deserializesWithArrayLabels() throws Exception {
        String json = """
            {
                "workerId": "worker-docker-chromium-01",
                "workerIncarnationId": "df24ab9d-216d-4d7c-8ecd-24d1c4d19be1",
                "availableCapacity": 2,
                "supportedBrowsers": ["CHROMIUM"],
                "supportedChannels": [],
                "labels": ["chromium", "linux", "docker", "almalinux10"]
            }
            """;

        WorkerAssignmentPollRequestDto dto = objectMapper.readValue(json, WorkerAssignmentPollRequestDto.class);

        assertThat(dto.getWorkerId()).isEqualTo("worker-docker-chromium-01");
        assertThat(dto.getWorkerIncarnationId()).isEqualTo("df24ab9d-216d-4d7c-8ecd-24d1c4d19be1");
        assertThat(dto.getAvailableCapacity()).isEqualTo(2);
        assertThat(dto.getSupportedEngines()).containsExactly("CHROMIUM");
        assertThat(dto.getLabels()).containsExactly("chromium", "linux", "docker", "almalinux10");
    }

    @Test
    @DisplayName("Deserializes worker poll request when labels is a JSON object")
    void deserializesWithObjectLabels() throws Exception {
        String json = """
            {
                "workerId": "worker-docker-02",
                "workerIncarnationId": "inc-2",
                "availableCapacity": 1,
                "supportedEngines": ["FIREFOX", "WEBKIT"],
                "labels": {"arch": "amd64", "zone": "us-east"}
            }
            """;

        WorkerAssignmentPollRequestDto dto = objectMapper.readValue(json, WorkerAssignmentPollRequestDto.class);

        assertThat(dto.getSupportedEngines()).containsExactly("FIREFOX", "WEBKIT");
        assertThat(dto.getLabels()).containsExactly("arch=amd64", "zone=us-east");
    }

    @Test
    @DisplayName("Deserializes worker poll request when labels is null or omitted")
    void deserializesWithNullLabels() throws Exception {
        String json = """
            {
                "workerId": "worker-docker-03",
                "workerIncarnationId": "inc-3"
            }
            """;

        WorkerAssignmentPollRequestDto dto = objectMapper.readValue(json, WorkerAssignmentPollRequestDto.class);

        assertThat(dto.getLabels()).isEmpty();
        assertThat(dto.getSupportedEngines()).isEmpty();
    }
}

