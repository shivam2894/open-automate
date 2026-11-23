package com.openautomate.service.execution;

import com.openautomate.model.ActionType;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.execution.*;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class ExecutionReportFilesystemServiceTest {

    @TempDir
    Path tempProjectDir;

    @Autowired
    private ArtifactStorageService storageService;

    @Autowired
    private ExecutionReportExporter reportExporter;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ProjectRegistryService registryService;

    @Autowired
    private com.openautomate.repository.UserJpaRepository userRepository;

    @Autowired
    private ExecutionReportFilesystemService filesystemService;

    private com.openautomate.repository.entity.UserEntity testUser;

    @BeforeEach
    void setUp() {
        executionRepository.deleteAllInBatch();
        registryService.clear();
        filesystemService.clearCache();

        userRepository.findByEmailIgnoreCase("exec-report@test.local").ifPresent(userRepository::delete);
        testUser = new com.openautomate.repository.entity.UserEntity("exec-report@test.local", "hash", "Exec Report User");
        testUser = userRepository.saveAndFlush(testUser);

        org.springframework.security.authentication.UsernamePasswordAuthenticationToken auth =
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                        testUser.getEmail(), null, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_USER")));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        org.springframework.security.core.context.SecurityContextHolder.clearContext();
        executionRepository.deleteAllInBatch();
        registryService.clear();
        if (testUser != null && testUser.getId() != null) {
            userRepository.delete(testUser);
        }
    }

    @Test
    @DisplayName("Saves execution report to PostgreSQL and exports files to disk, and recovers on restart")
    void testSaveAndRecoverAcrossRestart() {
        String projectId = "proj-101";
        registryService.save(new Project(projectId, "Test Project", "Desc", ProjectType.WEB, tempProjectDir.toString(), Instant.now(), Instant.now(), testUser.getId()));

        String executionId = "exec-restart-test";
        ExecutionResult result = new ExecutionResult(executionId, projectId, "tc-1", "Login Verification");
        result.setStatus(ExecutionStatus.PASSED);
        result.setDurationMs(1250);
        result.setStartTime(Instant.now().minusSeconds(2));
        result.setEndTime(Instant.now());
        result.setTotalSteps(1);

        StepExecutionResult step1 = new StepExecutionResult("s-1", 1, "Open Login URL", ActionType.OPEN_URL);
        step1.setStatus(StepExecutionStatus.PASSED);
        step1.setDurationMs(450);
        result.getStepResults().add(step1);

        result.setTraceArtifact(new TraceArtifact("trace.zip", "traces/trace.zip", TraceCaptureStatus.RECORDED, Instant.now(), 4096));

        // Save execution report
        filesystemService.saveExecutionReport(tempProjectDir, result);

        Path reportYaml = tempProjectDir.resolve("reports/executions/" + executionId + "/report.yaml");
        Path reportJson = tempProjectDir.resolve("reports/executions/" + executionId + "/report.json");
        Path reportHtml = tempProjectDir.resolve("reports/executions/" + executionId + "/report.html");

        assertThat(Files.exists(reportYaml)).isTrue();
        assertThat(Files.exists(reportJson)).isTrue();
        assertThat(Files.exists(reportHtml)).isTrue();

        // Simulate backend restart by clearing in-memory cache
        filesystemService.clearCache();

        ExecutionResult recovered = filesystemService.getExecution(tempProjectDir, projectId, executionId);
        assertThat(recovered).isNotNull();
        assertThat(recovered.getExecutionId()).isEqualTo(executionId);
        assertThat(recovered.getTestCaseName()).isEqualTo("Login Verification");
        assertThat(recovered.getStatus()).isEqualTo(ExecutionStatus.PASSED);
        assertThat(recovered.getStepResults()).hasSize(1);
        assertThat(recovered.getTraceArtifact()).isNotNull();
        assertThat(recovered.getTraceArtifact().getStatus()).isEqualTo(TraceCaptureStatus.RECORDED);

        // List executions should discover it from PostgreSQL
        List<ExecutionResult> history = filesystemService.listExecutions(tempProjectDir, projectId);
        assertThat(history).hasSize(1);
        assertThat(history.get(0).getExecutionId()).isEqualTo(executionId);
    }

    @Test
    @DisplayName("Saves and restores effective execution settings in PostgreSQL across restart")
    void testExecutionSettingsPersistence() {
        String projectId = "proj-102";
        registryService.save(new Project(projectId, "Settings Project", "Desc", ProjectType.WEB, tempProjectDir.toString(), Instant.now(), Instant.now(), testUser.getId()));

        String executionId = "exec-settings-test";
        ExecutionResult result = new ExecutionResult(executionId, projectId, "tc-2", "Settings Verification");
        result.setStatus(ExecutionStatus.PASSED);
        result.setScreenshotOnFailure(true);
        result.setScreenshotBeforeStep(true);
        result.setScreenshotAfterStep(false);
        result.setFullPageScreenshot(true);
        result.setTraceMode(TraceRecordingMode.ALL);

        filesystemService.saveExecutionReport(tempProjectDir, result);

        // Simulate backend restart by clearing in-memory cache
        filesystemService.clearCache();

        ExecutionResult loaded = filesystemService.getExecution(tempProjectDir, projectId, executionId);
        assertThat(loaded.getScreenshotOnFailure()).isTrue();
        assertThat(loaded.getScreenshotBeforeStep()).isTrue();
        assertThat(loaded.getScreenshotAfterStep()).isFalse();
        assertThat(loaded.getFullPageScreenshot()).isTrue();
        assertThat(loaded.getTraceMode()).isEqualTo(TraceRecordingMode.ALL);
    }

    @Test
    @DisplayName("Saves execution report with screenshots and loads screenshot artifact across restart")
    void testSaveAndRecoverScreenshotsAcrossRestart() throws Exception {
        String projectId = "proj-103";
        registryService.save(new Project(projectId, "Screenshot Project", "Desc", ProjectType.WEB, tempProjectDir.toString(), Instant.now(), Instant.now(), testUser.getId()));

        String executionId = "exec-screenshot-restart";
        ExecutionResult result = new ExecutionResult(executionId, projectId, "tc-3", "Screenshot Recovery Test");
        result.setStatus(ExecutionStatus.FAILED);

        byte[] fakePng = new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A}; // PNG magic header
        String filename = "step_1_failure.png";
        String storageKey = "screenshots/" + filename;
        storageService.storeExecutionArtifact(tempProjectDir, executionId, storageKey, fakePng);

        ScreenshotArtifact artifact = new ScreenshotArtifact(
                "shot-1",
                1,
                ScreenshotPhase.FAILURE,
                filename,
                storageKey,
                Instant.now(),
                fakePng.length
        );
        result.getScreenshots().add(artifact);

        filesystemService.saveExecutionReport(tempProjectDir, result);

        // Simulate backend restart by clearing in-memory cache
        filesystemService.clearCache();

        ExecutionResult loaded = filesystemService.getExecution(tempProjectDir, projectId, executionId);
        assertThat(loaded.getScreenshots()).hasSize(1);
        assertThat(loaded.getScreenshots().get(0).getFilename()).isEqualTo(filename);
        assertThat(loaded.getScreenshots().get(0).getStorageKey()).isEqualTo(storageKey);

        // Load the actual artifact file from storage
        org.springframework.core.io.Resource resource = storageService.loadExecutionArtifact(tempProjectDir, executionId, storageKey);
        assertThat(resource).isNotNull();
        assertThat(resource.exists()).isTrue();
        assertThat(resource.getContentAsByteArray()).isEqualTo(fakePng);
    }

    @Test
    @DisplayName("Distributed in-flight execution returns authoritative database step progress over stale in-memory snapshot")
    void testDistributedLiveExecutionReturnsDatabaseStepProgressOverInitialInMemorySnapshot() {
        String projectId = "proj-104";
        registryService.save(new Project(projectId, "Distributed Live Project", "Desc", ProjectType.WEB, tempProjectDir.toString(), Instant.now(), Instant.now(), testUser.getId()));

        String executionId = "exec-dist-live-test";
        // 1. Initial snapshot recorded into memory with QUEUED status and 0 steps
        ExecutionResult inMemSnapshot = new ExecutionResult(executionId, projectId, "tc-live", "Distributed Progress Verification");
        inMemSnapshot.setStatus(ExecutionStatus.QUEUED);
        inMemSnapshot.setDistributed(true);
        inMemSnapshot.setTotalSteps(10);
        filesystemService.recordExecutionState(inMemSnapshot);

        // 2. Persist to PostgreSQL as if enqueued and running
        ExecutionResult liveResult = new ExecutionResult(executionId, projectId, "tc-live", "Distributed Progress Verification");
        liveResult.setStatus(ExecutionStatus.RUNNING);
        liveResult.setClaimedByWorker("worker-docker-chromium-01");
        liveResult.setTotalSteps(10);
        liveResult.setStartTime(Instant.now().minusSeconds(15));
        liveResult.setLastHeartbeatAt(Instant.now());

        // Worker has reported 5 steps into PostgreSQL
        for (int i = 1; i <= 5; i++) {
            StepExecutionResult step = new StepExecutionResult("s-" + i, i, "Step " + i, ActionType.CLICK);
            step.setStatus(StepExecutionStatus.PASSED);
            step.setDurationMs(200);
            liveResult.getStepResults().add(step);
        }

        filesystemService.saveExecutionReport(tempProjectDir, liveResult);

        // 3. Query getExecution while inMemoryExecutions still has the QUEUED 0-step snapshot
        ExecutionResult livePolled = filesystemService.getExecution(tempProjectDir, projectId, executionId);

        assertThat(livePolled).isNotNull();
        assertThat(livePolled.getStatus()).isEqualTo(ExecutionStatus.RUNNING);
        assertThat(livePolled.getClaimedByWorker()).isEqualTo("worker-docker-chromium-01");
        assertThat(livePolled.isDistributed()).isTrue();
        assertThat(livePolled.getStepResults()).hasSize(5);
        assertThat(livePolled.getTotalSteps()).isEqualTo(10);
    }
}
