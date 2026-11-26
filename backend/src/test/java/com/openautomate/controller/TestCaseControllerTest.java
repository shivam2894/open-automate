package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.*;
import com.openautomate.model.*;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.service.TestCaseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@WebMvcTest(TestCaseController.class)
@AutoConfigureMockMvc(addFilters = false)
class TestCaseControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private TestCaseService testCaseService;

    @MockitoBean
    private com.openautomate.service.ProjectRegistryService projectRegistryService;

    @MockitoBean
    private com.openautomate.service.git.GitRepositoryService gitRepositoryService;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @MockitoBean
    private com.openautomate.service.recorder.RecordedTestCaseImportService importService;

    @Test
    void shouldCreateTestCase() throws Exception {
        CreateTestCaseRequest request = new CreateTestCaseRequest(
                "Login_Flow",
                "Tests successful user login",
                List.of("auth"),
                List.of(new ActionNode("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")))
        );

        TestCaseResponse response = new TestCaseResponse(
                "2.0",
                "tc-1",
                "Login_Flow",
                "Tests successful user login",
                List.of("auth"),
                List.of(new ActionNode("s-1", "Open Page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com"))),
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
                .andExpect(jsonPath("$.nodes[0].action").value("OPEN_URL"));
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
                .andExpect(jsonPath("$[0].nodeCount").value(2));
    }

    @Test
    void shouldGetTestCaseDetails() throws Exception {
        TestCaseResponse response = new TestCaseResponse(
                "2.0",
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
                "2.0",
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
                "2.0",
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

    @Test
    void shouldImportRecordingFresh() throws Exception {
        var step = new com.openautomate.dto.recorder.ImportRecordedTestStepDto();
        step.setClientSequence(1);
        step.setAction("OPEN_URL");
        step.setParameters(Map.of("url", "https://example.com"));

        var req = new com.openautomate.dto.recorder.ImportRecordedTestCaseRequest();
        req.setRecordingSessionId("rec-123");
        req.setImportOperationId("op-1");
        req.setName("Recorded Login");
        req.setDescription("Recorded from extension");
        req.setTags(List.of("recorded"));
        req.setSteps(List.of(step));

        var tcResp = new TestCaseResponse(
                "2.0", "tc-rec-1", "Recorded Login", "Recorded from extension",
                List.of("recorded"), List.of(), "2026-10-29T10:00:00Z", "2026-10-29T10:00:00Z"
        );
        var receipt = new com.openautomate.model.ImportReceipt(
                "op-1", "hash123", "2026-10-29T10:00:00Z", List.of(), List.of(), 1, 0, List.of()
        );
        var resp = new com.openautomate.dto.recorder.ImportRecordedTestCaseResponse(
                tcResp, List.of(), List.of(), 1, 0, List.of(), receipt
        );

        when(importService.importRecording(eq("proj-1"), any())).thenReturn(
                new com.openautomate.service.recorder.RecordedTestCaseImportService.ImportExecutionOutcome(resp, false)
        );

        mockMvc.perform(post("/api/v1/projects/proj-1/test-cases/import-recording")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.receipt.operationId").value("op-1"))
                .andExpect(jsonPath("$.testCase.id").value("tc-rec-1"));
    }

    @Test
    void shouldReturnReplayOnIdempotentImport() throws Exception {
        var step = new com.openautomate.dto.recorder.ImportRecordedTestStepDto();
        step.setClientSequence(1);
        step.setAction("OPEN_URL");
        step.setParameters(Map.of("url", "https://example.com"));

        var req = new com.openautomate.dto.recorder.ImportRecordedTestCaseRequest();
        req.setRecordingSessionId("rec-123");
        req.setImportOperationId("op-1");
        req.setName("Recorded Login");
        req.setSteps(List.of(step));

        var tcResp = new TestCaseResponse(
                "2.0", "tc-rec-1", "Recorded Login", null,
                List.of(), List.of(), "2026-10-29T10:00:00Z", "2026-10-29T10:00:00Z"
        );
        var receipt = new com.openautomate.model.ImportReceipt(
                "op-1", "hash123", "2026-10-29T10:00:00Z", List.of(), List.of(), 1, 0, List.of()
        );
        var resp = new com.openautomate.dto.recorder.ImportRecordedTestCaseResponse(
                tcResp, List.of(), List.of(), 1, 0, List.of(), receipt
        );

        when(importService.importRecording(eq("proj-1"), any())).thenReturn(
                new com.openautomate.service.recorder.RecordedTestCaseImportService.ImportExecutionOutcome(resp, true)
        );

        mockMvc.perform(post("/api/v1/projects/proj-1/test-cases/import-recording")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Idempotent-Replay", "true"))
                .andExpect(jsonPath("$.receipt.operationId").value("op-1"));
    }
}
