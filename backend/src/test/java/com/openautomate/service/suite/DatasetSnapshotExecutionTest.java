package com.openautomate.service.suite;

import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.TestCase;
import com.openautomate.model.TestStep;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.*;
import com.openautomate.repository.DatasetExecutionSnapshotJpaRepository;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.DatasetVariableMappingJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.DatasetVariableMappingEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.data.format.DatasetFormatRegistry;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.git.GitRepositoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class DatasetSnapshotExecutionTest {

    @TempDir
    Path tempWorkspace;

    private ProjectRegistryService projectRegistryService;
    private TestSuiteService testSuiteService;
    private TestCaseFilesystemService testCaseFilesystemService;
    private ExecutionService executionService;
    private SuiteExecutionHistoryService historyService;
    private GitRepositoryService gitRepositoryService;
    private ProjectSecurityService securityService;
    private DatasetJpaRepository datasetRepository;
    private DatasetVariableMappingJpaRepository mappingRepository;
    private DatasetExecutionSnapshotJpaRepository snapshotRepository;
    private SuiteExecutionService suiteExecutionService;

    private final String projectId = "proj-snap";
    private final String suiteId = "suite-snap";
    private Path projectDataDir;

    @BeforeEach
    void setUp() throws IOException {
        projectRegistryService = mock(ProjectRegistryService.class);
        testSuiteService = mock(TestSuiteService.class);
        testCaseFilesystemService = mock(TestCaseFilesystemService.class);
        executionService = mock(ExecutionService.class);
        historyService = mock(SuiteExecutionHistoryService.class);
        gitRepositoryService = mock(GitRepositoryService.class);
        securityService = mock(ProjectSecurityService.class);
        datasetRepository = mock(DatasetJpaRepository.class);
        mappingRepository = mock(DatasetVariableMappingJpaRepository.class);
        snapshotRepository = mock(DatasetExecutionSnapshotJpaRepository.class);

        when(gitRepositoryService.getProjectLock(any(Path.class))).thenReturn(new ReentrantLock());

        suiteExecutionService = new SuiteExecutionService(
                projectRegistryService,
                testSuiteService,
                testCaseFilesystemService,
                executionService,
                historyService,
                gitRepositoryService,
                null,
                securityService,
                null,
                null,
                null,
                null,
                new VariableInterpolator()
        );
        suiteExecutionService.setDatasetRepository(datasetRepository);
        suiteExecutionService.setMappingRepository(mappingRepository);
        suiteExecutionService.setSnapshotRepository(snapshotRepository);
        suiteExecutionService.setDatasetFormatRegistry(new DatasetFormatRegistry());

        Project testProject = new Project();
        testProject.setId(projectId);
        testProject.setName("Snapshot Test Project");
        testProject.setPath(tempWorkspace.toString());
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(testProject));

        projectDataDir = tempWorkspace.resolve("data");
        Files.createDirectories(projectDataDir);
    }

    @Test
    @DisplayName("Fails fast with durable FAILED status when required variable cannot be mapped")
    void testFailFastOnUnmappedVariable() throws IOException {
        // Test Case requires variable ${password} and ${username}
        TestCase tc = new TestCase();
        tc.setId("tc-1");
        tc.setName("Login Test");
        TestStep step = new TestStep();
        step.setId("s1");
        step.setAction(ActionType.SET_TEXT);
        step.setParameters(Map.of("text", "${username}", "secret", "${unmappedVar}"));
        tc.setSteps(List.of(step));

        when(testCaseFilesystemService.readTestCase(any(), eq("tc-1"))).thenReturn(Optional.of(tc));

        // Dataset only has 'username' column
        Path csvFile = projectDataDir.resolve("users.csv");
        Files.writeString(csvFile, "username\nadmin\n");

        DatasetEntity ds = new DatasetEntity();
        ds.setId("ds-1");
        ds.setProjectId(projectId);
        ds.setName("users.csv");
        ds.setFormat("CSV");
        ds.setStoragePath("data/users.csv");
        ds.setSha256Hash("dummy-hash");
        ds.setVersion(1);
        when(datasetRepository.findById("ds-1")).thenReturn(Optional.of(ds));

        TestSuite suite = new TestSuite();
        suite.setId(suiteId);
        suite.setName("Suite with missing variable mapping");
        TestSuiteTestCaseLink link = new TestSuiteTestCaseLink();
        link.setId("link-1");
        link.setTestCaseId("tc-1");
        link.setOrder(1);
        link.setDataProvider(new DataProviderConfig("ds-1")); // Tier 4 only, but 'unmappedVar' does not exist!
        suite.setTestCases(List.of(link));

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(any(), eq(suite))).thenReturn(new SuiteValidationResult(List.of()));

        assertThatThrownBy(() -> suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest()))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("Dataset mapping validation failed")
                .hasMessageContaining("unmappedVar");

        // Verify historyService recorded the failed execution with durable stop reason
        verify(historyService, atLeastOnce()).saveExecutionReport(any(), argThat(result ->
                result.getStatus() == SuiteExecutionStatus.FAILED &&
                result.getStopReason() != null &&
                result.getStopReason().contains("unmappedVar")
        ));

        // Zero workers dispatched!
        verifyNoInteractions(executionService);
    }

    @Test
    @DisplayName("Resolves 4-tier mapping precedence and captures snapshot")
    void test4TierMappingResolutionAndSnapshot() throws IOException {
        TestCase tc = new TestCase();
        tc.setId("tc-1");
        tc.setName("Param Test");
        TestStep step = new TestStep();
        step.setId("s1");
        step.setAction(ActionType.SET_TEXT);
        step.setParameters(Map.of("u", "${user}", "p", "${pass}", "r", "${role}"));
        tc.setSteps(List.of(step));

        when(testCaseFilesystemService.readTestCase(any(), eq("tc-1"))).thenReturn(Optional.of(tc));

        // Dataset has columns: col_u, col_p, role
        Path csvFile = projectDataDir.resolve("users.csv");
        Files.writeString(csvFile, "col_u,col_p,role\nadmin,secret123,ADMIN\n");

        DatasetEntity ds = new DatasetEntity();
        ds.setId("ds-1");
        ds.setProjectId(projectId);
        ds.setName("users.csv");
        ds.setFormat("CSV");
        ds.setStoragePath("data/users.csv");
        ds.setSha256Hash("hash123");
        ds.setVersion(1);
        when(datasetRepository.findById("ds-1")).thenReturn(Optional.of(ds));

        // Tier 2: Named profile mapping 'pass' -> 'col_p'
        DatasetVariableMappingEntity namedMapping = new DatasetVariableMappingEntity();
        namedMapping.setId("map-1");
        namedMapping.setDatasetId("ds-1");
        namedMapping.setName("Profile 1");
        namedMapping.setMappingRules("{\"pass\":\"col_p\"}");
        when(mappingRepository.findById("map-1")).thenReturn(Optional.of(namedMapping));

        // Tier 1: Link-level override 'user' -> 'col_u'
        // Tier 4: Direct column match for 'role' -> 'role'
        TestSuite suite = new TestSuite();
        suite.setId(suiteId);
        suite.setName("Valid Data Suite");
        TestSuiteTestCaseLink link = new TestSuiteTestCaseLink();
        link.setId("link-1");
        link.setTestCaseId("tc-1");
        link.setOrder(1);

        DataProviderConfig dp = new DataProviderConfig("ds-1", "map-1", Map.of("user", "col_u"));
        link.setDataProvider(dp);
        suite.setTestCases(List.of(link));

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(any(), eq(suite))).thenReturn(new SuiteValidationResult(List.of()));

        when(snapshotRepository.insertOrReuseSnapshot(any(), any(), eq("ds-1"), eq("users.csv"), eq(1), eq("hash123"), eq("CSV"), eq(1), any(), any()))
                .thenReturn("snap-101");

        ExecutionResponse mockExecResponse = new ExecutionResponse();
        mockExecResponse.setExecutionId("exec-mock-1");
        mockExecResponse.setStatus(ExecutionStatus.PASSED);
        when(executionService.startExecution(any(), any(), any(), eq(true))).thenReturn(mockExecResponse);

        SuiteExecutionResponse response = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        assertThat(response).isNotNull();
        assertThat(response.getSuiteExecutionId()).isNotBlank();

        // Verify snapshot was created / reused with snapshotRepository
        verify(snapshotRepository).insertOrReuseSnapshot(any(), eq(response.getSuiteExecutionId()), eq("ds-1"), eq("users.csv"), eq(1), eq("hash123"), eq("CSV"), eq(1), any(), any());
    }
}
