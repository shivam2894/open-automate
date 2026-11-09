package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.execution.CancelExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.execution.ExecutionReportExporter;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.execution.ExecutionService;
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
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {
        ExecutionController.class,
        TestSuiteController.class
})
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class ExecutionCancellationSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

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

    @MockitoBean
    private TestSuiteService testSuiteService;

    @MockitoBean
    private SuiteExecutionService suiteExecutionService;

    @MockitoBean
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @MockitoBean
    private ProjectRegistryService projectRegistryService;

    @MockitoBean
    private com.openautomate.service.git.GitRepositoryService gitRepositoryService;

    @MockitoBean
    private ProjectSecurityService securityService;

    private final String projectId = "proj-sec-cancel";
    private final String foreignProjectId = "proj-sec-foreign";
    private final String executionId = "exec-sec-cancel-1";
    private final String suiteId = "suite-sec-cancel-1";
    private final String suiteExecutionId = "sexec-sec-cancel-1";

    @Nested
    @DisplayName("1. Individual Execution Cancellation Security")
    class IndividualExecutionCancellationSecurityTests {

        @Test
        @DisplayName("POST /executions/{id}/cancel: 403 Forbidden when caller lacks TEST_EXECUTE")
        void cancelExecution_forbiddenWhenLacksTestExecute() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks TEST_EXECUTE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/executions/{executionId}/cancel", projectId, executionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Abort"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks TEST_EXECUTE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verifyNoInteractions(executionService);
        }

        @Test
        @DisplayName("POST /executions/{id}/cancel: 403 Forbidden on cross-project IDOR access attempt")
        void cancelExecution_idorRejected() throws Exception {
            ProjectEntity foreignProject = new ProjectEntity();
            foreignProject.setId(foreignProjectId);

            ExecutionEntity foreignExec = new ExecutionEntity();
            foreignExec.setId(executionId);
            foreignExec.setProject(foreignProject);

            when(executionRepository.findById(executionId)).thenReturn(Optional.of(foreignExec));
            doThrow(new AccessDeniedException("IDOR: Resource does not belong to project"))
                    .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "Execution", executionId);

            mockMvc.perform(post("/api/v1/projects/{projectId}/executions/{executionId}/cancel", projectId, executionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Abort"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("IDOR: Resource does not belong to project"));

            verify(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "Execution", executionId);
            verifyNoInteractions(executionService);
        }

        @Test
        @DisplayName("POST /executions/{id}/cancel: 202 Accepted when authorized and execution transitions to CANCEL_PENDING")
        void cancelExecution_acceptedWhenAuthorized() throws Exception {
            ExecutionResponse response = new ExecutionResponse();
            response.setExecutionId(executionId);
            response.setProjectId(projectId);
            response.setStatus(ExecutionStatus.CANCEL_PENDING);
            response.setCancellationReason("Authorized cancel");

            when(executionService.cancelExecution(eq(projectId), eq(executionId), any()))
                    .thenReturn(response);

            mockMvc.perform(post("/api/v1/projects/{projectId}/executions/{executionId}/cancel", projectId, executionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Authorized cancel"))))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.executionId").value(executionId))
                    .andExpect(jsonPath("$.status").value("CANCEL_PENDING"))
                    .andExpect(jsonPath("$.cancellationReason").value("Authorized cancel"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verify(executionService).cancelExecution(eq(projectId), eq(executionId), any());
        }
    }

    @Nested
    @DisplayName("2. Suite Execution Cancellation Security")
    class SuiteExecutionCancellationSecurityTests {

        @Test
        @DisplayName("POST /suites/{suiteId}/executions/{id}/cancel: 403 Forbidden when caller lacks TEST_EXECUTE")
        void cancelSuiteExecution_forbiddenWhenLacksTestExecute() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks TEST_EXECUTE permission"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/cancel",
                            projectId, suiteId, suiteExecutionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Abort suite"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User lacks TEST_EXECUTE permission"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verifyNoInteractions(suiteExecutionService);
        }

        @Test
        @DisplayName("POST /suites/{suiteId}/executions/{id}/cancel: 403 Forbidden on cross-project IDOR access attempt")
        void cancelSuiteExecution_idorRejected() throws Exception {
            ProjectEntity foreignProject = new ProjectEntity();
            foreignProject.setId(foreignProjectId);

            SuiteExecutionEntity foreignSuiteExec = new SuiteExecutionEntity();
            foreignSuiteExec.setId(suiteExecutionId);
            foreignSuiteExec.setProject(foreignProject);

            when(suiteExecutionRepository.findById(suiteExecutionId)).thenReturn(Optional.of(foreignSuiteExec));
            doThrow(new AccessDeniedException("IDOR: Suite execution does not belong to project"))
                    .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "SuiteExecution", suiteExecutionId);

            mockMvc.perform(post("/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/cancel",
                            projectId, suiteId, suiteExecutionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Abort suite"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("IDOR: Suite execution does not belong to project"));

            verify(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId, "SuiteExecution", suiteExecutionId);
            verifyNoInteractions(suiteExecutionService);
        }

        @Test
        @DisplayName("POST /suites/{suiteId}/executions/{id}/cancel: 202 Accepted when authorized")
        void cancelSuiteExecution_acceptedWhenAuthorized() throws Exception {
            SuiteExecutionResponse response = new SuiteExecutionResponse();
            response.setSuiteExecutionId(suiteExecutionId);
            response.setProjectId(projectId);
            response.setSuiteId(suiteId);
            response.setStatus(SuiteExecutionStatus.CANCEL_PENDING);
            response.setCancellationReason("Authorized suite cancel");

            when(suiteExecutionService.cancelSuiteExecution(eq(projectId), eq(suiteId), eq(suiteExecutionId), any()))
                    .thenReturn(response);

            mockMvc.perform(post("/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/cancel",
                            projectId, suiteId, suiteExecutionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Authorized suite cancel"))))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.suiteExecutionId").value(suiteExecutionId))
                    .andExpect(jsonPath("$.status").value("CANCEL_PENDING"))
                    .andExpect(jsonPath("$.cancellationReason").value("Authorized suite cancel"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verify(suiteExecutionService).cancelSuiteExecution(eq(projectId), eq(suiteId), eq(suiteExecutionId), any());
        }

        @Test
        @DisplayName("POST /executions/{id}/cancel: 403 Forbidden when user account is suspended or deactivated")
        void cancelExecution_forbiddenWhenAccountSuspended() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User account is suspended"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/executions/{executionId}/cancel", projectId, executionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Abort"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User account is suspended"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verifyNoInteractions(executionService);
        }

        @Test
        @DisplayName("POST /suites/{suiteId}/executions/{id}/cancel: 403 Forbidden when user lacks project membership")
        void cancelSuiteExecution_forbiddenWhenNotMember() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User is not a member of project"))
                    .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

            mockMvc.perform(post("/api/v1/projects/{projectId}/suites/{suiteId}/executions/{executionId}/cancel",
                            projectId, suiteId, suiteExecutionId)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new CancelExecutionRequest("Abort suite"))))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden: User is not a member of project"));

            verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
            verifyNoInteractions(suiteExecutionService);
        }
    }
}
