package com.openautomate.service.data;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.ProjectType;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.TraceRecordingMode;
import com.openautomate.repository.DatasetExecutionSnapshotJpaRepository;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.DatasetExecutionSnapshotEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.execution.ExecutionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
public class StandaloneDataProviderExecutionIntegrationTest {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private DatasetJpaRepository datasetRepository;

    @Autowired
    private DatasetExecutionSnapshotJpaRepository snapshotRepository;

    @Autowired
    private ExecutionJpaRepository executionJpaRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private UserEntity testUser;
    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUpSecurity() {
        if (!userRepository.existsByEmailIgnoreCase("standalone-dp@openautomate.local")) {
            testUser = new UserEntity("standalone-dp@openautomate.local", "hashedPassword", "Standalone DP Tester");
            testUser = userRepository.saveAndFlush(testUser);
        } else {
            testUser = userRepository.findByEmailIgnoreCase("standalone-dp@openautomate.local").get();
        }

        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(
                        testUser.getEmail(),
                        null,
                        List.of(new SimpleGrantedAuthority("ROLE_USER"))
                );
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void tearDown() {
        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", id);
                jdbcTemplate.update("DELETE FROM dataset_execution_snapshots WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
                projectService.unregisterProject(id);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
        SecurityContextHolder.clearContext();
    }

    private String calculateSha256(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(data);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    @DisplayName("Executes standalone multi-iteration test case with CONTINUE_ON_FAILURE and verifies V15 snapshot ownership and parent aggregation")
    void testStandaloneMultiIterationExecutionWithContinueOnFailure() throws IOException {
        String projectName = "StandaloneDP_Cont_" + System.currentTimeMillis();
        var projDto = projectService.createProject(new CreateProjectRequest(
                projectName,
                "Project for testing standalone data provider with continue on failure",
                ProjectType.WEB,
                null
        ));
        String projectId = projDto.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projectRegistryService.findById(projectId).orElseThrow().getPath());

        // 1. Create a 3-row dataset file
        Path dataDir = projectPath.resolve("data");
        Files.createDirectories(dataDir);
        String datasetFileName = "users_" + UUID.randomUUID().toString().substring(0, 8) + ".csv";
        Path csvFile = dataDir.resolve(datasetFileName);
        // Iteration 1: Alice -> expect Alice (passes)
        // Iteration 2: Bob -> expect Charlie (fails)
        // Iteration 3: David -> expect David (passes)
        String csvContent = "username,expected_val\nAlice,Alice\nBob,Charlie\nDavid,David\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);
        Files.writeString(csvFile, csvContent, StandardCharsets.UTF_8);
        String sha256 = calculateSha256(csvBytes);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Users Dataset");
        dataset.setOriginalFilename("users.csv");
        dataset.setStoragePath("data/" + datasetFileName);
        dataset.setFormat("CSV");
        dataset.setSha256Hash(sha256);
        dataset.setRowCount(3);
        dataset.setColumnCount(2);
        dataset.setSizeBytes((long) csvBytes.length);
        dataset.setVersion(1);
        dataset.setCreatedByUserId(testUser.getId());
        datasetRepository.saveAndFlush(dataset);

        // 2. Create a test case configured with DataProviderConfig
        DataProviderConfig dpConfig = new DataProviderConfig(dataset.getId());
        dpConfig.setIterationFailurePolicy(DataProviderConfig.IterationFailurePolicy.CONTINUE_ON_FAILURE);
        dpConfig.setMappingOverrides(Map.of("user_param", "username", "target_val", "expected_val"));

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Data Driven Test Case",
                "Tests multi-iteration execution with data provider",
                List.of("data-driven"),
                List.of(
                        new ActionNode("s1", "Navigate to page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com/?user=${user_param}")),
                        new ActionNode("s2", "Verify parameter value", ActionType.VERIFY_URL, null, Map.of("expectedUrl", "${target_val}", "comparisonMode", "CONTAINS"))
                )
        );
        createReq.setDataProvider(dpConfig);
        var tcDto = testCaseService.createTestCase(projectId, createReq);
        String testCaseId = tcDto.getId();

        // 3. Trigger execution synchronously
        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        ExecutionResponse response = executionService.startExecution(projectId, testCaseId, request, true);

        // 4. Assert parent execution outcome
        assertNotNull(response);
        assertEquals(ExecutionStatus.FAILED, response.getStatus(), "Parent should aggregate to FAILED because iteration 2 failed");
        assertEquals(3, response.getTotalIterations());
        String parentExecutionId = response.getExecutionId();
        assertNotNull(parentExecutionId);

        // 5. Verify database snapshot record satisfying V15 check constraint ck_dataset_snapshot_owner
        List<DatasetExecutionSnapshotEntity> snapshots = snapshotRepository.findByExecutionId(parentExecutionId);
        assertThat(snapshots).hasSize(1);
        DatasetExecutionSnapshotEntity snapshot = snapshots.get(0);
        assertEquals(parentExecutionId, snapshot.getExecutionId());
        assertNull(snapshot.getSuiteExecutionId(), "Standalone execution snapshot must have NULL suite_execution_id");
        assertEquals(dataset.getId(), snapshot.getDatasetId());
        assertEquals(sha256, snapshot.getDatasetSha256());

        // 6. Verify child iterations
        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, parentExecutionId);
        assertThat(iterations).hasSize(3);

