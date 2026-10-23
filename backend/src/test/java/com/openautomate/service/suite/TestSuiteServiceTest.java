package com.openautomate.service.suite;

import com.openautomate.dto.suite.*;
import com.openautomate.exception.TestSuiteConflictException;
import com.openautomate.exception.TestSuiteNotFoundException;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.*;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteValidationResult;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.model.suite.TestSuiteTestCaseLink;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.TestCaseValidationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TestSuiteServiceTest {

    @Mock
    private ProjectRegistryService registryService;
    @Mock
    private TestSuiteFilesystemService filesystemService;
    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;
    @Mock
    private ObjectRepositoryFilesystemService objectFilesystemService;
    @Mock
    private TestCaseValidationService testCaseValidationService;
    @Mock
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    private TestSuiteService suiteService;

    private final String projectId = "proj-123";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("TestProject");
        suiteService = new TestSuiteService(
                registryService,
                filesystemService,
                testCaseFilesystemService,
                objectFilesystemService,
                testCaseValidationService,
                securityService
        );

        Project project = new Project(projectId, "Test Project", "desc", ProjectType.WEB, projectPath.toString(), Instant.now(), Instant.now());
        lenient().when(registryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @Test
    void shouldCreateTestSuiteSuccessfully() {
        CreateTestSuiteRequest req = new CreateTestSuiteRequest(
                "Smoke Suite",
                "Primary smoke test suite",
                List.of("smoke"),
                FailurePolicy.STOP_ON_FAILURE,
                List.of("tc-1", "tc-2")
        );

        when(filesystemService.listAllTestSuites(projectPath)).thenReturn(List.of());
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "TC One", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2"))
                .thenReturn(Optional.of(new TestCase("tc-2", "TC Two", null, null, null, null, null)));

        TestSuiteResponse response = suiteService.createTestSuite(projectId, req);

        assertThat(response).isNotNull();
        assertThat(response.getName()).isEqualTo("Smoke Suite");
        assertThat(response.getFailurePolicy()).isEqualTo(FailurePolicy.STOP_ON_FAILURE);
        assertThat(response.getTestCases()).hasSize(2);
        assertThat(response.getTestCases().get(0).getTestCaseName()).isEqualTo("TC One");
        assertThat(response.getTestCases().get(1).getTestCaseName()).isEqualTo("TC Two");

        verify(filesystemService).saveTestSuite(eq(projectPath), any(TestSuite.class));
    }

    @Test
    void shouldRejectDuplicateSuiteName() {
        CreateTestSuiteRequest req = new CreateTestSuiteRequest(
                "Existing Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                null
        );

        TestSuite existing = new TestSuite("suite-1", "Existing Suite", null, null, FailurePolicy.CONTINUE_ON_FAILURE, null, null, null);
        when(filesystemService.listAllTestSuites(projectPath)).thenReturn(List.of(existing));

        assertThatThrownBy(() -> suiteService.createTestSuite(projectId, req))
                .isInstanceOf(TestSuiteConflictException.class)
                .hasMessageContaining("A test suite with name 'Existing Suite' already exists");
    }

    @Test
    void shouldRejectDuplicateTestCaseReferenceInSuite() {
        CreateTestSuiteRequest req = new CreateTestSuiteRequest(
                "Invalid Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of("tc-1", "tc-1") // duplicate!
        );

        when(filesystemService.listAllTestSuites(projectPath)).thenReturn(List.of());
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "TC One", null, null, null, null, null)));

        assertThatThrownBy(() -> suiteService.createTestSuite(projectId, req))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("Duplicate test case reference in suite: tc-1");
    }

    @Test
    void shouldDuplicateSuiteWithCopySuffix() {
        TestSuite original = new TestSuite(
                "suite-orig",
                "Smoke Suite",
                "Orig desc",
                List.of("smoke"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(new TestSuiteTestCaseLink("l1", "tc-1", 1)),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(filesystemService.readTestSuite(projectPath, "suite-orig")).thenReturn(Optional.of(original));
        when(filesystemService.listAllTestSuites(projectPath)).thenReturn(List.of(original));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1"))
                .thenReturn(Optional.of(new TestCase("tc-1", "Login", null, null, null, null, null)));

        TestSuiteResponse dup = suiteService.duplicateTestSuite(projectId, "suite-orig");

        assertThat(dup.getName()).isEqualTo("Smoke Suite (Copy)");
        assertThat(dup.getId()).isNotEqualTo("suite-orig");
        assertThat(dup.getTestCases()).hasSize(1);

        verify(filesystemService).saveTestSuite(eq(projectPath), any(TestSuite.class));
    }

    @Test
    void shouldReorderTestCasesPreservingOrder() {
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l-1", "tc-1", 1);
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l-2", "tc-2", 2);
        TestSuite suite = new TestSuite(
                "suite-reorder",
                "Reorder Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(link1, link2),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(filesystemService.readTestSuite(projectPath, "suite-reorder")).thenReturn(Optional.of(suite));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-1")).thenReturn(Optional.of(new TestCase("tc-1", "One", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-2")).thenReturn(Optional.of(new TestCase("tc-2", "Two", null, null, null, null, null)));

        // Reorder: link2 first, then link1
        ReorderTestCasesRequest request = new ReorderTestCasesRequest(List.of("l-2", "l-1"));
        TestSuiteResponse response = suiteService.reorderTestCases(projectId, "suite-reorder", request);

        assertThat(response.getTestCases()).hasSize(2);
        assertThat(response.getTestCases().get(0).getId()).isEqualTo("l-2");
        assertThat(response.getTestCases().get(0).getOrder()).isEqualTo(1);
        assertThat(response.getTestCases().get(1).getId()).isEqualTo("l-1");
        assertThat(response.getTestCases().get(1).getOrder()).isEqualTo(2);

        verify(filesystemService).saveTestSuite(eq(projectPath), any(TestSuite.class));
    }

    @Test
    void shouldValidateSuiteAndDetectMissingTestCase() {
        TestSuiteTestCaseLink link = new TestSuiteTestCaseLink("l-missing", "non-existent-tc", 1);
        TestSuite suite = new TestSuite(
                "suite-val",
                "Val Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(link),
                null,
                null
        );

        when(filesystemService.readTestSuite(projectPath, "suite-val")).thenReturn(Optional.of(suite));
        when(objectFilesystemService.getObjectsDirectory(projectPath)).thenReturn(projectPath.resolve("objects"));
        when(objectFilesystemService.readAllObjects(any())).thenReturn(List.of());
        when(testCaseFilesystemService.readTestCase(projectPath, "non-existent-tc")).thenReturn(Optional.empty());

        SuiteValidationResult result = suiteService.validateSuite(projectId, "suite-val");

        assertThat(result.isValid()).isFalse();
        assertThat(result.getErrorCount()).isGreaterThanOrEqualTo(1);
        assertThat(result.getIssues()).anyMatch(i -> i.getMessage().contains("does not exist"));
    }

    @Test
    void shouldDeleteSuiteSafely() {
        TestSuite suite = new TestSuite("suite-del", "Delete Suite", null, null, FailurePolicy.CONTINUE_ON_FAILURE, null, null, null);
        when(filesystemService.readTestSuite(projectPath, "suite-del")).thenReturn(Optional.of(suite));
        when(filesystemService.deleteTestSuite(projectPath, "suite-del")).thenReturn(true);

        suiteService.deleteTestSuite(projectId, "suite-del");

        verify(filesystemService).deleteTestSuite(projectPath, "suite-del");
    }
}
