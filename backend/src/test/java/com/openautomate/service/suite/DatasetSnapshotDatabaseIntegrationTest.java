package com.openautomate.service.suite;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.dto.suite.CreateTestSuiteRequest;
import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.dto.suite.TestSuiteTestCaseLinkDto;
import com.openautomate.dto.suite.UpdateTestSuiteRequest;
import com.openautomate.model.ActionType;
import com.openautomate.model.ProjectType;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.repository.DatasetExecutionSnapshotJpaRepository;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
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

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = {
        "openautomate.execution.allow-local-navigation=true"
})
class DatasetSnapshotDatabaseIntegrationTest {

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
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private DatasetExecutionSnapshotJpaRepository snapshotRepository;

    @Autowired
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @Autowired
    private UserJpaRepository userRepository;

    private UserEntity testUser;
    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUpSecurity() {
        if (!userRepository.existsByEmailIgnoreCase("snapshot-test@openautomate.local")) {
            testUser = new UserEntity("snapshot-test@openautomate.local", "hashedPassword", "Snapshot Tester");
            testUser = userRepository.saveAndFlush(testUser);
        } else {
            testUser = userRepository.findByEmailIgnoreCase("snapshot-test@openautomate.local").get();
        }

        UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                testUser.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_USER")));
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    @AfterEach
    void tearDown() {
        for (String id : createdProjectIds) {
            try {
                jdbcTemplate.update(
                        "DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)",
                        id);
                jdbcTemplate.update(
                        "DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)",
                        id);
                jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM dataset_execution_snapshots WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", id);
                jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", id);
                projectService.unregisterProject(id);
            } catch (Exception ignored) {
            }
        }
        createdProjectIds.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Captures dataset snapshot during suite execution with foreign key integrity in PostgreSQL")
    void testSuiteExecutionDatasetSnapshotForeignKeyIntegrity() throws IOException {
        String projectName = "SnapshotSuiteProj_" + System.currentTimeMillis();
        var projDto = projectService.createProject(new CreateProjectRequest(
                projectName,
                "Project for testing database foreign key snapshot capture",
                ProjectType.WEB,
                null));
        String projectId = projDto.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projectRegistryService.findById(projectId).orElseThrow().getPath());

        // 1. Create a simple test case with a parameter variable
        var tcDto = testCaseService.createTestCase(projectId, new CreateTestCaseRequest(
                "Param TestCase",
                "Iterates over data",
                List.of("data"),
                List.of(
                        new ActionNode("s1", "Open page", ActionType.OPEN_URL, null,
                                Map.of("url", "data:text/html,<h1>Hello ${user}</h1>")))));
        String testCaseId = tcDto.getId();

        // 2. Create a CSV dataset file on disk and save metadata in datasets table
        Path dataDir = projectPath.resolve("data");
        Files.createDirectories(dataDir);
        String datasetFileName = "users_" + UUID.randomUUID().toString().substring(0, 8) + ".csv";
        Path csvFile = dataDir.resolve(datasetFileName);
        String csvContent = "user,role\nAlice,ADMIN\nBob,USER\n";
        byte[] csvBytes = csvContent.getBytes(StandardCharsets.UTF_8);
        Files.writeString(csvFile, csvContent, StandardCharsets.UTF_8);

        String sha256;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(csvBytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : digest) {
                sb.append(String.format("%02x", b));
            }
            sha256 = sb.toString();
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Users Dataset");
        dataset.setOriginalFilename("users.csv");
        dataset.setStoragePath("data/" + datasetFileName);
        dataset.setFormat("CSV");
        dataset.setSizeBytes(csvBytes.length);
        dataset.setRowCount(2);
        dataset.setColumnCount(2);
        dataset.setSha256Hash(sha256);
        dataset.setColumns(new ObjectMapper().writeValueAsString(List.of("user", "role")));
        dataset.setValidationStatus("VALID");
        dataset = datasetRepository.saveAndFlush(dataset);

        // 3. Create a Test Suite
        var suiteDto = testSuiteService.createTestSuite(projectId, new CreateTestSuiteRequest(
                "Data Driven Smoke Suite",
                "Verifies snapshot foreign key persistence",
                List.of("smoke"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                List.of(testCaseId)));
        String suiteId = suiteDto.getId();

        // Update suite with data provider link
        testSuiteService.updateTestSuite(projectId, suiteId, new UpdateTestSuiteRequest(
                "Data Driven Smoke Suite",
                "Verifies snapshot foreign key persistence",
                List.of("smoke"),
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED,
                1,
                List.of(new TestSuiteTestCaseLinkDto(UUID.randomUUID().toString(), testCaseId, 1,
                        new DataProviderConfig(dataset.getId())))));

        // 4. Start Suite Execution
        SuiteExecutionResponse response = suiteExecutionService.startSuiteExecution(
                projectId,
                suiteId,
                new StartSuiteExecutionRequest());

        assertThat(response).isNotNull();
        assertThat(response.getSuiteExecutionId()).isNotBlank();
        String execId = response.getSuiteExecutionId();

        // 5. Verify that suite_executions was pre-persisted and foreign key constraint
        // was satisfied
        SuiteExecutionEntity suiteEntity = suiteExecutionRepository.findById(execId).orElse(null);
        assertThat(suiteEntity).isNotNull();
        assertThat(suiteEntity.getId()).isEqualTo(execId);

        // 6. Verify that a snapshot was created and linked to this suite_execution_id
        var snapshots = snapshotRepository.findBySuiteExecutionId(execId);
        assertThat(snapshots).hasSize(1);
        assertThat(snapshots.get(0).getSuiteExecutionId()).isEqualTo(execId);
        assertThat(snapshots.get(0).getDatasetId()).isEqualTo(dataset.getId());
        assertThat(snapshots.get(0).getDatasetName()).isEqualTo("Users Dataset");
        assertThat(snapshots.get(0).getRowCount()).isEqualTo(2);
    }
}
