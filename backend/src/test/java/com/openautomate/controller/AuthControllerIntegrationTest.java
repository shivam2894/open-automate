package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.ChangePasswordRequestDto;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.LoginAttemptService;
import com.openautomate.security.SessionLifetimeFilter;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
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

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private LoginAttemptService loginAttemptService;

    @Autowired
    private com.openautomate.service.ProjectRegistryService projectRegistryService;

    @Autowired(required = false)
    @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
    private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

    @Autowired(required = false)
    private com.openautomate.security.session.SessionRevocationCacheService sessionRevocationCacheService;

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    private UserEntity testAdmin;
    private UserEntity testTempUser;
    private UserEntity testSuspendedUser;

    @BeforeEach
    void setUp() {
        loginAttemptService.reset();
        jdbcTemplate.execute("DELETE FROM ip_lockout_records");
        if (redisStateTemplate != null) {
            var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
            if (keys != null && !keys.isEmpty()) {
                redisStateTemplate.delete(keys);
            }
            var lockKeys = redisStateTemplate.keys("openautomate:state:lockout:*");
            if (lockKeys != null && !lockKeys.isEmpty()) {
                redisStateTemplate.delete(lockKeys);
            }
            var authKeys = redisStateTemplate.keys("openautomate:state:auth:*");
            if (authKeys != null && !authKeys.isEmpty()) {
                redisStateTemplate.delete(authKeys);
            }
        }
        projectRegistryService.clear();
        userRepository.deleteAll();

        // 1. Regular Admin user
        testAdmin = new UserEntity("admin@openautomate.local", passwordEncoder.encode("AdminPass123!"), "Admin User");
        testAdmin.addRole(PlatformRole.ROLE_ADMIN);
        testAdmin.addRole(PlatformRole.ROLE_USER);
        testAdmin = userRepository.saveAndFlush(testAdmin);

        // 2. User requiring initial password change
        testTempUser = new UserEntity("temp@openautomate.local", passwordEncoder.encode("TempPass123!"), "Temp User");
        testTempUser.setMustChangePassword(true);
        testTempUser.addRole(PlatformRole.ROLE_USER);
        testTempUser = userRepository.saveAndFlush(testTempUser);

        // 3. Suspended user
        testSuspendedUser = new UserEntity("suspended@openautomate.local", passwordEncoder.encode("SuspendPass1!"), "Suspended User");
        testSuspendedUser.setStatus(UserStatus.SUSPENDED);
        testSuspendedUser.addRole(PlatformRole.ROLE_USER);
        testSuspendedUser = userRepository.saveAndFlush(testSuspendedUser);
    }

    @Test
    void getCsrfToken_returnsValidTokenAndSetsCookie() throws Exception {
        mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN"))
                .andExpect(cookie().exists("XSRF-TOKEN"));
    }

    @Test
    void login_missingCsrfToken_returnsForbidden403() throws Exception {
        LoginRequestDto request = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void login_invalidCsrfToken_returnsForbidden403() throws Exception {
        LoginRequestDto request = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-XSRF-TOKEN", "invalid-token-value")
                        .cookie(new Cookie("XSRF-TOKEN", "different-token"))
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void login_invalidCredentials_returnsUnauthorized401WithoutAccountDisclosure() throws Exception {
        int failuresBefore = auditRepository.findByEventTypeOrderByCreatedAtDesc("LOGIN_FAILURE").size();
        LoginRequestDto wrongPass = new LoginRequestDto("admin@openautomate.local", "WrongPassword999!");

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongPass)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));

        // Non-existent user should produce identical error response (no account enumeration)
        LoginRequestDto wrongUser = new LoginRequestDto("nonexistent@openautomate.local", "AnyPassword123!");

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongUser)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));

        // Verify failure audit logged
        List<SecurityAuditEventEntity> failures = auditRepository.findByEventTypeOrderByCreatedAtDesc("LOGIN_FAILURE");
        assertThat(failures).hasSize(failuresBefore + 2);
    }

    @Test
    void login_suspendedAccount_returnsLocked() throws Exception {
        LoginRequestDto req = new LoginRequestDto("suspended@openautomate.local", "SuspendPass1!");

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message", containsString("suspended")));
    }

    @Test
    void login_accountLockoutAfterMaxFailedAttempts() throws Exception {
        String email = "admin@openautomate.local";
        LoginRequestDto badReq = new LoginRequestDto(email, "WrongPass!");

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(badReq)))
                    .andExpect(status().isUnauthorized());
        }

        // 6th rapid attempt is rejected by Layer 1 Redis rate limiter with 423 Locked
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badReq)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message", containsString("Too many login attempts")));

        // Clearing Layer 1 Redis window proves Layer 2 PostgreSQL durable lockout still rejects with "locked"
        if (redisStateTemplate != null) {
            var rlKeys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
            if (rlKeys != null && !rlKeys.isEmpty()) {
                redisStateTemplate.delete(rlKeys);
            }
        }
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badReq)))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.message", containsString("locked")));

        UserEntity user = userRepository.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(user.getLockedUntil()).isNotNull().isAfter(Instant.now());
    }

    @Test
    void login_validCredentials_createsSessionAndAudits() throws Exception {
        LoginRequestDto req = new LoginRequestDto("ADMIN@openautomate.local", "AdminPass123!"); // test email normalization

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(testAdmin.getId().toString()))
                .andExpect(jsonPath("$.email").value("admin@openautomate.local"))
                .andExpect(jsonPath("$.fullName").value("Admin User"))
                .andExpect(jsonPath("$.roles", hasItems("ROLE_ADMIN", "ROLE_USER")))
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andReturn();

        MockHttpSession session = (MockHttpSession) result.getRequest().getSession(false);
        assertThat(session).isNotNull();
        assertThat(session.getAttribute(SessionLifetimeFilter.SESSION_CREATED_AT_ATTR)).isNotNull();

        // Verify successful audit event
        List<SecurityAuditEventEntity> successes = auditRepository.findByEventTypeOrderByCreatedAtDesc("LOGIN_SUCCESS");
        assertThat(successes).isNotEmpty();
        assertThat(successes.get(0).getUserEmail()).isEqualTo("admin@openautomate.local");
    }

    @Test
    void me_unauthenticated_returnsUnauthorized401() throws Exception {
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Unauthorized"));
    }

    @Test
    void me_authenticated_returnsUserProfile() throws Exception {
        LoginRequestDto req = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@openautomate.local"))
                .andExpect(jsonPath("$.roles", hasItem("ROLE_ADMIN")));
    }

    @Test
    void logout_invalidatesSession() throws Exception {
        LoginRequestDto req = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        // Perform logout
        mockMvc.perform(post("/api/v1/auth/logout")
                        .with(csrf())
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out successfully"));

        assertThat(session.isInvalid()).isTrue();

        // Subsequent /me call with invalidated session should fail
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePassword_requiresCorrectCurrentPasswordAndMatchingConfirmation() throws Exception {
        LoginRequestDto req = new LoginRequestDto("temp@openautomate.local", "TempPass123!");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        // 1. Wrong current password
        ChangePasswordRequestDto wrongCurr = new ChangePasswordRequestDto("IncorrectPass!", "BrandNewPassword123!", "BrandNewPassword123!");
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .with(csrf())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongCurr)))
                .andExpect(status().isUnauthorized());

        // 2. Mismatched confirmation
        ChangePasswordRequestDto mismatch = new ChangePasswordRequestDto("TempPass123!", "BrandNewPassword123!", "MismatchPass123!");
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .with(csrf())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mismatch)))
                .andExpect(status().isBadRequest());

        // 3. Successful change
        ChangePasswordRequestDto validChange = new ChangePasswordRequestDto("TempPass123!", "BrandNewPassword123!", "BrandNewPassword123!");
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .with(csrf())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validChange)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(false));

        UserEntity updated = userRepository.findByEmailIgnoreCase("temp@openautomate.local").orElseThrow();
        assertThat(updated.isMustChangePassword()).isFalse();
        assertThat(passwordEncoder.matches("BrandNewPassword123!", updated.getPasswordHash())).isTrue();
    }

    @Test
    void mustChangePasswordFilter_blocksAccessToProtectedResourcesUntilPasswordChanged() throws Exception {
        LoginRequestDto req = new LoginRequestDto("temp@openautomate.local", "TempPass123!");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        // Directly attempting to access /api/v1/projects must be blocked with 403 PASSWORD_CHANGE_REQUIRED
        mockMvc.perform(get("/api/v1/projects").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

        // Completing password change
        ChangePasswordRequestDto change = new ChangePasswordRequestDto("TempPass123!", "NewPermanentPassword123!", "NewPermanentPassword123!");
        mockMvc.perform(post("/api/v1/auth/change-password")
                        .with(csrf())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(change)))
                .andExpect(status().isOk());

        // Now accessing /api/v1/projects is permitted
        mockMvc.perform(get("/api/v1/projects").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void sessionLifetimeFilter_invalidatesSessionOlderThan12Hours() throws Exception {
        LoginRequestDto req = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");

        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        // Artificially age the session created timestamp to 13 hours ago
        long thirteenHoursAgo = Instant.now().minus(java.time.Duration.ofHours(13)).toEpochMilli();
        session.setAttribute(SessionLifetimeFilter.SESSION_CREATED_AT_ATTR, thirteenHoursAgo);

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_LIFETIME_EXPIRED"));

        assertThat(session.isInvalid()).isTrue();
    }

    @Test
    void sessionFixation_migratesSessionIdUponAuthentication() throws Exception {
        // 1. Unauthenticated client creates session
        MockHttpSession unauthSession = new MockHttpSession();
        String initialSessionId = unauthSession.getId();

        LoginRequestDto req = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");

        // 2. Client logs in with the unauthenticated session
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .session(unauthSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession authSession = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(authSession).isNotNull();
        String newSessionId = authSession.getId();

        // 3. Verify session ID has changed
        assertThat(newSessionId).isNotEqualTo(initialSessionId);

        // 4. Verify new session has authenticated access
        mockMvc.perform(get("/api/v1/auth/me").session(authSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("admin@openautomate.local"));
    }

    @Test
    void accountStatusFilter_suspensionImmediatelyRevokesActiveSession() throws Exception {
        // 1. User logs in with active status
        LoginRequestDto req = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        // 2. User successfully accesses protected endpoints
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/projects").session(session))
                .andExpect(status().isOk());

        // 3. User status is changed to SUSPENDED in database
        UserEntity admin = userRepository.findByEmailIgnoreCase("admin@openautomate.local").orElseThrow();
        admin.setStatus(com.openautomate.model.auth.UserStatus.SUSPENDED);
        userRepository.saveAndFlush(admin);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(admin.getId());
        }

        // 4. User's very next request to /api/v1/projects must be immediately rejected with 403 ACCOUNT_SUSPENDED
        mockMvc.perform(get("/api/v1/projects").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
                .andExpect(jsonPath("$.message", containsString("suspended")));

        // 5. Verify the session was invalidated on the server
        assertThat(session.isInvalid()).isTrue();

        // 6. Subsequent request with the invalidated session returns 401 Unauthorized
        mockMvc.perform(get("/api/v1/projects").session(session))
                .andExpect(status().isUnauthorized());

        // 7. Reactivate user to ACTIVE and verify they can log in again
        admin.setStatus(com.openautomate.model.auth.UserStatus.ACTIVE);
        userRepository.saveAndFlush(admin);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(admin.getId());
        }

        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());
    }

    @Test
    void accountStatusFilter_deactivationImmediatelyRevokesActiveSession() throws Exception {
        LoginRequestDto req = new LoginRequestDto("admin@openautomate.local", "AdminPass123!");
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        // User is changed to DEACTIVATED
        UserEntity admin = userRepository.findByEmailIgnoreCase("admin@openautomate.local").orElseThrow();
        admin.setStatus(com.openautomate.model.auth.UserStatus.DEACTIVATED);
        userRepository.saveAndFlush(admin);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(admin.getId());
        }

        // Next request must be rejected with 403 ACCOUNT_DEACTIVATED and session invalidated
        mockMvc.perform(get("/api/v1/projects").session(session))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DEACTIVATED"));

        assertThat(session.isInvalid()).isTrue();

        // Clean up: restore ACTIVE status
        admin.setStatus(com.openautomate.model.auth.UserStatus.ACTIVE);
        userRepository.saveAndFlush(admin);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(admin.getId());
        }
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        loginAttemptService.reset();
        jdbcTemplate.execute("DELETE FROM ip_lockout_records");
        if (redisStateTemplate != null) {
            for (String pattern : List.of("openautomate:state:ratelimit:*", "openautomate:state:lockout:*", "openautomate:state:auth:*")) {
                var keys = redisStateTemplate.keys(pattern);
                if (keys != null && !keys.isEmpty()) {
                    redisStateTemplate.delete(keys);
                }
            }
        }
        userRepository.deleteAll();
    }
}
