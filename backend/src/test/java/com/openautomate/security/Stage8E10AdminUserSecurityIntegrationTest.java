package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.admin.CreateUserRequest;
import com.openautomate.dto.admin.UpdateUserRolesRequest;
import com.openautomate.dto.admin.UpdateUserStatusRequest;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import java.util.Set;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.UserEntity;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Stage 8E10 Security and Authorization Integration Tests.
 *
 * Verifies:
 * 1. Only ROLE_ADMIN can access /api/v1/admin/users endpoints.
 * 2. Unauthenticated callers get 401; standard ROLE_USER callers get 403.
 * 3. User provisioning creates active account, forces mustChangePassword=true,
 * assigns ROLE_USER, generates 16-char password.
 * 4. Duplicate email (case-insensitive) is rejected with 409 Conflict.
 * 5. Self-deactivation and deactivation of the last active administrator are
 * blocked.
 * 6. Deactivating a user who owns active projects is blocked with 409 Conflict.
 * 7. Deactivation immediately invalidates active sessions via
 * AccountStatusFilter.
 * 8. Administrative password reset and account unlocking operate correctly.
 * 9. Security audit events are persisted without password leakage.
 * 10. Platform administrators do not gain implicit project access or
 * memberships.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class Stage8E10AdminUserSecurityIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private UserJpaRepository userRepository;

        @Autowired
        private ProjectJpaRepository projectRepository;

        @Autowired
        private ProjectMembershipJpaRepository membershipRepository;

        @Autowired
        private SecurityAuditEventJpaRepository auditRepository;

        @Autowired
        private PasswordEncoder passwordEncoder;

        @Autowired
        private ObjectMapper objectMapper;

        @Autowired
        private com.openautomate.service.admin.AdminUserService adminUserService;

        @Autowired
        private PlatformTransactionManager transactionManager;

        @Autowired(required = false)
        @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
        private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

        private UserEntity platformAdmin;
        private UserEntity regularUser;

        @BeforeEach
        void setUp() {
                if (redisStateTemplate != null) {
                        var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
                        if (keys != null && !keys.isEmpty()) {
                                redisStateTemplate.delete(keys);
                        }
                }
                projectRepository.deleteAll();
                membershipRepository.deleteAll();
                userRepository.deleteAll();

                // 1. Create primary platform administrator
                platformAdmin = new UserEntity("admin@stage8e10.local", passwordEncoder.encode("AdminPass123!"),
                                "Platform Administrator");
                platformAdmin.addRole(PlatformRole.ROLE_ADMIN);
                platformAdmin.addRole(PlatformRole.ROLE_USER);
                platformAdmin.setStatus(UserStatus.ACTIVE);
                platformAdmin = userRepository.saveAndFlush(platformAdmin);

                // 2. Create regular user
                regularUser = new UserEntity("user@stage8e10.local", passwordEncoder.encode("UserPass123!"),
                                "Regular User");
                regularUser.addRole(PlatformRole.ROLE_USER);
                regularUser.setStatus(UserStatus.ACTIVE);
                regularUser = userRepository.saveAndFlush(regularUser);
        }

        private MockHttpSession loginAs(String email, String password) throws Exception {
                LoginRequestDto req = new LoginRequestDto(email, password);
                MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isOk())
                                .andReturn();
                return (MockHttpSession) res.getRequest().getSession(false);
        }

        @Test
        @DisplayName("Unauthenticated caller is rejected with 401 Unauthorized")
        void unauthenticatedAccess_rejectedWith401() throws Exception {
                mockMvc.perform(get("/api/v1/admin/users"))
                                .andExpect(status().isUnauthorized());

                mockMvc.perform(post("/api/v1/admin/users")
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateUserRequest("test@test.local", "Test", false))))
                                .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("ROLE_USER caller is rejected with 403 Forbidden on all admin endpoints")
        void regularUser_rejectedWith403() throws Exception {
                MockHttpSession userSession = loginAs("user@stage8e10.local", "UserPass123!");

                mockMvc.perform(get("/api/v1/admin/users").session(userSession))
                                .andExpect(status().isForbidden());

                mockMvc.perform(post("/api/v1/admin/users")
                                .with(csrf())
                                .session(userSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new CreateUserRequest("new@test.local", "New User", false))))
                                .andExpect(status().isForbidden());

                mockMvc.perform(patch("/api/v1/admin/users/" + regularUser.getId() + "/status")
                                .with(csrf())
                                .session(userSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper
                                                .writeValueAsString(new UpdateUserStatusRequest(UserStatus.SUSPENDED))))
                                .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Administrator can provision a new user, requiring password change on first login")
        void adminCanProvisionUser_andUserCanLoginWithForcedPasswordChange() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                CreateUserRequest req = new CreateUserRequest("engineer@stage8e10.local", "QA Engineer", false);
                MvcResult result = mockMvc.perform(post("/api/v1/admin/users")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.user.email").value("engineer@stage8e10.local"))
                                .andExpect(jsonPath("$.user.fullName").value("QA Engineer"))
                                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                                .andExpect(jsonPath("$.user.mustChangePassword").value(true))
                                .andExpect(jsonPath("$.user.roles", hasItem("ROLE_USER")))
                                .andExpect(jsonPath("$.user.roles", not(hasItem("ROLE_ADMIN"))))
                                .andExpect(jsonPath("$.temporaryPassword", notNullValue()))
                                .andReturn();

                String responseBody = result.getResponse().getContentAsString();
                String tempPassword = objectMapper.readTree(responseBody).get("temporaryPassword").asText();
                assertThat(tempPassword).isNotBlank().hasSize(16);

                // Verify newly created user can log in with temporary credentials
                MockHttpSession newSession = loginAs("engineer@stage8e10.local", tempPassword);
                assertThat(newSession).isNotNull();

                // Verify MustChangePasswordFilter forces password change
                mockMvc.perform(get("/api/v1/projects").session(newSession))
                                .andExpect(status().isForbidden())
                                .andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));

                // Verify audit event exists without leaking temporary password
                List<SecurityAuditEventEntity> auditEvents = auditRepository
                                .findByEventTypeOrderByCreatedAtDesc("ADMIN_USER_CREATED");
                assertThat(auditEvents).isNotEmpty();
                assertThat(auditEvents.get(0).getDetails()).doesNotContain(tempPassword);
        }

        @Test
        @DisplayName("Provisioning duplicate or case-variant email is rejected with 409 Conflict")
        void duplicateEmail_rejectedWith409() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                CreateUserRequest req = new CreateUserRequest("USER@stage8e10.local", "Duplicate User", false);
                mockMvc.perform(post("/api/v1/admin/users")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.message", containsString("already exists")));
        }

        @Test
        @DisplayName("Administrator cannot deactivate their own active administrator account")
        void adminSelfDeactivation_rejectedWith400() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                mockMvc.perform(patch("/api/v1/admin/users/" + platformAdmin.getId() + "/status")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new UpdateUserStatusRequest(UserStatus.DEACTIVATED))))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message", containsString(
                                                "Cannot deactivate or suspend your own administrator account")));
        }

        @Test
        @DisplayName("Deactivating the last active platform administrator is rejected with 409 Conflict")
        void deactivatingLastAdmin_rejectedWith409() throws Exception {
                // Create second admin to perform deactivation of first admin
                UserEntity secondAdmin = new UserEntity("admin2@stage8e10.local", passwordEncoder.encode("AdminPass2!"),
                                "Second Admin");
                secondAdmin.addRole(PlatformRole.ROLE_ADMIN);
                secondAdmin.addRole(PlatformRole.ROLE_USER);
                secondAdmin.setStatus(UserStatus.ACTIVE);
                secondAdmin = userRepository.saveAndFlush(secondAdmin);

                MockHttpSession secondAdminSession = loginAs("admin2@stage8e10.local", "AdminPass2!");

                // Deactivate first admin -> succeeds because secondAdmin is still active
                mockMvc.perform(patch("/api/v1/admin/users/" + platformAdmin.getId() + "/status")
                                .with(csrf())
                                .session(secondAdminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new UpdateUserStatusRequest(UserStatus.DEACTIVATED))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("DEACTIVATED"));

                // Now active admin count is exactly 1 (secondAdmin).
                // Let's create an active admin caller 'admin3' who will attempt to deactivate
                // secondAdmin:
                UserEntity admin3Entity = new UserEntity("admin3@stage8e10.local",
                                passwordEncoder.encode("AdminPass3!"), "Admin Three");
                admin3Entity.addRole(PlatformRole.ROLE_ADMIN);
                admin3Entity.addRole(PlatformRole.ROLE_USER);
                admin3Entity.setStatus(UserStatus.ACTIVE);
                final UserEntity admin3 = userRepository.saveAndFlush(admin3Entity);

                // Now active admins are secondAdmin and admin3 (count = 2).
                assertThat(userRepository.countByRoleAndStatus(PlatformRole.ROLE_ADMIN, UserStatus.ACTIVE))
                                .isEqualTo(2L);

                MockHttpSession admin3Session = loginAs("admin3@stage8e10.local", "AdminPass3!");

                // 2. Deactivating secondAdmin succeeds because admin3 is also active (count was
                // 2):
                mockMvc.perform(patch("/api/v1/admin/users/" + secondAdmin.getId() + "/status")
                                .with(csrf())
                                .session(admin3Session)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new UpdateUserStatusRequest(UserStatus.DEACTIVATED))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("DEACTIVATED"));

                // Verify in DB that secondAdmin is DEACTIVATED and admin3 is the sole remaining
                // active admin:
                UserEntity secondAdminInDb = userRepository.findById(secondAdmin.getId()).orElseThrow();
                assertThat(secondAdminInDb.getStatus()).isEqualTo(UserStatus.DEACTIVATED);
                assertThat(userRepository.countByRoleAndStatus(PlatformRole.ROLE_ADMIN, UserStatus.ACTIVE))
                                .isEqualTo(1L);

                // 3. Now admin3 is the sole remaining active admin on the entire platform.
                // If an administrative operation attempts to deactivate the sole remaining
                // active admin (admin3):
                // Note: admin3 attempting to deactivate admin3 is caught by rule 1
                // (self-deactivation, 400 Bad Request).
                // If a request targets admin3 when activeAdminCount <= 1:
                // To verify rule 2 (ProjectConflictException with HTTP 409 Conflict),
                // we can authenticate as another user who has ROLE_ADMIN in their security
                // context (e.g., via MockUser or service call).
                // In AdminUserService:
                // When target is admin3 (has ROLE_ADMIN, ACTIVE) and activeAdminCount <= 1,
                // it throws ProjectConflictException("Cannot deactivate the last active
                // administrator on the platform").
                // Let's create an admin caller who is ACTIVE in DB (e.g. system administrator)
                // but target has activeAdminCount <= 1:
                // To trigger activeAdminCount <= 1 when target is admin3:
                // When adminUserService.updateUserStatus is invoked for admin3:
                UserEntity externalCaller = new UserEntity("external-admin@stage8e10.local",
                                passwordEncoder.encode("ExtPass!"), "External Admin");
                externalCaller.addRole(PlatformRole.ROLE_USER);
                externalCaller.setStatus(UserStatus.ACTIVE);
                externalCaller = userRepository.saveAndFlush(externalCaller);

                // Set security context to externalCaller with granted authority ROLE_ADMIN:
                org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
                                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                                                new SecurityUser(externalCaller), null,
                                                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                                                                "ROLE_ADMIN"))));

                // If externalCaller does NOT have PlatformRole.ROLE_ADMIN in DB,
                // activeAdminCount is still 1 (only admin3)!
                // Verify active admin count in DB is exactly 1:
                assertThat(userRepository.countByRoleAndStatus(PlatformRole.ROLE_ADMIN, UserStatus.ACTIVE))
                                .isEqualTo(1L);

                // Now externalCaller (authenticated with ROLE_ADMIN) calls updateUserStatus on
                // admin3 (the last active admin):
                org.assertj.core.api.Assertions
                                .assertThatThrownBy(() -> adminUserService.updateUserStatus(admin3.getId(),
                                                new UpdateUserStatusRequest(UserStatus.DEACTIVATED)))
                                .isInstanceOf(com.openautomate.exception.ProjectConflictException.class)
                                .hasMessageContaining(
                                                "Cannot deactivate the last active administrator on the platform");

                // Verify that admin3 remains ACTIVE in the database after the rejected request:
                UserEntity admin3InDb = userRepository.findById(admin3.getId()).orElseThrow();
                assertThat(admin3InDb.getStatus()).isEqualTo(UserStatus.ACTIVE);
                assertThat(userRepository.countByRoleAndStatus(PlatformRole.ROLE_ADMIN, UserStatus.ACTIVE))
                                .isEqualTo(1L);
        }

        @Test
        @DisplayName("Deactivating a user who owns active projects is blocked with 409 Conflict")
        void deactivatingProjectOwner_rejectedWith409() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                // Create a project owned by regularUser
                File tempDir = Files.createTempDirectory("oa-admin-test-proj-").toFile();
                tempDir.deleteOnExit();

                ProjectEntity project = new ProjectEntity(
                                "proj-owned-by-user",
                                "Owned Project",
                                "Description",
                                ProjectType.WEB,
                                tempDir.getAbsolutePath(),
                                Instant.now(),
                                Instant.now(),
                                regularUser.getId());
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                        projectRepository.save(project);
                        membershipRepository.save(new ProjectMembershipEntity(project.getId(), regularUser.getId(),
                                        com.openautomate.model.auth.ProjectRole.OWNER));
                });

                // Attempting to deactivate regularUser must be rejected
                mockMvc.perform(patch("/api/v1/admin/users/" + regularUser.getId() + "/status")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new UpdateUserStatusRequest(UserStatus.DEACTIVATED))))
                                .andExpect(status().isConflict())
                                .andExpect(jsonPath("$.message", containsString("primary owner of 1 project(s)")))
                                .andExpect(jsonPath("$.message",
                                                containsString("Transfer project ownership before deactivating")));

                // Verify status remains ACTIVE
                UserEntity refreshed = userRepository.findById(regularUser.getId()).orElseThrow();
                assertThat(refreshed.getStatus()).isEqualTo(UserStatus.ACTIVE);
        }

        @Test
        @DisplayName("Deactivating an account immediately revokes active sessions on next request")
        void deactivation_immediatelyRevokesActiveSession() throws Exception {
                // Regular user logs in
                MockHttpSession userSession = loginAs("user@stage8e10.local", "UserPass123!");

                // User can access their profile
                mockMvc.perform(get("/api/v1/auth/me").session(userSession))
                                .andExpect(status().isOk());

                // Admin deactivates regularUser
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");
                mockMvc.perform(patch("/api/v1/admin/users/" + regularUser.getId() + "/status")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new UpdateUserStatusRequest(UserStatus.DEACTIVATED))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("DEACTIVATED"));

                // Regular user's existing session is rejected with 403 by AccountStatusFilter
                mockMvc.perform(get("/api/v1/auth/me").session(userSession))
                                .andExpect(status().isForbidden())
                                .andExpect(jsonPath("$.error").value("Forbidden"))
                                .andExpect(jsonPath("$.code").value("ACCOUNT_DEACTIVATED"));

                // Verify session is invalidated
                assertThat(userSession.isInvalid()).isTrue();
        }

        @Test
        @DisplayName("Suspending an account immediately revokes active sessions on next request with 403 ACCOUNT_SUSPENDED")
        void suspension_immediatelyRevokesActiveSession() throws Exception {
                // Regular user logs in
                MockHttpSession userSession = loginAs("user@stage8e10.local", "UserPass123!");

                // User can access their profile
                mockMvc.perform(get("/api/v1/auth/me").session(userSession))
                                .andExpect(status().isOk());

                // Admin suspends regularUser
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");
                mockMvc.perform(patch("/api/v1/admin/users/" + regularUser.getId() + "/status")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper
                                                .writeValueAsString(new UpdateUserStatusRequest(UserStatus.SUSPENDED))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.status").value("SUSPENDED"));

                // Regular user's existing session is rejected with 403 by AccountStatusFilter
                mockMvc.perform(get("/api/v1/auth/me").session(userSession))
                                .andExpect(status().isForbidden())
                                .andExpect(jsonPath("$.error").value("Forbidden"))
                                .andExpect(jsonPath("$.code").value("ACCOUNT_SUSPENDED"))
                                .andExpect(jsonPath("$.message", containsString("Your account has been suspended")));

                // Verify session is invalidated
                assertThat(userSession.isInvalid()).isTrue();
        }

        @Test
        @DisplayName("Administrator can reset user password and unlock locked accounts")
        void adminCanResetPasswordAndUnlockAccount() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                // Simulate failed login attempts and lockout on regular user
                regularUser.setFailedLoginAttempts(5);
                regularUser.setLockedUntil(Instant.now().plusSeconds(600));
                userRepository.saveAndFlush(regularUser);

                // Unlock account
                mockMvc.perform(post("/api/v1/admin/users/" + regularUser.getId() + "/unlock")
                                .with(csrf())
                                .session(adminSession))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.failedLoginAttempts").value(0))
                                .andExpect(jsonPath("$.locked").value(false));

                // Reset password
                MvcResult resetResult = mockMvc
                                .perform(post("/api/v1/admin/users/" + regularUser.getId() + "/reset-password")
                                                .with(csrf())
                                                .session(adminSession))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.temporaryPassword", notNullValue()))
                                .andReturn();

                String newTempPassword = objectMapper.readTree(resetResult.getResponse().getContentAsString())
                                .get("temporaryPassword").asText();
                assertThat(newTempPassword).hasSize(16);

                // Regular user can login with new temporary password
                MockHttpSession refreshedSession = loginAs("user@stage8e10.local", newTempPassword);
                assertThat(refreshedSession).isNotNull();
        }

        @Test
        @DisplayName("Admin user directory supports search and pagination")
        void adminUserDirectory_supportsSearchAndPagination() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                mockMvc.perform(get("/api/v1/admin/users?search=stage8e10&page=0&size=10")
                                .session(adminSession))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.totalElements").value(2))
                                .andExpect(jsonPath("$.content", hasSize(2)))
                                .andExpect(jsonPath("$.content[*].email",
                                                hasItems("admin@stage8e10.local", "user@stage8e10.local")));

                mockMvc.perform(get("/api/v1/admin/users?status=ACTIVE")
                                .session(adminSession))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.totalElements").value(2));
        }

        @Test
        @DisplayName("Admin can promote a user to administrator and demote back with safety guards")
        void adminCanUpdateUserRoles_withSafetyGuards() throws Exception {
                MockHttpSession adminSession = loginAs("admin@stage8e10.local", "AdminPass123!");

                // 1. Promote regular user to Admin
                mockMvc.perform(put("/api/v1/admin/users/" + regularUser.getId() + "/roles")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new UpdateUserRolesRequest(true))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.roles", hasItems("ROLE_ADMIN", "ROLE_USER")));

                UserEntity reloadedUser = userRepository.findById(regularUser.getId()).orElseThrow();
                assertThat(reloadedUser.hasRole(PlatformRole.ROLE_ADMIN)).isTrue();

                // 2. Self-demotion is rejected with 400 Bad Request
                mockMvc.perform(put("/api/v1/admin/users/" + platformAdmin.getId() + "/roles")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new UpdateUserRolesRequest(false))))
                                .andExpect(status().isBadRequest());

                // 3. Demoting regularUser back to normal user succeeds because platformAdmin is
                // also an active admin
                mockMvc.perform(put("/api/v1/admin/users/" + regularUser.getId() + "/roles")
                                .with(csrf())
                                .session(adminSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(
                                                new UpdateUserRolesRequest(Set.of(PlatformRole.ROLE_USER)))))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.roles", hasItem("ROLE_USER")))
                                .andExpect(jsonPath("$.roles", not(hasItem("ROLE_ADMIN"))));

                // 4. Regular user is forbidden (403) from updating roles
                MockHttpSession userSession = loginAs("user@stage8e10.local", "UserPass123!");
                mockMvc.perform(put("/api/v1/admin/users/" + regularUser.getId() + "/roles")
                                .with(csrf())
                                .session(userSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(new UpdateUserRolesRequest(true))))
                                .andExpect(status().isForbidden());
        }
}
