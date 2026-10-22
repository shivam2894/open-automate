package com.openautomate.service;

import com.openautomate.dto.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.model.*;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitRepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.nio.file.Path;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TestCaseServiceSecurityTest {

    @Mock
    private ProjectRegistryService registryService;

    @Mock
    private TestCaseFilesystemService filesystemService;

    @Mock
    private ObjectRepositoryFilesystemService objectFilesystemService;

    @Mock
    private TestCaseValidationService validationService;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private ProjectSecurityService securityService;

    private TestCaseService testCaseService;

    private final String projectId = "proj-sec-1";
    private final String testCaseId = "tc-sec-1";
    private final Path projectPath = Path.of("/workspace/proj-sec-1");

    @BeforeEach
    void setUp() {
        testCaseService = new TestCaseService(
                registryService,
                filesystemService,
                objectFilesystemService,
                validationService,
                gitRepositoryService,
                securityService
        );
    }

    private void mockProjectExists() {
        Project project = new Project(projectId, "SecurityProject", "Desc", ProjectType.WEB, projectPath.toString(), Instant.now(), Instant.now());
        when(registryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @Test
    @DisplayName("createTestCase: Enforces TEST_CASE_WRITE and blocks mutation if permission denied")
    void createTestCase_enforcesPermission() {
        CreateTestCaseRequest request = new CreateTestCaseRequest("LoginTest", "Desc", List.of(), List.of());

        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

        assertThatThrownBy(() -> testCaseService.createTestCase(projectId, request))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Access denied");

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verifyNoInteractions(filesystemService);
        verifyNoInteractions(gitRepositoryService);
    }

    @Test
    @DisplayName("createTestCase: Succeeds and saves test case when TEST_CASE_WRITE granted")
    void createTestCase_successWhenAuthorized() {
        mockProjectExists();
        CreateTestCaseRequest request = new CreateTestCaseRequest("LoginTest", "Desc", List.of(), List.of());
        when(filesystemService.listAllTestCases(projectPath)).thenReturn(Collections.emptyList());

        TestCaseResponse response = testCaseService.createTestCase(projectId, request);

        assertThat(response).isNotNull();
        assertThat(response.getName()).isEqualTo("LoginTest");
        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verify(gitRepositoryService).executeGuardedMutation(eq(projectPath), any(), any(), eq(null), any());
    }

    @Test
    @DisplayName("listTestCases: Enforces TEST_CASE_READ and blocks access if permission denied")
    void listTestCases_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_READ);

        assertThatThrownBy(() -> testCaseService.listTestCases(projectId, null, null))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("listTestCases: Returns test cases when TEST_CASE_READ granted")
    void listTestCases_successWhenAuthorized() {
        mockProjectExists();
        when(filesystemService.listAllTestCases(projectPath)).thenReturn(Collections.emptyList());
        when(objectFilesystemService.getObjectsDirectory(projectPath)).thenReturn(projectPath.resolve("objects"));
        when(objectFilesystemService.readAllObjects(any())).thenReturn(Collections.emptyList());

        List<TestCaseSummaryResponse> list = testCaseService.listTestCases(projectId, null, null);

        assertThat(list).isNotNull();
        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
    }

    @Test
    @DisplayName("getTestCase: Enforces TEST_CASE_READ and blocks access if permission denied")
    void getTestCase_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_READ);

        assertThatThrownBy(() -> testCaseService.getTestCase(projectId, testCaseId))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("getTestCase: Throws TestCaseNotFoundException when test case does not exist in target project (IDOR prevention)")
    void getTestCase_throwsNotFoundWhenNotInProject() {
        mockProjectExists();
        when(filesystemService.readTestCase(projectPath, testCaseId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> testCaseService.getTestCase(projectId, testCaseId))
                .isInstanceOf(TestCaseNotFoundException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_READ);
    }

    @Test
    @DisplayName("updateTestCase: Enforces TEST_CASE_WRITE and blocks mutation if permission denied")
    void updateTestCase_enforcesPermission() {
        UpdateTestCaseRequest request = new UpdateTestCaseRequest("UpdatedName", "Desc", List.of(), List.of());

        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

        assertThatThrownBy(() -> testCaseService.updateTestCase(projectId, testCaseId, request))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verifyNoInteractions(filesystemService);
        verifyNoInteractions(gitRepositoryService);
    }

    @Test
    @DisplayName("deleteTestCase: Enforces TEST_CASE_WRITE and blocks deletion if permission denied")
    void deleteTestCase_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

        assertThatThrownBy(() -> testCaseService.deleteTestCase(projectId, testCaseId))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verifyNoInteractions(filesystemService);
        verifyNoInteractions(gitRepositoryService);
    }

    @Test
    @DisplayName("duplicateTestCase: Enforces TEST_CASE_WRITE and blocks duplication if permission denied")
    void duplicateTestCase_enforcesPermission() {
        DuplicateTestCaseRequest request = new DuplicateTestCaseRequest("DuplicateName");

        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

        assertThatThrownBy(() -> testCaseService.duplicateTestCase(projectId, testCaseId, request))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("validateTestCase: Enforces TEST_CASE_WRITE and blocks validation if permission denied")
    void validateTestCase_enforcesPermission() {
        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

        assertThatThrownBy(() -> testCaseService.validateTestCase(projectId, testCaseId))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verifyNoInteractions(filesystemService);
    }

    @Test
    @DisplayName("validateDraft: Enforces TEST_CASE_WRITE and blocks validation if permission denied")
    void validateDraft_enforcesPermission() {
        UpdateTestCaseRequest request = new UpdateTestCaseRequest("DraftName", "Desc", List.of(), List.of());

        doThrow(new AccessDeniedException("Access denied")).when(securityService)
                .requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);

        assertThatThrownBy(() -> testCaseService.validateDraft(projectId, request))
                .isInstanceOf(AccessDeniedException.class);

        verify(securityService).requirePermission(projectId, ProjectPermission.TEST_CASE_WRITE);
        verifyNoInteractions(validationService);
    }
}
