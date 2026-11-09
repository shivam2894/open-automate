package com.openautomate.service;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.recorder.StartRecorderSessionRequest;
import com.openautomate.dto.spy.StartWebSpySessionRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.recorder.WebRecorderSession;
import com.openautomate.model.recorder.WebRecorderSessionStatus;
import com.openautomate.model.spy.WebSpySession;
import com.openautomate.model.spy.WebSpySessionStatus;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.execution.ExecutionReportExporter;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.recorder.WebRecorderSessionService;
import com.openautomate.service.spy.LocatorCandidateGenerator;
import com.openautomate.service.spy.WebSpySessionService;
import com.openautomate.service.storage.ArtifactStorageService;
import com.openautomate.service.suite.SuiteExecutionHistoryService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteFilesystemService;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class Stage8E7ServiceSecurityTest {

        @Mock
        private ProjectRegistryService projectRegistryService;
        @Mock
        private TestCaseService testCaseService;
        @Mock
        private TestCaseValidationService validationService;
        @Mock
        private ObjectRepositoryFilesystemService objectFilesystemService;
        @Mock
        private StepExecutor stepExecutor;
        @Mock
        private ArtifactStorageService storageService;
        @Mock
        private ExecutionReportFilesystemService reportFilesystemService;
        @Mock
        private GitRepositoryService gitRepositoryService;
        @Mock
        private ProjectSecurityService securityService;
        @Mock
        private TestSuiteService testSuiteService;
        @Mock
        private TestCaseFilesystemService testCaseFilesystemService;
        @Mock
        private SuiteExecutionHistoryService historyService;
        @Mock
        private NetworkSafetyValidator networkSafetyValidator;
        @Mock
        private LocatorCandidateGenerator candidateGenerator;
        @Mock
        private ObjectRepositoryService objectRepositoryService;
        @Mock
        private com.openautomate.service.execution.PlaywrightLocatorResolver locatorResolver;

        private ExecutionService executionService;
        private SuiteExecutionService suiteExecutionService;
        private WebSpySessionService webSpySessionService;
        private WebRecorderSessionService webRecorderSessionService;

        private final String projectId = "proj-service-sec";
        private final String foreignProjectId = "proj-foreign";
        private final String testCaseId = "tc-sec-1";
        private final String suiteId = "suite-sec-1";
        private final String sessionId = "sess-sec-1";

        @BeforeEach
        void setUp(@TempDir Path tempDir) {
                executionService = new ExecutionService(
                                projectRegistryService,
                                testCaseService,
                                validationService,
                                objectFilesystemService,
                                stepExecutor,
                                storageService,
                                reportFilesystemService,
                                gitRepositoryService,
                                null,
                                securityService);

                suiteExecutionService = new SuiteExecutionService(
                                projectRegistryService,
                                testSuiteService,
                                testCaseFilesystemService,
                                executionService,
                                historyService,
                                gitRepositoryService,
                                null,
                                securityService);

                webSpySessionService = new WebSpySessionService(
                                projectRegistryService,
                                networkSafetyValidator,
                                candidateGenerator,
                                objectRepositoryService,
                                locatorResolver,
                                new ObjectMapper(),
                                securityService);

                webRecorderSessionService = new WebRecorderSessionService(
                                projectRegistryService,
                                networkSafetyValidator,
                                candidateGenerator,
                                objectRepositoryService,
                                testCaseService,
                                null,
                                new ObjectMapper(),
                                securityService);
        }

        // =========================================================================
        // 1. EXECUTION SERVICE DIRECT SECURITY
        // =========================================================================
        @Test
        @DisplayName("ExecutionService.startExecution throws AccessDeniedException before project resolution or task creation")
        void executionService_startExecution_throwsBeforeSideEffects() {
                doThrow(new AccessDeniedException("Lacks TEST_EXECUTE"))
                                .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

                assertThatThrownBy(() -> executionService.startExecution(projectId, testCaseId, new ExecutionRequest(),
                                false))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("Lacks TEST_EXECUTE");

                verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
                verifyNoInteractions(projectRegistryService);
                verifyNoInteractions(stepExecutor);
        }

        @Test
        @DisplayName("ExecutionService.getExecution throws AccessDeniedException when EXECUTION_READ denied")
        void executionService_getExecution_throwsWhenDenied() {
                doThrow(new AccessDeniedException("Lacks EXECUTION_READ"))
                                .when(securityService).requirePermission(projectId, ProjectPermission.EXECUTION_READ);

                assertThatThrownBy(() -> executionService.getExecution(projectId, "exec-123"))
                                .isInstanceOf(AccessDeniedException.class);

                verify(securityService).requirePermission(projectId, ProjectPermission.EXECUTION_READ);
                verifyNoInteractions(projectRegistryService);
        }

        // =========================================================================
        // 2. SUITE EXECUTION SERVICE DIRECT SECURITY
        // =========================================================================
        @Test
        @DisplayName("SuiteExecutionService.startSuiteExecution throws AccessDeniedException before lock acquisition or task submission")
        void suiteExecutionService_startSuiteExecution_throwsBeforeSideEffects() {
                doThrow(new AccessDeniedException("Lacks TEST_EXECUTE"))
                                .when(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);

                assertThatThrownBy(() -> suiteExecutionService.startSuiteExecution(projectId, suiteId,
                                new StartSuiteExecutionRequest()))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("Lacks TEST_EXECUTE");

                verify(securityService).requirePermission(projectId, ProjectPermission.TEST_EXECUTE);
                verifyNoInteractions(projectRegistryService);
                verifyNoInteractions(gitRepositoryService);
        }

        // =========================================================================
        // 3. WEB SPY SESSION SERVICE DIRECT SECURITY & IDOR
        // =========================================================================
        @Test
        @DisplayName("WebSpySessionService.startSession throws AccessDeniedException before network safety or browser launch")
        void webSpySessionService_startSession_throwsBeforeBrowserLaunch() {
                doThrow(new AccessDeniedException("Lacks SPY_USE"))
                                .when(securityService).requirePermission(projectId, ProjectPermission.SPY_USE);

                StartWebSpySessionRequest req = new StartWebSpySessionRequest();
                req.setUrl("https://example.com");

                assertThatThrownBy(() -> webSpySessionService.startSession(projectId, req))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("Lacks SPY_USE");

                verify(securityService).requirePermission(projectId, ProjectPermission.SPY_USE);
                verifyNoInteractions(projectRegistryService);
                verifyNoInteractions(networkSafetyValidator);
        }

        @Test
        @DisplayName("WebSpySessionService.closeSession rejects cross-project IDOR manipulation")
        void webSpySessionService_closeSession_rejectsCrossProjectIdor() throws Exception {
                // Register active session for foreignProjectId
                WebSpySession session = new WebSpySession(sessionId, foreignProjectId, "https://example.com");
                session.setStatus(WebSpySessionStatus.ACTIVE);

                Field activeSessionsField = WebSpySessionService.class.getDeclaredField("activeSessions");
                activeSessionsField.setAccessible(true);
                @SuppressWarnings("unchecked")
                Map<String, WebSpySession> map = (Map<String, WebSpySession>) activeSessionsField
                                .get(webSpySessionService);
                map.put(sessionId, session);

                doThrow(new AccessDeniedException("IDOR: WebSpySession does not belong to project"))
                                .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId,
                                                "WebSpySession", sessionId);

                assertThatThrownBy(() -> webSpySessionService.closeSession(projectId, sessionId))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("IDOR");

                // Verify session was NOT closed or removed
                assertThat(map.containsKey(sessionId)).isTrue();
                assertThat(session.getStatus()).isEqualTo(WebSpySessionStatus.ACTIVE);
        }

        // =========================================================================
        // 4. WEB RECORDER SESSION SERVICE DIRECT SECURITY & IDOR
        // =========================================================================
        @Test
        @DisplayName("WebRecorderSessionService.startSession throws AccessDeniedException before browser worker creation")
        void webRecorderSessionService_startSession_throwsBeforeWorkerCreation() {
                doThrow(new AccessDeniedException("Lacks RECORDER_USE"))
                                .when(securityService).requirePermission(projectId, ProjectPermission.RECORDER_USE);

                StartRecorderSessionRequest req = new StartRecorderSessionRequest();
                req.setUrl("https://example.com");

                assertThatThrownBy(() -> webRecorderSessionService.startSession(projectId, req))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("Lacks RECORDER_USE");

                verify(securityService).requirePermission(projectId, ProjectPermission.RECORDER_USE);
                verifyNoInteractions(projectRegistryService);
                verifyNoInteractions(networkSafetyValidator);
        }

        @Test
        @DisplayName("WebRecorderSessionService.discardSession rejects cross-project IDOR manipulation")
        void webRecorderSessionService_discardSession_rejectsCrossProjectIdor() throws Exception {
                // Register active session for foreignProjectId
                WebRecorderSession session = new WebRecorderSession(sessionId, foreignProjectId, "https://example.com");
                session.setStatus(WebRecorderSessionStatus.RECORDING);

                Field activeSessionsField = WebRecorderSessionService.class.getDeclaredField("activeSessions");
                activeSessionsField.setAccessible(true);
                @SuppressWarnings("unchecked")
                Map<String, WebRecorderSession> map = (Map<String, WebRecorderSession>) activeSessionsField
                                .get(webRecorderSessionService);
                map.put(sessionId, session);

                doThrow(new AccessDeniedException("IDOR: WebRecorderSession does not belong to project"))
                                .when(securityService).verifyResourceBelongsToProject(foreignProjectId, projectId,
                                                "WebRecorderSession", sessionId);

                assertThatThrownBy(() -> webRecorderSessionService.discardSession(projectId, sessionId))
                                .isInstanceOf(AccessDeniedException.class)
                                .hasMessageContaining("IDOR");

                // Verify session was NOT discarded or closed
                assertThat(map.containsKey(sessionId)).isTrue();
                assertThat(session.getStatus()).isEqualTo(WebRecorderSessionStatus.RECORDING);
        }
}
