package com.openautomate.controller;

import com.openautomate.dto.grid.GridQueueItemDto;
import com.openautomate.service.grid.ExecutionDispatchService;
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

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridQueueAdminControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExecutionDispatchService executionDispatchService;

    @Test
    @DisplayName("GET /api/v1/admin/grid/queue returns 200 OK for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testGetQueueItemsAdminSuccess() throws Exception {
        GridQueueItemDto item = new GridQueueItemDto();
        item.setQueueId("queue-123");
        item.setExecutionId("exec-456");
        item.setProjectId("proj-789");
        item.setRequiredBrowserEngine("CHROMIUM");
        item.setStatus("QUEUED");
        item.setPriority(100);
        item.setAttempts(1);
        item.setMaxAttempts(3);
        item.setEnqueuedAt(Instant.now());

        when(executionDispatchService.getQueueItems()).thenReturn(List.of(item));

        mockMvc.perform(get("/api/v1/admin/grid/queue")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].queueId").value("queue-123"))
                .andExpect(jsonPath("$[0].executionId").value("exec-456"))
                .andExpect(jsonPath("$[0].projectId").value("proj-789"))
                .andExpect(jsonPath("$[0].requiredBrowserEngine").value("CHROMIUM"))
                .andExpect(jsonPath("$[0].status").value("QUEUED"));
    }

    @Test
    @DisplayName("GET /api/v1/admin/grid/queue returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testGetQueueItemsNonAdminForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/grid/queue")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("DELETE /api/v1/admin/grid/queue/{executionId} returns 204 No Content for ADMIN")
    @WithMockUser(username = "admin", roles = {"ADMIN"})
    void testCancelQueuedExecutionAdminSuccess() throws Exception {
        when(executionDispatchService.cancelQueuedExecution("exec-456")).thenReturn(1);

        mockMvc.perform(delete("/api/v1/admin/grid/queue/exec-456")
                        .with(csrf()))
                .andExpect(status().isNoContent());

        verify(executionDispatchService).cancelQueuedExecution("exec-456");
    }

    @Test
    @DisplayName("DELETE /api/v1/admin/grid/queue/{executionId} returns 403 Forbidden for non-ADMIN user")
    @WithMockUser(username = "regular_user", roles = {"USER"})
    void testCancelQueuedExecutionNonAdminForbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/admin/grid/queue/exec-456")
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }
}

