package com.openautomate.service.suite;

import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.UpdateTestSuiteRequest;
import com.openautomate.exception.TestSuiteValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.TestCase;
import com.openautomate.model.suite.*;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.TestCaseFilesystemService;
import com.openautomate.service.TestCaseValidationService;
import com.openautomate.service.execution.ExecutionService;
import com.openautomate.service.execution.OpenAutomateConcurrencyGatekeeper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ParallelSuiteExecutionValidationTest {

    @Mock
    private ProjectRegistryService projectRegistryService;
    @Mock
    private TestSuiteFilesystemService testSuiteFilesystemService;
    @Mock
    private TestCaseFilesystemService testCaseFilesystemService;
    @Mock
    private ExecutionService executionService;
    @Mock
    private com.openautomate.service.auth.ProjectSecurityService securityService;
    @Mock
    private com.openautomate.service.ObjectRepositoryFilesystemService objectFilesystemService;
    @Mock
    private TestCaseValidationService testCaseValidationService;

    private TestSuiteService testSuiteService;
    private SuiteExecutionHistoryService historyService;
    private SuiteExecutionService suiteExecutionService;
    private OpenAutomateConcurrencyGatekeeper gatekeeper;

    private final String projectId = "proj-val";
    private final String suiteId = "suite-val";
    private Path projectPath;

    @BeforeEach
    void setUp(@TempDir Path tempDir) {
        projectPath = tempDir.resolve("ValProject");

        Project project = new Project(projectId, "Validation Project", "desc", ProjectType.WEB, projectPath.toString(), java.time.Instant.now(), java.time.Instant.now());
        lenient().when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        lenient().when(testCaseValidationService.validate(any(), any())).thenReturn(new com.openautomate.model.TestCaseValidationResult(List.of()));

        testSuiteService = new TestSuiteService(
                projectRegistryService,
                testSuiteFilesystemService,
                testCaseFilesystemService,
                objectFilesystemService,
                testCaseValidationService,
                securityService
        );

        historyService = new SuiteExecutionHistoryService();
        gatekeeper = new OpenAutomateConcurrencyGatekeeper(16, 8);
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
                gatekeeper
        );
    }

    @Test
    void testValidateSuiteDefinitionRejectsInvalidParallelWorkers() {
        TestSuite suiteLow = new TestSuite("Low", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, 0);
        suiteLow.setTestCases(List.of(new TestSuiteTestCaseLink(1, "tc-1")));
        SuiteValidationResult resLow = testSuiteService.validateSuiteDefinition(projectPath, suiteLow);
        assertThat(resLow.isValid()).isFalse();
        assertThat(resLow.getIssues()).anyMatch(i -> i.getField().equals("parallelWorkers") && i.getMessage().contains("between 1 and 8"));

        TestSuite suiteHigh = new TestSuite("High", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, 9);
        suiteHigh.setTestCases(List.of(new TestSuiteTestCaseLink(1, "tc-1")));
        SuiteValidationResult resHigh = testSuiteService.validateSuiteDefinition(projectPath, suiteHigh);
        assertThat(resHigh.isValid()).isFalse();
        assertThat(resHigh.getIssues()).anyMatch(i -> i.getField().equals("parallelWorkers") && i.getMessage().contains("between 1 and 8"));
    }

    @Test
    void testValidateSuiteDefinitionRejectsSharedSessionWithParallelWorkers() {
        TestSuite suiteIncompatible = new TestSuite("Incompatible", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.SHARED_SESSION, 4);
        suiteIncompatible.setTestCases(List.of(new TestSuiteTestCaseLink(1, "tc-1")));
        SuiteValidationResult res = testSuiteService.validateSuiteDefinition(projectPath, suiteIncompatible);
        assertThat(res.isValid()).isFalse();
        assertThat(res.getIssues()).anyMatch(i -> (i.getField().equals("browserMode") || i.getField().equals("parallelWorkers"))
                && i.getMessage().contains("SHARED_SESSION"));
    }

    @Test
    void testStartSuiteExecutionRejectsInvalidWorkers() {
        TestSuite validSuite = new TestSuite("Valid", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, 1);
        validSuite.setId(suiteId);
        validSuite.setTestCases(List.of(new TestSuiteTestCaseLink(1, "tc-1")));

        TestCase tc = new TestCase();
        tc.setId("tc-1");
        tc.setName("TC 1");
        when(testCaseFilesystemService.readTestCase(any(), eq("tc-1"))).thenReturn(Optional.of(tc));
        when(testSuiteFilesystemService.readTestSuite(any(), eq(suiteId))).thenReturn(Optional.of(validSuite));

        StartSuiteExecutionRequest reqInvalid = new StartSuiteExecutionRequest();
        reqInvalid.setParallelWorkers(10);

        assertThatThrownBy(() -> suiteExecutionService.startSuiteExecution(projectId, suiteId, reqInvalid))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("parallelWorkers must be between 1 and 8");
    }

    @Test
    void testStartSuiteExecutionRejectsSharedSessionWithParallelWorkers() {
        TestSuite validSuite = new TestSuite("Valid", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, 1);
        validSuite.setId(suiteId);
        validSuite.setTestCases(List.of(new TestSuiteTestCaseLink(1, "tc-1")));

        TestCase tc = new TestCase();
        tc.setId("tc-1");
        tc.setName("TC 1");
        when(testCaseFilesystemService.readTestCase(any(), eq("tc-1"))).thenReturn(Optional.of(tc));
        when(testSuiteFilesystemService.readTestSuite(any(), eq(suiteId))).thenReturn(Optional.of(validSuite));

        StartSuiteExecutionRequest reqIncompatible = new StartSuiteExecutionRequest();
        reqIncompatible.setBrowserMode(SuiteBrowserMode.SHARED_SESSION);
        reqIncompatible.setParallelWorkers(3);

        assertThatThrownBy(() -> suiteExecutionService.startSuiteExecution(projectId, suiteId, reqIncompatible))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("SHARED_SESSION is incompatible with parallelWorkers > 1");
    }

    @Test
    void testStartSuiteExecutionRejectsWorkersExceedingProjectLimit() {
        TestSuite validSuite = new TestSuite("Valid", FailurePolicy.CONTINUE_ON_FAILURE, SuiteBrowserMode.ISOLATED, 1);
        validSuite.setId(suiteId);
        validSuite.setTestCases(List.of(new TestSuiteTestCaseLink(1, "tc-1")));

        TestCase tc = new TestCase();
        tc.setId("tc-1");
        tc.setName("TC 1");
        when(testCaseFilesystemService.readTestCase(any(), eq("tc-1"))).thenReturn(Optional.of(tc));
        when(testSuiteFilesystemService.readTestSuite(any(), eq(suiteId))).thenReturn(Optional.of(validSuite));

        // Create gatekeeper with project limit 4
        OpenAutomateConcurrencyGatekeeper strictGatekeeper = new OpenAutomateConcurrencyGatekeeper(16, 4);
        SuiteExecutionService strictService = new SuiteExecutionService(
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
                strictGatekeeper
        );

        StartSuiteExecutionRequest req = new StartSuiteExecutionRequest();
        req.setParallelWorkers(6);

        assertThatThrownBy(() -> strictService.startSuiteExecution(projectId, suiteId, req))
                .isInstanceOf(TestSuiteValidationException.class)
                .hasMessageContaining("exceeds project concurrency limit (4)");

        strictGatekeeper.shutdown();
    }
}
