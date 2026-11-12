package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class CrossProjectIdorSecurityTest {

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
    private ExecutionJpaRepository executionRepository;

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
    @Qualifier("stringRedisStateTemplate")
    private StringRedisTemplate redisStateTemplate;

    private UserEntity userA;
    private UserEntity userB;
    private UserEntity platformAdminUser;

    private ProjectEntity projectA;
    private ProjectEntity projectB;

    private ExecutionEntity executionOfProjectB;

    @BeforeEach
    void setUp() throws Exception {
        loginAttemptService.reset();
        if (redisStateTemplate != null) {
            var keys = redisStateTemplate.keys("openautomate:state:ratelimit:*");
            if (keys != null && !keys.isEmpty()) {
                redisStateTemplate.delete(keys);
            }
        }
        executionRepository.deleteAll();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();

        // 1. Users
        userA = new UserEntity("usera@idor.local", passwordEncoder.encode("Password123!"), "User A");
        userA.addRole(PlatformRole.ROLE_USER);
        userA = userRepository.saveAndFlush(userA);

        userB = new UserEntity("userb@idor.local", passwordEncoder.encode("Password123!"), "User B");
        userB.addRole(PlatformRole.ROLE_USER);
        userB = userRepository.saveAndFlush(userB);

        platformAdminUser = new UserEntity("admin@idor.local", passwordEncoder.encode("Password123!"), "Platform Admin");
        platformAdminUser.addRole(PlatformRole.ROLE_ADMIN);
        platformAdminUser.addRole(PlatformRole.ROLE_USER);
        platformAdminUser = userRepository.saveAndFlush(platformAdminUser);

        Instant now = Instant.now();
        // 2. Project A (Owned by User A)
        File dirA = Files.createTempDirectory("oa-idor-a-").toFile();
        dirA.deleteOnExit();
        projectA = new ProjectEntity(
                "proj-a", "Project A", "Desc A", ProjectType.WEB, dirA.getAbsolutePath(), now, now, userA.getId()
        );

        // 3. Project B (Owned by User B)
        File dirB = Files.createTempDirectory("oa-idor-b-").toFile();
        dirB.deleteOnExit();
        projectB = new ProjectEntity(
                "proj-b", "Project B", "Desc B", ProjectType.WEB, dirB.getAbsolutePath(), now, now, userB.getId()
        );

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(projectA);
            membershipRepository.save(new ProjectMembershipEntity(projectA.getId(), userA.getId(), ProjectRole.OWNER));

            projectRepository.save(projectB);
            membershipRepository.save(new ProjectMembershipEntity(projectB.getId(), userB.getId(), ProjectRole.OWNER));
        });

        // 4. Execution belonging to Project B
        executionOfProjectB = new ExecutionEntity();
        executionOfProjectB.setId("exec-b-1");
        executionOfProjectB.setProject(projectB);
        executionOfProjectB.setTestCaseId("tc-b-1");
        executionOfProjectB.setTestCaseName("Test Case B");
        executionOfProjectB.setStatus(ExecutionStatus.PASSED);
        executionOfProjectB.setStartTime(now);
        executionOfProjectB.setDurationMs(100);
        executionOfProjectB.setTotalSteps(1);
        executionOfProjectB = executionRepository.saveAndFlush(executionOfProjectB);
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
    void crossProjectIsolation_userACannotAccessProjectB() throws Exception {
        MockHttpSession sessionA = loginAs("usera@idor.local", "Password123!");

        // User A cannot read Project B metadata
        mockMvc.perform(get("/api/v1/projects/" + projectB.getId()).session(sessionA))
                .andExpect(status().isForbidden());

        // User A cannot read Project B objects
        mockMvc.perform(get("/api/v1/projects/" + projectB.getId() + "/objects").session(sessionA))
                .andExpect(status().isForbidden());

        // User A cannot read Project B test cases
        mockMvc.perform(get("/api/v1/projects/" + projectB.getId() + "/test-cases").session(sessionA))
                .andExpect(status().isForbidden());

        // User A cannot read Project B members
        mockMvc.perform(get("/api/v1/projects/" + projectB.getId() + "/members").session(sessionA))
                .andExpect(status().isForbidden());
    }

    @Test
    void crossProjectSwappedIdor_validProjectAWithProjectBExecution_rejectedWith403() throws Exception {
        MockHttpSession sessionA = loginAs("usera@idor.local", "Password123!");

        // Attempting to access Project B's execution using Project A's URL path:
        // /api/v1/projects/proj-a/executions/exec-b-1
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId() + "/executions/" + executionOfProjectB.getId())
                        .session(sessionA))
                .andExpect(status().isForbidden());
    }

    @Test
    void platformAdmin_noImplicitBypass_rejectedWith403() throws Exception {
        MockHttpSession adminSession = loginAs("admin@idor.local", "Password123!");

        // Platform Admin is NOT a member of Project A or Project B
        mockMvc.perform(get("/api/v1/projects/" + projectA.getId()).session(adminSession))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/projects/" + projectB.getId()).session(adminSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void deniedOperations_produceNoSideEffects() throws Exception {
        MockHttpSession sessionA = loginAs("usera@idor.local", "Password123!");

        long membersBefore = membershipRepository.count();

        // User A attempts to add a member to Project B
        mockMvc.perform(post("/api/v1/projects/" + projectB.getId() + "/members")
                        .with(csrf())
                        .session(sessionA)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"usera@idor.local\",\"role\":\"VIEWER\"}"))
                .andExpect(status().isForbidden());

        // Verify no membership was added
        assertThat(membershipRepository.count()).isEqualTo(membersBefore);
    }

    @AfterEach
    void tearDown() {
        executionRepository.deleteAll();
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();
    }
}
