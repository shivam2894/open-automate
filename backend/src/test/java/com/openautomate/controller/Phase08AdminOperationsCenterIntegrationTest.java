package com.openautomate.controller;

import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.repository.DlqArchiveRecordJpaRepository;
import com.openautomate.repository.InfrastructureIncidentJpaRepository;
import com.openautomate.service.grid.WorkerRegistryService;
import com.openautomate.service.persistence.DlqEvidenceService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Authoritative Phase 08 Admin Operations Center Integration Tests.
 * Validates Workstreams B through K acceptance scenarios:
 * - DEV_ADMIN RBAC authorization enforcement (SCEN-08-01, SCEN-08-02)
 * - Grafana Nginx subrequest verification with Editor role (Endpoint #20)
 * - Read-only Queue Inspector blocking purge operations (SCEN-08-45)
 * - Filesystem maintenance retention policy floor validation (SCEN-08-30)
 * - DLQ inspection & replay validation
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
    "openautomate.base-dir=target/test-logs",
    "openautomate.logging.dir=target/test-logs",
    "openautomate.redis.enabled=false",
    "openautomate.security.trusted-proxy-ip=127.0.0.1",
    "openautomate.security.dlq.encryption-key=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
})
class Phase08AdminOperationsCenterIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WorkerRegistryService workerRegistryService;

    @MockitoBean
    private DlqArchiveRecordJpaRepository dlqRepository;

    @MockitoBean
    private DlqEvidenceService dlqEvidenceService;

    @MockitoBean
    private InfrastructureIncidentJpaRepository incidentRepository;

    @Test
    @DisplayName("SCEN-08-01: Unauthenticated request to GET /api/v1/admin/workers returns 401 Unauthorized")
    void testUnauthenticatedWorkersAccess() throws Exception {
        mockMvc.perform(get("/api/v1/admin/workers")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("SCEN-08-02: User with standard ROLE_ADMIN attempting POST /api/v1/admin/workers/{id}/drain returns 403 Forbidden")
    @WithMockUser(username = "admin_user", roles = {"ADMIN"})
    void testStandardAdminDrainForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/admin/workers/worker-01/drain")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SCEN-08-03: User with ROLE_DEV_ADMIN can list workers and initiate graceful drain")
    @WithMockUser(username = "dev_admin_user", authorities = {"ROLE_DEV_ADMIN"})
    void testDevAdminWorkerOperations() throws Exception {
        GridWorkerSummaryDto summary = new GridWorkerSummaryDto();
        summary.setWorkerId("worker-01");
        summary.setStatus("DRAINING");

        when(workerRegistryService.getActiveWorkers()).thenReturn(List.of(summary));
        when(workerRegistryService.drainWorker("worker-01")).thenReturn(summary);

        mockMvc.perform(get("/api/v1/admin/workers")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workerId").value("worker-01"));

        mockMvc.perform(post("/api/v1/admin/workers/worker-01/drain")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("DRAINING"));
    }

    @Test
    @DisplayName("SCEN-08-20: GET /api/v1/auth/verify-dev-admin returns X-Auth-User and X-Auth-Role: Editor for DEV_ADMIN")
    @WithMockUser(username = "shivam_admin", authorities = {"ROLE_DEV_ADMIN"})
    void testVerifyDevAdminSuccess() throws Exception {
        mockMvc.perform(get("/api/v1/auth/verify-dev-admin"))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Auth-User", "shivam_admin"))
                .andExpect(header().string("X-Auth-Role", "Editor"));
    }

    @Test
    @DisplayName("SCEN-08-21: GET /api/v1/auth/verify-dev-admin returns 403 Forbidden for user lacking ROLE_DEV_ADMIN")
    @WithMockUser(username = "standard_user", roles = {"USER"})
    void testVerifyDevAdminForbiddenForUser() throws Exception {
        mockMvc.perform(get("/api/v1/auth/verify-dev-admin"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SCEN-08-45: GET /api/v1/admin/queues lists 8 Quorum Queues; purge DELETE is strictly blocked with 403 Forbidden")
    @WithMockUser(username = "dev_admin", authorities = {"ROLE_DEV_ADMIN"})
    void testQueueInspectorAndPurgeProhibition() throws Exception {
        mockMvc.perform(get("/api/v1/admin/queues")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(8))
                .andExpect(jsonPath("$[0].queueType").value("Quorum"));

        mockMvc.perform(delete("/api/v1/admin/queues/queue.platform.dead-letter/purge")
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("SCEN-08-30: PUT /api/v1/admin/maintenance/projects/{id}/retention-policy enforces minimum hard floors")
    @WithMockUser(username = "dev_admin", authorities = {"ROLE_DEV_ADMIN"})
    void testRetentionPolicyHardFloors() throws Exception {
        String invalidPolicy = """
            {
                "summaryRetentionDays": 30,
                "screenshotRetentionDays": 5,
                "videoRetentionDays": 2,
                "logRetentionDays": 2
            }
        """;

        mockMvc.perform(put("/api/v1/admin/maintenance/projects/proj-100/retention-policy")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(invalidPolicy))
                .andExpect(status().isUnprocessableEntity());

        String validPolicy = """
            {
                "summaryRetentionDays": 90,
                "screenshotRetentionDays": 14,
                "videoRetentionDays": 7,
                "logRetentionDays": 7
            }
        """;

        mockMvc.perform(put("/api/v1/admin/maintenance/projects/proj-100/retention-policy")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validPolicy))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.summaryRetentionDays").value(90));
    }
}

