package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.*;
import com.openautomate.dto.execution.ExecutionArtifactResponse;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.execution.ExecutionSummaryResponse;
import com.openautomate.dto.recorder.*;
import com.openautomate.dto.spy.*;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.model.spy.WebSpySessionStatus;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.execution.ExecutionReportExporter;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.recorder.WebRecorderSessionService;
import com.openautomate.service.spy.WebSpySessionService;
import com.openautomate.service.storage.ArtifactStorageService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        ExecutionController.class,
        TestSuiteController.class,
        WebSpyController.class,
        WebRecorderController.class
})
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class Stage8E7ControllerRbacSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    // ExecutionController dependencies
    @MockitoBean
    private ExecutionService executionService;
    @MockitoBean
    private ArtifactStorageService storageService;
    @MockitoBean
    private ExecutionReportFilesystemService reportFilesystemService;
    @MockitoBean
    private ExecutionReportExporter reportExporter;
    @MockitoBean
    private ExecutionArtifactJpaRepository artifactRepository;
    @MockitoBean
    private ExecutionJpaRepository executionRepository;

    // TestSuiteController dependencies
    @MockitoBean
    private TestSuiteService testSuiteService;
    @MockitoBean
    private SuiteExecutionService suiteExecutionService;
    @MockitoBean
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    // WebSpyController dependencies
    @MockitoBean
    private WebSpySessionService spySessionService;

    // WebRecorderController dependencies
    @MockitoBean
    private WebRecorderSessionService recorderSessionService;

    // Shared dependencies
    @MockitoBean
    private ProjectRegistryService projectRegistryService;
    @MockitoBean
    private GitRepositoryService gitRepositoryService;
    @MockitoBean
    private ProjectSecurityService securityService;

    private final String projectId = "proj-sec-1";
    private final String foreignProjectId = "proj-foreign";
    private final String testCaseId = "tc-sec-1";
    private final String suiteId = "suite-sec-1";
    private final String executionId = "exec-sec-1";
    private final String sessionId = "sess-sec-1";

    private Project createMockProject(String id) {
        return new Project(id, "SecuredProject", "Desc", ProjectType.WEB, "/tmp/ws/" + id, Instant.now(), Instant.now());
    }

    // =========================================================================
    // 1. EXECUTION ENGINE RBAC & IDOR
    // =========================================================================
    @Nested
    @DisplayName("1. Execution Engine RBAC & Authorization-Before-Side-Effects")
    class ExecutionControllerSecurityTests {

        @Test
        @DisplayName("POST /test-cases/{id}/executions: Returns 403 when user lacks TEST_EXECUTE; no execution triggered")
        void startExecution_forbiddenWhenLacksTestExecute() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks TEST_EXECUTE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases/{testCaseId}/executions", projectId, testCaseId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks TEST_EXECUTE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verifyNoInteractions(executionService);
        }

        @Test
        @DisplayName("POST /test-cases/{id}/executions: Returns 200 when user has TEST_EXECUTE")
        void startExecution_successWhenAuthorized() throws Exception {
            ExecutionResponse response = new ExecutionResponse();
            response.setExecutionId(executionId);
            response.setProjectId(projectId);
            response.setTestCaseId(testCaseId);
            response.setStatus(ExecutionStatus.RUNNING);
            when(executionService.startExecution(eq(projectId), eq(testCaseId), any(), eq(false)))
                    .thenReturn(response);

            mockMvc.perform(post("/api/v1/projects/{projectId}/test-cases/{testCaseId}/executions", projectId, testCaseId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.executionId").value(executionId));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verify(executionService).startExecution(eq(projectId), eq(testCaseId), any(), eq(false));
        }

        @Test
        @DisplayName("GET /executions/{id}: Returns 403 when user lacks EXECUTION_READ")
        void getExecution_forbiddenWhenLacksExecutionRead() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks EXECUTION_READ permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.EXECUTION_READ);

            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}", projectId, executionId))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks EXECUTION_READ permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.EXECUTION_READ);
            verifyNoInteractions(executionService);
        }

        @Test
        @DisplayName("GET /executions/{id}: Rejects cross-project IDOR access with 403")
        void getExecution_idorRejected() throws Exception {
            ProjectEntity foreignProject = new ProjectEntity();
            foreignProject.setId(foreignProjectId);

            ExecutionEntity foreignExec = new ExecutionEntity();
            foreignExec.setId(executionId);
            foreignExec.setProject(foreignProject);

            when(executionRepository.findById(executionId)).thenReturn(Optional.of(foreignExec));
            doThrow(new AccessDeniedException("IDOR: Resource does not belong to project"))
                    .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "Execution", executionId);

            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}", projectId, executionId))
                    .andExpect(status().isForbidden());

            verify(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "Execution", executionId);
            verifyNoInteractions(executionService);
        }

        @Test
        @DisplayName("GET /executions/{id}/report.json: Returns 403 when user lacks EXECUTION_READ")
        void getJsonReport_forbiddenWhenLacksPermission() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks EXECUTION_READ permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.EXECUTION_READ);

            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}/report.json", projectId, executionId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.EXECUTION_READ);
            verifyNoInteractions(storageService);
        }
    }

    // =========================================================================
    // 2. ARTIFACT STORAGE SECURITY & ISOLATION
    // =========================================================================
    @Nested
    @DisplayName("2. Artifact Storage Security & Path Traversal Guards")
    class ArtifactSecurityTests {

        @Test
        @DisplayName("GET /executions/{id}/artifacts/screenshots/{file}: Returns 403 when user lacks ARTIFACT_READ")
        void getScreenshot_forbiddenWhenLacksArtifactRead() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks ARTIFACT_READ permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.ARTIFACT_READ);

            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}/artifacts/screenshots/step_1_failure.png",
                            projectId, executionId))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks ARTIFACT_READ permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
            verifyNoInteractions(storageService);
        }

        @Test
        @DisplayName("GET /executions/{id}/artifacts/screenshots/{file}: Rejects cross-project IDOR before stream open")
        void getScreenshot_crossProjectIdorBlocked() throws Exception {
            ProjectEntity foreignProject = new ProjectEntity();
            foreignProject.setId(foreignProjectId);

            ExecutionEntity foreignExec = new ExecutionEntity();
            foreignExec.setId(executionId);
            foreignExec.setProject(foreignProject);

            when(executionRepository.findById(executionId)).thenReturn(Optional.of(foreignExec));
            doThrow(new AccessDeniedException("IDOR: Resource does not belong to project"))
                    .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "Execution", executionId);

            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}/artifacts/screenshots/step_1_failure.png",
                            projectId, executionId))
                    .andExpect(status().isForbidden());

            verify(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "Execution", executionId);
            verifyNoInteractions(storageService);
        }

        @Test
        @DisplayName("GET /executions/{id}/traces: Rejects path traversal filename before opening file")
        void getTrace_pathTraversalRejected() throws Exception {
            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}/traces/..%2F..%2Fetc%2Fpasswd",
                            projectId, executionId))
                    .andExpect(status().isBadRequest());

            verifyNoInteractions(storageService);
        }

        @Test
        @DisplayName("GET /executions/{id}/artifacts: Returns 403 when user lacks ARTIFACT_READ")
        void listArtifacts_forbiddenWhenLacksArtifactRead() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks ARTIFACT_READ permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.ARTIFACT_READ);

            mockMvc.perform(get("/api/v1/projects/{projectId}/executions/{executionId}/artifacts",
                            projectId, executionId))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
            verifyNoInteractions(artifactRepository);
        }
    }

    // =========================================================================
    // 3. TEST SUITE EXECUTION RBAC & IDOR
    // =========================================================================
    @Nested
    @DisplayName("3. Test Suite Execution RBAC & Authorization-Before-Side-Effects")
    class TestSuiteControllerSecurityTests {

        @Test
        @DisplayName("POST /suites: Returns 403 when user lacks TEST_SUITE_WRITE")
        void createSuite_forbiddenWhenLacksPermission() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks TEST_SUITE_WRITE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);

            CreateTestSuiteRequest req = new CreateTestSuiteRequest("Suite A", "Desc", List.of("smoke"), com.openautomate.model.suite.FailurePolicy.STOP_ON_FAILURE, List.of("tc-1"));

            mockMvc.perform(post("/api/v1/projects/{projectId}/suites", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);
            verifyNoInteractions(testSuiteService);
        }

        @Test
        @DisplayName("POST /suites/{id}/execute: Returns 403 when user lacks TEST_EXECUTE; no suite run started")
        void executeSuite_forbiddenWhenLacksTestExecute() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks TEST_EXECUTE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/suites/{suiteId}/execute", projectId, suiteId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verifyNoInteractions(suiteExecutionService);
        }

        @Test
        @DisplayName("GET /suites/{id}/executions/{execId}: Rejects cross-project IDOR access with 403")
        void getSuiteExecution_idorRejected() throws Exception {
            ProjectEntity foreignProject = new ProjectEntity();
            foreignProject.setId(foreignProjectId);

            SuiteExecutionEntity foreignSuiteExec = new SuiteExecutionEntity();
            foreignSuiteExec.setId(executionId);
            foreignSuiteExec.setProject(foreignProject);

            when(suiteExecutionRepository.findById(executionId)).thenReturn(Optional.of(foreignSuiteExec));
            doThrow(new AccessDeniedException("IDOR: Suite execution does not belong to project"))
                    .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "SuiteExecution", executionId);

            mockMvc.perform(get("/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}",
                            projectId, suiteId, executionId))
                    .andExpect(status().isForbidden());

            verify(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "SuiteExecution", executionId);
            verifyNoInteractions(suiteExecutionService);
        }
    }

    // =========================================================================
    // 4. WEB SPY RBAC & AUTHORIZATION-BEFORE-SIDE-EFFECTS
    // =========================================================================
    @Nested
    @DisplayName("4. Web Spy RBAC & Authorization-Before-Side-Effects")
    class WebSpyControllerSecurityTests {

        @Test
        @DisplayName("POST /spy/sessions: Returns 403 when user lacks SPY_USE; no browser launched")
        void startSpySession_forbiddenWhenLacksSpyUse() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks SPY_USE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.SPY_USE);

            StartWebSpySessionRequest req = new StartWebSpySessionRequest();
            req.setUrl("https://example.com");

            mockMvc.perform(post("/api/v1/projects/{projectId}/spy/sessions", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks SPY_USE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.SPY_USE);
            verifyNoInteractions(spySessionService);
        }

        @Test
        @DisplayName("POST /spy/sessions: Returns 201 when user has SPY_USE")
        void startSpySession_successWhenAuthorized() throws Exception {
            WebSpySessionResponse response = new WebSpySessionResponse(
                    sessionId, projectId, WebSpySessionStatus.ACTIVE,
                    "https://example.com", "Example Domain", false, null, Collections.emptyList(), null,
                    Instant.now().toString(), Instant.now().toString()
            );
            when(spySessionService.startSession(eq(projectId), any())).thenReturn(response);

            StartWebSpySessionRequest req = new StartWebSpySessionRequest();
            req.setUrl("https://example.com");

            mockMvc.perform(post("/api/v1/projects/{projectId}/spy/sessions", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.sessionId").value(sessionId));

            verify(securityService).requirePermission(projectId, ProjectPermission.SPY_USE);
            verify(spySessionService).startSession(eq(projectId), any());
        }

        @Test
        @DisplayName("POST /spy/sessions/{id}/objects: Returns 403 when user lacks OBJECT_WRITE")
        void saveInspectedObject_forbiddenWhenLacksObjectWrite() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks OBJECT_WRITE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

            SaveInspectedObjectRequest req = new SaveInspectedObjectRequest(
                    "btn_login", "Login Button", "Auth",
                    List.of(new com.openautomate.dto.TestObjectLocatorDto(null, com.openautomate.model.LocatorStrategy.XPATH, "//button[@id='login']", 1, true, null))
            );

            mockMvc.perform(post("/api/v1/projects/{projectId}/spy/sessions/{sessionId}/save-object", projectId, sessionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks OBJECT_WRITE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
            verifyNoInteractions(spySessionService);
        }
    }

    // =========================================================================
    // 5. WEB RECORDER RBAC & AUTHORIZATION-BEFORE-SIDE-EFFECTS
    // =========================================================================
    @Nested
    @DisplayName("5. Web Recorder RBAC & Authorization-Before-Side-Effects")
    class WebRecorderControllerSecurityTests {

        @Test
        @DisplayName("POST /recorder/sessions: Returns 403 when user lacks RECORDER_USE; no browser launched")
        void startRecorderSession_forbiddenWhenLacksRecorderUse() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks RECORDER_USE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.RECORDER_USE);

            StartRecorderSessionRequest req = new StartRecorderSessionRequest();
            req.setUrl("https://example.com");

            mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions", projectId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks RECORDER_USE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.RECORDER_USE);
            verifyNoInteractions(recorderSessionService);
        }

        @Test
        @DisplayName("POST /recorder/sessions/{id}/save-as-test-case: Returns 403 when user lacks TEST_CASE_WRITE")
        void saveAsTestCase_forbiddenWhenLacksTestCaseWrite() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks TEST_CASE_WRITE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

            SaveRecordedTestCaseRequest req = new SaveRecordedTestCaseRequest("Recorded Login", "Recorded login flow", List.of("smoke"));

            mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/save-test-case", projectId, sessionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks TEST_CASE_WRITE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
            verifyNoInteractions(recorderSessionService);
        }

        @Test
        @DisplayName("POST /recorder/sessions/{id}/navigate: Returns 403 when user lacks RECORDER_USE")
        void navigate_forbiddenWhenLacksRecorderUse() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks RECORDER_USE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.RECORDER_USE);

            NavigateRecorderSessionRequest req = new NavigateRecorderSessionRequest("https://example.com/login");

            mockMvc.perform(post("/api/v1/projects/{projectId}/recorder/sessions/{sessionId}/navigate", projectId, sessionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verify(securityService).requirePermission(projectId, ProjectPermission.RECORDER_USE);
            verifyNoInteractions(recorderSessionService);
        }
    }
}
