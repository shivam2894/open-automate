package com.openautomate.persistence;

import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.*;
import com.openautomate.model.suite.*;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.execution.ExecutionReportFilesystemService;
import com.openautomate.service.suite.SuiteExecutionHistoryService;
import com.openautomate.exception.ProjectNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class PostgreSqlOperationalPersistenceIntegrationTest {

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private ExecutionReportFilesystemService executionPersistenceService;

    @Autowired
    private SuiteExecutionHistoryService suiteExecutionHistoryService;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @Autowired
    private ExecutionArtifactJpaRepository executionArtifactRepository;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    private Project testProject;
    private com.openautomate.repository.entity.UserEntity testUser;

    @BeforeEach
    void setUp() {
        // Clean test database tables before each test
        executionArtifactRepository.deleteAll();
        executionRepository.deleteAllInBatch();
        suiteExecutionRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();

        testUser = new com.openautomate.repository.entity.UserEntity("persistence@test.local", "hash", "Persistence User");
        testUser = userRepository.saveAndFlush(testUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        testUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);

        // Create a standard test project in PostgreSQL
        testProject = new Project(
                "proj-" + UUID.randomUUID(),
                "Integration Test Project",
                "Project for Stage 8B PostgreSQL testing",
                ProjectType.WEB,
                "/tmp/openautomate-test/" + UUID.randomUUID(),
                Instant.now(),
                Instant.now(),
                testUser.getId()
        );
        testProject = projectRegistryService.save(testProject);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        executionArtifactRepository.deleteAll();
        executionRepository.deleteAllInBatch();
        suiteExecutionRepository.deleteAll();
        projectRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("Project metadata persists to PostgreSQL and survives fresh repository queries")
    void shouldPersistAndRetrieveProjectMetadata() {
        Optional<Project> retrieved = projectRegistryService.findById(testProject.getId());
        assertThat(retrieved).isPresent();
        assertThat(retrieved.get().getName()).isEqualTo("Integration Test Project");
        assertThat(retrieved.get().getProjectType()).isEqualTo(ProjectType.WEB);

        // Update project description
        testProject.setDescription("Updated description in PostgreSQL");
        projectRegistryService.save(testProject);

        Optional<Project> updated = projectRegistryService.findById(testProject.getId());
        assertThat(updated).isPresent();
        assertThat(updated.get().getDescription()).isEqualTo("Updated description in PostgreSQL");
    }

    @Test
    @DisplayName("Execution record with steps, locator attempts, and artifacts persists to PostgreSQL")
    void shouldPersistExecutionWithStepsAndArtifacts() {
        String executionId = "exec-" + UUID.randomUUID();
        ExecutionResult result = new ExecutionResult(
                executionId,
                testProject.getId(),
                "tc-101",
                "Login Test Case"
        );
        result.setStatus(ExecutionStatus.FAILED);
        result.setDurationMs(3450);
        result.setTotalSteps(3);
        result.setFailedStepIndex(2);
        result.setErrorMessage("Step 2 failed: button not found");

        // Failure details with locator cascade attempts
        StepFailureDetails failureDetails = new StepFailureDetails();
        failureDetails.setErrorCategory("LOCATOR_RESOLUTION_FAILED");
        failureDetails.setMessage("Element not found");
        failureDetails.setTargetObjectId("obj-btn-login");
        failureDetails.setTargetObjectName("LoginButton");
        failureDetails.getLocatorAttempts().add(new LocatorAttempt(1, "ID", "btn-login", "FAILED", "Timeout waiting for element"));
        failureDetails.getLocatorAttempts().add(new LocatorAttempt(2, "XPATH", "//button[@id='login']", "FAILED", "Not visible in DOM"));
        result.setFailureDetails(failureDetails);

        // Step results
        StepExecutionResult step1 = new StepExecutionResult("s1", 1, "Open URL", ActionType.OPEN_URL);
        step1.setStatus(StepExecutionStatus.PASSED);
        step1.setDurationMs(1200);
        result.getStepResults().add(step1);

        StepExecutionResult step2 = new StepExecutionResult("s2", 2, "Click Login", ActionType.CLICK);
        step2.setStatus(StepExecutionStatus.FAILED);
        step2.setDurationMs(2250);
        step2.setErrorMessage("Element not found");
        step2.setFailureDetails(failureDetails);
        result.getStepResults().add(step2);

        // Artifacts
        ScreenshotArtifact screenshot = new ScreenshotArtifact(
                "sc-1",
                2,
                ScreenshotPhase.FAILURE,
                "step_2_failure.png",
                "screenshots/step_2_failure.png",
                Instant.now(),
                45120L
        );
        result.getScreenshots().add(screenshot);

        TraceArtifact trace = new TraceArtifact(
                "trace.zip",
                "traces/trace.zip",
                TraceCaptureStatus.RECORDED,
                Instant.now(),
                184860L
        );
        result.setTraceArtifact(trace);

        // Persist to PostgreSQL
        executionPersistenceService.saveExecutionReport(Path.of(testProject.getPath()), result);

        // Simulate application restart by clearing in-memory cache
        executionPersistenceService.clearCache();

        // Retrieve from PostgreSQL
        ExecutionResult persisted = executionPersistenceService.getExecution(
                Path.of(testProject.getPath()),
                testProject.getId(),
                executionId
        );

        assertThat(persisted).isNotNull();
        assertThat(persisted.getExecutionId()).isEqualTo(executionId);
        assertThat(persisted.getStatus()).isEqualTo(ExecutionStatus.FAILED);
        assertThat(persisted.getTestCaseName()).isEqualTo("Login Test Case");
        assertThat(persisted.getStepResults()).hasSize(2);
        assertThat(persisted.getStepResults().get(1).getFailureDetails()).isNotNull();
        assertThat(persisted.getStepResults().get(1).getFailureDetails().getLocatorAttempts()).hasSize(2);
        assertThat(persisted.getStepResults().get(1).getFailureDetails().getLocatorAttempts().get(0).getStrategy()).isEqualTo("ID");
        assertThat(persisted.getStepResults().get(1).getFailureDetails().getLocatorAttempts().get(1).getStrategy()).isEqualTo("XPATH");
        assertThat(persisted.getScreenshots()).hasSize(1);
        assertThat(persisted.getScreenshots().get(0).getFilename()).isEqualTo("step_2_failure.png");
        assertThat(persisted.getTraceArtifact()).isNotNull();
        assertThat(persisted.getTraceArtifact().getFileSizeBytes()).isEqualTo(184860L);

        // Verify artifact records directly in PostgreSQL execution_artifacts table
        List<ExecutionArtifactEntity> artifactEntities = executionArtifactRepository.findByExecutionId(executionId);
        assertThat(artifactEntities).isNotEmpty();
        for (ExecutionArtifactEntity entity : artifactEntities) {
            assertThat(entity.getExecution().getId()).isEqualTo(executionId);
            assertThat(entity.getStorageKey()).isNotBlank();
            assertThat(entity.getContentType()).isNotBlank();
            assertThat(entity.getFileSizeBytes()).isGreaterThan(0L);
        }
    }

    @Test
    @DisplayName("Suite execution history and test case links persist to PostgreSQL")
    void shouldPersistSuiteExecutionHistory() {
        String suiteExecutionId = "sexec-" + UUID.randomUUID();
        SuiteExecutionResult suiteResult = new SuiteExecutionResult(
                suiteExecutionId,
                testProject.getId(),
                "suite-smoke",
                "Smoke Test Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        suiteResult.setStatus(SuiteExecutionStatus.PASSED);
        suiteResult.setDurationMs(8500);
        suiteResult.setTotalTestCases(2);
        suiteResult.setPassedCount(2);

        TestCaseExecutionSummary tc1 = new TestCaseExecutionSummary(1, "tc-1", "Test Case 1");
        tc1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc1.setDurationMs(4000);
        suiteResult.getTestCaseResults().add(tc1);

        TestCaseExecutionSummary tc2 = new TestCaseExecutionSummary(2, "tc-2", "Test Case 2");
        tc2.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc2.setDurationMs(4500);
        suiteResult.getTestCaseResults().add(tc2);

        // Persist to PostgreSQL
        suiteExecutionHistoryService.saveExecutionReport(Path.of(testProject.getPath()), suiteResult);

        // Simulate application restart by clearing in-memory cache
        suiteExecutionHistoryService.clearCache();

        // Retrieve from PostgreSQL
        SuiteExecutionResult retrieved = suiteExecutionHistoryService.getExecution(
                Path.of(testProject.getPath()),
                testProject.getId(),
                suiteExecutionId
        );

        assertThat(retrieved).isNotNull();
        assertThat(retrieved.getSuiteExecutionId()).isEqualTo(suiteExecutionId);
        assertThat(retrieved.getStatus()).isEqualTo(SuiteExecutionStatus.PASSED);
        assertThat(retrieved.getTestCaseResults()).hasSize(2);
        assertThat(retrieved.getTestCaseResults().get(0).getTestCaseName()).isEqualTo("Test Case 1");
    }

    @Test
    @DisplayName("Execution persistence rolls back cleanly when project reference is invalid")
    void shouldRollbackExecutionTransactionWhenForeignKeyViolationOccurs() {
        String nonexistentProjectId = "proj-" + UUID.randomUUID();
        String executionId = "exec-rollback-test";
        ExecutionResult result = new ExecutionResult(
                executionId,
                nonexistentProjectId,
                "tc-1",
                "Nonexistent Project Run"
        );
        result.setStatus(ExecutionStatus.PASSED);

        StepExecutionResult step1 = new StepExecutionResult("s1", 1, "Open URL", ActionType.OPEN_URL);
        result.getStepResults().add(step1);

        assertThatThrownBy(() -> executionPersistenceService.saveExecutionReport(Path.of("/tmp/nonexistent"), result))
                .isInstanceOf(ProjectNotFoundException.class);

        // Verify transaction rolled back: nothing was committed to PostgreSQL
        assertThat(executionRepository.findById(executionId)).isEmpty();
    }

    @Test
    @DisplayName("Duplicate execution ID prevents accidental overwrite or duplicate row insertion")
    void shouldHandleDuplicateExecutionIdDeterministically() {
        String executionId = "exec-duplicate-test";
        ExecutionResult r1 = new ExecutionResult(executionId, testProject.getId(), "tc-1", "Original Run");
        r1.setStatus(ExecutionStatus.PASSED);
        executionPersistenceService.saveExecutionReport(Path.of(testProject.getPath()), r1);

        assertThat(executionRepository.count()).isEqualTo(1);

        // Saving again with same execution ID updates existing row rather than inserting duplicate
        ExecutionResult r2 = new ExecutionResult(executionId, testProject.getId(), "tc-1", "Updated Run");
        r2.setStatus(ExecutionStatus.FAILED);
        executionPersistenceService.saveExecutionReport(Path.of(testProject.getPath()), r2);

        assertThat(executionRepository.count()).isEqualTo(1);
        ExecutionResult retrieved = executionPersistenceService.getExecution(Path.of(testProject.getPath()), testProject.getId(), executionId);
        assertThat(retrieved.getStatus()).isEqualTo(ExecutionStatus.FAILED);
    }
}
