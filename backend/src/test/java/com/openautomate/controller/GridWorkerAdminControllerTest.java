package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.service.grid.WorkerRegistryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridWorkerAdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WorkerRegistryService workerRegistryService;

    @Test
    @DisplayName("GET /api/v1/admin/grid/workers returns 200 OK for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testGetActiveWorkersAdminSuccess() throws Exception {
        GridWorkerSummaryDto summary = new GridWorkerSummaryDto();
        summary.setWorkerId("worker-admin-1");
        summary.setStatus("ONLINE");

        when(workerRegistryService.getActiveWorkers()).thenReturn(List.of(summary));

        mockMvc.perform(get("/api/v1/admin/grid/workers")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workerId").value("worker-admin-1"))
                .andExpect(jsonPath("$[0].status").value("ONLINE"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/grid/workers?includeTerminated=true returns 200 OK with terminated workers")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testGetWorkersWithIncludeTerminated() throws Exception {
        GridWorkerSummaryDto summary1 = new GridWorkerSummaryDto();
        summary1.setWorkerId("worker-admin-1");
        summary1.setStatus("ONLINE");

        GridWorkerSummaryDto summary2 = new GridWorkerSummaryDto();
        summary2.setWorkerId("worker-admin-terminated");
        summary2.setStatus("TERMINATED");

        when(workerRegistryService.getWorkers(true)).thenReturn(List.of(summary1, summary2));

        mockMvc.perform(get("/api/v1/admin/grid/workers?includeTerminated=true")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].workerId").value("worker-admin-1"))
                .andExpect(jsonPath("$[1].workerId").value("worker-admin-terminated"))
                .andExpect(jsonPath("$[1].status").value("TERMINATED"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/grid/workers returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testGetActiveWorkersNonAdminForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/grid/workers")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/admin/grid/workers/{workerId}/drain returns 200 OK for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testDrainWorkerAdminSuccess() throws Exception {
        GridWorkerSummaryDto summary = new GridWorkerSummaryDto();
        summary.setWorkerId("worker-admin-1");
        summary.setStatus("DRAINING");

        when(workerRegistryService.drainWorker("worker-admin-1")).thenReturn(summary);

        mockMvc.perform(post("/api/v1/admin/grid/workers/worker-admin-1/drain")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workerId").value("worker-admin-1"))
                .andExpect(jsonPath("$.status").value("DRAINING"));
    }

    @Test
    @DisplayName("POST /api/v1/admin/grid/workers/{workerId}/drain returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testDrainWorkerNonAdminForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/admin/grid/workers/worker-admin-1/drain")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/v1/admin/grid/workers/{workerId} returns 200 OK for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testGetWorkerDetailAdminSuccess() throws Exception {
        GridWorkerSummaryDto summary = new GridWorkerSummaryDto();
        summary.setWorkerId("worker-admin-1");
        summary.setStatus("ONLINE");
        summary.setHostname("worker-1.local");

        when(workerRegistryService.getWorker("worker-admin-1")).thenReturn(summary);

        mockMvc.perform(get("/api/v1/admin/grid/workers/worker-admin-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workerId").value("worker-admin-1"))
                .andExpect(jsonPath("$.hostname").value("worker-1.local"))
                .andExpect(jsonPath("$.status").value("ONLINE"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/grid/workers/{workerId} returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testGetWorkerDetailNonAdminForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/grid/workers/worker-admin-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/admin/grid/workers/{workerId}/resume returns 200 OK for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testResumeWorkerAdminSuccess() throws Exception {
        GridWorkerSummaryDto summary = new GridWorkerSummaryDto();
        summary.setWorkerId("worker-admin-1");
        summary.setStatus("ONLINE");

        when(workerRegistryService.resumeWorker("worker-admin-1")).thenReturn(summary);

        mockMvc.perform(post("/api/v1/admin/grid/workers/worker-admin-1/resume")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workerId").value("worker-admin-1"))
                .andExpect(jsonPath("$.status").value("ONLINE"));
    }

    @Test
    @DisplayName("POST /api/v1/admin/grid/workers/{workerId}/resume returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testResumeWorkerNonAdminForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/admin/grid/workers/worker-admin-1/resume")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/admin/grid/workers/{workerId}/terminate returns 200 OK for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testTerminateWorkerAdminSuccess() throws Exception {
        GridWorkerSummaryDto summary = new GridWorkerSummaryDto();
        summary.setWorkerId("worker-admin-1");
        summary.setStatus("TERMINATED");

        when(workerRegistryService.terminateWorker("worker-admin-1")).thenReturn(summary);

        mockMvc.perform(post("/api/v1/admin/grid/workers/worker-admin-1/terminate")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workerId").value("worker-admin-1"))
                .andExpect(jsonPath("$.status").value("TERMINATED"));
    }

    @Test
    @DisplayName("POST /api/v1/admin/grid/workers/{workerId}/terminate returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testTerminateWorkerNonAdminForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/admin/grid/workers/worker-admin-1/terminate")
                        .with(csrf())
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }
}

