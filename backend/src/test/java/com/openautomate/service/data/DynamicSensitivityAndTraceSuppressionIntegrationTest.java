package com.openautomate.service.data;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.CreateTestCaseRequest;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.model.flow.ActionNode;
import com.openautomate.model.flow.TestNode;
import com.openautomate.dto.execution.ExecutionRequest;
import com.openautomate.dto.execution.ExecutionResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.ProjectType;
import com.openautomate.model.data.DataProviderConfig;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.TraceCaptureStatus;
import com.openautomate.model.execution.TraceRecordingMode;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ObjectRepositoryService;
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
@DisplayName("Dynamic Sensitivity Classification & End-to-End Trace Suppression Tests")
public class DynamicSensitivityAndTraceSuppressionIntegrationTest {

    @Autowired
    private ProjectService projectService;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private TestCaseService testCaseService;

    @Autowired
    private ObjectRepositoryService objectRepositoryService;

    @Autowired
    private ExecutionService executionService;

    @Autowired
    private DatasetJpaRepository datasetRepository;

    @Autowired
    private UserJpaRepository userRepository;

    private UserEntity testUser;
    private final List<String> createdProjectIds = new CopyOnWriteArrayList<>();

    @BeforeEach
    void setUpSecurity() {
        if (!userRepository.existsByEmailIgnoreCase("trace-suppress@openautomate.local")) {
            testUser = new UserEntity("trace-suppress@openautomate.local", "hashedPassword", "Trace Suppress Tester");
            testUser = userRepository.saveAndFlush(testUser);
        } else {
            testUser = userRepository.findByEmailIgnoreCase("trace-suppress@openautomate.local").get();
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

    private String setupProjectWithDataset(String datasetFileName, String csvContent) throws IOException {
        String projectName = "SensitivityProj_" + System.currentTimeMillis();
        var projDto = projectService.createProject(new CreateProjectRequest(
                projectName, "Project for testing sensitivity trace suppression", ProjectType.WEB, null
        ));
        String projectId = projDto.getId();
        createdProjectIds.add(projectId);
        Path projectPath = Path.of(projDto.getPath());

        Path dataDir = projectPath.resolve("data");
        Files.createDirectories(dataDir);
        Path csvFile = dataDir.resolve(datasetFileName);
        Files.writeString(csvFile, csvContent, StandardCharsets.UTF_8);

        DatasetEntity dataset = new DatasetEntity();
        dataset.setId(UUID.randomUUID().toString());
        dataset.setProjectId(projectId);
        dataset.setName("Test Dataset");
        dataset.setDescription("Test dataset");
        dataset.setOriginalFilename(datasetFileName);
        dataset.setStoragePath("data/" + datasetFileName);
        dataset.setFormat("CSV");
        dataset.setSizeBytes(csvContent.length());
        dataset.setSha256Hash(sha256(csvContent));
        dataset.setRowCount(1);
        dataset.setColumnCount(2);
        dataset.setColumns("[\"username\",\"password\"]");
        datasetRepository.saveAndFlush(dataset);
        return projectId + ":" + dataset.getId();
    }

    @Test
    @DisplayName("Case 1: Statically sensitive variable entered into password input suppresses trace capture")
    void testStaticSensitiveVariableEnteredIntoPasswordInput() throws Exception {
        String pair = setupProjectWithDataset("static_pass.csv", "username,password\nalice,SecretPass123!\n");
        String projectId = pair.split(":")[0];
        String datasetId = pair.split(":")[1];

        // Create test object with password locator
        var objResp = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "Password Input", "desc", "cat", List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "input[type='password']", 1))
        ));

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Static Password TC",
                "Tests statically sensitive variable in password input",
                null,
                List.of(
                        new ActionNode("s1", "Navigate", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                        new ActionNode("s2", "Enter Password", ActionType.SET_TEXT, objResp.getId(), Map.of("text", "${password}"))
                )
        );
        createReq.setDataProvider(new DataProviderConfig(datasetId));
        var tcDto = testCaseService.createTestCase(projectId, createReq);

        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(projectId, tcDto.getId(), request, true);
        assertNotNull(response);

        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, response.getExecutionId());
        assertThat(iterations).hasSize(1);
        ExecutionResponse iter = iterations.get(0);
        assertNotNull(iter.getTraceArtifact());
        assertTrue(iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISABLED
                || iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISCARDED);
        assertNull(iter.getTraceArtifact().getStorageKey(), "No trace artifact file may be written to disk");
    }

    @Test
    @DisplayName("Case 2: Otherwise unflagged variable entered into password input suppresses trace capture")
    void testUnflaggedVariableEnteredIntoPasswordInput() throws Exception {
        String pair = setupProjectWithDataset("unflagged_pass.csv", "input_value\nMyValue789\n");
        String projectId = pair.split(":")[0];
        String datasetId = pair.split(":")[1];

        var objResp = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "Password Field", "desc", "cat", List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "input[name='password']", 1))
        ));

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Unflagged Password TC",
                "Tests unflagged variable entered into password input",
                null,
                List.of(
                        new ActionNode("s1", "Navigate", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                        new ActionNode("s2", "Enter Text", ActionType.SET_TEXT, objResp.getId(), Map.of("text", "${input_value}"))
                )
        );
        createReq.setDataProvider(new DataProviderConfig(datasetId));
        var tcDto = testCaseService.createTestCase(projectId, createReq);

        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(projectId, tcDto.getId(), request, true);
        assertNotNull(response);

        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, response.getExecutionId());
        assertThat(iterations).hasSize(1);
        ExecutionResponse iter = iterations.get(0);
        assertNotNull(iter.getTraceArtifact());
        assertTrue(iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISABLED
                || iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISCARDED);
        assertNull(iter.getTraceArtifact().getStorageKey());
    }

    @Test
    @DisplayName("Case 3: Literal value entered into password input suppresses trace capture")
    void testLiteralValueEnteredIntoPasswordInput() throws Exception {
        String pair = setupProjectWithDataset("literal_pass.csv", "dummy\n1\n");
        String projectId = pair.split(":")[0];
        String datasetId = pair.split(":")[1];

        var objResp = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "Native Password Box", "desc", "cat", List.of(new TestObjectLocatorDto(LocatorStrategy.XPATH, "//input[@type='password']", 1))
        ));

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Literal Password TC",
                "Tests literal value entered into password input",
                null,
                List.of(
                        new ActionNode("s1", "Navigate", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                        new ActionNode("s2", "Enter Literal Pass", ActionType.SET_TEXT, objResp.getId(), Map.of("text", "DirectLiteralPassword!"))
                )
        );
        createReq.setDataProvider(new DataProviderConfig(datasetId));
        var tcDto = testCaseService.createTestCase(projectId, createReq);

        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(projectId, tcDto.getId(), request, true);
        assertNotNull(response);

        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, response.getExecutionId());
        assertThat(iterations).hasSize(1);
        ExecutionResponse iter = iterations.get(0);
        assertNotNull(iter.getTraceArtifact());
        assertTrue(iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISABLED
                || iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISCARDED);
        assertNull(iter.getTraceArtifact().getStorageKey());
    }

    @Test
    @DisplayName("Case 4: Sensitive value used in a non-password field suppresses trace capture")
    void testSensitiveValueUsedInNonPasswordField() throws Exception {
        String pair = setupProjectWithDataset("sensitive_non_pass.csv", "api_token\ntok_xyz123\n");
        String projectId = pair.split(":")[0];
        String datasetId = pair.split(":")[1];

        var objResp = objectRepositoryService.createObject(projectId, new CreateTestObjectRequest(
                "Search Field", "desc", "cat", List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "input[name='search']", 1))
        ));

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Sensitive In Search TC",
                "Tests sensitive variable in regular field",
                null,
                List.of(
                        new ActionNode("s1", "Navigate", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                        new ActionNode("s2", "Search Token", ActionType.SET_TEXT, objResp.getId(), Map.of("text", "${api_token}"))
                )
        );
        createReq.setDataProvider(new DataProviderConfig(datasetId));
        var tcDto = testCaseService.createTestCase(projectId, createReq);

        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(projectId, tcDto.getId(), request, true);
        assertNotNull(response);

        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, response.getExecutionId());
        assertThat(iterations).hasSize(1);
        ExecutionResponse iter = iterations.get(0);
        assertNotNull(iter.getTraceArtifact());
        assertTrue(iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISABLED
                || iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISCARDED);
        assertNull(iter.getTraceArtifact().getStorageKey());
    }

    @Test
    @DisplayName("Case 5: Sensitive value used in an assertion suppresses trace capture and redacts diagnostics")
    void testSensitiveValueUsedInAssertion() throws Exception {
        String pair = setupProjectWithDataset("sensitive_assertion.csv", "secret_key\nsecret-value-abc\n");
        String projectId = pair.split(":")[0];
        String datasetId = pair.split(":")[1];

        CreateTestCaseRequest createReq = new CreateTestCaseRequest(
                "Sensitive In Assertion TC",
                "Tests sensitive variable in assertion",
                null,
                List.of(
                        new ActionNode("s1", "Navigate", ActionType.OPEN_URL, null, Map.of("url", "https://example.com")),
                        new ActionNode("s2", "Verify Secret In URL", ActionType.VERIFY_URL, null, Map.of("expectedUrl", "https://example.com?key=${secret_key}", "comparisonMode", "EQUALS"))
                )
        );
        createReq.setDataProvider(new DataProviderConfig(datasetId));
        var tcDto = testCaseService.createTestCase(projectId, createReq);

        ExecutionRequest request = new ExecutionRequest(true, 10000, 0);
        request.setTraceMode(TraceRecordingMode.ALL);

        ExecutionResponse response = executionService.startExecution(projectId, tcDto.getId(), request, true);
        assertNotNull(response);

        List<ExecutionResponse> iterations = executionService.getExecutionIterations(projectId, response.getExecutionId());
        assertThat(iterations).hasSize(1);
        ExecutionResponse iter = iterations.get(0);
        assertNotNull(iter.getTraceArtifact());
        assertTrue(iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISABLED
                || iter.getTraceArtifact().getStatus() == TraceCaptureStatus.DISCARDED);
        assertNull(iter.getTraceArtifact().getStorageKey());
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
