package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Milestone 11 Phase 11E: Remote Artifact Streaming & Multi-Upload Token Integration Test Suite.
 * Validates upload authorization, grace periods, atomic generation fencing, database-level idempotency,
 * checksum verification, oversized payload rejection, path traversal protection, and artifact retrieval/download.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@org.springframework.test.context.TestPropertySource(properties = {
        "openautomate.redis.enabled=false"
})
class GridArtifactStreamingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExecutionJpaRepository executionRepository;

    @Autowired
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;

    @Autowired
    private ExecutionWorkerJpaRepository workerRepository;

    @Autowired
    private ExecutionArtifactJpaRepository artifactRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    private String testExecutionId;
    private String testAssignmentId;
    private String testWorkerId;
    private String testIncarnationId;
    private String testUploadToken;
    private String testUploadTokenHash;
    private long testClaimGeneration = 2L;
    private String testProjectId;

    private GridWorkerAuthenticationToken createWorkerAuth(String workerId, String incarnationId) {
        GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, incarnationId, "SESSION");
        return new GridWorkerAuthenticationToken(principal);
    }

    private String sha256Hex(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder hex = new StringBuilder();
            for (byte b : hash) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @BeforeEach
    void setUp() {
        testExecutionId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
        testAssignmentId = "assign-" + UUID.randomUUID().toString().substring(0, 8);
        testWorkerId = "worker-artifact-test";
        testIncarnationId = UUID.randomUUID().toString();
        testUploadToken = "aut_" + UUID.randomUUID().toString().replace("-", "");
        testUploadTokenHash = sha256Hex(testUploadToken.getBytes(StandardCharsets.UTF_8));

        UserEntity user = userRepository.findByEmailIgnoreCase("admin@openautomate.local").orElseGet(() -> {
            UserEntity u = new UserEntity();
            u.setId(UUID.randomUUID());
            u.setEmail("admin@openautomate.local");
            u.setFullName("Admin User");
            u.setPasswordHash("$2a$12$e80y6f/8.kGj0/Fq4.wO3uO1P9.vC8Bq2X.6jK9xV4v3Z7m2A9yye");
            u.setStatus(UserStatus.ACTIVE);
            u.setCreatedAt(Instant.now());
            u.setUpdatedAt(Instant.now());
            return userRepository.save(u);
        });

        final UUID ownerId = user.getId();
        final String projId = "proj-artifact-test-" + UUID.randomUUID().toString().substring(0, 8);
        testProjectId = projId;
        org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            jdbcTemplate.update(
                    "INSERT INTO projects (id, name, project_type, filesystem_path, owner_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    projId, "Artifact Test Project " + projId, "WEB", "/tmp/" + projId, ownerId
            );
            jdbcTemplate.update(
                    "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    UUID.randomUUID(), projId, ownerId, "OWNER"
            );
        });
        ProjectEntity project = projectRepository.findById(projId).orElseThrow();

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity();
        worker.setWorkerId(testWorkerId);
        worker.setWorkerIncarnationId(testIncarnationId);
        worker.setHostname("worker.local");
        worker.setIpAddress("127.0.0.1");
        worker.setOs("DARWIN");
        worker.setArchitecture("x86_64");
        worker.setMaxConcurrency(2);
        worker.setActiveConcurrency(1);
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("dummy_hash");
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(3600));
        workerRepository.save(worker);

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId(testExecutionId);
        execution.setProject(project);
        execution.setTestCaseId("tc-1");
        execution.setTestCaseName("Artifact Test Case");
        execution.setStatus(ExecutionStatus.RUNNING);
        execution.setClaimedByWorker(testWorkerId + ":" + testIncarnationId);
        execution.setClaimGeneration(testClaimGeneration);
        execution.setClaimExpiresAt(Instant.now().plusSeconds(300));
        execution.setStartTime(Instant.now());
        executionRepository.save(execution);

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId(testAssignmentId);
        assignment.setExecutionId(testExecutionId);
        assignment.setWorkerId(testWorkerId);
        assignment.setWorkerIncarnationId(testIncarnationId);
        assignment.setClaimGeneration(testClaimGeneration);
        assignment.setStatus(AssignmentStatus.ASSIGNED);
        assignment.setAssignedAt(Instant.now());
        assignment.setLastHeartbeatAt(Instant.now());
        assignment.setUploadTokenHash(testUploadTokenHash);
        assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(600));
        assignment.setUploadTokenRevoked(false);
        assignmentRepository.save(assignment);
    }

    @AfterEach
    void tearDown() {
        if (testProjectId != null) {
            org.springframework.transaction.support.TransactionTemplate tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
            tx.executeWithoutResult(status -> {
                jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id = ?", testExecutionId);
                jdbcTemplate.update("DELETE FROM executions WHERE id = ?", testExecutionId);
                jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE assignment_id = ?", testAssignmentId);
                jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?", testProjectId);
                jdbcTemplate.update("DELETE FROM projects WHERE id = ?", testProjectId);
            });
        }
    }

    @Test
    @DisplayName("Test 1: Valid artifact upload returns 201 Created and persists metadata")
    void test1_validArtifactUpload_success201() throws Exception {
        byte[] content = "playwright-trace-content-zip-bytes".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE")
                        .param("idempotencyKey", "trace-" + testExecutionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.uploadStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.idempotentRetry").value(false))
                .andExpect(jsonPath("$.storedSizeBytes").value(content.length))
                .andExpect(jsonPath("$.sha256Checksum").value(sha256Hex(content)));

        assertThat(artifactRepository.findByExecutionId(testExecutionId)).hasSize(1);
    }

    @Test
    @DisplayName("Test 2: Idempotent retry with identical content returns 200 OK with idempotentRetry=true")
    void test2_idempotentRetry_identicalContent() throws Exception {
        byte[] content = "screenshot-png-content-12345".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "step-1-failure.png", "image/png", content);
        String idempKey = "screenshot-step-1-" + testExecutionId;

        // First upload -> 201 Created
        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "STEP_FAILURE")
                        .param("idempotencyKey", idempKey)
                        .param("stepIndex", "1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.idempotentRetry").value(false));

        // Exact retry with identical content -> 200 OK
        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "STEP_FAILURE")
                        .param("idempotencyKey", idempKey)
                        .param("stepIndex", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uploadStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.idempotentRetry").value(true));

        // Exactly 1 artifact in database
        assertThat(artifactRepository.findByExecutionId(testExecutionId)).hasSize(1);
    }

    @Test
    @DisplayName("Test 3: Conflicting retry with different content returns 409 Conflict")
    void test3_conflictingRetry_differentContent_returns409() throws Exception {
        byte[] content1 = "first-trace-content".getBytes(StandardCharsets.UTF_8);
        byte[] content2 = "modified-conflicting-trace-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file1 = new MockMultipartFile("file", "trace.zip", "application/zip", content1);
        MockMultipartFile file2 = new MockMultipartFile("file", "trace.zip", "application/zip", content2);
        String idempKey = "conflict-trace-" + testExecutionId;

        // First upload succeeds
        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file1)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE")
                        .param("idempotencyKey", idempKey))
                .andExpect(status().isCreated());

        // Conflicting retry with same key but different checksum must fail with 409
        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file2)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE")
                        .param("idempotencyKey", idempKey))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Test 4: Invalid upload token returns 403 Forbidden")
    void test4_invalidUploadToken_returns403() throws Exception {
        byte[] content = "some-data".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", "aut_completely_invalid_token")
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Test 5: Expired upload token past grace period returns 403 Forbidden")
    void test5_expiredTokenPastGracePeriod_returns403() throws Exception {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findById(testAssignmentId).orElseThrow();
        assignment.setUploadTokenExpiresAt(Instant.now().minusSeconds(600)); // expired 10 minutes ago
        assignmentRepository.save(assignment);

        byte[] content = "some-data".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Test 6: Valid upload during 5-minute post-completion grace period returns 201 Created")
    void test6_validUploadDuringPostCompletionGracePeriod() throws Exception {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findById(testAssignmentId).orElseThrow();
        assignment.setStatus(AssignmentStatus.COMPLETED);
        // Expiry locked to 5 minutes after completion
        assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(250));
        assignmentRepository.save(assignment);

        byte[] content = "grace-period-trace-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE")
                        .param("idempotencyKey", "grace-trace-" + testExecutionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.uploadStatus").value("COMPLETED"));
    }

    @Test
    @DisplayName("Test 7: Stale claim generation returns 409 Conflict (fenced upload)")
    void test7_staleClaimGeneration_returns409() throws Exception {
        // Increment execution claim generation to fence assignment
        ExecutionEntity execution = executionRepository.findById(testExecutionId).orElseThrow();
        execution.setClaimGeneration(testClaimGeneration + 1);
        executionRepository.save(execution);

        byte[] content = "stale-trace-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE")
                        .param("idempotencyKey", "stale-trace"))
                .andExpect(status().isConflict());
    }

    @Test
    @DisplayName("Test 8: Revoked token returns 403 Forbidden")
    void test8_revokedToken_returns403() throws Exception {
        ExecutionWorkerAssignmentEntity assignment = assignmentRepository.findById(testAssignmentId).orElseThrow();
        assignment.setUploadTokenRevoked(true);
        assignmentRepository.save(assignment);

        byte[] content = "revoked-trace-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Test 9: Path traversal filename attempts are safely sanitized and contained")
    void test9_pathTraversalSanitized() throws Exception {
        byte[] content = "root:x:0:0:root:/root:/bin/bash\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "../../../../etc/passwd", "text/plain", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "CONSOLE_LOG")
                        .param("idempotencyKey", "traversal-" + testExecutionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.filename").value("passwd")); // sanitized filename, no ..
    }

    @Test
    @DisplayName("Test 10: SHA-256 Checksum mismatch returns 422 Unprocessable Entity")
    void test10_sha256ChecksumMismatch_returns422() throws Exception {
        byte[] content = "trace-content".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", content);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "TRACE")
                        .param("sha256", "0000000000000000000000000000000000000000000000000000000000000000")
                        .param("idempotencyKey", "checksum-mismatch-" + testExecutionId))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("Test 11: Oversized file exceeding configured limit returns 413 Payload Too Large")
    void test11_oversizedFile_returns413() throws Exception {
        // Screenshot max is 10MB; upload 11MB file
        byte[] oversizedBytes = new byte[11 * 1024 * 1024];
        MockMultipartFile file = new MockMultipartFile("file", "screenshot.png", "image/png", oversizedBytes);

        mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "SCREENSHOT")
                        .param("idempotencyKey", "oversized-" + testExecutionId))
                .andExpect(status().isPayloadTooLarge());
    }

    @Test
    @DisplayName("Test 12: Query and download uploaded artifact via execution endpoints")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void test12_queryAndDownloadArtifact() throws Exception {
        byte[] content = "log-content-entry-line-1\nlog-content-entry-line-2\n".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "console.log", "text/plain", content);

        String responseJson = mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "CONSOLE_LOG")
                        .param("idempotencyKey", "console-query-" + testExecutionId))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        String artifactId = objectMapper.readTree(responseJson).get("artifactId").asText();
        assertThat(artifactId).isNotBlank();

        // Query artifacts list for execution
        mockMvc.perform(get("/api/v1/executions/{executionId}/artifacts", testExecutionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].id").value(artifactId))
                .andExpect(jsonPath("$[0].artifactType").value("CONSOLE_LOG"))
                .andExpect(jsonPath("$[0].existsOnDisk").value(true))
                .andExpect(jsonPath("$[0].integrityValid").value(true));

        // Download artifact resource
        mockMvc.perform(get("/api/v1/executions/{executionId}/artifacts/{artifactId}/download", testExecutionId, artifactId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("attachment; filename=\"console.log\"")))
                .andExpect(content().bytes(content));
    }

    @Test
    @DisplayName("Test 13: Video artifact upload returns 201 Created and persists videos/video.webm storage key")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void test13_videoArtifactUpload_persistsVideosStorageKey() throws Exception {
        byte[] content = new byte[]{(byte) 0x1A, (byte) 0x45, (byte) 0xDF, (byte) 0xA3, 0x01, 0x02, 0x03, 0x04};
        MockMultipartFile file = new MockMultipartFile("file", "video.webm", "video/webm", content);

        String responseJson = mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "VIDEO")
                        .param("idempotencyKey", "video-main-" + testExecutionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.uploadStatus").value("COMPLETED"))
                .andExpect(jsonPath("$.artifactType").value("VIDEO"))
                .andExpect(jsonPath("$.filename").value("video.webm"))
                .andExpect(jsonPath("$.storedSizeBytes").value(content.length))
                .andExpect(jsonPath("$.sha256Checksum").value(sha256Hex(content)))
                .andReturn().getResponse().getContentAsString();

        String artifactId = objectMapper.readTree(responseJson).get("artifactId").asText();
        assertThat(artifactId).isNotBlank();

        ExecutionArtifactEntity entity = artifactRepository.findById(artifactId).orElseThrow();
        assertThat(entity.getArtifactType()).isEqualTo("VIDEO");
        assertThat(entity.getStorageKey()).isEqualTo("videos/video.webm");
        assertThat(entity.getFilename()).isEqualTo("video.webm");

        // Download via execution endpoint
        mockMvc.perform(get("/api/v1/executions/{executionId}/artifacts/{artifactId}/download", testExecutionId, artifactId))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", containsString("attachment; filename=\"video.webm\"")))
                .andExpect(content().bytes(content));
    }

    @Test
    @DisplayName("Test 14: Multi-page popup video upload persists videos/video-popup-1.webm")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void test14_popupVideoArtifactUpload_persistsPopupKey() throws Exception {
        byte[] content = new byte[]{(byte) 0x1A, (byte) 0x45, (byte) 0xDF, (byte) 0xA3, 0x05, 0x06, 0x07};
        MockMultipartFile file = new MockMultipartFile("file", "video-popup-1.webm", "video/webm", content);

        String responseJson = mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "VIDEO")
                        .param("idempotencyKey", "video-popup-1-" + testExecutionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.artifactType").value("VIDEO"))
                .andExpect(jsonPath("$.filename").value("video-popup-1.webm"))
                .andReturn().getResponse().getContentAsString();

        String artifactId = objectMapper.readTree(responseJson).get("artifactId").asText();
        ExecutionArtifactEntity entity = artifactRepository.findById(artifactId).orElseThrow();
        assertThat(entity.getStorageKey()).isEqualTo("videos/video-popup-1.webm");
    }

    @Test
    @DisplayName("Test 15: Structured JSON console logs upload persists logs/console-logs.json")
    @WithMockUser(username = "admin@openautomate.local", roles = {"ADMIN"})
    void test15_structuredConsoleLogsJsonUpload() throws Exception {
        byte[] content = "[{\"level\":\"INFO\",\"text\":\"Page loaded\"}]".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "console-logs.json", "application/json", content);

        String responseJson = mockMvc.perform(multipart("/api/v1/grid/workers/{workerId}/assignments/{assignmentId}/artifacts",
                        testWorkerId, testAssignmentId)
                        .file(file)
                        .header("X-Artifact-Upload-Token", testUploadToken)
                        .with(authentication(createWorkerAuth(testWorkerId, testIncarnationId)))
                        .with(csrf())
                        .param("artifactType", "CONSOLE_LOG")
                        .param("idempotencyKey", "console-json-" + testExecutionId))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.artifactType").value("CONSOLE_LOG"))
                .andExpect(jsonPath("$.filename").value("console-logs.json"))
                .andReturn().getResponse().getContentAsString();

        String artifactId = objectMapper.readTree(responseJson).get("artifactId").asText();
        ExecutionArtifactEntity entity = artifactRepository.findById(artifactId).orElseThrow();
        assertThat(entity.getStorageKey()).isEqualTo("logs/console-logs.json");

        // Download via execution endpoint
        mockMvc.perform(get("/api/v1/executions/{executionId}/artifacts/{artifactId}/download", testExecutionId, artifactId))
                .andExpect(status().isOk())
                .andExpect(content().bytes(content));
    }
}
