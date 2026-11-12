package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipRequest;
import com.openautomate.dto.admin.UpdateUserStatusRequest;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.auth.TransferProjectOwnershipRequest;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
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

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Stage 8E11 Security and Authorization Integration Tests.
 *
 * Verifies:
 * 1. Global project governance registry is restricted to ROLE_ADMIN (401 for unauthenticated, 403 for non-admin).
 * 2. Governance endpoints do NOT grant project-content access to platform administrators.
 * 3. Search, pagination, owner-status filtering, and bounded parameters.
 * 4. Governance membership inspection exposes only necessary fields.
 * 5. Administrative ownership override requires valid reason, exactly one target identifier, and active existing member.
 * 6. Atomic transfer: updates projects.owner_id, promotes recipient to OWNER, demotes former owner to MAINTAINER.
 * 7. Invariant: exactly one OWNER membership exists per project.
 * 8. Stale/concurrent transfer: target already owner returns 409 Conflict.
 * 9. Transactional audit event: ADMIN_PROJECT_OWNERSHIP_OVERRIDE persisted with administrator details and reason.
 * 10. Former owner can be deactivated once ownership is transferred.
 * 11. Normal user ownership transfer authorization (OWNERSHIP_TRANSFER permission) remains unchanged.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class Stage8E11AdminProjectGovernanceSecurityIntegrationTest {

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
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
    private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

    private UserEntity platformAdmin;
    private UserEntity projectOwner;
    private UserEntity projectMember;
    private UserEntity nonMemberUser;
    private ProjectEntity testProject;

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

        // 1. Create platform admin (not a member of test project)
        platformAdmin = new UserEntity("admin@stage8e11.local", passwordEncoder.encode("AdminPass123!"), "Platform Administrator");
        platformAdmin.addRole(PlatformRole.ROLE_ADMIN);
        platformAdmin.addRole(PlatformRole.ROLE_USER);
        platformAdmin.setStatus(UserStatus.ACTIVE);
        platformAdmin = userRepository.saveAndFlush(platformAdmin);

        // 2. Create project owner
        projectOwner = new UserEntity("owner@stage8e11.local", passwordEncoder.encode("OwnerPass123!"), "Project Owner");
        projectOwner.addRole(PlatformRole.ROLE_USER);
        projectOwner.setStatus(UserStatus.ACTIVE);
        projectOwner = userRepository.saveAndFlush(projectOwner);

        // 3. Create eligible project member
        projectMember = new UserEntity("member@stage8e11.local", passwordEncoder.encode("MemberPass123!"), "Project Member");
        projectMember.addRole(PlatformRole.ROLE_USER);
        projectMember.setStatus(UserStatus.ACTIVE);
        projectMember = userRepository.saveAndFlush(projectMember);

        // 4. Create non-member user
        nonMemberUser = new UserEntity("outsider@stage8e11.local", passwordEncoder.encode("OutsiderPass123!"), "Outsider User");
        nonMemberUser.addRole(PlatformRole.ROLE_USER);
        nonMemberUser.setStatus(UserStatus.ACTIVE);
        nonMemberUser = userRepository.saveAndFlush(nonMemberUser);

        // 5. Create test project owned by projectOwner
        String uniqueProjectId = "proj-8e11-" + UUID.randomUUID().toString().substring(0, 8);
        testProject = new ProjectEntity(
                uniqueProjectId,
                "Alpha Governance Project",
                "Project for governance testing",
                ProjectType.WEB,
                "/tmp/test-projects/alpha",
                Instant.now(),
                Instant.now(),
                projectOwner.getId()
        );

        // Memberships: projectOwner is OWNER, projectMember is MAINTAINER
        ProjectMembershipEntity ownerMembership = new ProjectMembershipEntity(testProject.getId(), projectOwner.getId(), ProjectRole.OWNER);
        ProjectMembershipEntity memberMembership = new ProjectMembershipEntity(testProject.getId(), projectMember.getId(), ProjectRole.MAINTAINER);

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(testProject);
            membershipRepository.save(ownerMembership);
            membershipRepository.save(memberMembership);
        });
    }

    private MockHttpSession loginAs(String email, String password) throws Exception {
        LoginRequestDto loginRequest = new LoginRequestDto(email, password);
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession(false);
    }

    @Test
    @DisplayName("Unauthenticated requests to admin project endpoints return 401 Unauthorized")
    void unauthenticatedAccess_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/admin/projects"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/projects/" + testProject.getId()))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/admin/projects/" + testProject.getId() + "/members"))
                .andExpect(status().isUnauthorized());

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), null, "Override leadership"
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Authenticated standard users (ROLE_USER) without ROLE_ADMIN get 403 Forbidden")
    void nonAdminAccess_returns403() throws Exception {
        MockHttpSession userSession = loginAs(projectOwner.getEmail(), "OwnerPass123!");

        mockMvc.perform(get("/api/v1/admin/projects").session(userSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/projects/" + testProject.getId()).session(userSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/projects/" + testProject.getId() + "/members").session(userSession))
                .andExpect(status().isForbidden());

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), null, "Override leadership"
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(userSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin can list projects with search, ownerStatus filter, bounded pagination, and member counts")
    void adminListProjects_searchAndFilters() throws Exception {
        // Create second project owned by betaOwner (ACTIVE)
        UserEntity unpersistedBetaOwner = new UserEntity("beta-owner@stage8e11.local", passwordEncoder.encode("Pass123!"), "Beta Owner");
        unpersistedBetaOwner.setStatus(UserStatus.ACTIVE);
        final UserEntity betaOwner = userRepository.saveAndFlush(unpersistedBetaOwner);

        ProjectEntity betaProject = new ProjectEntity(
                "proj-8e11-beta",
                "Beta Project",
                "Beta description",
                ProjectType.WEB,
                "/tmp/test-projects/beta",
                Instant.now(),
                Instant.now(),
                betaOwner.getId()
        );

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(betaProject);
            membershipRepository.save(new ProjectMembershipEntity(betaProject.getId(), betaOwner.getId(), ProjectRole.OWNER));
        });

        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        // 1. General list
        mockMvc.perform(get("/api/v1/admin/projects").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)))
                .andExpect(jsonPath("$.content", hasSize(2)));

        // 2. Search by project name
        mockMvc.perform(get("/api/v1/admin/projects?search=Alpha").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(1)))
                .andExpect(jsonPath("$.content[0].id", is(testProject.getId())))
                .andExpect(jsonPath("$.content[0].memberCount", is(2)))
                .andExpect(jsonPath("$.content[0].ownerEmail", is(projectOwner.getEmail())))
                .andExpect(jsonPath("$.content[0].ownerStatus", is("ACTIVE")));

        // 3. Filter by ownerStatus = ACTIVE and ownerStatus = SUSPENDED
        mockMvc.perform(get("/api/v1/admin/projects?ownerStatus=ACTIVE").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(2)));

        mockMvc.perform(get("/api/v1/admin/projects?ownerStatus=SUSPENDED").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements", is(0)));

        // 4. Bounded pagination (negative page, excessive size)
        mockMvc.perform(get("/api/v1/admin/projects?page=-5&size=100").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pageNumber", is(0)))
                .andExpect(jsonPath("$.pageSize", is(50)));
    }

    @Test
    @DisplayName("Governance endpoints do NOT grant project-content access to platform administrators")
    void platformAdmin_doesNotGainImplicitProjectContentAccess() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        // Admin can inspect governance registry and details
        mockMvc.perform(get("/api/v1/admin/projects/" + testProject.getId()).session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name", is("Alpha Governance Project")));

        // But admin is NOT a member of testProject, so standard project endpoints deny access
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId()).session(adminSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/members").session(adminSession))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Admin can inspect project members for governance without gaining project-content access")
    void adminInspectProjectMembers_success() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        mockMvc.perform(get("/api/v1/admin/projects/" + testProject.getId() + "/members").session(adminSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[*].email", containsInAnyOrder(projectOwner.getEmail(), projectMember.getEmail())))
                .andExpect(jsonPath("$[*].role", containsInAnyOrder("OWNER", "MAINTAINER")));
    }

    @Test
    @DisplayName("Administrative ownership transfer succeeds atomically and records audit event")
    void administrativeTransfer_succeedsAtomically() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), null, "Executive leadership transition"
        );

        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId", is(testProject.getId())))
                .andExpect(jsonPath("$.previousOwnerId", is(projectOwner.getId().toString())))
                .andExpect(jsonPath("$.newOwnerId", is(projectMember.getId().toString())))
                .andExpect(jsonPath("$.newOwnerEmail", is(projectMember.getEmail())))
                .andExpect(jsonPath("$.newOwnerRole", is("OWNER")));

        // 1. Verify database state
        ProjectEntity updatedProject = projectRepository.findById(testProject.getId()).orElseThrow();
        assertThat(updatedProject.getOwnerId()).isEqualTo(projectMember.getId());

        // 2. Verify recipient is promoted to OWNER
        ProjectMembershipEntity newOwnerMembership = membershipRepository
                .findByProjectIdAndUserId(testProject.getId(), projectMember.getId()).orElseThrow();
        assertThat(newOwnerMembership.getRole()).isEqualTo(ProjectRole.OWNER);

        // 3. Verify outgoing owner is demoted to MAINTAINER
        ProjectMembershipEntity prevOwnerMembership = membershipRepository
                .findByProjectIdAndUserId(testProject.getId(), projectOwner.getId()).orElseThrow();
        assertThat(prevOwnerMembership.getRole()).isEqualTo(ProjectRole.MAINTAINER);

        // 4. Invariant: Exactly one OWNER membership exists
        long ownerCount = membershipRepository.countByProjectIdAndRole(testProject.getId(), ProjectRole.OWNER);
        assertThat(ownerCount).isEqualTo(1L);

        // 5. Verify security audit event
        List<SecurityAuditEventEntity> auditEvents = auditRepository.findByProjectId(testProject.getId());
        assertThat(auditEvents).hasSize(1);
        SecurityAuditEventEntity audit = auditEvents.get(0);
        assertThat(audit.getEventType()).isEqualTo("ADMIN_PROJECT_OWNERSHIP_OVERRIDE");
        assertThat(audit.getUserId()).isEqualTo(platformAdmin.getId());
        assertThat(audit.getUserEmail()).isEqualTo(platformAdmin.getEmail());
        assertThat(audit.getDetails()).contains(projectMember.getId().toString());
        assertThat(audit.getDetails()).contains(projectOwner.getId().toString());
        assertThat(audit.getDetails()).contains("Executive leadership transition");
    }

    @Test
    @DisplayName("Administrative transfer using email succeeds")
    void administrativeTransfer_byEmail_succeeds() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                null, projectMember.getEmail().toUpperCase(), "Email-based transfer"
        );

        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.newOwnerId", is(projectMember.getId().toString())));

        ProjectEntity updated = projectRepository.findById(testProject.getId()).orElseThrow();
        assertThat(updated.getOwnerId()).isEqualTo(projectMember.getId());
    }

    @Test
    @DisplayName("Transfer rejects both identifiers supplied or neither supplied")
    void transfer_rejectsInvalidIdentifierSupplied() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        // 1. Both supplied
        AdminTransferProjectOwnershipRequest bothRequest = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), projectMember.getEmail(), "Valid reason"
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(bothRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Exactly one of newOwnerUserId or newOwnerEmail must be provided")));

        // 2. Neither supplied
        AdminTransferProjectOwnershipRequest neitherRequest = new AdminTransferProjectOwnershipRequest(
                null, null, "Valid reason"
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(neitherRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Exactly one of newOwnerUserId or newOwnerEmail must be provided")));
    }

    @Test
    @DisplayName("Transfer rejects missing, blank, or excessive reason")
    void transfer_rejectsInvalidReason() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        // Blank reason
        AdminTransferProjectOwnershipRequest blankReason = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), null, "   "
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(blankReason)))
                .andExpect(status().isBadRequest());

        // Reason exceeding 500 characters
        String longReason = "A".repeat(501);
        AdminTransferProjectOwnershipRequest excessiveReason = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), null, longReason
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(excessiveReason)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Transfer rejects inactive target user")
    void transfer_rejectsInactiveTarget() throws Exception {
        // Create inactive member
        UserEntity inactiveUser = new UserEntity("inactive@stage8e11.local", passwordEncoder.encode("Pass123!"), "Inactive");
        inactiveUser.setStatus(UserStatus.SUSPENDED);
        inactiveUser = userRepository.saveAndFlush(inactiveUser);
        membershipRepository.saveAndFlush(new ProjectMembershipEntity(testProject.getId(), inactiveUser.getId(), ProjectRole.MAINTAINER));

        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                inactiveUser.getId(), null, "Override transfer"
        );

        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Cannot transfer ownership to user with status: SUSPENDED")));
    }

    @Test
    @DisplayName("Transfer rejects target user who is not an existing project member")
    void transfer_rejectsNonMemberTarget() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                nonMemberUser.getId(), null, "Override transfer"
        );

        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("must be an existing project member")));
    }

    @Test
    @DisplayName("Transfer rejects when target user is already the primary owner (409 Conflict)")
    void transfer_rejectsTargetAlreadyOwner_returns409() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                projectOwner.getId(), null, "Override transfer"
        );

        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("User is already the primary owner of this project")));
    }

    @Test
    @DisplayName("Failed transfer does not record a success audit event")
    void failedTransfer_doesNotRecordSuccessAudit() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        AdminTransferProjectOwnershipRequest request = new AdminTransferProjectOwnershipRequest(
                nonMemberUser.getId(), null, "Invalid transfer"
        );

        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());

        List<SecurityAuditEventEntity> auditEvents = auditRepository.findByProjectId(testProject.getId());
        assertThat(auditEvents).isEmpty();
    }

    @Test
    @DisplayName("Ownership transfer enables former owner to be deactivated")
    void transferEnablesFormerOwnerDeactivation() throws Exception {
        MockHttpSession adminSession = loginAs(platformAdmin.getEmail(), "AdminPass123!");

        // 1. Attempting to deactivate projectOwner before transfer fails with 409 Conflict
        UpdateUserStatusRequest deactivationRequest = new UpdateUserStatusRequest(UserStatus.DEACTIVATED);
        mockMvc.perform(patch("/api/v1/admin/users/" + projectOwner.getId() + "/status")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deactivationRequest)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message", containsString("primary owner of 1 project(s)")));

        // 2. Transfer ownership to projectMember
        AdminTransferProjectOwnershipRequest transferRequest = new AdminTransferProjectOwnershipRequest(
                projectMember.getId(), null, "Preparing for departure"
        );
        mockMvc.perform(post("/api/v1/admin/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(transferRequest)))
                .andExpect(status().isOk());

        // 3. Deactivating former owner now succeeds
        mockMvc.perform(patch("/api/v1/admin/users/" + projectOwner.getId() + "/status")
                        .session(adminSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(deactivationRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("DEACTIVATED")));

        UserEntity deactivatedEntity = userRepository.findById(projectOwner.getId()).orElseThrow();
        assertThat(deactivatedEntity.getStatus()).isEqualTo(UserStatus.DEACTIVATED);
    }

    @Test
    @DisplayName("Standard non-admin transfer endpoint still enforces OWNERSHIP_TRANSFER permission")
    void standardTransfer_enforcesOwnershipTransferPermission() throws Exception {
        MockHttpSession memberSession = loginAs(projectMember.getEmail(), "MemberPass123!");

        // MAINTAINER cannot transfer ownership via standard endpoint
        TransferProjectOwnershipRequest memberRequest = new TransferProjectOwnershipRequest(projectOwner.getId());
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(memberSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(memberRequest)))
                .andExpect(status().isForbidden());

        // True OWNER calling standard endpoint succeeds
        MockHttpSession ownerSession = loginAs(projectOwner.getEmail(), "OwnerPass123!");
        TransferProjectOwnershipRequest ownerRequest = new TransferProjectOwnershipRequest(projectMember.getId());
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/transfer-ownership")
                        .session(ownerSession)
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(ownerRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role", is("OWNER")));
    }
}
