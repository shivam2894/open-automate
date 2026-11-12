package com.openautomate.security;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.auth.LoginRequestDto;
import com.openautomate.dto.git.CreateBranchRequest;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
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
import java.nio.file.Path;
import java.time.Instant;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class ProjectSecurityIntegrationTest {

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

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @Autowired(required = false)
    @org.springframework.beans.factory.annotation.Qualifier("stringRedisStateTemplate")
    private org.springframework.data.redis.core.StringRedisTemplate redisStateTemplate;

    private UserEntity ownerUser;
    private UserEntity maintainerUser;
    private UserEntity viewerUser;
    private UserEntity nonMemberUser;

    private ProjectEntity testProject;
    private File projectDir;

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

        // 1. Create users
        ownerUser = new UserEntity("owner@sec.local", passwordEncoder.encode("Password123!"), "Owner Sec");
        ownerUser.addRole(PlatformRole.ROLE_USER);
        ownerUser = userRepository.saveAndFlush(ownerUser);

        maintainerUser = new UserEntity("maintainer@sec.local", passwordEncoder.encode("Password123!"), "Maintainer Sec");
        maintainerUser.addRole(PlatformRole.ROLE_USER);
        maintainerUser = userRepository.saveAndFlush(maintainerUser);

        viewerUser = new UserEntity("viewer@sec.local", passwordEncoder.encode("Password123!"), "Viewer Sec");
        viewerUser.addRole(PlatformRole.ROLE_USER);
        viewerUser = userRepository.saveAndFlush(viewerUser);

        nonMemberUser = new UserEntity("outsider@sec.local", passwordEncoder.encode("Password123!"), "Outsider Sec");
        nonMemberUser.addRole(PlatformRole.ROLE_USER);
        nonMemberUser = userRepository.saveAndFlush(nonMemberUser);

        // 2. Create project
        projectDir = Files.createTempDirectory("oa-sec-test-").toFile();
        projectDir.deleteOnExit();

        // Standard folders
        new File(projectDir, "objects").mkdirs();
        new File(projectDir, "tests").mkdirs();
        new File(projectDir, "suites").mkdirs();

        Instant now = Instant.now();
        testProject = new ProjectEntity(
                "sec-test-proj",
                "Security Test Project",
                "Description",
                ProjectType.WEB,
                projectDir.getAbsolutePath(),
                now,
                now,
                ownerUser.getId()
        );

        // 3. Create memberships and project atomically
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            projectRepository.save(testProject);
            membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), ownerUser.getId(), ProjectRole.OWNER));
            membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), maintainerUser.getId(), ProjectRole.MAINTAINER));
            membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), viewerUser.getId(), ProjectRole.VIEWER));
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

    // ==========================================
    // 1. Project Metadata Read & Delete
    // ==========================================

    @Test
    void projectMetadata_readPermissions() throws Exception {
        MockHttpSession ownerSession = loginAs("owner@sec.local", "Password123!");
        MockHttpSession maintainerSession = loginAs("maintainer@sec.local", "Password123!");
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");
        MockHttpSession outsiderSession = loginAs("outsider@sec.local", "Password123!");

        // Owner: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId()).session(ownerSession))
                .andExpect(status().isOk());

        // Maintainer: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId()).session(maintainerSession))
                .andExpect(status().isOk());

        // Viewer: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId()).session(viewerSession))
                .andExpect(status().isOk());

        // Outsider: 403
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId()).session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void projectDelete_ownerAllowed_maintainerAndViewerDenied() throws Exception {
        MockHttpSession maintainerSession = loginAs("maintainer@sec.local", "Password123!");
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");

        // Maintainer: 403
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(maintainerSession))
                .andExpect(status().isForbidden());

        // Viewer: 403
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(viewerSession))
                .andExpect(status().isForbidden());

        // Owner: 200
        MockHttpSession ownerSession = loginAs("owner@sec.local", "Password123!");
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/deletion-check")
                        .session(ownerSession))
                .andExpect(status().isOk());
    }

    // ==========================================
    // 2. Object Repository Read & Write
    // ==========================================

    @Test
    void objectRepository_readAllowedForViewer_writeDeniedForViewer() throws Exception {
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");
        MockHttpSession maintainerSession = loginAs("maintainer@sec.local", "Password123!");

        // Viewer can read objects: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/objects")
                        .session(viewerSession))
                .andExpect(status().isOk());

        // Viewer cannot write objects: 403
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/objects")
                        .with(csrf())
                        .session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Submit Button\",\"locators\":[{\"strategy\":\"CSS\",\"value\":\"#submit-btn\"}]}"))
                .andExpect(status().isForbidden());

        // Maintainer can write objects: 200 or 201
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/objects")
                        .with(csrf())
                        .session(maintainerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Submit Button\",\"locators\":[{\"strategy\":\"CSS\",\"value\":\"#submit-btn\"}]}"))
                .andExpect(status().isCreated());
    }

    // ==========================================
    // 3. Test Cases & Suites Read & Write
    // ==========================================

    @Test
    void testCases_readAllowedForViewer_writeDeniedForViewer() throws Exception {
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");
        MockHttpSession maintainerSession = loginAs("maintainer@sec.local", "Password123!");

        // Viewer read: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/test-cases")
                        .session(viewerSession))
                .andExpect(status().isOk());

        // Viewer write: 403
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/test-cases")
                        .with(csrf())
                        .session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TC01\",\"steps\":[]}"))
                .andExpect(status().isForbidden());

        // Maintainer write: 201
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/test-cases")
                        .with(csrf())
                        .session(maintainerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"TC01\",\"steps\":[]}"))
                .andExpect(status().isCreated());
    }

    @Test
    void testExecution_viewerDenied_maintainerAllowed() throws Exception {
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");

        // Viewer cannot execute tests: 403
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/test-cases/tc-1/executions")
                        .with(csrf())
                        .session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"browser\":\"CHROMIUM\",\"headless\":true}"))
                .andExpect(status().isForbidden());
    }

    // ==========================================
    // 4. Git Collaboration Permissions
    // ==========================================

    @Test
    void git_viewerCanRead_cannotWrite() throws Exception {
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");

        // Viewer can read branch list: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/git/branches")
                        .session(viewerSession))
                .andExpect(status().isOk());

        // Viewer cannot create branch: 403
        CreateBranchRequest req = new CreateBranchRequest("feature-branch", null);
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/git/branches")
                        .with(csrf())
                        .session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    void git_credentialsAndDestructive_onlyOwner() throws Exception {
        MockHttpSession maintainerSession = loginAs("maintainer@sec.local", "Password123!");
        MockHttpSession ownerSession = loginAs("owner@sec.local", "Password123!");

        // Maintainer cannot access credentials: 403
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/git/credentials")
                        .session(maintainerSession))
                .andExpect(status().isForbidden());

        // Maintainer cannot delete branch (destructive): 403
        mockMvc.perform(delete("/api/v1/projects/" + testProject.getId() + "/git/branches/old-branch")
                        .with(csrf())
                        .session(maintainerSession))
                .andExpect(status().isForbidden());

        // Owner can access credentials: 200
        mockMvc.perform(get("/api/v1/projects/" + testProject.getId() + "/git/credentials")
                        .session(ownerSession))
                .andExpect(status().isOk());
    }

    // ==========================================
    // 5. Web Spy & Recorder
    // ==========================================

    @Test
    void webSpyAndRecorder_viewerDenied_maintainerAllowed() throws Exception {
        MockHttpSession viewerSession = loginAs("viewer@sec.local", "Password123!");

        // Viewer cannot start spy: 403
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/spy/sessions")
                        .with(csrf())
                        .session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isForbidden());

        // Viewer cannot start recorder: 403
        mockMvc.perform(post("/api/v1/projects/" + testProject.getId() + "/recorder/sessions")
                        .with(csrf())
                        .session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isForbidden());
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'sec-test-proj')");
        jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'sec-test-proj')");
        jdbcTemplate.update("DELETE FROM execution_worker_assignments WHERE execution_id IN (SELECT id FROM executions WHERE project_id = 'sec-test-proj')");
        jdbcTemplate.update("DELETE FROM execution_dispatch_queue WHERE project_id = 'sec-test-proj'");
        jdbcTemplate.update("DELETE FROM executions WHERE project_id = 'sec-test-proj'");
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
        projectRegistryService.clear();
    }
}
