package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.suite.SuiteExecutionResponse;
import com.openautomate.dto.token.CreateApiTokenRequest;
import com.openautomate.dto.token.CreateApiTokenResponse;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.ServiceAccountEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.suite.SuiteExecutionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * End-to-end integration test validating the complete
 * Service-Account-to-Jenkins CI/CD workflow.
 * Verifies:
 * - Provisioning service account with MAINTAINER role
 * - Issuing oat_s_ bearer token
 * - POST /execute with Bearer authentication (returning 202 Accepted)
 * - Polling /suite-executions/{executionId} (returning 200 OK)
 * - Downloading /report/json and /report.json
 * - Downloading /report/html and /report.html
 * - Negative security tests: expired token (401), revoked token (401), invalid
 * signature (401),
 * insufficient permission (403 for VIEWER), cross-project IDOR (403),
 * prohibited admin ops (403).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class JenkinsCiCdIntegrationWorkflowTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private UserJpaRepository userRepository;

        @Autowired
        private ProjectJpaRepository projectRepository;

        @Autowired
        private ProjectMembershipJpaRepository membershipRepository;

        @Autowired
        private ServiceAccountJpaRepository serviceAccountRepository;

        @Autowired
        private ApiTokenJpaRepository tokenRepository;

        @Autowired
        private com.openautomate.repository.ExecutionJpaRepository executionRepository;

        @Autowired
        private SecurityAuditEventJpaRepository auditRepository;

        @Autowired
        private PasswordEncoder passwordEncoder;

        @Autowired
        private ProjectRegistryService projectRegistryService;

        @Autowired
        private org.springframework.transaction.PlatformTransactionManager transactionManager;

        @MockitoBean
        private SuiteExecutionService suiteExecutionService;

        @Autowired(required = false)
        @Qualifier("stringRedisStateTemplate")
        private StringRedisTemplate redisStateTemplate;

        private UserEntity ownerUser;
        private ProjectEntity project;
        private ServiceAccountEntity serviceAccountMaintainer;
        private CreateApiTokenResponse rawToken;

        @BeforeEach
        void setUp() throws Exception {
                if (redisStateTemplate != null) {
                        var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
                        if (keys != null && !keys.isEmpty()) {
                                redisStateTemplate.delete(keys);
                        }
                }
                tokenRepository.deleteAll();
                serviceAccountRepository.deleteAll();
                executionRepository.deleteAllInBatch();
                projectRepository.deleteAll();
                membershipRepository.deleteAll();
                userRepository.deleteAll();
                projectRegistryService.clear();

                // 1. Create owner user
                ownerUser = new UserEntity("owner@jenkins-test.local", passwordEncoder.encode("Password123!"),
                                "Jenkins Owner");
                ownerUser = userRepository.save(ownerUser);

                // 2. Create test project with owner membership in single transaction
                Instant now = Instant.now();
                project = new ProjectEntity(
                                "jenkins-ci-project",
                                "Jenkins CI Project",
                                "Description",
                                ProjectType.WEB,
                                "/tmp/jenkins-ci-project",
                                now,
                                now,
                                ownerUser.getId());

                ProjectMembershipEntity membership = new ProjectMembershipEntity(
                                project.getId(),
                                ownerUser.getId(),
                                ProjectRole.OWNER);

                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                        projectRepository.save(project);
                        membershipRepository.save(membership);
                });

                // Register in registry service
                com.openautomate.model.Project domainProject = new com.openautomate.model.Project(
                                project.getId(),
                                project.getName(),
                                null,
                                project.getProjectType(),
                                project.getFilesystemPath(),
                                now,
                                now,
                                ownerUser.getId());
                projectRegistryService.save(domainProject);

                // 3. Create Service Account with MAINTAINER role
                serviceAccountMaintainer = new ServiceAccountEntity(
                                project.getId(),
                                "jenkins-pipeline-runner",
                                "Jenkins CI Pipeline Agent",
                                "MAINTAINER",
                                "ACTIVE",
                                ownerUser.getId());
                serviceAccountMaintainer = serviceAccountRepository.saveAndFlush(serviceAccountMaintainer);

                // 4. Issue API token via authenticated owner session
                MockHttpSession session = loginAs("owner@jenkins-test.local", "Password123!");
                CreateApiTokenRequest tokenReq = new CreateApiTokenRequest("jenkins-worker-token", 30, null);
                MvcResult tokenRes = mockMvc
                                .perform(post("/api/v1/projects/" + project.getId() + "/service-accounts/"
                                                + serviceAccountMaintainer.getId() + "/tokens")
                                                .session(session)
                                                .with(csrf())
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(tokenReq)))
                                .andExpect(status().isCreated())
                                .andReturn();

                rawToken = objectMapper.readValue(tokenRes.getResponse().getContentAsString(),
                                CreateApiTokenResponse.class);
        }

        private MockHttpSession loginAs(String email, String password) throws Exception {
                LoginRequestDto req = new LoginRequestDto(email, password);
                MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isOk())
                                .andReturn();
                return (MockHttpSession) res.getRequest().getSession();
        }

        @Test
        @DisplayName("Complete Jenkins CI/CD Workflow: Trigger suite -> Poll status -> Download reports")
        void testCompleteJenkinsCiCdWorkflow() throws Exception {
                String bearerToken = "Bearer " + rawToken.rawToken();
                String executionId = "exec-jenkins-001";
                String suiteId = "smoke-suite";

                // Mock SuiteExecutionService behavior
                SuiteExecutionResponse runningResponse = new SuiteExecutionResponse();
                runningResponse.setSuiteExecutionId(executionId);
                runningResponse.setProjectId(project.getId());
                runningResponse.setSuiteId(suiteId);
                runningResponse.setStatus(SuiteExecutionStatus.RUNNING);

                SuiteExecutionResponse passedResponse = new SuiteExecutionResponse();
                passedResponse.setSuiteExecutionId(executionId);
                passedResponse.setProjectId(project.getId());
                passedResponse.setSuiteId(suiteId);
                passedResponse.setStatus(SuiteExecutionStatus.PASSED);

                when(suiteExecutionService.startSuiteExecution(eq(project.getId()), eq(suiteId), any()))
                                .thenReturn(runningResponse);
                when(suiteExecutionService.getExecution(eq(project.getId()), eq(executionId)))
                                .thenReturn(passedResponse);

                String sampleJsonReport = "{\"id\":\"" + executionId
                                + "\",\"status\":\"PASSED\",\"totalCases\":5,\"passed\":5}";
                String sampleHtmlReport = "<html><body><h1>Suite Execution Report</h1><p>Status: PASSED</p></body></html>";

                when(suiteExecutionService.getSuiteReportResource(eq(project.getId()), eq(executionId), eq("json")))
                                .thenReturn(new ByteArrayResource(sampleJsonReport.getBytes(StandardCharsets.UTF_8)));
                when(suiteExecutionService.getSuiteReportResource(eq(project.getId()), eq(executionId), eq("html")))
                                .thenReturn(new ByteArrayResource(sampleHtmlReport.getBytes(StandardCharsets.UTF_8)));

                // 1. Submit execution request via POST (stateless bearer token, no CSRF cookie
                // needed)
                mockMvc.perform(post("/api/v1/projects/{projectId}/suites/{suiteId}/execute", project.getId(), suiteId)
                                .header("Authorization", bearerToken)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"headless\":true,\"browserMode\":\"ISOLATED\"}"))
                                .andExpect(status().isAccepted())
                                .andExpect(jsonPath("$.suiteExecutionId").value(executionId))
                                .andExpect(jsonPath("$.status").value("RUNNING"));

                // 2. Poll execution status until terminal
                mockMvc.perform(get("/api/v1/projects/{projectId}/suite-executions/{executionId}", project.getId(),
                                executionId)
                                .header("Authorization", bearerToken))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.suiteExecutionId").value(executionId))
                                .andExpect(jsonPath("$.status").value("PASSED"));

                // 3. Download JSON report via /report/json
                mockMvc.perform(get("/api/v1/projects/{projectId}/suite-executions/{executionId}/report/json",
                                project.getId(), executionId)
                                .header("Authorization", bearerToken))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                                .andExpect(content().string(sampleJsonReport));

                // 4. Download JSON report via /report.json (legacy/alternate alias)
                mockMvc.perform(get("/api/v1/projects/{projectId}/suite-executions/{executionId}/report.json",
                                project.getId(), executionId)
                                .header("Authorization", bearerToken))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                                .andExpect(content().string(sampleJsonReport));

                // 5. Download HTML report via /report/html
                mockMvc.perform(get("/api/v1/projects/{projectId}/suite-executions/{executionId}/report/html",
                                project.getId(), executionId)
                                .header("Authorization", bearerToken))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.TEXT_HTML))
                                .andExpect(content().string(sampleHtmlReport));

                // 6. Download HTML report via /report.html (legacy/alternate alias)
                mockMvc.perform(get("/api/v1/projects/{projectId}/suite-executions/{executionId}/report.html",
                                project.getId(), executionId)
                                .header("Authorization", bearerToken))
                                .andExpect(status().isOk())
                                .andExpect(content().contentType(MediaType.TEXT_HTML))
                                .andExpect(content().string(sampleHtmlReport));
        }

        @Test
        @DisplayName("Negative Security: Expired token is rejected with 401 Unauthorized")
        void testExpiredTokenRejected() throws Exception {
                // Manually update token expiry to past
                tokenRepository.findAll().forEach(t -> {
                        t.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
                        tokenRepository.save(t);
                });

                mockMvc.perform(post("/api/v1/projects/{projectId}/suites/smoke-suite/execute", project.getId())
                                .header("Authorization", "Bearer " + rawToken.rawToken())
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isUnauthorized())
                                .andExpect(header().string("WWW-Authenticate",
                                                org.hamcrest.Matchers.containsString("error=\"invalid_token\"")));
        }

        @Test
        @DisplayName("Negative Security: Revoked token is rejected with 401 Unauthorized")
        void testRevokedTokenRejected() throws Exception {
                // Revoke token via DELETE endpoint
                MockHttpSession session = loginAs("owner@jenkins-test.local", "Password123!");
                mockMvc.perform(delete("/api/v1/projects/{projectId}/service-accounts/{saId}/tokens/{tokenId}",
                                project.getId(), serviceAccountMaintainer.getId(), rawToken.id())
                                .session(session)
                                .with(csrf()))
                                .andExpect(status().isNoContent());

                mockMvc.perform(post("/api/v1/projects/{projectId}/suites/smoke-suite/execute", project.getId())
                                .header("Authorization", "Bearer " + rawToken.rawToken())
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isUnauthorized())
                                .andExpect(header().string("WWW-Authenticate",
                                                org.hamcrest.Matchers.containsString("error=\"invalid_token\"")));
        }

        @Test
        @DisplayName("Negative Security: Tampered / invalid token secret is rejected with 401 Unauthorized")
        void testTamperedTokenRejected() throws Exception {
                String invalidToken = rawToken.rawToken().substring(0, rawToken.rawToken().length() - 4) + "XyZ9";

                mockMvc.perform(post("/api/v1/projects/{projectId}/suites/smoke-suite/execute", project.getId())
                                .header("Authorization", "Bearer " + invalidToken)
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Negative Security: Service account with VIEWER role rejected from executing test suite with 403 Forbidden")
        void testViewerServiceAccountCannotExecuteSuite() throws Exception {
                // Create viewer service account and token
                ServiceAccountEntity saViewer = new ServiceAccountEntity(
                                project.getId(),
                                "jenkins-read-only",
                                "Viewer SA",
                                "VIEWER",
                                "ACTIVE",
                                ownerUser.getId());
                saViewer = serviceAccountRepository.saveAndFlush(saViewer);

                MockHttpSession session = loginAs("owner@jenkins-test.local", "Password123!");
                CreateApiTokenRequest tokenReq = new CreateApiTokenRequest("viewer-token", 30, null);
                MvcResult tokenRes = mockMvc
                                .perform(post("/api/v1/projects/" + project.getId() + "/service-accounts/"
                                                + saViewer.getId() + "/tokens")
                                                .session(session)
                                                .with(csrf())
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(objectMapper.writeValueAsString(tokenReq)))
                                .andExpect(status().isCreated())
                                .andReturn();

                CreateApiTokenResponse viewerToken = objectMapper.readValue(tokenRes.getResponse().getContentAsString(),
                                CreateApiTokenResponse.class);

                mockMvc.perform(post("/api/v1/projects/{projectId}/suites/smoke-suite/execute", project.getId())
                                .header("Authorization", "Bearer " + viewerToken.rawToken())
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Negative Security: Service account cannot access other project's resources (IDOR defense)")
        void testServiceAccountCrossProjectAccessBlocked() throws Exception {
                // Create second project
                Instant now = Instant.now();
                ProjectEntity projectB = new ProjectEntity(
                                "other-project",
                                "Other Project",
                                "Desc",
                                ProjectType.WEB,
                                "/tmp/other-project",
                                now,
                                now,
                                ownerUser.getId());
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                        projectRepository.save(projectB);
                        membershipRepository.save(new ProjectMembershipEntity(projectB.getId(), ownerUser.getId(),
                                        ProjectRole.OWNER));
                });

                // Attempt to execute suite on projectB using token for projectA
                mockMvc.perform(post("/api/v1/projects/{projectId}/suites/smoke-suite/execute", projectB.getId())
                                .header("Authorization", "Bearer " + rawToken.rawToken())
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Negative Security: Machine token is strictly prohibited from administrative operations (e.g. project deletion)")
        void testMachineTokenCannotPerformAdministrativeDeletion() throws Exception {
                mockMvc.perform(delete("/api/v1/projects/{projectId}", project.getId())
                                .header("Authorization", "Bearer " + rawToken.rawToken()))
                                .andExpect(status().isForbidden());
        }
}
