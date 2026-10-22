package com.openautomate.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.UpdateTestObjectRequest;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.service.ProjectRegistryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.util.List;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc(addFilters = false)
@ActiveProfiles("test")
@org.springframework.security.test.context.support.WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
class ObjectRepositoryControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private OpenAutomateProperties properties;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    private String projectId;

    @BeforeEach
    void setUp() throws Exception {
        registryService.clear();
        Path wsDir = properties.getDefaultWorkspacePath();
        org.springframework.util.FileSystemUtils.deleteRecursively(wsDir.toFile());

        if (!userRepository.existsByEmailIgnoreCase("admin@openautomate.local")) {
            com.openautomate.repository.entity.UserEntity admin = new com.openautomate.repository.entity.UserEntity(
                    "admin@openautomate.local", "hash", "Admin User");
            admin.addRole(com.openautomate.model.auth.PlatformRole.ROLE_ADMIN);
            userRepository.saveAndFlush(admin);
        }

        // Create a test project for object repository operations
        CreateProjectRequest projectRequest = new CreateProjectRequest("ObjectRepoTestPrj", "Project for OR tests", ProjectType.WEB, null);
        String projectResponse = mockMvc.perform(post("/api/v1/projects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(projectRequest)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        projectId = objectMapper.readTree(projectResponse).get("id").asText();
    }

    @Test
    void createObject_validPayload_returnsCreated() throws Exception {
        CreateTestObjectRequest request = new CreateTestObjectRequest(
                "Submit_Button",
                "Primary submit button on login form",
                "Authentication",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "btn-submit", 1, true, null),
                        new TestObjectLocatorDto(null, LocatorStrategy.ROLE, "button", 2, true, true),
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, "button[type='submit']", 3, true, null)
                )
        );

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/objects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("Submit_Button"))
                .andExpect(jsonPath("$.category").value("Authentication"))
                .andExpect(jsonPath("$.locators", hasSize(3)))
                .andExpect(jsonPath("$.locators[0].strategy").value("TEST_ID"));
    }

    @Test
    void createObject_blankName_returns400() throws Exception {
        CreateTestObjectRequest request = new CreateTestObjectRequest(
                "",
                "desc",
                "Auth",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "#id", 1, true, null))
        );

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/objects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.name").isNotEmpty());
    }

    @Test
    void createObject_emptyLocators_returns400() throws Exception {
        CreateTestObjectRequest request = new CreateTestObjectRequest(
                "NoLocatorsObj",
                "desc",
                "Auth",
                List.of()
        );

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/objects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createObject_duplicateName_returns409Conflict() throws Exception {
        CreateTestObjectRequest req1 = new CreateTestObjectRequest(
                "Search_Input",
                "desc",
                "Home",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.CSS, "input.search", 1, true, null))
        );

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/objects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req1)))
                .andExpect(status().isCreated());

        CreateTestObjectRequest req2 = new CreateTestObjectRequest(
                "Search_Input",
                "different",
                "Home",
                List.of(new TestObjectLocatorDto(null, LocatorStrategy.XPATH, "//input", 1, true, null))
        );

        mockMvc.perform(post("/api/v1/projects/" + projectId + "/objects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req2)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    void fullObjectCrudWorkflow() throws Exception {
        // 1. Create
        CreateTestObjectRequest createReq = new CreateTestObjectRequest(
                "Cart_Icon",
                "Shopping cart link",
                "Header",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.TEST_ID, "cart-icon", 1, true, null),
                        new TestObjectLocatorDto(null, LocatorStrategy.ALT_TEXT, "Shopping Cart", 2, true, true)
                )
        );

        String createRes = mockMvc.perform(post("/api/v1/projects/" + projectId + "/objects")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String objectId = objectMapper.readTree(createRes).get("id").asText();

        // 2. List
        mockMvc.perform(get("/api/v1/projects/" + projectId + "/objects"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Cart_Icon"))
                .andExpect(jsonPath("$[0].primaryStrategy").value("TEST_ID"));

        // 3. Get single
        mockMvc.perform(get("/api/v1/projects/" + projectId + "/objects/" + objectId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(objectId))
                .andExpect(jsonPath("$.locators", hasSize(2)));

        // 4. Update
        UpdateTestObjectRequest updateReq = new UpdateTestObjectRequest(
                "Cart_Badge",
                "Updated cart icon and badge",
                "Header",
                List.of(
                        new TestObjectLocatorDto(null, LocatorStrategy.CSS, ".cart-badge", 1, true, null),
                        new TestObjectLocatorDto(null, LocatorStrategy.TEXT, "Cart (0)", 2, false, false)
                )
        );

        mockMvc.perform(put("/api/v1/projects/" + projectId + "/objects/" + objectId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Cart_Badge"))
                .andExpect(jsonPath("$.locators[0].strategy").value("CSS"));

        // 5. Delete
        mockMvc.perform(delete("/api/v1/projects/" + projectId + "/objects/" + objectId))
                .andExpect(status().isNoContent());

        // 6. Verify 404 after deletion
        mockMvc.perform(get("/api/v1/projects/" + projectId + "/objects/" + objectId))
                .andExpect(status().isNotFound());
    }
}
