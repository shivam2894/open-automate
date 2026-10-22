package com.openautomate.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.model.ProjectType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@org.springframework.security.test.context.support.WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
class ProjectControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private com.openautomate.config.OpenAutomateProperties properties;

    @Autowired
    private com.openautomate.service.ProjectRegistryService registryService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @org.junit.jupiter.api.BeforeEach
    void cleanTestEnvironment() {
        registryService.clear();
        java.nio.file.Path wsDir = properties.getDefaultWorkspacePath();
        org.springframework.util.FileSystemUtils.deleteRecursively(wsDir.toFile());

        if (!userRepository.existsByEmailIgnoreCase("admin@openautomate.local")) {
            com.openautomate.repository.entity.UserEntity admin = new com.openautomate.repository.entity.UserEntity(
                    "admin@openautomate.local", "hash", "Admin User");
            admin.addRole(com.openautomate.model.auth.PlatformRole.ROLE_ADMIN);
            userRepository.saveAndFlush(admin);
        }
    }

    @Test
    void createProject_validPayload_returnsCreated() throws Exception {
        CreateProjectRequest request = new CreateProjectRequest("ApiTestProject", "API automated test", ProjectType.WEB, null);

        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("ApiTestProject"))
                .andExpect(jsonPath("$.projectType").value("WEB"))
                .andExpect(jsonPath("$.path").isNotEmpty());
    }

    @Test
    void createProject_blankName_returns400WithValidationErrors() throws Exception {
        CreateProjectRequest request = new CreateProjectRequest("", "Invalid project", ProjectType.WEB, null);

        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"))
                .andExpect(jsonPath("$.validationErrors.name").isNotEmpty());
    }

    @Test
    void createProject_illegalPathChars_returns400() throws Exception {
        CreateProjectRequest request = new CreateProjectRequest("../EvilProject", "Traversal", ProjectType.WEB, null);

        mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Failed"));
    }

    @Test
    void getProject_nonExistentId_returns404() throws Exception {
        mockMvc.perform(get("/api/v1/projects/non-existent-uuid-12345"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    void listProjects_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/projects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    void getWorkspaceDefaultLocation_returns200() throws Exception {
        mockMvc.perform(get("/api/v1/workspace/default-location"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultLocation").isNotEmpty());
    }

    @Test
    void createAndUnregisterProject_workflow() throws Exception {
        CreateProjectRequest request = new CreateProjectRequest("LifecycleProject", "To be removed", ProjectType.WEB, null);

        String responseContent = mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String id = objectMapper.readTree(responseContent).get("id").asText();

        // Get details
        mockMvc.perform(get("/api/v1/projects/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.folders", hasItem("tests")))
                .andExpect(jsonPath("$.folders", hasItem("objects")));

        // Unregister
        mockMvc.perform(delete("/api/v1/projects/" + id))
                .andExpect(status().isNoContent());

        // Verify it is now 404
        mockMvc.perform(get("/api/v1/projects/" + id))
                .andExpect(status().isNotFound());
    }
}
