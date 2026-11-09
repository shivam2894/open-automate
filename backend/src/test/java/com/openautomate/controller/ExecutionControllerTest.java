package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.execution.ExecutionSummaryResponse;
import com.openautomate.dto.execution.StepExecutionResponse;
import com.openautomate.exception.ExecutionNotFoundException;
import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.execution.ExecutionResult;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.execution.ExecutionReportExporter;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@WebMvcTest(ExecutionController.class)
@AutoConfigureMockMvc(addFilters = false)
class ExecutionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ExecutionService executionService;

    @MockitoBean
    private ProjectRegistryService projectRegistryService;

    @MockitoBean
    private ArtifactStorageService storageService;

    @MockitoBean
    private ExecutionReportFilesystemService reportFilesystemService;

    @MockitoBean
    private ExecutionReportExporter reportExporter;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    @Test
    void shouldStartExecutionSuccessfully() throws Exception {
        ExecutionResponse response = new ExecutionResponse();
        response.setExecutionId("exec-101");
        response.setProjectId("proj-1");
        response.setTestCaseId("tc-1");
        response.setTestCaseName("Sample Test");
        response.setStatus(ExecutionStatus.RUNNING);

        when(executionService.startExecution(eq("proj-1"), eq("tc-1"), any(ExecutionRequest.class), eq(false)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/projects/proj-1/test-cases/tc-1/executions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ExecutionRequest(true, 15000, 0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executionId").value("exec-101"))
                .andExpect(jsonPath("$.status").value("RUNNING"))
                .andExpect(jsonPath("$.testCaseName").value("Sample Test"));
    }

    @Test
    void shouldGetExecutionDetails() throws Exception {
        ExecutionResponse response = new ExecutionResponse();
        response.setExecutionId("exec-101");
        response.setProjectId("proj-1");
        response.setTestCaseId("tc-1");
        response.setTestCaseName("Sample Test");
        response.setStatus(ExecutionStatus.PASSED);

        StepExecutionResponse step1 = new StepExecutionResponse();
        step1.setStepId("s-1");
        step1.setStepIndex(1);
        step1.setStepName("Open Page");
        step1.setAction(ActionType.OPEN_URL);
        step1.setStatus(StepExecutionStatus.PASSED);
        response.setStepResults(List.of(step1));

        when(executionService.getExecution("proj-1", "exec-101")).thenReturn(response);

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-101"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.executionId").value("exec-101"))
                .andExpect(jsonPath("$.status").value("PASSED"))
                .andExpect(jsonPath("$.stepResults[0].stepName").value("Open Page"));
    }

    @Test
    void shouldReturn404WhenExecutionNotFound() throws Exception {
        when(executionService.getExecution("proj-1", "exec-unknown"))
                .thenThrow(new ExecutionNotFoundException("proj-1", "exec-unknown"));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-unknown"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void shouldListProjectExecutions() throws Exception {
        ExecutionSummaryResponse s1 = new ExecutionSummaryResponse();
        s1.setExecutionId("exec-1");
        s1.setStatus(ExecutionStatus.PASSED);
        s1.setTotalSteps(3);
        s1.setPassedSteps(3);

        when(executionService.listExecutions("proj-1")).thenReturn(List.of(s1));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].executionId").value("exec-1"))
                .andExpect(jsonPath("$[0].status").value("PASSED"));
    }

    @Test
    void shouldDownloadJsonReport() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        String sampleJson = "{\"executionId\":\"exec-1\",\"status\":\"PASSED\"}";
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "report.json"))
                .thenReturn(new ByteArrayResource(sampleJson.getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/report.json"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"execution-exec-1.json\""))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json(sampleJson));
    }

    @Test
    void shouldDownloadHtmlReport() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        String sampleHtml = "<!DOCTYPE html><html><body>Report</body></html>";
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "report.html"))
                .thenReturn(new ByteArrayResource(sampleHtml.getBytes(StandardCharsets.UTF_8)));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/report.html"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline; filename=\"execution-exec-1.html\""))
                .andExpect(content().contentType(MediaType.TEXT_HTML))
                .andExpect(content().string(sampleHtml));
    }

    @Test
    void shouldDownloadScreenshotArtifact() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        byte[] fakePng = new byte[]{1, 2, 3};
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "screenshots/step_1_failure.png"))
                .thenReturn(new ByteArrayResource(fakePng));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/artifacts/screenshots/step_1_failure.png"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(fakePng));
    }

    @Test
    void shouldDownloadScreenshotViaDirectRelativeRoute() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        byte[] fakePng = new byte[]{10, 20, 30};
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "screenshots/step_5_failure.png"))
                .thenReturn(new ByteArrayResource(fakePng));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/screenshots/step_5_failure.png"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "inline; filename=\"step_5_failure.png\""))
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(fakePng));
    }

    @Test
    void shouldReturn404WhenScreenshotMissing() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "screenshots/missing.png"))
                .thenReturn(null);
        when(reportFilesystemService.getExecution(projectPath, "proj-1", "exec-1"))
                .thenReturn(new com.openautomate.model.execution.ExecutionResult("exec-1", "proj-1", "tc-1", "TC"));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/screenshots/missing.png"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturn404WhenExecutionNotFoundForScreenshot() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-unknown", "screenshots/step_1.png"))
                .thenReturn(null);
        when(reportFilesystemService.getExecution(projectPath, "proj-1", "exec-unknown"))
                .thenThrow(new ExecutionNotFoundException("proj-1", "exec-unknown"));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-unknown/screenshots/step_1.png"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRejectInvalidScreenshotFilename() throws Exception {
        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/screenshots/invalid|file.png"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectInvalidExecutionIdForScreenshot() throws Exception {
        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec@invalid/screenshots/step_1.png"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldDownloadTraceArtifact() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        byte[] fakeZip = new byte[]{4, 5, 6};
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "traces/trace.zip"))
                .thenReturn(new ByteArrayResource(fakeZip));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/artifacts/traces/trace.zip"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(fakeZip));
    }

    @Test
    void shouldDownloadTraceViaDirectRoute() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        byte[] fakeZip = new byte[]{7, 8, 9};
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "traces/trace.zip"))
                .thenReturn(new ByteArrayResource(fakeZip));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/traces/trace.zip"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(fakeZip));
    }

    @Test
    void shouldDownloadTraceViaDefaultRouteWithoutFilename() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        byte[] fakeZip = new byte[]{10, 11, 12};
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "traces/trace.zip"))
                .thenReturn(new ByteArrayResource(fakeZip));

        // Both /artifacts/traces and /traces without trailing filename should default to trace.zip
        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/artifacts/traces"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(fakeZip));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/traces"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(fakeZip));
    }

    @Test
    void shouldEnsureZipExtensionInContentDisposition() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        byte[] fakeZip = new byte[]{13, 14, 15};
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "traces/custom-trace"))
                .thenReturn(new ByteArrayResource(fakeZip));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/traces/custom-trace"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"custom-trace.zip\""))
                .andExpect(content().contentType("application/zip"))
                .andExpect(content().bytes(fakeZip));
    }

    @Test
    void shouldReturn404WhenTraceArtifactMissing() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "exec-1", "traces/missing.zip"))
                .thenReturn(null);
        when(reportFilesystemService.getExecution(projectPath, "proj-1", "exec-1"))
                .thenReturn(new com.openautomate.model.execution.ExecutionResult());

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/artifacts/traces/missing.zip"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldReturn404WhenTraceExecutionNotFound() throws Exception {
        Project project = new Project("proj-1", "P1", "Desc", com.openautomate.model.ProjectType.WEB, "/tmp/p1", null, null);
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        Path projectPath = Paths.get("/tmp/p1");
        when(storageService.loadExecutionArtifact(projectPath, "proj-1", "missing-exec", "traces/trace.zip"))
                .thenReturn(null);
        when(reportFilesystemService.getExecution(projectPath, "proj-1", "missing-exec"))
                .thenThrow(new com.openautomate.exception.ExecutionNotFoundException("proj-1", "missing-exec"));

        mockMvc.perform(get("/api/v1/projects/proj-1/executions/missing-exec/artifacts/traces/trace.zip"))
                .andExpect(status().isNotFound());
    }

    @Test
    void shouldRejectPathTraversalForTraceArtifact() throws Exception {
        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec-1/traces/..%2Fsecret.zip"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void shouldRejectInvalidExecutionIdForTrace() throws Exception {
        mockMvc.perform(get("/api/v1/projects/proj-1/executions/exec@invalid/traces/trace.zip"))
                .andExpect(status().isBadRequest());
    }
}
