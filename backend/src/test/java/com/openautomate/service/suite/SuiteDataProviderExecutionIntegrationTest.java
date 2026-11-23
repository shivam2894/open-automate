package com.openautomate.service.suite;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.TestStepDto;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.dto.suite.TestSuiteResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.ProjectType;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.DatasetExecutionSnapshotJpaRepository;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.DatasetExecutionSnapshotEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.ProjectService;
import com.openautomate.service.TestCaseService;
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
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
@DisplayName("Suite Data Provider Full Integration & Snapshot Invariant Tests")
public class SuiteDataProviderExecutionIntegrationTest {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private TestSuiteService testSuiteService;

    @Autowired
    private SuiteExecutionService suiteExecutionService;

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
        SecurityContextHolder.setStrategyName(SecurityContextHolder.MODE_INHERITABLETHREADLOCAL);
        if (!userRepository.existsByEmailIgnoreCase("suite-dp@openautomate.local")) {
            testUser = new UserEntity("suite-dp@openautomate.local", "hashedPassword", "Suite DP Tester");
            testUser = userRepository.saveAndFlush(testUser);
        } else {
            testUser = userRepository.findByEmailIgnoreCase("suite-dp@openautomate.local").get();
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
        SecurityContextHolder.clearContext();
        for (String projectId : createdProjectIds) {
            try {
                projectRegistryService.findById(projectId).ifPresent(p -> {
                    try {
                        Path projectDir = Path.of(p.getPath());
                        if (Files.exists(projectDir)) {
                            try (var stream = Files.walk(projectDir)) {
                                stream.sorted(java.util.Comparator.reverseOrder())
                                        .map(Path::toFile)
                                        .forEach(java.io.File::delete);
                            }
                        }
                    } catch (Exception ignored) {}
                });
            } catch (Exception ignored) {}
        }
    }

    @Test
    @DisplayName("End-to-End Suite Multi-Row Data Provider Execution and Exclusive Snapshot Ownership")
    void testSuiteMultiRowDataProviderExecution() throws Exception {
        String projectName = "SuiteDP_" + System.currentTimeMillis();
        var projResp = projectService.createProject(
                new CreateProjectRequest(projectName, "Suite DP Description", ProjectType.WEB, null)
        );
        String projectId = projResp.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projResp.getPath());

        // 1. Create dataset CSV on disk (3 rows)
        String csvContent = "user,role\nAlice,admin\nBob,editor\nCharlie,viewer\n";
        Path datasetFile = projectPath.resolve("datasets/users.csv");
        Files.createDirectories(datasetFile.getParent());
        Files.writeString(datasetFile, csvContent, StandardCharsets.UTF_8);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Users Suite Dataset");
        dataset.setDescription("Suite dataset");
        dataset.setOriginalFilename("users.csv");
        dataset.setStoragePath("datasets/users.csv");
        dataset.setFormat("CSV");
        dataset.setSizeBytes(csvContent.length());
        dataset.setSha256Hash(sha256(csvContent));
        dataset.setRowCount(3);
        dataset.setColumnCount(2);
        dataset.setColumns("[\"user\",\"role\"]");
        dataset = datasetRepository.saveAndFlush(dataset);

        // 2. Create Test Case with URL interpolation
        TestStepDto step1 = new TestStepDto();
        step1.setName("Open User Profile");
        step1.setAction(ActionType.OPEN_URL);
        step1.setParameters(Map.of("url", "https://example.com/?user=${user}"));

        TestStepDto step2 = new TestStepDto();
        step2.setName("Verify Page URL");
        step2.setAction(ActionType.VERIFY_URL);
        step2.setParameters(Map.of("expectedUrl", "https://example.com/?user=${user}", "comparisonMode", "EQUALS"));

        DataProviderConfig dpConfig = new DataProviderConfig();
        dpConfig.setDatasetId(dataset.getId());

        CreateTestCaseRequest tcReq = new CreateTestCaseRequest(
                "Suite User Profile Test",
                "Verifies user profiles dynamically in suite",
                null,
                List.of(step1, step2)
        );
        tcReq.setDataProvider(dpConfig);
        var tcResp = testCaseService.createTestCase(projectId, tcReq);

        // 3. Create Test Suite linking test case
        CreateTestSuiteRequest suiteReq = new CreateTestSuiteRequest(
                "Users Data-Driven Suite",
                "Suite with data provider link",
                List.of(),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                1,
                List.of(tcResp.getId())
        );
        TestSuiteResponse suite = testSuiteService.createTestSuite(projectId, suiteReq);