        ExecutionResponse iter1 = iterations.get(0);
        assertEquals(1, iter1.getDataIterationIndex());
        assertEquals(ExecutionStatus.PASSED, iter1.getStatus());
        assertEquals(parentExecutionId, iter1.getParentExecutionId());

        ExecutionResponse iter2 = iterations.get(1);
        assertEquals(2, iter2.getDataIterationIndex());
        assertEquals(ExecutionStatus.FAILED, iter2.getStatus(), "Iteration 2 should fail because Bob != Charlie");
        assertEquals(parentExecutionId, iter2.getParentExecutionId());

        ExecutionResponse iter3 = iterations.get(2);
        assertEquals(3, iter3.getDataIterationIndex());
        assertEquals(ExecutionStatus.PASSED, iter3.getStatus(), "Iteration 3 should pass under CONTINUE_ON_FAILURE");
        assertEquals(parentExecutionId, iter3.getParentExecutionId());
    }

    @Test
    @DisplayName("Executes standalone multi-iteration test case with STOP_ON_FAILURE and verifies early termination with SKIPPED status")
    void testStandaloneMultiIterationExecutionWithStopOnFailure() throws IOException {
        String projectName = "StandaloneDP_Stop_" + System.currentTimeMillis();
        var projDto = projectService.createProject(new CreateProjectRequest(
                projectName,
                "Project for testing standalone data provider with stop on failure",
                ProjectType.WEB,
                null
        ));
        String projectId = projDto.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projectRegistryService.findById(projectId).orElseThrow().getPath());

        // 1. Create a 3-row dataset file where row 1 fails
        Path dataDir = projectPath.resolve("data");
        Files.createDirectories(dataDir);
        String datasetFileName = "users_stop_" + UUID.randomUUID().toString().substring(0, 8) + ".csv";
        Path csvFile = dataDir.resolve(datasetFileName);
        String csvContent = "username,expected_val\nAlice,MismatchVal\nBob,Bob\nDavid,David\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);
        Files.writeString(csvFile, csvContent, StandardCharsets.UTF_8);
        String sha256 = calculateSha256(csvBytes);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Users Stop Dataset");
        dataset.setOriginalFilename("users_stop.csv");
        dataset.setStoragePath("data/" + datasetFileName);
        dataset.setFormat("CSV");
        dataset.setSha256Hash(sha256);
        dataset.setRowCount(3);
        dataset.setColumnCount(2);
        dataset.setSizeBytes((long) csvBytes.length);
        dataset.setVersion(1);
        dataset.setCreatedByUserId(testUser.getId());
        datasetRepository.saveAndFlush(dataset);

        // 2. Create test case with STOP_ON_FAILURE
        DataProviderConfig dpConfig = new DataProviderConfig(dataset.getId());
        dpConfig.setIterationFailurePolicy(DataProviderConfig.IterationFailurePolicy.STOP_ON_FAILURE);
        dpConfig.setMappingOverrides(Map.of("user_param", "username", "target_val", "expected_val"));

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Stop On Failure Test Case",
                "Tests early termination on failure",
                List.of("data-driven"),
                List.of(
                        new ActionNode("s1", "Navigate to page", ActionType.OPEN_URL, null, Map.of("url", "https://example.com/?user=${user_param}")),
                        new ActionNode("s2", "Verify content", ActionType.VERIFY_URL, null, Map.of("expectedUrl", "${target_val}", "comparisonMode", "CONTAINS"))
                )
        );
        createReq.setDataProvider(dpConfig);
        var tcDto = testCaseService.createTestCase(projectId, createReq);
        String testCaseId = tcDto.getId();

        // 3. Trigger execution synchronously
        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        ExecutionResponse response = executionService.startExecution(projectId, testCaseId, request, true);

        // 4. Assert parent execution outcome
        assertNotNull(response);
        assertEquals(ExecutionStatus.FAILED, response.getStatus());
        String parentExecutionId = response.getExecutionId();

        // 5. Verify child iterations
        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, parentExecutionId);
        assertThat(iterations).hasSize(3);

        ExecutionResponse iter1 = iterations.get(0);
        assertEquals(1, iter1.getDataIterationIndex());
        assertEquals(ExecutionStatus.FAILED, iter1.getStatus());

        ExecutionResponse iter2 = iterations.get(1);
        assertEquals(2, iter2.getDataIterationIndex());
        assertEquals(ExecutionStatus.SKIPPED, iter2.getStatus(), "Iteration 2 must be SKIPPED due to STOP_ON_FAILURE policy");

        ExecutionResponse iter3 = iterations.get(2);
        assertEquals(3, iter3.getDataIterationIndex());
        assertEquals(ExecutionStatus.SKIPPED, iter3.getStatus(), "Iteration 3 must be SKIPPED due to STOP_ON_FAILURE policy");
    }

    @Test
    @DisplayName("Suppresses Playwright trace recording when sensitive parameter or variable is present in iteration")
    void testSensitiveIterationSuppressesTrace() throws IOException {
        String projectName = "SensitiveTraceProj_" + System.currentTimeMillis();
        var projDto = projectService.createProject(new CreateProjectRequest(
                projectName,
                "Project for testing sensitive iteration trace suppression",
                ProjectType.WEB,
                null
        ));
        String projectId = projDto.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projectRegistryService.findById(projectId).orElseThrow().getPath());

        // 1. Create dataset with sensitive column "password"
        Path dataDir = projectPath.resolve("data");
        Files.createDirectories(dataDir);
        String datasetFileName = "creds_" + UUID.randomUUID().toString().substring(0, 8) + ".csv";
        Path csvFile = dataDir.resolve(datasetFileName);
        String csvContent = "username,password\nadmin,SuperSecret123!\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);
        Files.writeString(csvFile, csvContent, StandardCharsets.UTF_8);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Credentials Dataset");
        dataset.setOriginalFilename("creds.csv");
        dataset.setStoragePath("data/" + datasetFileName);
        dataset.setFormat("CSV");
        dataset.setSha256Hash(calculateSha256(csvBytes));
        dataset.setRowCount(1);
        dataset.setColumnCount(2);
        dataset.setSizeBytes((long) csvBytes.length);
        dataset.setVersion(1);
        dataset.setCreatedByUserId(testUser.getId());
        datasetRepository.saveAndFlush(dataset);

        DataProviderConfig dpConfig = new DataProviderConfig(dataset.getId());

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Sensitive Login Test Case",
                "Tests sensitive data trace suppression",
                List.of("auth"),
                List.of(
                        new ActionNode("s1", "Navigate", ActionType.OPEN_URL, null, Map.of("url", "https://example.com/?user=${username}&token=${password}"))
                )
        );
        createReq.setDataProvider(dpConfig);
        var tcDto = testCaseService.createTestCase(projectId, createReq);
        String testCaseId = tcDto.getId();

        // 2. Request execution with trace enabled
        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(projectId, testCaseId, request, true);
        assertNotNull(response);
        assertEquals(ExecutionStatus.PASSED, response.getStatus());

        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, response.getExecutionId());
        assertThat(iterations).hasSize(1);
        ExecutionResponse iter1 = iterations.get(0);
        assertEquals(ExecutionStatus.PASSED, iter1.getStatus());
        // Verify trace artifact is disabled for sensitive iteration
        assertNotNull(iter1.getTraceArtifact());
        assertEquals(com.openautomate.model.execution.TraceCaptureStatus.DISABLED, iter1.getTraceArtifact().getStatus(),
                "Sensitive iteration must disable Playwright trace recording");
        assertNull(iter1.getTraceArtifact().getStorageKey(), "No trace file should be stored for sensitive iteration");
    }
}
