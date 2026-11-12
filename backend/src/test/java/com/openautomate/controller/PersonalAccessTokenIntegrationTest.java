package com.openautomate.controller;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.token.ApiTokenSummaryResponse;
import com.openautomate.dto.token.CreateApiTokenResponse;
import com.openautomate.dto.token.CreatePersonalTokenRequest;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ApiTokenJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ApiTokenEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class PersonalAccessTokenIntegrationTest {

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
    private ApiTokenJpaRepository tokenRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
    private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

    private UserEntity userA;
    private UserEntity userB;
    private UserEntity adminUser;
    private ProjectEntity projectA;

    @BeforeEach
    void setUp() throws Exception {
        if (redisStateTemplate != null) {
            var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
            if (keys != null && !keys.isEmpty()) {
                redisStateTemplate.delete(keys);
            }
        }
        tokenRepository.deleteAll();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            // User A (Regular user)
            userA = new UserEntity("usera@openautomate.local", passwordEncoder.encode("Password123!"), "Alice Developer");
            userA.addRole(PlatformRole.ROLE_USER);
            userA.setStatus(UserStatus.ACTIVE);
            userA = userRepository.save(userA);

            // User B (Another regular user)
            userB = new UserEntity("userb@openautomate.local", passwordEncoder.encode("Password123!"), "Bob Developer");
            userB.addRole(PlatformRole.ROLE_USER);
            userB.setStatus(UserStatus.ACTIVE);
            userB = userRepository.save(userB);

            // Admin User
            adminUser = new UserEntity("admin@openautomate.local", passwordEncoder.encode("Password123!"), "Admin User");
            adminUser.addRole(PlatformRole.ROLE_ADMIN);
            adminUser.addRole(PlatformRole.ROLE_USER);
            adminUser.setStatus(UserStatus.ACTIVE);
            adminUser = userRepository.save(adminUser);
        });

        // Create Project A owned by User A
        File dirA = Files.createTempDirectory("oa-pat-test-a-").toFile();
        dirA.deleteOnExit();
        new File(dirA, "objects").mkdirs();
        new File(dirA, "tests").mkdirs();
        new File(dirA, "suites").mkdirs();

        tx.executeWithoutResult(status -> {
            projectA = new ProjectEntity(
                    "proj-pat-a",
                    "PAT Test Project",
                    "Description",
                    ProjectType.WEB,
                    dirA.getAbsolutePath(),
                    Instant.now(),
                    Instant.now(),
                    userA.getId()
            );
            projectRepository.save(projectA);
            membershipRepository.save(new ProjectMembershipEntity(projectA.getId(), userA.getId(), ProjectRole.OWNER));
        });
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
    @DisplayName("PAT: Unauthenticated request to /api/v1/auth/tokens returns 401")
    void testUnauthenticatedAccessReturns401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/tokens"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("PAT: User can create a personal token and receives raw token once")
    void testCreatePersonalTokenSuccess() throws Exception {
        MockHttpSession session = loginAs("usera@openautomate.local", "Password123!");
        CreatePersonalTokenRequest request = new CreatePersonalTokenRequest("CLI Access Token", 30);

        MvcResult result = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andExpect(jsonPath("$.name").value("CLI Access Token"))
                .andExpect(jsonPath("$.tokenType").value("PERSONAL_ACCESS"))
                .andExpect(jsonPath("$.keyId").isNotEmpty())
                .andExpect(jsonPath("$.rawToken").value(startsWith("oat_p_")))
                .andExpect(jsonPath("$.expiresAt").isNotEmpty())
                .andReturn();

        CreateApiTokenResponse response = objectMapper.readValue(result.getResponse().getContentAsString(), CreateApiTokenResponse.class);
        assertThat(response.rawToken()).startsWith("oat_p_" + response.keyId() + "_");

        // Verify audit event emitted
        assertThat(auditRepository.findAll().stream()
                .anyMatch(a -> "PERSONAL_TOKEN_CREATED".equals(a.getEventType()))).isTrue();
    }

    @Test
    @DisplayName("PAT: Validation rejects blank name, too short name, and invalid expiration ranges")
    void testCreatePersonalTokenValidation() throws Exception {
        MockHttpSession session = loginAs("usera@openautomate.local", "Password123!");

        // 1. Blank name
        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("", 30))))
                .andExpect(status().isBadRequest());

        // 2. Name too short (< 2 chars)
        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("X", 30))))
                .andExpect(status().isBadRequest());

        // 3. Expiration < 1 day
        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Test Token", 0))))
                .andExpect(status().isBadRequest());

        // 4. Expiration > 365 days
        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(session)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Test Token", 400))))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("PAT: Session creation requires CSRF token; missing CSRF returns 403")
    void testCreatePersonalTokenRequiresCsrfForSession() throws Exception {
        MockHttpSession session = loginAs("usera@openautomate.local", "Password123!");
        CreatePersonalTokenRequest request = new CreatePersonalTokenRequest("No CSRF Token", 30);

        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(session)
                        // Intentionally omitting .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PAT: Token list returns only the authenticated user's tokens without raw secret or hash")
    void testListTokensUserIsolationAndSecretPrivacy() throws Exception {
        MockHttpSession sessionA = loginAs("usera@openautomate.local", "Password123!");
        MockHttpSession sessionB = loginAs("userb@openautomate.local", "Password123!");

        // User A creates a token
        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Alice Token", 30))))
                .andExpect(status().isCreated());

        // User B creates a token
        mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(sessionB)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Bob Token", 60))))
                .andExpect(status().isCreated());

        // User A lists tokens
        MvcResult resA = mockMvc.perform(get("/api/v1/auth/tokens").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Alice Token"))
                .andExpect(jsonPath("$[0].rawToken").doesNotExist())
                .andExpect(jsonPath("$[0].tokenHash").doesNotExist())
                .andExpect(jsonPath("$[0].isExpired").value(false))
                .andExpect(jsonPath("$[0].isRevoked").value(false))
                .andReturn();

        List<ApiTokenSummaryResponse> tokensA = objectMapper.readValue(
                resA.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );
        assertThat(tokensA).hasSize(1);
        assertThat(tokensA.get(0).name()).isEqualTo("Alice Token");
        assertThat(tokensA.get(0).userId()).isEqualTo(userA.getId());

        // User B lists tokens
        MvcResult resB = mockMvc.perform(get("/api/v1/auth/tokens").session(sessionB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Bob Token"))
                .andReturn();

        List<ApiTokenSummaryResponse> tokensB = objectMapper.readValue(
                resB.getResponse().getContentAsString(),
                new TypeReference<>() {}
        );
        assertThat(tokensB).hasSize(1);
        assertThat(tokensB.get(0).name()).isEqualTo("Bob Token");
        assertThat(tokensB.get(0).userId()).isEqualTo(userB.getId());
    }

    @Test
    @DisplayName("PAT: User can revoke their own token; subsequent Bearer authentication is rejected with 401")
    void testRevokeOwnTokenLifecycle() throws Exception {
        MockHttpSession sessionA = loginAs("usera@openautomate.local", "Password123!");

        // Create token
        MvcResult createRes = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("To Be Revoked", 30))))
                .andExpect(status().isCreated())
                .andReturn();

        CreateApiTokenResponse created = objectMapper.readValue(createRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);

        // Verify Bearer token works before revocation
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + created.rawToken()))
                .andExpect(status().isOk());

        // Revoke token
        mockMvc.perform(delete("/api/v1/auth/tokens/" + created.id())
                        .session(sessionA)
                        .with(csrf()))
                .andExpect(status().isNoContent());

        // Verify audit event
        assertThat(auditRepository.findAll().stream()
                .anyMatch(a -> "PERSONAL_TOKEN_REVOKED".equals(a.getEventType()))).isTrue();

        // Verify Bearer token is rejected with 401 after revocation
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + created.rawToken()))
                .andExpect(status().isUnauthorized());

        // Verify token status in list reflects isRevoked / revoked = true
        mockMvc.perform(get("/api/v1/auth/tokens").session(sessionA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].isRevoked").value(true))
                .andExpect(jsonPath("$[0].revoked").value(true))
                .andExpect(jsonPath("$[0].revokedAt").isNotEmpty());
    }

    @Test
    @DisplayName("PAT: IDOR defense - User B cannot revoke User A's token")
    void testUserCannotRevokeOtherUserToken() throws Exception {
        MockHttpSession sessionA = loginAs("usera@openautomate.local", "Password123!");
        MockHttpSession sessionB = loginAs("userb@openautomate.local", "Password123!");

        // User A creates token
        MvcResult createRes = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Alice Secret Token", 30))))
                .andExpect(status().isCreated())
                .andReturn();

        CreateApiTokenResponse tokenA = objectMapper.readValue(createRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);

        // User B attempts to revoke User A's token -> 404 Not Found
        mockMvc.perform(delete("/api/v1/auth/tokens/" + tokenA.id())
                        .session(sessionB)
                        .with(csrf()))
                .andExpect(status().isNotFound());

        // Token A remains active and unrevoked
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + tokenA.rawToken()))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("PAT: Expired personal access token is rejected with 401")
    void testExpiredTokenReturns401() throws Exception {
        MockHttpSession sessionA = loginAs("usera@openautomate.local", "Password123!");

        MvcResult createRes = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Will Expire", 30))))
                .andExpect(status().isCreated())
                .andReturn();

        CreateApiTokenResponse token = objectMapper.readValue(createRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);

        // Manually expire token in database
        ApiTokenEntity entity = tokenRepository.findById(token.id()).orElseThrow();
        entity.setExpiresAt(Instant.now().minus(1, ChronoUnit.HOURS));
        tokenRepository.saveAndFlush(entity);

        // Request with expired token is rejected with 401
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/test-cases")
                        .header("Authorization", "Bearer " + token.rawToken()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("PAT: Privilege de-escalation - Admin PAT cannot access /api/v1/admin/** endpoints")
    void testAdminPersonalAccessTokenCannotAccessAdminEndpoints() throws Exception {
        MockHttpSession adminSession = loginAs("admin@openautomate.local", "Password123!");

        // Admin session CAN access /api/v1/admin/users
        mockMvc.perform(get("/api/v1/admin/users").session(adminSession))
                .andExpect(status().isOk());

        // Admin creates a Personal Access Token
        MvcResult createRes = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Admin Personal Token", 30))))
                .andExpect(status().isCreated())
                .andReturn();

        CreateApiTokenResponse adminToken = objectMapper.readValue(createRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);

        // Admin PAT accessing /api/v1/admin/users MUST be rejected with 403 Forbidden
        mockMvc.perform(get("/api/v1/admin/users")
                        .header("Authorization", "Bearer " + adminToken.rawToken()))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("PAT: Bearer token requests bypass CSRF for mutating operations")
    void testBearerTokenBypassesCsrfForMutations() throws Exception {
        MockHttpSession sessionA = loginAs("usera@openautomate.local", "Password123!");

        MvcResult createRes = mockMvc.perform(post("/api/v1/auth/tokens")
                        .session(sessionA)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new CreatePersonalTokenRequest("Mutator Token", 30))))
                .andExpect(status().isCreated())
                .andReturn();

        CreateApiTokenResponse token = objectMapper.readValue(createRes.getResponse().getContentAsString(), CreateApiTokenResponse.class);

        // Bearer token can execute POST to create an object without CSRF token
        String objectPayload = "{\"name\":\"Submit Button\",\"locators\":[{\"strategy\":\"CSS\",\"value\":\"#btn-submit\"}]}";
        mockMvc.perform(post("/api/v1/projects/" + projectA.getId() + "/objects")
                        .header("Authorization", "Bearer " + token.rawToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectPayload))
                .andExpect(status().isCreated());
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        tokenRepository.deleteAll();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();
    }
}
