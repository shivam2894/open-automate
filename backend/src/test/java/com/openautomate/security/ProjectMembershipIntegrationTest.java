package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.auth.AddProjectMemberRequest;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.auth.TransferProjectOwnershipRequest;
import com.openautomate.dto.auth.UpdateProjectMemberRoleRequest;
import com.openautomate.model.Project;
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
import com.openautomate.service.ProjectRegistryService;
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

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ProjectMembershipIntegrationTest {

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
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ProjectRegistryService projectRegistryService;

    @Autowired
    private LoginAttemptService loginAttemptService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired(required = false)
    @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
    private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

    private UserEntity ownerUser;
    private UserEntity maintainerUser;
    private UserEntity viewerUser;
    private UserEntity outsiderUser;
    private UserEntity suspendedUser;

    private ProjectEntity testProject;
    private ProjectMembershipEntity ownerMembership;
    private ProjectMembershipEntity maintainerMembership;
    private ProjectMembershipEntity viewerMembership;

    @BeforeEach
    void setUp() throws Exception {
        loginAttemptService.reset();
        if (redisStateTemplate != null) {
            var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
            if (keys != null && !keys.isEmpty()) {
                redisStateTemplate.delete(keys);
            }
        }
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();

        // 1. Create test users
        ownerUser = new UserEntity("owner@example.local", passwordEncoder.encode("Password123!"), "Alice Owner");
        ownerUser.addRole(PlatformRole.ROLE_USER);
        ownerUser = userRepository.saveAndFlush(ownerUser);

        maintainerUser = new UserEntity("maintainer@example.local", passwordEncoder.encode("Password123!"), "Bob Maintainer");
        maintainerUser.addRole(PlatformRole.ROLE_USER);
        maintainerUser = userRepository.saveAndFlush(maintainerUser);

        viewerUser = new UserEntity("viewer@example.local", passwordEncoder.encode("Password123!"), "Charlie Viewer");
        viewerUser.addRole(PlatformRole.ROLE_USER);
        viewerUser = userRepository.saveAndFlush(viewerUser);

        outsiderUser = new UserEntity("outsider@example.local", passwordEncoder.encode("Password123!"), "Dave Outsider");
        outsiderUser.addRole(PlatformRole.ROLE_USER);
        outsiderUser = userRepository.saveAndFlush(outsiderUser);

        suspendedUser = new UserEntity("suspended@example.local", passwordEncoder.encode("Password123!"), "Eve Suspended");
        suspendedUser.setStatus(UserStatus.SUSPENDED);
        suspendedUser.addRole(PlatformRole.ROLE_USER);
        suspendedUser = userRepository.saveAndFlush(suspendedUser);

        // 2. Create project
        File tempDir = Files.createTempDirectory("oa-membership-test-").toFile();
        tempDir.deleteOnExit();

        Instant now = Instant.now();
        testProject = new ProjectEntity(
                "membership-test-proj",
                "Membership Test Project",
                "Description",
                ProjectType.WEB,
                tempDir.getAbsolutePath(),
                now,
                now,
                ownerUser.getId()
        );

        // 3. Create memberships and project atomically
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(testProject);
            ownerMembership = membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), ownerUser.getId(), ProjectRole.OWNER));
            maintainerMembership = membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), maintainerUser.getId(), ProjectRole.MAINTAINER));
            viewerMembership = membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), viewerUser.getId(), ProjectRole.VIEWER));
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
        return (MockHttpSession) res.getRequest().getSession(false);
    }

    @Test
    void listMembers_unauthenticated_returns401() throws Exception {
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/members"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listMembers_outsiderNonMember_returns403() throws Exception {
        MockHttpSession outsiderSession = loginAs("outsider@example.local", "Password123!");

        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/members")
                        .session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void listMembers_viewerAndMaintainerAndOwner_returns200WithSafeDetails() throws Exception {
        MockHttpSession viewerSession = loginAs("viewer@example.local", "Password123!");

        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/members")
                        .session(viewerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[*].email", hasItems("owner@example.local", "maintainer@example.local", "viewer@example.local")))
                .andExpect(jsonPath("$[*].passwordHash").doesNotExist());
    }

    @Test
    void addMember_maintainerOrViewer_returns403() throws Exception {
        MockHttpSession maintainerSession = loginAs("maintainer@example.local", "Password123!");

        AddProjectMemberRequest req = new AddProjectMemberRequest("outsider@example.local", ProjectRole.VIEWER);

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/members")
                        .with(csrf())
                        .session(maintainerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    void addMember_ownerAddsNewMember_succeedsAndAudits() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        AddProjectMemberRequest req = new AddProjectMemberRequest("outsider@example.local", ProjectRole.VIEWER);

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/members")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("outsider@example.local"))
                .andExpect(jsonPath("$.role").value("VIEWER"));

        assertThat(membershipRepository.existsByProjectIdAndUserId(testProject.getId(), outsiderUser.getId())).isTrue();

        // Check audit event
        List<SecurityAuditEventEntity> events = auditRepository.findByEventTypeOrderByCreatedAtDesc("PROJECT_MEMBER_ADDED");
        assertThat(events).isNotEmpty();
        assertThat(events.get(0).getProjectId()).isEqualTo(testProject.getId());
    }

    @Test
    void addMember_ownerCannotAssignOwnerRoleDirectly() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        AddProjectMemberRequest req = new AddProjectMemberRequest("outsider@example.local", ProjectRole.OWNER);

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/members")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Cannot assign OWNER role via addMember")));
    }

    @Test
    void addMember_duplicateMember_returns409Conflict() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        AddProjectMemberRequest req = new AddProjectMemberRequest("maintainer@example.local", ProjectRole.VIEWER);

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/members")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict());
    }

    @Test
    void addMember_suspendedUser_returnsBadRequest() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        AddProjectMemberRequest req = new AddProjectMemberRequest("suspended@example.local", ProjectRole.VIEWER);

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/members")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("SUSPENDED")));
    }

    @Test
    void updateMemberRole_ownerUpdatesMaintainerToViewer() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        UpdateProjectMemberRoleRequest req = new UpdateProjectMemberRoleRequest(ProjectRole.VIEWER);

        mockMvc.perform(patch("/api/v1/projects/" + testProject.getId() + "/members/" + maintainerMembership.getId())
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("VIEWER"));

        ProjectMembershipEntity updated = membershipRepository.findById(maintainerMembership.getId()).orElseThrow();
        assertThat(updated.getRole()).isEqualTo(ProjectRole.VIEWER);
    }

    @Test
    void updateMemberRole_cannotDemoteLastOwner() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        UpdateProjectMemberRoleRequest req = new UpdateProjectMemberRoleRequest(ProjectRole.VIEWER);

        mockMvc.perform(patch("/api/v1/projects/" + testProject.getId() + "/members/" + ownerMembership.getId())
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Cannot demote the last owner")));
    }

    @Test
    void removeMember_ownerRemovesViewer() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/members/" + viewerMembership.getId())
                        .with(csrf())
                        .session(ownerSession))
                .andExpect(status().isNoContent());

        assertThat(membershipRepository.findById(viewerMembership.getId())).isEmpty();

        // Verify Charlie Viewer immediately receives 403 on subsequent request
        MockHttpSession viewerSession = loginAs("viewer@example.local", "Password123!");
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/members")
                        .session(viewerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void removeMember_cannotRemoveLastOwner() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/members/" + ownerMembership.getId())
                        .with(csrf())
                        .session(ownerSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Cannot remove the last owner")));
    }

    @Test
    void transferOwnership_atomicOwnerTransfer() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        TransferProjectOwnershipRequest req = new TransferProjectOwnershipRequest("maintainer@example.local");

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/transfer-ownership")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("maintainer@example.local"))
                .andExpect(jsonPath("$.role").value("OWNER"));

        // Verify project entity has updated owner_id
        ProjectEntity updatedProject = projectRepository.findById(testProject.getId()).orElseThrow();
        assertThat(updatedProject.getOwnerId()).isEqualTo(maintainerUser.getId());

        // Verify maintainer is now OWNER
        ProjectMembershipEntity maintainerMem = membershipRepository.findByProjectIdAndUserId(testProject.getId(), maintainerUser.getId()).orElseThrow();
        assertThat(maintainerMem.getRole()).isEqualTo(ProjectRole.OWNER);

        // Verify audit event
        List<SecurityAuditEventEntity> transferEvents = auditRepository.findByEventTypeOrderByCreatedAtDesc("PROJECT_OWNERSHIP_TRANSFERRED");
        assertThat(transferEvents).isNotEmpty();
        assertThat(transferEvents.get(0).getProjectId()).isEqualTo(testProject.getId());
    }
}
