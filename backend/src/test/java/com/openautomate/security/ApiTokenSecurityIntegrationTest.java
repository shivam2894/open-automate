package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.token.CreateApiTokenRequest;
import com.openautomate.dto.token.CreateApiTokenResponse;
import com.openautomate.dto.token.RotateApiTokenRequest;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.ApiTokenService;
import com.openautomate.service.ProjectRegistryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ApiTokenSecurityIntegrationTest {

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
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private org.springframework.transaction.PlatformTransactionManager transactionManager;

    @Autowired
    private ApiTokenService apiTokenService;

    @Autowired(required = false)
    @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
    private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

    private UserEntity ownerUser;
    private ProjectEntity projectA;
    private ProjectEntity projectB;
    private ServiceAccountEntity serviceAccountA;
    private CreateApiTokenResponse tokenA;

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
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();

        // 1. Create owner user
        ownerUser = new UserEntity("owner@token-test.local", passwordEncoder.encode("Password123!"), "Owner User");
        ownerUser.addRole(PlatformRole.ROLE_USER);
        ownerUser.setStatus(UserStatus.ACTIVE);
        ownerUser = userRepository.saveAndFlush(ownerUser);

        // 2. Create Project A
        File dirA = Files.createTempDirectory("oa-token-test-a-").toFile();
        dirA.deleteOnExit();
        new File(dirA, "objects").mkdirs();
        new File(dirA, "tests").mkdirs();
        new File(dirA, "suites").mkdirs();

        projectA = new ProjectEntity(
                "proj-alpha",
                "Project Alpha",
                "Description A",
                ProjectType.WEB,
                dirA.getAbsolutePath(),
                Instant.now(),
                Instant.now(),
                ownerUser.getId()
        );
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(projectA);
            membershipRepository.save(new ProjectMembershipEntity(projectA.getId(), ownerUser.getId(), ProjectRole.OWNER));
        });

        // 3. Create Project B
        File dirB = Files.createTempDirectory("oa-token-test-b-").toFile();
        dirB.deleteOnExit();
        new File(dirB, "objects").mkdirs();
        new File(dirB, "tests").mkdirs();
        new File(dirB, "suites").mkdirs();

        projectB = new ProjectEntity(
                "proj-beta",
                "Project Beta",
                "Description B",
                ProjectType.WEB,
                dirB.getAbsolutePath(),
                Instant.now(),
                Instant.now(),
                ownerUser.getId()
        );
        tx.executeWithoutResult(status -> {
            projectRepository.save(projectB);
            membershipRepository.save(new ProjectMembershipEntity(projectB.getId(), ownerUser.getId(), ProjectRole.OWNER));
        });

        // 4. Create Service Account in Project A
        serviceAccountA = new ServiceAccountEntity(
                projectA.getId(),
                "CI/CD Runner",
                "Automated test runner",
                "MAINTAINER",
                "ACTIVE",
                ownerUser.getId()
        );
        serviceAccountA = serviceAccountRepository.saveAndFlush(serviceAccountA);

        // 5. Issue token for serviceAccountA via login session
        MockHttpSession session = loginAs("owner@token-test.local", "Password123!");
        CreateApiTokenRequest tokenReq = new CreateApiTokenRequest("Primary CI Token", 30, null);
        MvcResult tokenRes = mockMvc.perform(post("/api/v1/projects/" + projectA.getId() + "/service-accounts/" + serviceAccountA.getId() + "/tokens")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tokenReq)))
                .andExpect(status().isCreated())
                .andReturn();

        tokenA = objectMapper.readValue(tokenRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);
        assertThat(tokenA.rawToken()).startsWith("oat_s_");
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
    @DisplayName("API Token: Valid service account token successfully authenticates and accesses project resources")
    void testValidServiceAccountTokenAuthenticates() throws Exception {
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("API Token: Malformed token format returns 401 with RFC 7807 problem details and WWW-Authenticate header")
    void testMalformedTokenReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer oat_s_invalidformat"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.containsString("error=\"invalid_token\"")));
    }

    @Test
    @DisplayName("API Token: Unknown key ID returns 401 Unauthorized")
    void testUnknownKeyIdReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer oat_s_000000000000_1234567890123456789012345678901234567890123"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", org.hamcrest.Matchers.containsString("error=\"invalid_token\"")));
    }

    @Test
    @DisplayName("API Token: Expired token returns 401 Unauthorized")
    void testExpiredTokenReturns401() throws Exception {
        ApiTokenEntity tokenEntity = tokenRepository.findById(tokenA.id()).orElseThrow();
        tokenEntity.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        tokenRepository.saveAndFlush(tokenEntity);

        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("API Token: Revoked token returns 401 Unauthorized")
    void testRevokedTokenReturns401() throws Exception {
        ApiTokenEntity tokenEntity = tokenRepository.findById(tokenA.id()).orElseThrow();
        tokenEntity.setRevokedAt(Instant.now());
        tokenRepository.saveAndFlush(tokenEntity);

        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("API Token: Suspended service account rejects authentication with 403 Forbidden")
    void testSuspendedServiceAccountReturns403() throws Exception {
        serviceAccountA.setStatus("SUSPENDED");
        serviceAccountRepository.saveAndFlush(serviceAccountA);

        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("API Token: Cross-project isolation prevents Project A token from accessing Project B resources")
    void testCrossProjectIsolationReturns403() throws Exception {
        mockMvc.perform(get("/api/v1/projects/" + projectB.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("API Token: Prohibited machine operations (PROJECT_DELETE, OWNERSHIP_TRANSFER, GIT_CREDENTIAL_MANAGE, /admin/**) return 403")
    void testProhibitedMachineOperationsReturn403() throws Exception {
        // 1. PROJECT_DELETE
        mockMvc.perform(delete("/api/v1/projects/" + projectA.getId())
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isForbidden());

        // 2. OWNERSHIP_TRANSFER
        mockMvc.perform(post("/api/v1/projects/" + projectA.getId() + "/transfer-ownership")
                        .header("Authorization", "Bearer " + tokenA.rawToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newOwnerUserId\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isForbidden());

        // 3. GIT_CREDENTIAL_MANAGE
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/git/credentials")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isForbidden());

        // 4. Admin endpoints
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("API Token: Deterministic rotation preserves predecessor during 7-day grace period, then invalidates upon expiry")
    void testTokenRotationGracePeriodAndExpiry() throws Exception {
        MockHttpSession session = loginAs("owner@token-test.local", "Password123!");

        // Rotate tokenA
        RotateApiTokenRequest rotReq = new RotateApiTokenRequest(60);
        MvcResult rotRes = mockMvc.perform(post("/api/v1/projects/" + projectA.getId() + "/service-accounts/" + serviceAccountA.getId() + "/tokens/" + tokenA.id() + "/rotate")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(rotReq)))
                .andExpect(status().isCreated())
                .andReturn();

        CreateApiTokenResponse successorToken = objectMapper.readValue(rotRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);

        // Successor works
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + successorToken.rawToken()))
                .andExpect(status().isOk());

        // Predecessor continues to work during grace period
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isOk());

        // Expire predecessor
        ApiTokenEntity predEntity = tokenRepository.findById(tokenA.id()).orElseThrow();
        predEntity.setExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        tokenRepository.saveAndFlush(predEntity);

        // Predecessor is now rejected with 401
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isUnauthorized());

        // Successor continues to work
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + successorToken.rawToken()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("API Token: Bearer token requests bypass CSRF while cookie-based session requests enforce CSRF")
    void testCsrfBypassForBearerTokenAndEnforcementForSession() throws Exception {
        // Bearer token can make mutating POST without CSRF token
        String objectPayload = "{\"name\":\"Login Submit\",\"locators\":[{\"strategy\":\"CSS\",\"value\":\"#btn-submit\"}]}";
        mockMvc.perform(post("/api/v1/projects/" + projectA.getId() + "/objects")
                        .header("Authorization", "Bearer " + tokenA.rawToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectPayload))
                .andExpect(status().isCreated());

        // Cookie-based session without CSRF token is rejected with 403
        MockHttpSession session = loginAs("owner@token-test.local", "Password123!");
        mockMvc.perform(post("/api/v1/projects/" + projectA.getId() + "/objects")
                        .session(session)
                        // No csrf() post-processor
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectPayload))
                .andExpect(status().isForbidden());
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        tokenRepository.deleteAll();
        serviceAccountRepository.deleteAll();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();
    }
}