        // 4. Start Suite Execution
        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);
        SuiteExecutionResponse suiteExec = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), startReq);

        // 5. Await terminal status
        await().atMost(30, TimeUnit.SECONDS).pollInterval(500, TimeUnit.MILLISECONDS).until(() -> {
            var r = suiteExecutionService.getExecution(projectId, suiteExec.getSuiteExecutionId());
            return r != null && r.getStatus() != null && r.getStatus().isTerminal();
        });

        var finalResult = suiteExecutionService.getExecution(projectId, suiteExec.getSuiteExecutionId());
        assertEquals(SuiteExecutionStatus.PASSED, finalResult.getStatus());

        // 6. Verify exclusive snapshot ownership constraint (ck_dataset_snapshot_owner)
        List<DatasetExecutionSnapshotEntity> snapshots = snapshotRepository.findAll();
        DatasetExecutionSnapshotEntity suiteSnapshot = snapshots.stream()
                .filter(s -> suiteExec.getSuiteExecutionId().equals(s.getSuiteExecutionId()))
                .findFirst()
                .orElse(null);

        assertNotNull(suiteSnapshot, "Snapshot must be captured with suite_execution_id");
        assertEquals(suiteExec.getSuiteExecutionId(), suiteSnapshot.getSuiteExecutionId());
        assertNull(suiteSnapshot.getExecutionId(), "Suite snapshot execution_id must be strictly NULL per ck_dataset_snapshot_owner");
        assertEquals(3, suiteSnapshot.getRowCount());
        assertTrue(suiteSnapshot.getColumns().contains("user"));
    }

    @Test
    @DisplayName("Snapshot Content Consistency Under Concurrent Dataset Modifications")
    void testSnapshotConsistencyUnderConcurrentModification() throws Exception {
        String projectName = "SnapshotConsistency_" + System.currentTimeMillis();
        var projResp = projectService.createProject(
                new CreateProjectRequest(projectName, "Snapshot Consistency Test", ProjectType.WEB, null)
        );
        String projectId = projResp.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projResp.getPath());

        // 1. Initial dataset CSV with 2 rows
        String originalCsv = "user,role\nAlice,admin\nBob,editor\n";
        Path datasetFile = projectPath.resolve("datasets/concurrency.csv");
        Files.createDirectories(datasetFile.getParent());
        Files.writeString(datasetFile, originalCsv, StandardCharsets.UTF_8);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Concurrency Dataset");
        dataset.setDescription("Concurrency dataset");
        dataset.setOriginalFilename("concurrency.csv");
        dataset.setStoragePath("datasets/concurrency.csv");
        dataset.setFormat("CSV");
        dataset.setSizeBytes(originalCsv.length());
        dataset.setSha256Hash(sha256(originalCsv));
        dataset.setRowCount(2);
        dataset.setColumnCount(2);
        dataset.setColumns("[\"user\",\"role\"]");
        dataset = datasetRepository.saveAndFlush(dataset);

        // 2. Create Test Case
        TestStepDto step1 = new TestStepDto();
        step1.setName("Open Concurrency URL");
        step1.setAction(ActionType.OPEN_URL);
        step1.setParameters(Map.of("url", "https://example.com/?user=${user}"));

        DataProviderConfig dpConfig = new DataProviderConfig();
        dpConfig.setDatasetId(dataset.getId());

        CreateTestCaseRequest tcReq = new CreateTestCaseRequest(
                "Concurrency Test Case",
                "Tests immutable snapshot consistency",
                null,
                List.of(step1)
        );
        tcReq.setDataProvider(dpConfig);
        var tcResp = testCaseService.createTestCase(projectId, tcReq);

        // 3. Create Suite
        CreateTestSuiteRequest suiteReq = new CreateTestSuiteRequest(
                "Concurrency Suite",
                "Suite for concurrency snapshot verification",
                List.of(),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                1,
                List.of(tcResp.getId())
        );
        TestSuiteResponse suite = testSuiteService.createTestSuite(projectId, suiteReq);

        // 4. Start Suite Execution
        StartSuiteExecutionRequest startReq = new StartSuiteExecutionRequest();
        startReq.setHeadless(true);
        SuiteExecutionResponse suiteExec = suiteExecutionService.startSuiteExecution(projectId, suite.getId(), startReq);

        // 5. Concurrently edit source dataset on disk while execution is processing
        String modifiedCsv = "user,role\nAlice,admin\nBob,editor\nCharlie,viewer\nDavid,guest\n";
        Files.writeString(datasetFile, modifiedCsv, StandardCharsets.UTF_8);

        // 6. Await terminal status
        await().atMost(30, TimeUnit.SECONDS).pollInterval(500, TimeUnit.MILLISECONDS).until(() -> {
            var r = suiteExecutionService.getExecution(projectId, suiteExec.getSuiteExecutionId());
            return r != null && r.getStatus() != null && r.getStatus().isTerminal();
        });

        // 7. Verify snapshot was captured immutably with original 2 rows, completely isolated from disk modification
        List<DatasetExecutionSnapshotEntity> snapshots = snapshotRepository.findAll();
        DatasetExecutionSnapshotEntity snapshot = snapshots.stream()
                .filter(s -> suiteExec.getSuiteExecutionId().equals(s.getSuiteExecutionId()))
                .findFirst()
                .orElse(null);

        assertNotNull(snapshot);
        assertEquals(2, snapshot.getRowCount(), "Snapshot row count must remain exactly 2 despite source file modification");
        assertTrue(snapshot.getNormalizedRows().contains("Alice"));
        assertTrue(snapshot.getNormalizedRows().contains("Bob"));
        assertFalse(snapshot.getNormalizedRows().contains("Charlie"), "Snapshot must not contain uncommitted modifications made after execution start");
    }

    private static String sha256(String content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(content.getBytes(StandardCharsets.UTF_8));
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
