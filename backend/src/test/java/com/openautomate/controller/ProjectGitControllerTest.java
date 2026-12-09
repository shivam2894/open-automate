package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.git.*;
import com.openautomate.exception.GitConflictException;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.InvalidGitRevisionException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectType;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.git.GitRepositoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

@WebMvcTest(ProjectGitController.class)
@AutoConfigureMockMvc(addFilters = false)
class ProjectGitControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ProjectRegistryService projectRegistryService;

    @MockitoBean
    private GitRepositoryService gitRepositoryService;

    @MockitoBean
    private com.openautomate.service.git.ProjectGitCredentialService credentialService;

    @MockitoBean
    private com.openautomate.service.auth.ProjectSecurityService securityService;

    private Project setupProject() {
        Project project = new Project("proj-1", "MyProject", "Desc", ProjectType.WEB, "/tmp/proj-1", Instant.now(), Instant.now());
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));
        return project;
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/status returns repository status")
    void shouldReturnGitStatus() throws Exception {
        setupProject();
        GitStatusResponse statusResponse = new GitStatusResponse("main", "commit-sha-123", true, List.of(), List.of(), 5);
        when(gitRepositoryService.getRepositoryStatus(any(Path.class))).thenReturn(statusResponse);

        mockMvc.perform(get("/api/v1/projects/proj-1/git/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branch").value("main"))
                .andExpect(jsonPath("$.headCommitSha").value("commit-sha-123"))
                .andExpect(jsonPath("$.clean").value(true))
                .andExpect(jsonPath("$.totalCommits").value(5));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/history returns commit history")
    void shouldReturnGitHistory() throws Exception {
        setupProject();
        GitCommitSummaryResponse commit1 = new GitCommitSummaryResponse("sha-1", "Initial commit", "Full initial commit", "Author", "author@local", "2026-10-21T00:00:00Z");
        GitCommitSummaryResponse commit2 = new GitCommitSummaryResponse("sha-2", "Add test", "Full add test", "Author", "author@local", "2026-10-21T01:00:00Z");
        when(gitRepositoryService.getCommitHistory(any(Path.class), eq(50))).thenReturn(List.of(commit2, commit1));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].sha").value("sha-2"))
                .andExpect(jsonPath("$[0].shortMessage").value("Add test"))
                .andExpect(jsonPath("$[1].sha").value("sha-1"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/revisions returns list of commit SHAs")
    void shouldReturnGitRevisions() throws Exception {
        setupProject();
        GitCommitSummaryResponse commit1 = new GitCommitSummaryResponse("sha-1", "Initial commit", "Full initial commit", "Author", "author@local", "2026-10-21T00:00:00Z");
        GitCommitSummaryResponse commit2 = new GitCommitSummaryResponse("sha-2", "Add test", "Full add test", "Author", "author@local", "2026-10-21T01:00:00Z");
        when(gitRepositoryService.getCommitHistory(any(Path.class), eq(50))).thenReturn(List.of(commit2, commit1));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/revisions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0]").value("sha-2"))
                .andExpect(jsonPath("$[1]").value("sha-1"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/branches returns branch list")
    void shouldReturnBranchList() throws Exception {
        setupProject();
        GitBranchDto b1 = new GitBranchDto("main", "refs/heads/main", true, false, "sha-1", "init", "dev", "2026-10-21T00:00:00Z");
        GitBranchDto b2 = new GitBranchDto("feature/login", "refs/heads/feature/login", false, false, "sha-2", "wip", "dev", "2026-10-21T01:00:00Z");
        when(gitRepositoryService.listBranches(any(Path.class))).thenReturn(List.of(b1, b2));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/branches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].name").value("main"))
                .andExpect(jsonPath("$[0].current").value(true))
                .andExpect(jsonPath("$[1].name").value("feature/login"))
                .andExpect(jsonPath("$[1].current").value(false));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/branches creates new branch")
    void shouldCreateBranch() throws Exception {
        setupProject();
        CreateBranchRequest req = new CreateBranchRequest("feature-test", "sha-1");
        GitBranchDto created = new GitBranchDto("feature-test", "refs/heads/feature-test", false, false, "sha-1", "msg", "author", "2026-10-21T00:00:00Z");
        when(gitRepositoryService.createBranch(any(Path.class), eq("feature-test"), eq("sha-1"))).thenReturn(created);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/branches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("feature-test"))
                .andExpect(jsonPath("$.commitSha").value("sha-1"));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/branches/checkout switches branch")
    void shouldCheckoutBranch() throws Exception {
        setupProject();
        CheckoutBranchRequest req = new CheckoutBranchRequest("feature-test");
        GitBranchDto switched = new GitBranchDto("feature-test", "refs/heads/feature-test", true, false, "sha-2", "msg", "author", "2026-10-21T00:00:00Z");
        when(gitRepositoryService.checkoutBranch(any(Path.class), eq("feature-test"), eq(false))).thenReturn(switched);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/branches/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("feature-test"))
                .andExpect(jsonPath("$.current").value(true));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/branches/checkout with dirty working tree returns HTTP 409 Conflict")
    void shouldReturnConflictWhenCheckoutWithDirtyWorkingTree() throws Exception {
        setupProject();
        CheckoutBranchRequest req = new CheckoutBranchRequest("feature-test");
        when(gitRepositoryService.checkoutBranch(any(Path.class), eq("feature-test"), eq(false)))
                .thenThrow(new GitConflictException("Cannot switch branches: working tree has uncommitted changes. Please commit or discard them before switching."));

        mockMvc.perform(post("/api/v1/projects/proj-1/git/branches/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Git Conflict"))
                .andExpect(jsonPath("$.message").value("Cannot switch branches: working tree has uncommitted changes. Please commit or discard them before switching."))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/branches/checkout with branch collision returns HTTP 409 Conflict")
    void shouldReturnConflictWhenBranchAlreadyExistsOnCheckout() throws Exception {
        setupProject();
        CheckoutBranchRequest req = new CheckoutBranchRequest("main", true, "HEAD");
        when(gitRepositoryService.checkoutBranch(any(Path.class), eq("main"), eq(true), eq("HEAD")))
                .thenThrow(new GitConflictException("A local branch named 'main' already exists."));

        mockMvc.perform(post("/api/v1/projects/proj-1/git/branches/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Git Conflict"))
                .andExpect(jsonPath("$.message").value("A local branch named 'main' already exists."))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/branches with duplicate branch name returns HTTP 409 Conflict")
    void shouldReturnConflictWhenCreatingDuplicateBranch() throws Exception {
        setupProject();
        CreateBranchRequest req = new CreateBranchRequest("feature-test", "sha-1");
        when(gitRepositoryService.createBranch(any(Path.class), eq("feature-test"), eq("sha-1")))
                .thenThrow(new GitConflictException("A local branch named 'feature-test' already exists."));

        mockMvc.perform(post("/api/v1/projects/proj-1/git/branches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Git Conflict"))
                .andExpect(jsonPath("$.message").value("A local branch named 'feature-test' already exists."))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/branches/checkout with unexpected internal error returns HTTP 500")
    void shouldReturnInternalServerErrorForUnexpectedGitFailure() throws Exception {
        setupProject();
        CheckoutBranchRequest req = new CheckoutBranchRequest("feature-test");
        when(gitRepositoryService.checkoutBranch(any(Path.class), eq("feature-test"), eq(false)))
                .thenThrow(new GitOperationException("Failed to switch branch: Corrupt loose object 3a4b5c"));

        mockMvc.perform(post("/api/v1/projects/proj-1/git/branches/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.error").value("Git Error"))
                .andExpect(jsonPath("$.message").value("A Git operation failed on the server. Please verify your repository settings and try again."))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    @DisplayName("DELETE /api/v1/projects/{projectId}/git/branches/{branchName} deletes branch")
    void shouldDeleteBranch() throws Exception {
        setupProject();

        mockMvc.perform(delete("/api/v1/projects/proj-1/git/branches/feature-old?force=true"))
                .andExpect(status().isNoContent());

        verify(gitRepositoryService).deleteBranch(any(Path.class), eq("feature-old"), eq(true));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/remotes lists remotes")
    void shouldListRemotes() throws Exception {
        setupProject();
        GitRemoteDto remote = new GitRemoteDto("origin", "https://github.com/org/repo.git", "https://github.com/org/repo.git");
        when(gitRepositoryService.listRemotes(any(Path.class))).thenReturn(List.of(remote));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/remotes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("origin"))
                .andExpect(jsonPath("$[0].fetchUrl").value("https://github.com/org/repo.git"));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/remotes adds remote")
    void shouldAddRemote() throws Exception {
        setupProject();
        AddRemoteRequest req = new AddRemoteRequest("origin", "https://github.com/org/repo.git");
        GitRemoteDto remote = new GitRemoteDto("origin", "https://github.com/org/repo.git", "https://github.com/org/repo.git");
        when(gitRepositoryService.addRemote(any(Path.class), eq("origin"), eq("https://github.com/org/repo.git"))).thenReturn(remote);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/remotes")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("origin"));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/pull executes pull")
    void shouldPull() throws Exception {
        setupProject();
        GitPullResponse pullResp = new GitPullResponse(true, "FAST_FORWARD", "Successfully pulled", List.of(), "sha-new");
        when(gitRepositoryService.pull(any(Path.class), anyString(), any(), any(), any())).thenReturn(pullResp);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/pull")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.headCommitSha").value("sha-new"));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/push executes push")
    void shouldPush() throws Exception {
        setupProject();
        GitPushResponse pushResp = new GitPushResponse(true, "Successfully pushed", "sha-remote", false);
        when(gitRepositoryService.push(any(Path.class), anyString(), any(), anyBoolean(), any(), any())).thenReturn(pushResp);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/push")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.rejectedNonFastForward").value(false));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/commits/{sha} returns commit details and diff")
    void shouldReturnCommitDetails() throws Exception {
        setupProject();
        GitDiffEntryDto diff = new GitDiffEntryDto("tests/test1.yaml", null, "ADD", "+ content", null, "content");
        GitCommitDetailResponse detail = new GitCommitDetailResponse("sha-123", "Short", "Full message", "Dev", "dev@local", "2026-10-21T00:00:00Z", List.of("parent-sha"), List.of(diff));
        when(gitRepositoryService.getCommitDetails(any(Path.class), eq("sha-123"))).thenReturn(detail);

        mockMvc.perform(get("/api/v1/projects/proj-1/git/commits/sha-123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sha").value("sha-123"))
                .andExpect(jsonPath("$.changedFiles[0].relativePath").value("tests/test1.yaml"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/diff returns unified diffs")
    void shouldReturnDiff() throws Exception {
        setupProject();
        GitDiffEntryDto diff = new GitDiffEntryDto("tests/test1.yaml", null, "MODIFY", "@@ -1 +1 @@", "old", "new");
        when(gitRepositoryService.getWorkingTreeDiff(any(Path.class))).thenReturn(List.of(diff));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/diff"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].changeType").value("MODIFY"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/conflicts returns conflicting files")
    void shouldReturnConflicts() throws Exception {
        setupProject();
        GitConflictFileDto conflict = new GitConflictFileDto("tests/test1.yaml", "CONTENT_CONFLICT", "local", "remote", false);
        when(gitRepositoryService.getConflictingFiles(any(Path.class))).thenReturn(List.of(conflict));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/conflicts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].relativePath").value("tests/test1.yaml"));
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/conflicts/resolve resolves conflict")
    void shouldResolveConflict() throws Exception {
        setupProject();
        ResolveConflictRequest req = new ResolveConflictRequest("tests/test1.yaml", ResolveConflictRequest.ResolutionStrategy.OURS, null);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/conflicts/resolve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk());

        verify(gitRepositoryService).resolveConflict(any(Path.class), eq("tests/test1.yaml"), eq(ResolveConflictRequest.ResolutionStrategy.OURS), any());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/conflicts/abort aborts merge")
    void shouldAbortMerge() throws Exception {
        setupProject();

        mockMvc.perform(post("/api/v1/projects/proj-1/git/conflicts/abort"))
                .andExpect(status().isOk());

        verify(gitRepositoryService).abortMerge(any(Path.class));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/commits/{sha} with unresolvable revision returns HTTP 400 Bad Request")
    void shouldReturnBadRequestForInvalidRevision() throws Exception {
        setupProject();
        when(gitRepositoryService.getCommitDetails(any(Path.class), eq("invalid-sha-404")))
                .thenThrow(new InvalidGitRevisionException("invalid-sha-404"));

        mockMvc.perform(get("/api/v1/projects/proj-1/git/commits/invalid-sha-404"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Invalid Git Revision"))
                .andExpect(jsonPath("$.message").value("Cannot resolve Git revision 'invalid-sha-404'. Ensure the specified commit SHA, branch, or tag exists."))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/push preserves normal push without force and non-fast-forward rejection")
    void shouldHandlePushSafeguards() throws Exception {
        setupProject();
        GitPushResponse rejected = new GitPushResponse(false, "Push rejected: remote contains commits that do not exist locally.", null, true);
        when(gitRepositoryService.push(any(Path.class), anyString(), any(), eq(false), any(), any()))
                .thenReturn(rejected);

        // 1. Ordinary push sends force: false and receives rejection
        mockMvc.perform(post("/api/v1/projects/proj-1/git/push")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remote\":\"origin\",\"force\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.rejectedNonFastForward").value(true));

        verify(gitRepositoryService).push(any(Path.class), eq("origin"), any(), eq(false), any(), any());

        // 2. Explicit force push sends force: true
        GitPushResponse forced = new GitPushResponse(true, "Successfully pushed branch 'main' to 'origin'.", "sha-remote", false);
        when(gitRepositoryService.push(any(Path.class), anyString(), any(), eq(true), any(), any()))
                .thenReturn(forced);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/push")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remote\":\"origin\",\"force\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.rejectedNonFastForward").value(false));

        verify(gitRepositoryService).push(any(Path.class), eq("origin"), any(), eq(true), any(), any());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/init initializes Git for project")
    void shouldInitGit() throws Exception {
        setupProject();
        GitStatusResponse statusResponse = new GitStatusResponse("main", "sha-initial", true, List.of(), List.of(), 1);
        when(gitRepositoryService.getRepositoryStatus(any(Path.class))).thenReturn(statusResponse);

        mockMvc.perform(post("/api/v1/projects/proj-1/git/init"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.branch").value("main"))
                .andExpect(jsonPath("$.headCommitSha").value("sha-initial"));

        verify(gitRepositoryService).initRepository(any(Path.class), eq("MyProject"));
    }

    @Test
    @DisplayName("GET /api/v1/projects/{projectId}/git/credentials returns credential preview without leaking secrets")
    void shouldGetCredentialsPreview() throws Exception {
        setupProject();
        GitCredentialsPreviewResponse preview = new GitCredentialsPreviewResponse(true, "TOKEN", "j***e", "ghp_...ab12");
        when(credentialService.getCredentialsPreview("proj-1")).thenReturn(preview);

        mockMvc.perform(get("/api/v1/projects/proj-1/git/credentials"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSavedCredentials").value(true))
                .andExpect(jsonPath("$.authType").value("TOKEN"))
                .andExpect(jsonPath("$.usernamePreview").value("j***e"))
                .andExpect(jsonPath("$.tokenPreview").value("ghp_...ab12"))
                .andExpect(jsonPath("$.token").doesNotExist());
    }

    @Test
    @DisplayName("POST /api/v1/projects/{projectId}/git/credentials saves credentials and returns preview")
    void shouldSaveCredentials() throws Exception {
        setupProject();
        GitCredentialsPreviewResponse preview = new GitCredentialsPreviewResponse(true, "TOKEN", "j***e", "ghp_...ab12");
        when(credentialService.saveCredentials(eq("proj-1"), any(SaveGitCredentialsRequest.class))).thenReturn(preview);

        SaveGitCredentialsRequest req = new SaveGitCredentialsRequest("TOKEN", "john.doe", "ghp_secretToken12345");

        mockMvc.perform(post("/api/v1/projects/proj-1/git/credentials")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasSavedCredentials").value(true))
                .andExpect(jsonPath("$.tokenPreview").value("ghp_...ab12"));

        verify(credentialService).saveCredentials(eq("proj-1"), any(SaveGitCredentialsRequest.class));
    }

    @Test
    @DisplayName("DELETE /api/v1/projects/{projectId}/git/credentials deletes credentials")
    void shouldDeleteCredentials() throws Exception {
        setupProject();

        mockMvc.perform(delete("/api/v1/projects/proj-1/git/credentials"))
                .andExpect(status().isNoContent());

        verify(credentialService).deleteCredentials("proj-1");
    }
}
