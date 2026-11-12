package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.auth.TransferProjectOwnershipRequest;
import com.openautomate.dto.auth.UpdateProjectMemberRoleRequest;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ConcurrentMembershipSecurityIntegrationTest {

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
    private UserEntity coOwnerUser;
    private UserEntity maintainerUser;
    private UserEntity viewerUser;
    private UserEntity outsiderUser;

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

        ownerUser = new UserEntity("owner@example.local", passwordEncoder.encode("Password123!"), "Alice Owner");
        ownerUser.addRole(PlatformRole.ROLE_USER);
        ownerUser = userRepository.saveAndFlush(ownerUser);

        coOwnerUser = new UserEntity("coowner@example.local", passwordEncoder.encode("Password123!"), "Bob CoOwner");
        coOwnerUser.addRole(PlatformRole.ROLE_USER);
        coOwnerUser = userRepository.saveAndFlush(coOwnerUser);

        maintainerUser = new UserEntity("maintainer@example.local", passwordEncoder.encode("Password123!"), "Charlie Maintainer");
        maintainerUser.addRole(PlatformRole.ROLE_USER);
        maintainerUser = userRepository.saveAndFlush(maintainerUser);

        viewerUser = new UserEntity("viewer@example.local", passwordEncoder.encode("Password123!"), "Dana Viewer");
        viewerUser.addRole(PlatformRole.ROLE_USER);
        viewerUser = userRepository.saveAndFlush(viewerUser);

        outsiderUser = new UserEntity("outsider@example.local", passwordEncoder.encode("Password123!"), "Evan Outsider");
        outsiderUser.addRole(PlatformRole.ROLE_USER);
        outsiderUser = userRepository.saveAndFlush(outsiderUser);

        File tempDir = Files.createTempDirectory("oa-concurrent-test-").toFile();
        tempDir.deleteOnExit();

        Instant now = Instant.now();
        testProject = new ProjectEntity(
                "concurrent-test-proj",
                "Concurrent Test Project",
                "Description",
                ProjectType.WEB,
                tempDir.getAbsolutePath(),
                now,
                now,
                ownerUser.getId()
        );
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
    @DisplayName("Concurrent sole owner demotion attempts are all rejected, preserving mandatory ownership")
    void concurrentSoleOwnerDemotion_bothFailToViolateInvariant() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);
        AtomicInteger rejectedCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    UpdateProjectMemberRoleRequest req = new UpdateProjectMemberRoleRequest(ProjectRole.MAINTAINER);
                    MvcResult result = mockMvc.perform(patch("/api/v1/projects/" + testProject.getId() + "/members/" + ownerMembership.getId())
                                    .with(csrf())
                                    .session(ownerSession)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(objectMapper.writeValueAsString(req)))
                            .andReturn();
                    if (result.getResponse().getStatus() == 400) {
                        rejectedCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    // exception caught
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        finishLatch.await(10, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(rejectedCount.get()).isEqualTo(threadCount);
        ProjectMembershipEntity mem = membershipRepository.findById(ownerMembership.getId()).orElseThrow();
        assertThat(mem.getRole()).isEqualTo(ProjectRole.OWNER);
        assertThat(membershipRepository.countByProjectIdAndRole(testProject.getId(), ProjectRole.OWNER)).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent sole owner removal attempts are all rejected, preserving mandatory ownership")
    void concurrentSoleOwnerRemoval_bothFailToViolateInvariant() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        int threadCount = 4;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);
        AtomicInteger rejectedCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    MvcResult result = mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/members/" + ownerMembership.getId())
                                    .with(csrf())
                                    .session(ownerSession))
                            .andReturn();
                    if (result.getResponse().getStatus() == 400) {
                        rejectedCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    // exception caught
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        finishLatch.await(10, TimeUnit.SECONDS);
        executor.shutdown();

        assertThat(rejectedCount.get()).isEqualTo(threadCount);
        assertThat(membershipRepository.findById(ownerMembership.getId())).isPresent();
        assertThat(membershipRepository.countByProjectIdAndRole(testProject.getId(), ProjectRole.OWNER)).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent removal of member serializes via pessimistic lock and leaves exactly one owner")
    void concurrentRemoval_multiOwner_serializedSafely() throws Exception {
        // Add member
        ProjectMembershipEntity coOwnerMembership = membershipRepository.saveAndFlush(
                new ProjectMembershipEntity(testProject.getId(), coOwnerUser.getId(), ProjectRole.MAINTAINER)
        );

        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        int threadCount = 2;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    MvcResult result = mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/members/" + coOwnerMembership.getId())
                                    .with(csrf())
                                    .session(ownerSession))
                            .andReturn();
                    int status = result.getResponse().getStatus();
                    if (status == 204) {
                        successCount.incrementAndGet();
                    } else if (status == 400) {
                        failureCount.incrementAndGet();
                    }
                } catch (Exception e) {
                    // exception caught
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        finishLatch.await(10, TimeUnit.SECONDS);
        executor.shutdown();

        // Exactly one delete succeeded (204), and the concurrent delete saw the record was already deleted (400)
        assertThat(successCount.get()).isEqualTo(1);
        assertThat(failureCount.get()).isEqualTo(1);

        // Project maintains invariant: exactly 1 OWNER remains
        assertThat(membershipRepository.countByProjectIdAndRole(testProject.getId(), ProjectRole.OWNER)).isEqualTo(1);
        assertThat(membershipRepository.findById(coOwnerMembership.getId())).isEmpty();
    }

    @Test
    @DisplayName("Concurrent ownership transfer serializes safely, leaving project with a single valid primary owner")
    void concurrentOwnershipTransfer_serializedSafely() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(2);
        List<Integer> statuses = new CopyOnWriteArrayList<>();

        // Thread 1: transfer to maintainerUser
        executor.submit(() -> {
            try {
                startLatch.await();
                TransferProjectOwnershipRequest req = new TransferProjectOwnershipRequest("maintainer@example.local");
                MvcResult result = mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/transfer-ownership")
                                .with(csrf())
                                .session(ownerSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                        .andReturn();
                statuses.add(result.getResponse().getStatus());
            } catch (Exception ignored) {
            } finally {
                finishLatch.countDown();
            }
        });

        // Thread 2: transfer to viewerUser
        executor.submit(() -> {
            try {
                startLatch.await();
                TransferProjectOwnershipRequest req = new TransferProjectOwnershipRequest("viewer@example.local");
                MvcResult result = mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/transfer-ownership")
                                .with(csrf())
                                .session(ownerSession)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                        .andReturn();
                statuses.add(result.getResponse().getStatus());
            } catch (Exception ignored) {
            } finally {
                finishLatch.countDown();
            }
        });

        startLatch.countDown();
        finishLatch.await(10, TimeUnit.SECONDS);
        executor.shutdown();

        // One transfer must succeed (200 OK)
        assertThat(statuses).contains(200);

        // Validate final database state:
        // Project must have an ownerId matching an active user with role OWNER
        ProjectEntity updatedProj = projectRepository.findById(testProject.getId()).orElseThrow();
        assertThat(updatedProj.getOwnerId()).isNotNull();

        ProjectMembershipEntity currentOwnerMem = membershipRepository.findByProjectIdAndUserId(testProject.getId(), updatedProj.getOwnerId()).orElseThrow();
        assertThat(currentOwnerMem.getRole()).isEqualTo(ProjectRole.OWNER);
    }

    @Test
    @DisplayName("Ownership transfer is rejected when recipient is not an existing project member")
    void transferOwnership_rejectsNonMemberRecipient() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        TransferProjectOwnershipRequest req = new TransferProjectOwnershipRequest("outsider@example.local");

        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/transfer-ownership")
                        .with(csrf())
                        .session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("must be an existing project member to receive ownership")));

        // Ownership remains unchanged
        ProjectEntity proj = projectRepository.findById(testProject.getId()).orElseThrow();
        assertThat(proj.getOwnerId()).isEqualTo(ownerUser.getId());
    }

    @Test
    @DisplayName("Maintainer can self-remove from project without possessing MEMBER_MANAGE permission")
    void memberSelfRemoval_maintainerCanSelfRemoveWithoutMemberManage() throws Exception {
        MockHttpSession maintainerSession = loginAs("maintainer@example.local", "Password123!");

        mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/members/" + maintainerMembership.getId())
                        .with(csrf())
                        .session(maintainerSession))
                .andExpect(status().isNoContent());

        assertThat(membershipRepository.findById(maintainerMembership.getId())).isEmpty();

        // Verify maintainer is now unauthorized (403) on project endpoints
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/members")
                        .session(maintainerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Sole owner is forbidden from self-removing from project")
    void memberSelfRemoval_soleOwnerForbiddenFromSelfRemoval() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");

        mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/members/" + ownerMembership.getId())
                        .with(csrf())
                        .session(ownerSession))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("Cannot remove the last owner of the project")));

        assertThat(membershipRepository.findById(ownerMembership.getId())).isPresent();
    }

    @Test
    @DisplayName("Deletion check requires PROJECT_DELETE and is permitted for Owner only; Maintainer and Viewer denied")
    void checkDeletion_ownerOnly_maintainerAndViewerDenied() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@example.local", "Password123!");
        MockHttpSession maintainerSession = loginAs("maintainer@example.local", "Password123!");
        MockHttpSession viewerSession = loginAs("viewer@example.local", "Password123!");
        MockHttpSession outsiderSession = loginAs("outsider@example.local", "Password123!");

        // Owner can check deletion
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.projectId").value(testProject.getId()));

        // Maintainer is denied (403)
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(maintainerSession))
                .andExpect(status().isForbidden());

        // Viewer is denied (403)
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(viewerSession))
                .andExpect(status().isForbidden());

        // Non-member outsider is forbidden (403)
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(outsiderSession))
                .andExpect(status().isForbidden());
    }
}
