package com.openautomate.controller;

import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.entity.ClusterNodeEntity;
import com.openautomate.service.WorkspaceReconciliationService;
import com.openautomate.service.cluster.ClusterNodeRegistryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.redis.enabled=false"
})
class AdminMaintenanceControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClusterNodeRegistryService clusterNodeRegistryService;

    @MockitoBean
    private WorkspaceReconciliationService workspaceReconciliationService;

    @Test
    @DisplayName("GET /api/v1/admin/maintenance/cluster-nodes returns 200 with cluster nodes when authenticated as ADMIN")
    @WithMockUser(username = "admin@openautomate.io", roles = {"ADMIN"})
    void testGetClusterNodesAsAdmin() throws Exception {
        ClusterNodeEntity node1 = new ClusterNodeEntity("node-1", "inc-1", "host-1", "10.0.0.1", 8080);
        node1.setStatus(ClusterNodeStatus.ACTIVE);
        node1.setStartupTime(Instant.now());
        node1.setLastHeartbeatAt(Instant.now());

        ClusterNodeEntity node2 = new ClusterNodeEntity("node-2", "inc-2", "host-2", "10.0.0.2", 8080);
        node2.setStatus(ClusterNodeStatus.TERMINATED);
        node2.setStartupTime(Instant.now().minusSeconds(3600));
        node2.setLastHeartbeatAt(Instant.now().minusSeconds(1800));
        node2.setDrainedAt(Instant.now().minusSeconds(1800));

        when(clusterNodeRegistryService.getAllNodes()).thenReturn(List.of(node1, node2));

        mockMvc.perform(get("/api/v1/admin/maintenance/cluster-nodes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].nodeId", is("node-1")))
                .andExpect(jsonPath("$[0].incarnationId", is("inc-1")))
                .andExpect(jsonPath("$[0].hostname", is("host-1")))
                .andExpect(jsonPath("$[0].ipAddress", is("10.0.0.1")))
                .andExpect(jsonPath("$[0].status", is("ACTIVE")))
                .andExpect(jsonPath("$[1].nodeId", is("node-2")))
                .andExpect(jsonPath("$[1].status", is("TERMINATED")));
    }

    @Test
    @DisplayName("GET /api/v1/admin/maintenance/cluster-nodes returns 403 when authenticated as non-admin user")
    @WithMockUser(username = "viewer@openautomate.io", roles = {"VIEWER"})
    void testGetClusterNodesAsNonAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/admin/maintenance/cluster-nodes"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /api/v1/admin/maintenance/cluster-nodes returns 401 when unauthenticated")
    void testGetClusterNodesUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/admin/maintenance/cluster-nodes"))
                .andExpect(status().isUnauthorized());
    }
}

