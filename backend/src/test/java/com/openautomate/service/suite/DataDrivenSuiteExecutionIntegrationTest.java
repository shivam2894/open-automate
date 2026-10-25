package com.openautomate.service.suite;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.data.DataProviderType;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.*;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.data.ProjectDataFileReader;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.ExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DataDrivenSuiteExecutionIntegrationTest {

    @Mock
    private ProjectRegistryService projectRegistryService;
    @Mock
    private TestSuiteService testSuiteService;
    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;
    @Mock
    private ExecutionService executionService;
    @Mock
    private ProjectSecurityService securityService;
    @Mock
    private com.openautomate.repository.DatasetJpaRepository datasetRepository;

    private SuiteExecutionHistoryService historyService;
    private ProjectDataFileReader dataFileReader;
    private VariableInterpolator variableInterpolator;
    private SuiteExecutionService suiteExecutionService;

    private final String projectId = "proj-dd";
    private final String suiteId = "suite-dd";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("DataDrivenProject");
        historyService = new SuiteExecutionHistoryService();
        dataFileReader = new ProjectDataFileReader(null, new ObjectMapper());
        variableInterpolator = new VariableInterpolator();

        suiteExecutionService = new SuiteExecutionService(
                projectRegistryService,
                testSuiteService,
                testCaseFilesystemService,
                executionService,
                historyService,
                null,
                null,
                securityService,
                null,
                null,
                null,
                dataFileReader,
                variableInterpolator
        );
        suiteExecutionService.setDatasetRepository(datasetRepository);
        suiteExecutionService.setDatasetFormatRegistry(new com.openautomate.service.data.format.DatasetFormatRegistry());

        Project project = new Project(projectId, "Data Driven Project", "desc", ProjectType.WEB, projectPath.toString(), Instant.now(), Instant.now());
        lenient().when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
    }

    @Test
    @DisplayName("Expands test case with CSV dataset into multiple iterations and interpolates variables")
    void testDataDrivenSuiteExecutionExpansion() throws IOException {
        Files.createDirectories(projectPath.resolve("data"));
        Path csvFile = projectPath.resolve("data/credentials.csv");
        String csvContent = "username,password\n" +
                "alice,secret123\n" +
                "bob,pass456\n";
        Files.writeString(csvFile, csvContent);

        com.openautomate.repository.entity.DatasetEntity ds1 = new com.openautomate.repository.entity.DatasetEntity();
        ds1.setId("ds-credentials");
        ds1.setProjectId(projectId);
        ds1.setName("credentials.csv");
        ds1.setFormat("CSV");
        ds1.setStoragePath("data/credentials.csv");
        ds1.setSha256Hash("hash-cred");
        ds1.setVersion(1);
        lenient().when(datasetRepository.findById("ds-credentials")).thenReturn(Optional.of(ds1));

        // 1. Standard test case link
        TestSuiteTestCaseLink link1 = new TestSuiteTestCaseLink("l1", "tc-setup", 1);

        // 2. Data-driven test case link
        TestSuiteTestCaseLink link2 = new TestSuiteTestCaseLink("l2", "tc-login", 2);
        DataProviderConfig config = new DataProviderConfig("ds-credentials");
        link2.setDataProvider(config);

        TestSuite suite = new TestSuite(
                suiteId,
                "Data Driven Suite",
                null,
                null,
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(link1, link2),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));

        when(testCaseFilesystemService.readTestCase(projectPath, "tc-setup"))
                .thenReturn(Optional.of(new TestCase("tc-setup", "Setup Environment", null, null, null, null, null)));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-login"))
                .thenReturn(Optional.of(new TestCase("tc-login", "Login Flow", null, null, null, null, null)));

        ExecutionResponse passedResp = new ExecutionResponse();
        passedResp.setStatus(ExecutionStatus.PASSED);
        passedResp.setDurationMs(150L);
        when(executionService.startExecution(eq(projectId), anyString(), any(ExecutionRequest.class), eq(true)))
                .thenReturn(passedResp);

        SuiteExecutionResponse response = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        assertThat(response).isNotNull();
        // 1 standard test case + 2 iterations of data-driven test case = 3 total tasks!
        assertThat(response.getTotalTestCases()).isEqualTo(3);

        await().atMost(5, TimeUnit.SECONDS).until(() -> {
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, response.getSuiteExecutionId());
            return res != null && res.getStatus() == SuiteExecutionStatus.PASSED;
        });

        ArgumentCaptor<ExecutionRequest> captor = ArgumentCaptor.forClass(ExecutionRequest.class);
        verify(executionService, times(3)).startExecution(eq(projectId), anyString(), captor.capture(), eq(true));

        List<ExecutionRequest> captured = captor.getAllValues();
        // Task 1: standard setup
        assertThat(captured.get(0).getDataIterationIndex()).isNull();
        assertThat(captured.get(0).getTotalIterations()).isNull();

        // Task 2: iteration 1 of 2
        assertThat(captured.get(1).getDataIterationIndex()).isEqualTo(1);
        assertThat(captured.get(1).getTotalIterations()).isEqualTo(2);
        assertThat(captured.get(1).getIterationVariables()).containsEntry("username", "alice").containsEntry("password", "secret123");
        assertThat(captured.get(1).getIterationDataSummary()).contains("\"username\":\"alice\"").contains("\"password\":\"[MASKED]\"");
        assertThat(captured.get(1).getIterationDataSummary()).doesNotContain("secret123");

        // Task 3: iteration 2 of 2
        assertThat(captured.get(2).getDataIterationIndex()).isEqualTo(2);
        assertThat(captured.get(2).getTotalIterations()).isEqualTo(2);
        assertThat(captured.get(2).getIterationVariables()).containsEntry("username", "bob").containsEntry("password", "pass456");
        assertThat(captured.get(2).getIterationDataSummary()).contains("\"username\":\"bob\"").contains("\"password\":\"[MASKED]\"");
        assertThat(captured.get(2).getIterationDataSummary()).doesNotContain("pass456");
    }

    @Test
    @DisplayName("Halts subsequent data-driven iterations when failure policy is STOP_ON_FAILURE")
    void testStopOnFailureStopsSubsequentIterations() throws IOException {
        Files.createDirectories(projectPath.resolve("data"));
        Path csvFile = projectPath.resolve("data/items.csv");
        String csvContent = "item\nitemA\nitemB\nitemC\n";
        Files.writeString(csvFile, csvContent);

        com.openautomate.repository.entity.DatasetEntity ds2 = new com.openautomate.repository.entity.DatasetEntity();
        ds2.setId("ds-items");
        ds2.setProjectId(projectId);
        ds2.setName("items.csv");
        ds2.setFormat("CSV");
        ds2.setStoragePath("data/items.csv");
        ds2.setSha256Hash("hash-items");
        ds2.setVersion(1);
        lenient().when(datasetRepository.findById("ds-items")).thenReturn(Optional.of(ds2));

        TestSuiteTestCaseLink link = new TestSuiteTestCaseLink("l1", "tc-item", 1);
        DataProviderConfig config = new DataProviderConfig("ds-items");
        link.setDataProvider(config);

        TestSuite suite = new TestSuite(
                suiteId,
                "Stop Suite",
                null,
                null,
                FailurePolicy.STOP_ON_FAILURE,
                List.of(link),
                Instant.now().toString(),
                Instant.now().toString()
        );

        when(testSuiteService.getTestSuiteEntity(projectId, suiteId)).thenReturn(suite);
        when(testSuiteService.validateSuiteDefinition(eq(projectPath), any(TestSuite.class)))
                .thenReturn(new SuiteValidationResult(List.of()));
        when(testCaseFilesystemService.readTestCase(projectPath, "tc-item"))
                .thenReturn(Optional.of(new TestCase("tc-item", "Process Item", null, null, null, null, null)));

        ExecutionResponse failResp = new ExecutionResponse();
        failResp.setStatus(ExecutionStatus.FAILED);
        failResp.setErrorMessage("Item processing failed");

        when(executionService.startExecution(eq(projectId), eq("tc-item"), any(ExecutionRequest.class), eq(true)))
                .thenReturn(failResp);

        SuiteExecutionResponse response = suiteExecutionService.startSuiteExecution(projectId, suiteId, new StartSuiteExecutionRequest());

        assertThat(response.getTotalTestCases()).isEqualTo(3);

        await().atMost(5, TimeUnit.SECONDS).until(() -> {
            SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, response.getSuiteExecutionId());
            return res != null && res.getStatus() == SuiteExecutionStatus.FAILED;
        });

        // Due to STOP_ON_FAILURE, only iteration 1 executed, iterations 2 & 3 were skipped (NOT_RUN)
        verify(executionService, times(1)).startExecution(eq(projectId), eq("tc-item"), any(ExecutionRequest.class), eq(true));

        SuiteExecutionResponse res = suiteExecutionService.getExecution(projectId, response.getSuiteExecutionId());
        assertThat(res.getFailedCount()).isEqualTo(1);
        assertThat(res.getNotRunCount()).isEqualTo(2);
        assertThat(res.getTestCaseResults().get(0).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.FAILED);
        assertThat(res.getTestCaseResults().get(1).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
        assertThat(res.getTestCaseResults().get(2).getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.NOT_RUN);
    }
}
