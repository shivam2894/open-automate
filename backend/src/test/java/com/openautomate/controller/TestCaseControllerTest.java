package com.openautomate.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.*;
import com.openautomate.model.*;
import com.openautomate.service.TestCaseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;

@WebMvcTest(TestCaseController.class)
@AutoConfigureMockMvc(addFilters = false)
class TestCaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private TestCaseService testCaseService;

    @MockBean
    private com.openautomate.service.ProjectRegistryService projectRegistryService;

    @MockBean
    private com.openautomate.service.git.GitRepositoryService gitRepositoryService;

    @MockBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @Test
    void shouldCreateTestCase() throws Exception {
        CreateTestCaseRequest request = new CreateTestCaseRequest(
                "Login_Flow",
                "Tests successful user login",
                List.of("auth"),
                List.of(new TestStepDto("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")))
        );

        TestCaseResponse response = new TestCaseResponse(
                "1.0",
                "tc-1",
                "Login_Flow",
                "Tests successful user login",
                List.of("auth"),
                List.of(new TestStepDto("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"))),
                "2026-10-19T10:00:00Z",
                "2026-10-19T10:00:00Z"
        );

        when(testCaseService.createTestCase(eq("proj-1"), any(CreateTestCaseRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/projects/proj-1/test-cases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("tc-1"))
                .andExpect(jsonPath("$.name").value("Login_Flow"))
                .andExpect(jsonPath("$.steps[0].action").value("OPEN_URL"));
    }

    @Test
    void shouldListTestCases() throws Exception {
        TestCaseSummaryResponse item = new TestCaseSummaryResponse(
                "tc-1",
                "Login_Flow",
                "Tests login",
                List.of("auth"),
                2,
                "2026-10-19T10:00:00Z",
                "2026-10-19T10:00:00Z"
        );

        when(testCaseService.listTestCases(eq("proj-1"), eq("auth"), eq(null))).thenReturn(List.of(item));

        mockMvc.perform(get("/api/v1/projects/proj-1/test-cases?tag=auth"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("Login_Flow"))
                .andExpect(jsonPath("$[0].stepCount").value(2));
    }

    @Test
    void shouldGetTestCaseDetails() throws Exception {
        TestCaseResponse response = new TestCaseResponse(
                "1.0",
                "tc-1",
                "Login_Flow",
                null,
                List.of(),
                List.of(),
                "2026-10-19T10:00:00Z",
                "2026-10-19T10:00:00Z"
        );

        when(testCaseService.getTestCase("proj-1", "tc-1")).thenReturn(response);

        mockMvc.perform(get("/api/v1/projects/proj-1/test-cases/tc-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("tc-1"))
                .andExpect(jsonPath("$.name").value("Login_Flow"));
    }

    @Test
    void shouldUpdateTestCase() throws Exception {
        UpdateTestCaseRequest request = new UpdateTestCaseRequest(
                "Updated_Name",
                "Updated Description",
                List.of("smoke"),
                List.of()
        );

        TestCaseResponse response = new TestCaseResponse(
                "1.0",
                "tc-1",
                "Updated_Name",
                "Updated Description",
                List.of("smoke"),
                List.of(),
                "2026-10-19T10:00:00Z",
                "2026-10-19T10:05:00Z"
        );

        when(testCaseService.updateTestCase(eq("proj-1"), eq("tc-1"), any(UpdateTestCaseRequest.class))).thenReturn(response);

        mockMvc.perform(put("/api/v1/projects/proj-1/test-cases/tc-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Updated_Name"))
                .andExpect(jsonPath("$.tags[0]").value("smoke"));
    }

    @Test
    void shouldDeleteTestCase() throws Exception {
        doNothing().when(testCaseService).deleteTestCase("proj-1", "tc-1");

        mockMvc.perform(delete("/api/v1/projects/proj-1/test-cases/tc-1"))
                .andExpect(status().isNoContent());
    }

    @Test
    void shouldDuplicateTestCase() throws Exception {
        TestCaseResponse response = new TestCaseResponse(
                "1.0",
                "tc-clone",
                "Copy of Login_Flow",
                null,
                List.of(),
                List.of(),
                "2026-10-19T10:10:00Z",
                "2026-10-19T10:10:00Z"
        );

        when(testCaseService.duplicateTestCase(eq("proj-1"), eq("tc-1"), any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/projects/proj-1/test-cases/tc-1/duplicate"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("tc-clone"))
                .andExpect(jsonPath("$.name").value("Copy of Login_Flow"));
    }

    @Test
    void shouldValidateTestCase() throws Exception {
        TestCaseValidationResult result = new TestCaseValidationResult(List.of(
                ValidationIssue.error("step-1", 1, "parameters.url", "Parameter 'url' is required")
        ));

        when(testCaseService.validateTestCase("proj-1", "tc-1")).thenReturn(result);

        mockMvc.perform(post("/api/v1/projects/proj-1/test-cases/tc-1/validate"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(false))
                .andExpect(jsonPath("$.errorCount").value(1))
                .andExpect(jsonPath("$.issues[0].field").value("parameters.url"));
    }
}
