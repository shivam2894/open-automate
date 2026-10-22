package com.openautomate.controller;

import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.git.*;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectGitCredentialService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

/**
 * REST controller exposing Git repository status, history, diffs, branches,
 * remotes, remote synchronization, credentials, and conflict resolution for OpenAutomate projects.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/git")
public class ProjectGitController {

    private final ProjectRegistryService projectRegistryService;
    private final GitRepositoryService gitRepositoryService;
    private final ProjectGitCredentialService credentialService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;

    public ProjectGitController(ProjectRegistryService projectRegistryService,
                                GitRepositoryService gitRepositoryService,
                                ProjectGitCredentialService credentialService) {
        this(projectRegistryService, gitRepositoryService, credentialService, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectGitController(ProjectRegistryService projectRegistryService,
                                GitRepositoryService gitRepositoryService,
                                ProjectGitCredentialService credentialService,
                                @org.springframework.beans.factory.annotation.Autowired(required = false) com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.projectRegistryService = projectRegistryService;
        this.gitRepositoryService = gitRepositoryService;
        this.credentialService = credentialService;
        this.securityService = securityService;
    }

    private void checkPermission(String projectId, com.openautomate.model.auth.ProjectPermission permission) {
        if (securityService != null) {
            securityService.requirePermission(projectId, permission);
        }
    }

    private Path resolveProjectPath(String projectId) {
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        return Path.of(project.getPath());
    }

    private String[] resolveAuth(String projectId, GitSyncRequest req) {
        String username = req.getUsername();
        String token = req.getToken();
        if ((username == null || username.isBlank()) && (token == null || token.isBlank())) {
            var savedOpt = credentialService.getDecryptedCredentials(projectId);
            if (savedOpt.isPresent()) {
                var saved = savedOpt.get();
                username = saved.username();
                token = saved.token();
            }
        }
        return new String[]{username, token};
    }

    /**
     * Initializes Git repository for a deferred project.
     */
    @PostMapping("/init")
    public ResponseEntity<GitStatusResponse> initGit(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Path.of(project.getPath());
        gitRepositoryService.initRepository(projectPath, project.getName());
        return ResponseEntity.ok(gitRepositoryService.getRepositoryStatus(projectPath));
    }

    /**
     * Retrieves the Git repository status (branch, current HEAD, clean/dirty state, modified files).
     */
    @GetMapping("/status")
    public ResponseEntity<GitStatusResponse> getStatus(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        GitStatusResponse status = gitRepositoryService.getRepositoryStatus(projectPath);
        return ResponseEntity.ok(status);
    }

    /**
     * Retrieves recent Git commit history for the project repository.
     */
    @GetMapping("/history")
    public ResponseEntity<List<GitCommitSummaryResponse>> getHistory(
            @PathVariable String projectId,
            @RequestParam(defaultValue = "50") int maxCount) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, maxCount);
        return ResponseEntity.ok(history);
    }

    /**
     * Retrieves the list of known Git commit revision SHAs for the project.
     */
    @GetMapping("/revisions")
    public ResponseEntity<List<String>> getRevisions(
            @PathVariable String projectId,
            @RequestParam(defaultValue = "50") int maxCount) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        List<GitCommitSummaryResponse> history = gitRepositoryService.getCommitHistory(projectPath, maxCount);
        List<String> revisions = history.stream()
                .map(GitCommitSummaryResponse::getCommitSha)
                .collect(Collectors.toList());
        return ResponseEntity.ok(revisions);
    }

    /**
     * Retrieves detailed commit information including parents and line-level file diffs.
     */
    @GetMapping("/commits/{sha}")
    public ResponseEntity<GitCommitDetailResponse> getCommitDetails(
            @PathVariable String projectId,
            @PathVariable String sha) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        GitCommitDetailResponse details = gitRepositoryService.getCommitDetails(projectPath, sha);
        return ResponseEntity.ok(details);
    }

    /**
     * Reverts a specific commit by creating a new inverse commit on HEAD.
     */
    @PostMapping("/commits/{sha}/revert")
    public ResponseEntity<GitCommitSummaryResponse> revertCommit(
            @PathVariable String projectId,
            @PathVariable String sha,
            @RequestBody(required = false) GitRevertRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_DESTRUCTIVE);
        Path projectPath = resolveProjectPath(projectId);
        String customMsg = request != null ? request.getCommitMessage() : null;
        GitCommitSummaryResponse response = gitRepositoryService.revertCommit(projectPath, sha, customMsg);
        return ResponseEntity.ok(response);
    }

    /**
     * Restores project definitions to match a historical revision, creating a new recovery commit.
     */
    @PostMapping("/commits/{sha}/restore")
    public ResponseEntity<GitCommitSummaryResponse> restoreToRevision(
            @PathVariable String projectId,
            @PathVariable String sha,
            @RequestBody(required = false) GitRestoreRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_DESTRUCTIVE);
        Path projectPath = resolveProjectPath(projectId);
        String customMsg = request != null ? request.getCommitMessage() : null;
        GitCommitSummaryResponse response = gitRepositoryService.restoreToRevision(projectPath, sha, customMsg);
        return ResponseEntity.ok(response);
    }

    /**
     * Generates line-level unified diffs either between working tree and HEAD, or between two revisions.
     */
    @GetMapping("/diff")
    public ResponseEntity<List<GitDiffEntryDto>> getDiff(
            @PathVariable String projectId,
            @RequestParam(required = false) String oldSha,
            @RequestParam(required = false) String newSha) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        List<GitDiffEntryDto> diff;
        if (oldSha != null && newSha != null) {
            diff = gitRepositoryService.compareRevisions(projectPath, oldSha, newSha);
        } else {
            diff = gitRepositoryService.getWorkingTreeDiff(projectPath);
        }
        return ResponseEntity.ok(diff);
    }

    // ==========================================
    // Branch Endpoints
    // ==========================================

    @GetMapping("/branches")
    public ResponseEntity<List<GitBranchDto>> listBranches(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        return ResponseEntity.ok(gitRepositoryService.listBranches(projectPath));
    }

    @PostMapping("/branches")
    public ResponseEntity<GitBranchDto> createBranch(
            @PathVariable String projectId,
            @Valid @RequestBody CreateBranchRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        GitBranchDto branch = gitRepositoryService.createBranch(projectPath, request.getBranchName(), request.getStartPointSha());
        return ResponseEntity.status(HttpStatus.CREATED).body(branch);
    }

    @PostMapping("/branches/checkout")
    public ResponseEntity<GitBranchDto> checkoutBranch(
            @PathVariable String projectId,
            @Valid @RequestBody CheckoutBranchRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        GitBranchDto branch = (request.getStartPoint() != null && !request.getStartPoint().isBlank())
                ? gitRepositoryService.checkoutBranch(projectPath, request.getBranchName(), request.isCreateBranch(), request.getStartPoint())
                : gitRepositoryService.checkoutBranch(projectPath, request.getBranchName(), request.isCreateBranch());
        return ResponseEntity.ok(branch);
    }

    @DeleteMapping("/branches/{branchName}")
    public ResponseEntity<Void> deleteBranch(
            @PathVariable String projectId,
            @PathVariable String branchName,
            @RequestParam(defaultValue = "false") boolean force) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_DESTRUCTIVE);
        Path projectPath = resolveProjectPath(projectId);
        gitRepositoryService.deleteBranch(projectPath, branchName, force);
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // Remote Endpoints
    // ==========================================

    @GetMapping("/remotes")
    public ResponseEntity<List<GitRemoteDto>> listRemotes(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        return ResponseEntity.ok(gitRepositoryService.listRemotes(projectPath));
    }

    @PostMapping("/remotes")
    public ResponseEntity<GitRemoteDto> addRemote(
            @PathVariable String projectId,
            @Valid @RequestBody AddRemoteRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        GitRemoteDto remote = gitRepositoryService.addRemote(projectPath, request.getName(), request.getUrl());
        return ResponseEntity.status(HttpStatus.CREATED).body(remote);
    }

    @DeleteMapping("/remotes/{name}")
    public ResponseEntity<Void> removeRemote(
            @PathVariable String projectId,
            @PathVariable String name) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        gitRepositoryService.removeRemote(projectPath, name);
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // Credentials Endpoints
    // ==========================================

    @GetMapping("/credentials")
    public ResponseEntity<GitCredentialsPreviewResponse> getCredentials(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_CREDENTIAL_MANAGE);
        resolveProjectPath(projectId);
        return ResponseEntity.ok(credentialService.getCredentialsPreview(projectId));
    }

    @PostMapping("/credentials")
    public ResponseEntity<GitCredentialsPreviewResponse> saveCredentials(
            @PathVariable String projectId,
            @Valid @RequestBody SaveGitCredentialsRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_CREDENTIAL_MANAGE);
        resolveProjectPath(projectId);
        return ResponseEntity.ok(credentialService.saveCredentials(projectId, request));
    }

    @DeleteMapping("/credentials")
    public ResponseEntity<Void> deleteCredentials(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_CREDENTIAL_MANAGE);
        resolveProjectPath(projectId);
        credentialService.deleteCredentials(projectId);
        return ResponseEntity.noContent().build();
    }

    // ==========================================
    // Synchronization Endpoints
    // ==========================================

    @PostMapping("/fetch")
    public ResponseEntity<GitPullResponse> fetch(
            @PathVariable String projectId,
            @RequestBody(required = false) GitSyncRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        GitSyncRequest req = request != null ? request : new GitSyncRequest();
        String[] auth = resolveAuth(projectId, req);
        GitPullResponse resp = gitRepositoryService.fetch(projectPath, req.getRemote(), auth[0], auth[1]);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/pull")
    public ResponseEntity<GitPullResponse> pull(
            @PathVariable String projectId,
            @RequestBody(required = false) GitSyncRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        GitSyncRequest req = request != null ? request : new GitSyncRequest();
        String[] auth = resolveAuth(projectId, req);
        GitPullResponse resp = gitRepositoryService.pull(projectPath, req.getRemote(), req.getBranch(), auth[0], auth[1]);
        return ResponseEntity.ok(resp);
    }

    @PostMapping("/push")
    public ResponseEntity<GitPushResponse> push(
            @PathVariable String projectId,
            @RequestBody(required = false) GitSyncRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        GitSyncRequest req = request != null ? request : new GitSyncRequest();
        String[] auth = resolveAuth(projectId, req);
        GitPushResponse resp = gitRepositoryService.push(projectPath, req.getRemote(), req.getBranch(), req.isForce(), auth[0], auth[1]);
        return ResponseEntity.ok(resp);
    }

    // ==========================================
    // Merge Conflicts Endpoints
    // ==========================================

    @GetMapping("/conflicts")
    public ResponseEntity<List<GitConflictFileDto>> getConflicts(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_READ);
        Path projectPath = resolveProjectPath(projectId);
        return ResponseEntity.ok(gitRepositoryService.getConflictingFiles(projectPath));
    }

    @PostMapping("/conflicts/resolve")
    public ResponseEntity<Void> resolveConflict(
            @PathVariable String projectId,
            @Valid @RequestBody ResolveConflictRequest request) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        gitRepositoryService.resolveConflict(projectPath, request.getRelativePath(), request.getStrategy(), request.getManualContent());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/conflicts/abort")
    public ResponseEntity<Void> abortMerge(@PathVariable String projectId) {
        checkPermission(projectId, com.openautomate.model.auth.ProjectPermission.GIT_WRITE);
        Path projectPath = resolveProjectPath(projectId);
        gitRepositoryService.abortMerge(projectPath);
        return ResponseEntity.ok().build();
    }
}
