package com.openautomate.service.admin;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.lang.reflect.Field;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class RabbitMqQueueTelemetryServiceTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("F-08-07: Telemetry service correctly parses RabbitMQ Management API queue payload")
    void testLiveStatsParsing() throws Exception {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:15672/api/queues");
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        RabbitMqQueueTelemetryService service = new RabbitMqQueueTelemetryService(
                "http://localhost:15672/api/queues",
                "guest",
                "guest",
                true,
                objectMapper
        );

        // Inject our mock-bound RestClient via reflection
        Field restClientField = RabbitMqQueueTelemetryService.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(service, restClient);

        String mockResponseBody = """
                [
                  {
                    "name": "openautomate.execution.worker.pool",
                    "messages_ready": 42,
                    "messages_unacknowledged": 5,
                    "messages": 47,
                    "consumers": 3,
                    "message_stats": {
                      "publish_details": { "rate": 12.5 },
                      "deliver_get_details": { "rate": 11.8 }
                    }
                  },
                  {
                    "name": "queue.platform.dead-letter",
                    "messages_ready": 2,
                    "messages_unacknowledged": 0,
                    "messages": 2,
                    "consumers": 1
                  }
                ]
                """;

        mockServer.expect(method(HttpMethod.GET))
                .andRespond(withSuccess(mockResponseBody, MediaType.APPLICATION_JSON));

        Map<String, RabbitMqQueueTelemetryService.QueueLiveStats> stats = service.getLiveStats();

        mockServer.verify();
        assertThat(stats).hasSize(2);

        var workerStats = stats.get("openautomate.execution.worker.pool");
        assertThat(workerStats).isNotNull();
        assertThat(workerStats.messagesReady()).isEqualTo(42);
        assertThat(workerStats.messagesUnacknowledged()).isEqualTo(5);
        assertThat(workerStats.totalMessages()).isEqualTo(47);
        assertThat(workerStats.consumers()).isEqualTo(3);
        assertThat(workerStats.publishRate()).isEqualTo(12.5);
        assertThat(workerStats.deliverRate()).isEqualTo(11.8);
        assertThat(workerStats.liveData()).isTrue();

        var dlqStats = stats.get("queue.platform.dead-letter");
        assertThat(dlqStats).isNotNull();
        assertThat(dlqStats.messagesReady()).isEqualTo(2);
        assertThat(dlqStats.publishRate()).isEqualTo(0.0);
        assertThat(dlqStats.liveData()).isTrue();
    }

    @Test
    @DisplayName("F-08-07: Graceful fallback when RabbitMQ Management API returns 500 error")
    void testGracefulFallbackOnError() throws Exception {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:15672/api/queues");
        MockRestServiceServer mockServer = MockRestServiceServer.bindTo(builder).build();
        RestClient restClient = builder.build();

        RabbitMqQueueTelemetryService service = new RabbitMqQueueTelemetryService(
                "http://localhost:15672/api/queues",
                "guest",
                "guest",
                true,
                objectMapper
        );

        Field restClientField = RabbitMqQueueTelemetryService.class.getDeclaredField("restClient");
        restClientField.setAccessible(true);
        restClientField.set(service, restClient);

        mockServer.expect(method(HttpMethod.GET))
                .andRespond(withServerError());

        var queueStats = service.getStatsForQueue("nonexistent.queue");
        assertThat(queueStats.liveData()).isFalse();
        assertThat(queueStats.totalMessages()).isEqualTo(0);
    }

    @Test
    @DisplayName("F-08-07: Disabled telemetry returns empty stats without network call")
    void testDisabledTelemetry() {
        RabbitMqQueueTelemetryService disabledService = new RabbitMqQueueTelemetryService(
                "http://localhost:15672/api/queues",
                "guest",
                "guest",
                false,
                objectMapper
        );

        assertThat(disabledService.getLiveStats()).isEmpty();
        var stats = disabledService.getStatsForQueue("openautomate.execution.worker.pool");
        assertThat(stats.liveData()).isFalse();
    }
}

