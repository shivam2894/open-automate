package com.openautomate.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminLogControllerSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("Unauthenticated request to admin log sources returns 401 Unauthorized")
    void testUnauthenticated_sources_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/logs/sources"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Non-admin user (ROLE_USER) to admin log sources returns 403 Forbidden")
    @WithMockUser(username = "user@openautomate.local", roles = {"USER"})
    void testNonAdmin_sources_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/logs/sources"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin user (ROLE_ADMIN) to admin log sources returns 200 OK")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void testAdmin_sources_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/admin/logs/sources"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Admin user (ROLE_ADMIN) to query endpoint returns 200 OK")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void testAdmin_query_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/admin/logs/query?source=application&size=10"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("Non-admin user to query endpoint returns 403 Forbidden")
    @WithMockUser(username = "user@openautomate.local", roles = {"USER"})
    void testNonAdmin_query_returns403() throws Exception {
        mockMvc.perform(get("/api/v1/admin/logs/query"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin user to export endpoint returns 200 OK")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void testAdmin_export_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/admin/logs/export?source=application&format=csv"))
                .andExpect(status().isOk());
    }
}
