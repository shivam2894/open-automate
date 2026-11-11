package com.openautomate.controller;

import com.openautomate.service.admin.RabbitMqQueueTelemetryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false",
        "openautomate.base-dir=target/test-logs",
        "openautomate.logging.dir=target/test-logs",
        "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
class AdminQueueControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RabbitMqQueueTelemetryService telemetryService;

    @org.junit.jupiter.api.BeforeEach
    void setUp() {
        when(telemetryService.getStatsForQueue(org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new RabbitMqQueueTelemetryService.QueueLiveStats(0, 0, 0, 0, 0.0, 0.0, false));
    }

    @Test
    @DisplayName("F-08-07 / SCEN-08-41: GET /api/v1/admin/queues returns all 8 quorum queues with live telemetry")
    @WithMockUser(username = "devadmin@openautomate.local", authorities = {"ROLE_DEV_ADMIN"})
    void testListQueuesWithLiveTelemetry() throws Exception {
        when(telemetryService.getStatsForQueue("openautomate.execution.worker.pool"))
                .thenReturn(new RabbitMqQueueTelemetryService.QueueLiveStats(15, 2, 17, 4, 10.5, 9.2, true));

        mockMvc.perform(get("/api/v1/admin/queues")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].queueName").value("openautomate.execution.worker.pool"))
                .andExpect(jsonPath("$[0].messagesReady").value(15))
                .andExpect(jsonPath("$[0].messagesUnacknowledged").value(2))
                .andExpect(jsonPath("$[0].totalMessages").value(17))
                .andExpect(jsonPath("$[0].consumers").value(4))
                .andExpect(jsonPath("$[0].publishRate").value(10.5))
                .andExpect(jsonPath("$[0].deliverRate").value(9.2));
    }

    @Test
    @DisplayName("F-08-07 / SCEN-08-42: GET /api/v1/admin/queues/{queueName} returns queue detail")
    @WithMockUser(username = "devadmin@openautomate.local", authorities = {"ROLE_DEV_ADMIN"})
    void testGetQueueDetails() throws Exception {
        when(telemetryService.getStatsForQueue("queue.platform.dead-letter"))
                .thenReturn(new RabbitMqQueueTelemetryService.QueueLiveStats(3, 0, 3, 1, 0.0, 0.0, true));

        mockMvc.perform(get("/api/v1/admin/queues/queue.platform.dead-letter")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queueName").value("queue.platform.dead-letter"))
                .andExpect(jsonPath("$.boundExchange").value("openautomate.dead-letter.direct"))
                .andExpect(jsonPath("$.routingKeyPattern").value("dlq.poison"))
                .andExpect(jsonPath("$.queueType").value("Quorum"))
                .andExpect(jsonPath("$.messagesReady").value(3))
                .andExpect(jsonPath("$.totalMessages").value(3));
    }

    @Test
    @DisplayName("F-08-07: GET /api/v1/admin/queues/{queueName} returns 404 for unknown queue")
    @WithMockUser(username = "devadmin@openautomate.local", authorities = {"ROLE_DEV_ADMIN"})
    void testGetUnknownQueueNotFound() throws Exception {
        mockMvc.perform(get("/api/v1/admin/queues/unknown.invalid.queue")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("F-08-07 / SCEN-08-45: DELETE /api/v1/admin/queues/{queueName}/purge returns 403 Forbidden")
    @WithMockUser(username = "devadmin@openautomate.local", authorities = {"ROLE_DEV_ADMIN"})
    void testPurgeQueueForbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/queues/queue.platform.dead-letter/purge")
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("F-08-07: Standard user session is denied access to admin queue endpoints with 403 Forbidden")
    @WithMockUser(username = "standard@openautomate.local", authorities = {"ROLE_USER"})
    void testStandardUserForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/queues"))
                .andExpect(status().isForbidden());
    }
}
