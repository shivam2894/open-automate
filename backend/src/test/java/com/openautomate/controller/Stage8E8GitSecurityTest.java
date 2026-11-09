package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.git.*;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.ProjectGitCredentialJpaRepository;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.git.GitCredentialEncryptionService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectGitCredentialService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ProjectGitController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class Stage8E8GitSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProjectRegistryService projectRegistryService;

    @MockitoBean
    private GitRepositoryService gitRepositoryService;

    @MockitoBean
    private ProjectGitCredentialService credentialService;

    @MockitoBean
    private ProjectSecurityService securityService;

    private static final String PROJECT_ID = "git-sec-proj-1";
    private static final Path PROJECT_PATH = Path.of("/tmp/git-sec-proj-1");

    private void setupProject() {
        Project project = new Project(PROJECT_ID, "GitSecProj", "Description", ProjectType.WEB, PROJECT_PATH.toString(), Instant.now(), Instant.now());
        when(projectRegistryService.findById(PROJECT_ID)).thenReturn(Optional.of(project));
    }

    // =========================================================================
    // 1. Git Status & Read Operations (GIT_READ)
    // =========================================================================

    @Nested
    @DisplayName("Git Read Operations (GIT_READ)")
    class GitReadSecurityTests {

        @Test
        @DisplayName("GET /git/status: 200 OK when authorized with GIT_READ")
        void testStatus_Authorized() throws Exception {
            setupProject();
            when(gitRepositoryService.getRepositoryStatus(any(Path.class)))
                    .thenReturn(new GitStatusResponse("main", "sha123", true, List.of(), List.of(), 1));

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/status"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.branch").value("main"));

            verify(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_READ);
        }

        @Test
        @DisplayName("GET /git/status: 403 Forbidden when caller lacks GIT_READ")
        void testStatus_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_READ"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_READ);

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/status"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("GET /git/history: 403 Forbidden when caller lacks GIT_READ")
        void testHistory_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_READ"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_READ);

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/history"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("GET /git/diff: 403 Forbidden when caller lacks GIT_READ")
        void testDiff_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_READ"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_READ);

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/diff"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("GET /git/branches: 403 Forbidden when caller lacks GIT_READ")
        void testListBranches_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_READ"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_READ);

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/branches"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("GET /git/remotes: 403 Forbidden when caller lacks GIT_READ")
        void testListRemotes_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_READ"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_READ);

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/remotes"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }
    }

    // =========================================================================
    // 2. Git Destructive Operations (GIT_DESTRUCTIVE — OWNER only)
    // =========================================================================

    @Nested
    @DisplayName("Git Destructive Operations (GIT_DESTRUCTIVE — OWNER only)")
    class GitDestructiveSecurityTests {

        @Test
        @DisplayName("POST /commits/{sha}/revert: 403 Forbidden for MAINTAINER/VIEWER lacking GIT_DESTRUCTIVE")
        void testRevertCommit_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_DESTRUCTIVE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_DESTRUCTIVE);

            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/commits/target-sha-123/revert")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GitRevertRequest("revert commit"))))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /commits/{sha}/restore: 403 Forbidden for MAINTAINER/VIEWER lacking GIT_DESTRUCTIVE")
        void testRestoreToRevision_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_DESTRUCTIVE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_DESTRUCTIVE);

            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/commits/target-sha-123/restore")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GitRestoreRequest("restore commit"))))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("DELETE /branches/{branchName}: 403 Forbidden for MAINTAINER/VIEWER lacking GIT_DESTRUCTIVE")
        void testDeleteBranch_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_DESTRUCTIVE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_DESTRUCTIVE);

            mockMvc.perform(delete("/api/v1/projects/" + PROJECT_ID + "/git/branches/feature-branch"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /commits/{sha}/revert: 200 OK when authorized with GIT_DESTRUCTIVE (OWNER)")
        void testRevertCommit_Authorized() throws Exception {
            setupProject();
            when(gitRepositoryService.revertCommit(any(Path.class), eq("target-sha-123"), any()))
                    .thenReturn(new GitCommitSummaryResponse("rev-sha", "revert msg", "full", "Author", "author@local", "2026-10-23T00:00:00Z"));

            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/commits/target-sha-123/revert")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new GitRevertRequest("revert commit"))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sha").value("rev-sha"));

            verify(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_DESTRUCTIVE);
        }
    }

    // =========================================================================
    // 3. Git Write Operations (GIT_WRITE — OWNER, MAINTAINER)
    // =========================================================================

    @Nested
    @DisplayName("Git Write Operations (GIT_WRITE — OWNER, MAINTAINER)")
    class GitWriteSecurityTests {

        @Test
        @DisplayName("POST /git/branches: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testCreateBranch_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            CreateBranchRequest req = new CreateBranchRequest("feature-x", null);
            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/branches")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /git/branches/checkout: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testCheckoutBranch_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            CheckoutBranchRequest req = new CheckoutBranchRequest("main", false, null);
            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/branches/checkout")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /git/pull: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testPull_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/pull")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /git/push: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testPush_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/push")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /git/remotes: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testAddRemote_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            AddRemoteRequest req = new AddRemoteRequest("origin", "https://github.com/org/repo.git");
            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/remotes")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("DELETE /git/remotes/{name}: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testRemoveRemote_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            mockMvc.perform(delete("/api/v1/projects/" + PROJECT_ID + "/git/remotes/origin"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /git/conflicts/resolve: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testResolveConflict_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            ResolveConflictRequest req = new ResolveConflictRequest("tests/t1.yaml", ResolveConflictRequest.ResolutionStrategy.OURS, null);
            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/conflicts/resolve")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }

        @Test
        @DisplayName("POST /git/conflicts/abort: 403 Forbidden for VIEWER lacking GIT_WRITE")
        void testAbortMerge_Forbidden() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_WRITE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_WRITE);

            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/conflicts/abort"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }
    }

    // =========================================================================
    // 4. Git Credentials Security (GIT_CREDENTIAL_MANAGE — OWNER only)
    // =========================================================================

    @Nested
    @DisplayName("Git Credentials Security (GIT_CREDENTIAL_MANAGE — OWNER only)")
    class GitCredentialsSecurityTests {

        @Test
        @DisplayName("GET /git/credentials: 200 OK for OWNER, returns ONLY masked preview and never secret token")
        void testGetCredentials_OwnerAuthorized_NeverExposesSecret() throws Exception {
            setupProject();
            String rawSecretToken = "ghp_super_secret_pat_9876543210abcdef";
            // Mock preview returns masked token
            when(credentialService.getCredentialsPreview(PROJECT_ID))
                    .thenReturn(new GitCredentialsPreviewResponse(true, "TOKEN", "d***t", "ghp_...cdef"));

            var result = mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/credentials"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasSavedCredentials").value(true))
                    .andExpect(jsonPath("$.tokenPreview").value("ghp_...cdef"))
                    .andExpect(jsonPath("$.usernamePreview").value("d***t"))
                    .andReturn();

            String responseBody = result.getResponse().getContentAsString();
            assertThat(responseBody).doesNotContain(rawSecretToken);
            verify(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_CREDENTIAL_MANAGE);
        }

        @Test
        @DisplayName("GET /git/credentials: 403 Forbidden for MAINTAINER/VIEWER lacking GIT_CREDENTIAL_MANAGE")
        void testGetCredentials_MaintainerDenied() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_CREDENTIAL_MANAGE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_CREDENTIAL_MANAGE);

            mockMvc.perform(get("/api/v1/projects/" + PROJECT_ID + "/git/credentials"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(credentialService);
        }

        @Test
        @DisplayName("POST /git/credentials: 403 Forbidden for MAINTAINER/VIEWER lacking GIT_CREDENTIAL_MANAGE")
        void testSaveCredentials_MaintainerDenied() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_CREDENTIAL_MANAGE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_CREDENTIAL_MANAGE);

            SaveGitCredentialsRequest req = new SaveGitCredentialsRequest("TOKEN", "user", "secretToken");
            mockMvc.perform(post("/api/v1/projects/" + PROJECT_ID + "/git/credentials")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(credentialService);
        }

        @Test
        @DisplayName("DELETE /git/credentials: 403 Forbidden for MAINTAINER/VIEWER lacking GIT_CREDENTIAL_MANAGE")
        void testDeleteCredentials_MaintainerDenied() throws Exception {
            doThrow(new AccessDeniedException("Forbidden: User lacks GIT_CREDENTIAL_MANAGE"))
                    .when(securityService).requirePermission(PROJECT_ID, ProjectPermission.GIT_CREDENTIAL_MANAGE);

            mockMvc.perform(delete("/api/v1/projects/" + PROJECT_ID + "/git/credentials"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(credentialService);
        }
    }

    // =========================================================================
    // 5. Cross-Project IDOR Prevention
    // =========================================================================

    @Nested
    @DisplayName("Cross-Project IDOR Prevention")
    class CrossProjectIdorTests {

        @Test
        @DisplayName("Cross-project access: Requesting /git/status for unassigned project returns 403 Forbidden")
        void testCrossProjectAccess_Denied() throws Exception {
            String unauthorizedProjectId = "project-foreign-999";
            doThrow(new AccessDeniedException("Caller is not a member of project " + unauthorizedProjectId))
                    .when(securityService).requirePermission(unauthorizedProjectId, ProjectPermission.GIT_READ);

            mockMvc.perform(get("/api/v1/projects/" + unauthorizedProjectId + "/git/status"))
                    .andExpect(status().isForbidden());

            verifyNoInteractions(gitRepositoryService);
        }
    }

    // =========================================================================
    // 6. Direct Service-Layer RBAC & Remote URL Validation Tests
    // =========================================================================

    @Nested
    @DisplayName("Direct Service-Layer Defense & Remote URL Validation")
    class DirectServiceSecurityTests {

        @Test
        @DisplayName("ProjectGitCredentialService: saveCredentials throws AccessDeniedException when permission denied")
        void testCredentialService_Save_RequiresPermission() {
            ProjectGitCredentialJpaRepository repo = mock(ProjectGitCredentialJpaRepository.class);
            GitCredentialEncryptionService enc = mock(GitCredentialEncryptionService.class);
            ProjectSecurityService sec = mock(ProjectSecurityService.class);

            doThrow(new AccessDeniedException("Denied"))
                    .when(sec).requirePermission(eq(PROJECT_ID), eq(ProjectPermission.GIT_CREDENTIAL_MANAGE));

            ProjectGitCredentialService service = new ProjectGitCredentialService(repo, enc, sec);

            assertThatThrownBy(() -> service.saveCredentials(PROJECT_ID, new SaveGitCredentialsRequest("TOKEN", "user", "pass")))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(repo);
        }

        @Test
        @DisplayName("ProjectGitCredentialService: getCredentialsPreview throws AccessDeniedException when permission denied")
        void testCredentialService_Preview_RequiresPermission() {
            ProjectGitCredentialJpaRepository repo = mock(ProjectGitCredentialJpaRepository.class);
            GitCredentialEncryptionService enc = mock(GitCredentialEncryptionService.class);
            ProjectSecurityService sec = mock(ProjectSecurityService.class);

            doThrow(new AccessDeniedException("Denied"))
                    .when(sec).requirePermission(eq(PROJECT_ID), eq(ProjectPermission.GIT_CREDENTIAL_MANAGE));

            ProjectGitCredentialService service = new ProjectGitCredentialService(repo, enc, sec);

            assertThatThrownBy(() -> service.getCredentialsPreview(PROJECT_ID))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(repo);
        }

        @Test
        @DisplayName("ProjectGitCredentialService: deleteCredentials throws AccessDeniedException when permission denied")
        void testCredentialService_Delete_RequiresPermission() {
            ProjectGitCredentialJpaRepository repo = mock(ProjectGitCredentialJpaRepository.class);
            GitCredentialEncryptionService enc = mock(GitCredentialEncryptionService.class);
            ProjectSecurityService sec = mock(ProjectSecurityService.class);

            doThrow(new AccessDeniedException("Denied"))
                    .when(sec).requirePermission(eq(PROJECT_ID), eq(ProjectPermission.GIT_CREDENTIAL_MANAGE));

            ProjectGitCredentialService service = new ProjectGitCredentialService(repo, enc, sec);

            assertThatThrownBy(() -> service.deleteCredentials(PROJECT_ID))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(repo);
        }

        @Test
        @DisplayName("ProjectGitCredentialService: getDecryptedCredentials throws AccessDeniedException when caller lacks GIT_WRITE")
        void testCredentialService_GetDecrypted_RequiresGitWrite() {
            ProjectGitCredentialJpaRepository repo = mock(ProjectGitCredentialJpaRepository.class);
            GitCredentialEncryptionService enc = mock(GitCredentialEncryptionService.class);
            ProjectSecurityService sec = mock(ProjectSecurityService.class);

            doThrow(new AccessDeniedException("Denied"))
                    .when(sec).requirePermission(eq(PROJECT_ID), eq(ProjectPermission.GIT_WRITE));

            ProjectGitCredentialService service = new ProjectGitCredentialService(repo, enc, sec);

            assertThatThrownBy(() -> service.getDecryptedCredentials(PROJECT_ID))
                    .isInstanceOf(AccessDeniedException.class);

            verifyNoInteractions(repo);
        }

        @Test
        @DisplayName("GitRepositoryService: validateRemoteUrl rejects dangerous ext:: command execution protocol")
        void testValidateRemoteUrl_RejectsExtProtocol() {
            assertThatThrownBy(() -> GitRepositoryService.validateRemoteUrl("ext::sh -c touch% /tmp/pwned"))
                    .isInstanceOf(com.openautomate.exception.GitOperationException.class)
                    .hasMessageContaining("Unsupported or dangerous Git remote protocol");
        }

        @Test
        @DisplayName("GitRepositoryService: validateRemoteUrl rejects control characters and null bytes")
        void testValidateRemoteUrl_RejectsControlChars() {
            assertThatThrownBy(() -> GitRepositoryService.validateRemoteUrl("https://github.com/repo.git\0evil"))
                    .isInstanceOf(com.openautomate.exception.GitOperationException.class)
                    .hasMessageContaining("Remote URL contains illegal characters");
        }

        @Test
        @DisplayName("GitRepositoryService: validateRemoteUrl rejects unsupported schemes (e.g., ftp://)")
        void testValidateRemoteUrl_RejectsUnsupportedScheme() {
            assertThatThrownBy(() -> GitRepositoryService.validateRemoteUrl("ftp://files.example.com/repo.git"))
                    .isInstanceOf(com.openautomate.exception.GitOperationException.class)
                    .hasMessageContaining("Unsupported Git remote scheme");
        }

        @Test
        @DisplayName("GitRepositoryService: sanitizeUrl strips embedded username:password from URLs")
        void testSanitizeUrl_StripsCredentials() {
            String dirtyUrl = "https://admin:superSecretToken12345@github.com/myorg/myrepo.git";
            String clean = GitRepositoryService.sanitizeUrl(dirtyUrl);
            assertThat(clean).isEqualTo("https://github.com/myorg/myrepo.git");
            assertThat(clean).doesNotContain("superSecretToken12345");
            assertThat(clean).doesNotContain("admin");
        }
    }
}
