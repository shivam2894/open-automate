package com.openautomate.controller;

import com.openautomate.dto.metrics.SystemTelemetryResponse;
import com.openautomate.dto.metrics.SystemTelemetryResponse.*;
import com.openautomate.service.admin.SystemTelemetryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminMetricsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SystemTelemetryService systemTelemetryService;

    private SystemTelemetryResponse createMockTelemetry() {
        SystemTelemetryResponse resp = new SystemTelemetryResponse();
        resp.setTimestamp(Instant.now());
        resp.setOverallStatus("UP");
        resp.setUptimeSeconds(3600);
        resp.setStartTime(Instant.now().minusSeconds(3600));
        resp.setJavaVersion("17.0.16");
        resp.setJvmVendor("Eclipse Adoptium");
        resp.setSpringBootVersion("3.3.5");

        resp.setNode(new NodeInfoDto("node-1", "test-host", "127.0.0.1", 8080, "inc-1", 1));

        resp.setHeap(new MemoryTelemetryDto(256_000_000L, 512_000_000L, 1024_000_000L, 25.0));
        resp.setNonHeap(new MemoryTelemetryDto(64_000_000L, 128_000_000L, 256_000_000L, 25.0));
        resp.setCpu(new CpuTelemetryDto(2.4, 6.8, 8, 1.25));
        resp.setThreads(new ThreadsTelemetryDto(32, 45, 12, Map.of("RUNNABLE", 10, "WAITING", 22)));
        resp.setGc(new GcTelemetryDto(15, 230, 100_000_000L));

        HikariPoolTelemetryDto db = new HikariPoolTelemetryDto();
        db.setPoolName("HikariPool-1");
        db.setActiveConnections(2);
        db.setIdleConnections(8);
        db.setTotalConnections(10);
        db.setMaxPoolSize(10);
        db.setThreadsAwaitingConnection(0);
        db.setValidationLatencyMs(4L);
        db.setPoolSaturationPercent(20.0);
        resp.setDatabase(db);

        resp.setStorage(List.of(
                new StorageTelemetryDto("Workspace Directory", "/data/workspaces", 100_000_000_000L, 70_000_000_000L, 70_000_000_000L, 30_000_000_000L, 30.0, "UP")
        ));

        HttpTrafficTelemetryDto http = new HttpTrafficTelemetryDto();
        http.setTotalRequests(1250);
        http.setQps(0.35);
        http.setStatus2xx(1200);
        http.setStatus4xx(45);
        http.setStatus5xx(5);
        http.setAvgLatencyMs(12.4);
        http.setMaxLatencyMs(85.0);
        http.setP95LatencyMs(22.3);
        http.setTopEndpoints(List.of(
                new EndpointMetricDto("/api/v1/projects", "GET", 400, 8.5)
        ));
        resp.setHttp(http);

        resp.setSubsystems(List.of(
                new SubsystemHealthDto("PostgreSQL Database", "UP", "Operational state store", 4L, Map.of("engine", "PostgreSQL 14+")),
                new SubsystemHealthDto("JVM Runtime", "UP", "Java 17 LTS", null, Map.of())
        ));

        resp.setHistory(List.of(
                new TelemetryTimeseriesPoint(System.currentTimeMillis(), "12:00:00", 2.4, 6.8, 25.0, 2, 32, 0.35)
        ));

        return resp;
    }

    @Test
    @DisplayName("GET /api/v1/admin/metrics returns 200 with full telemetry when authenticated as ADMIN")
    @WithMockUser(username = "admin@openautomate.io", roles = {"ADMIN"})
    void testGetFullTelemetryAsAdmin() throws Exception {
        when(systemTelemetryService.getFullTelemetry()).thenReturn(createMockTelemetry());

        mockMvc.perform(get("/api/v1/admin/metrics")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.overallStatus", is("UP")))
                .andExpect(jsonPath("$.uptimeSeconds", is(3600)))
                .andExpect(jsonPath("$.heap.usedBytes", is(256000000)))
                .andExpect(jsonPath("$.cpu.availableProcessors", is(8)))
                .andExpect(jsonPath("$.database.activeConnections", is(2)))
                .andExpect(jsonPath("$.storage[0].name", is("Workspace Directory")))
                .andExpect(jsonPath("$.http.totalRequests", is(1250)))
                .andExpect(jsonPath("$.subsystems", hasSize(2)))
                .andExpect(jsonPath("$.history", hasSize(1)));
    }

    @Test
    @DisplayName("GET /api/v1/admin/metrics/health returns 200 with quick health summary")
    @WithMockUser(username = "admin@openautomate.io", roles = {"ADMIN"})
    void testGetHealthSummary() throws Exception {
        when(systemTelemetryService.getFullTelemetry()).thenReturn(createMockTelemetry());

        mockMvc.perform(get("/api/v1/admin/metrics/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("UP")))
                .andExpect(jsonPath("$.subsystems", hasSize(2)));
    }

    @Test
    @DisplayName("POST /api/v1/admin/metrics/gc returns 200 with GC result")
    @WithMockUser(username = "admin@openautomate.io", roles = {"ADMIN"})
    void testTriggerManualGc() throws Exception {
        when(systemTelemetryService.triggerManualGc()).thenReturn(Map.of(
                "status", "SUCCESS",
                "reclaimedBytes", 5000000L
        ));

        mockMvc.perform(post("/api/v1/admin/metrics/gc").with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("SUCCESS")))
                .andExpect(jsonPath("$.reclaimedBytes", is(5000000)));
    }

    @Test
    @DisplayName("GET /api/v1/admin/metrics returns 403 Forbidden when authenticated as standard USER")
    @WithMockUser(username = "user@openautomate.io", roles = {"USER"})
    void testGetMetricsAsNonAdminForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/metrics"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/v1/admin/metrics returns 401 Unauthorized when unauthenticated")
    void testGetMetricsUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/admin/metrics"))
                .andExpect(status().isUnauthorized());
    }
}
