package com.openautomate.service.git;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.dto.GitCommitSummaryResponse;
import com.openautomate.dto.GitHeadComparisonResult;
import com.openautomate.dto.GitStatusResponse;
import com.openautomate.dto.ProjectDeletionCheckResponse;
import com.openautomate.dto.git.*;
import com.openautomate.exception.GitConflictException;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.InvalidGitRevisionException;
import com.openautomate.exception.OptimisticLockingConflictException;
import org.eclipse.jgit.api.CreateBranchCommand;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.ListBranchCommand;
import org.eclipse.jgit.api.MergeResult;
import org.eclipse.jgit.api.PullResult;
import org.eclipse.jgit.api.RevertCommand;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.CheckoutConflictException;
import org.eclipse.jgit.api.errors.RefAlreadyExistsException;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.jgit.lib.BranchTrackingStatus;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectLoader;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RemoteConfig;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.transport.URIish;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.FileTreeIterator;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service managing embedded Eclipse JGit operations for OpenAutomate project
 * definitions.
 * Handles driverless Git repository initialization, commit operations with
 * author tracking,
 * optimistic concurrency validation (ETag/If-Match), project-scoped
 * synchronization, status reporting,
 * commit history, line-level diff generation, branch lifecycle, remote
 * fetch/pull/push, and merge conflict resolution.
 */
@Service
public class GitRepositoryService {

    private static final Logger log = LoggerFactory.getLogger(GitRepositoryService.class);
    private static final String DEFAULT_BRANCH = "main";
    private static final String DEFAULT_AUTHOR_NAME = "OpenAutomate";
    private static final String DEFAULT_AUTHOR_EMAIL = "openautomate@local";

    private final ConcurrentHashMap<String, ReentrantLock> projectLocks = new ConcurrentHashMap<>();
    private final ObjectMapper yamlMapper = YAMLMapper.builder().build();

    @Autowired
    @Lazy
    private ProjectChangeService projectChangeService;

    @Autowired(required = false)
    private com.openautomate.service.ProjectConcurrencyLockService concurrencyLockService;

    public GitRepositoryService() {
        this.projectChangeService = new ProjectChangeService(this);
    }

    public GitRepositoryService(ProjectChangeService projectChangeService) {
        this.projectChangeService = projectChangeService;
    }

    public void setProjectChangeService(ProjectChangeService projectChangeService) {
        this.projectChangeService = projectChangeService;
    }

    public void setConcurrencyLockService(
            com.openautomate.service.ProjectConcurrencyLockService concurrencyLockService) {
        this.concurrencyLockService = concurrencyLockService;
    }

    public String getDefaultAuthorName() {
        return DEFAULT_AUTHOR_NAME;
    }

    public String getDefaultAuthorEmail() {
        return DEFAULT_AUTHOR_EMAIL;
    }

    private static final String GITIGNORE_CONTENT = "# OpenAutomate Runtime Artifacts and Temporary Files\n" +
            "reports/\n" +
            "artifacts/\n" +
            ".openautomate/\n" +
            ".openautomate-creation-lease.json\n" +
            "*.log\n" +
            "*.tmp\n" +
            ".DS_Store\n" +
            "Thumbs.db\n";

    /**
     * Resolves a fine-grained project-scoped ReentrantLock.
     * Prevents conflicting concurrent Git operations on the same project without
     * blocking
     * operations on independent projects.
     */
    public ReentrantLock getProjectLock(Path projectPath) {
        if (concurrencyLockService != null) {
            return concurrencyLockService.getProjectLock(projectPath);
        }
        String key = projectPath.toAbsolutePath().normalize().toString();
        return projectLocks.computeIfAbsent(key, k -> new ReentrantLock());
    }

    /**
     * Initializes a Git repository for the project using Eclipse JGit with default
     * branch 'main'.
     * Sets up standard .gitignore and creates the initial commit.
     */
    public void initRepository(Path projectPath, String projectName) {
        initRepository(projectPath, projectName, DEFAULT_BRANCH);
    }

    /**
     * Initializes a Git repository for the project using Eclipse JGit with the
     * specified initial branch.
     * Sets up standard .gitignore and creates the initial commit.
     */
    public void initRepository(Path projectPath, String projectName, String initialBranch) {
        String branch = (initialBranch != null && !initialBranch.isBlank()) ? initialBranch.trim() : DEFAULT_BRANCH;
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            log.info("Initializing Git repository for project '{}' at {} on branch '{}'", projectName, projectPath,
                    branch);
            if (!Files.exists(projectPath)) {
                Files.createDirectories(projectPath);
            }
            Path gitignorePath = projectPath.resolve(".gitignore");
            if (!Files.exists(gitignorePath)) {
                Files.writeString(gitignorePath, GITIGNORE_CONTENT, StandardCharsets.UTF_8);
            }

            try (Git git = Git.init().setDirectory(projectPath.toFile()).setInitialBranch(branch).call()) {
                git.add().addFilepattern(".").call();
                git.commit()
                        .setMessage("Initial project creation: " + projectName)
                        .setAuthor(DEFAULT_AUTHOR_NAME, DEFAULT_AUTHOR_EMAIL)
                        .call();

                log.info("Successfully initialized Git repository on branch '{}' at {}", branch, projectPath);
            }
        } catch (Exception e) {
            log.error("Failed to initialize Git repository at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to initialize Git repository for project: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Clones a remote repository into the specified project directory.
     * Preserves commit history and checks out the requested branch or tag if
     * specified.
     */
    public void cloneRepository(Path projectPath, String remoteUrl, String branchOrTag, String username, String token) {
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            String effectiveUser = username;
            String effectiveToken = token;
            String cleanUrl = remoteUrl;
            try {
                URIish rawUri = new URIish(remoteUrl);
                if (rawUri.getUser() != null || rawUri.getPass() != null) {
                    if (effectiveToken == null || effectiveToken.isBlank()) {
                        effectiveUser = rawUri.getUser();
                        effectiveToken = rawUri.getPass();
                        if (effectiveToken == null && effectiveUser != null) {
                            effectiveToken = effectiveUser;
                            effectiveUser = "oauth2";
                        }
                    }
                    cleanUrl = rawUri.setUser(null).setPass(null).toString();
                } else {
                    cleanUrl = sanitizeUrl(remoteUrl);
                }
            } catch (Exception ignored) {
                cleanUrl = sanitizeUrl(remoteUrl);
            }

            log.info("Cloning Git repository from {} into {}", cleanUrl, projectPath);
            var cloneCmd = Git.cloneRepository()
                    .setURI(cleanUrl)
                    .setDirectory(projectPath.toFile())
                    .setCloneAllBranches(true);

            if (branchOrTag != null && !branchOrTag.isBlank()) {
                cloneCmd.setBranch(branchOrTag.trim());
            }

            if (effectiveToken != null && !effectiveToken.isBlank()) {
                String user = (effectiveUser != null && !effectiveUser.isBlank()) ? effectiveUser.trim() : "oauth2";
                cloneCmd.setCredentialsProvider(new UsernamePasswordCredentialsProvider(user, effectiveToken.trim()));
            }

            try (Git git = cloneCmd.call()) {
                log.info("Successfully cloned repository into {} on branch {}", projectPath,
                        git.getRepository().getBranch());
            }
        } catch (Exception e) {
            log.error("Failed to clone Git repository from {} into {}: {}", sanitizeUrl(remoteUrl), projectPath,
                    sanitizeUrl(e.getMessage()), e);
            throw new GitOperationException("Failed to clone Git repository: " + sanitizeUrl(e.getMessage()), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Ensures a project directory is backed by a Git repository.
     * Automatically initializes one if missing.
     */
    public void ensureRepositoryInitialized(Path projectPath, String projectName) {
        Path gitDir = projectPath.resolve(".git");
        if (!Files.exists(gitDir)) {
            initRepository(projectPath, projectName);
        }
    }

    /**
     * Checks if a project directory has an initialized Git repository.
     */
    public boolean isRepositoryInitialized(Path projectPath) {
        return Files.exists(projectPath.resolve(".git"));
    }

    /**
     * Resolves the current HEAD commit SHA of the project repository.
     */
    public String getCurrentRevision(Path projectPath) {
        if (!isRepositoryInitialized(projectPath)) {
            return null;
        }
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repository = git.getRepository();
            ObjectId head = repository.resolve(Constants.HEAD);
            return head != null ? head.getName() : null;
        } catch (IOException e) {
            log.error("Failed to resolve HEAD revision for project at {}: {}", projectPath, e.getMessage());
            throw new GitOperationException("Failed to resolve Git HEAD revision: " + e.getMessage(), e);
        }
    }

    /**
     * Resolves the current HEAD commit SHA of the project repository (alias for
     * getCurrentRevision).
     */
    public String getCurrentHeadSha(Path projectPath) {
        return getCurrentRevision(projectPath);
    }

    /**
     * Resolves any valid Git revision specification (full SHA, short SHA, branch
     * name, tag, HEAD~N)
     * to a concrete 40-character commit SHA.
     */
    public String resolveRevision(Path projectPath, String revision) {
        if (!isRepositoryInitialized(projectPath)) {
            return null;
        }
        if (revision == null || revision.isBlank()) {
            return getCurrentRevision(projectPath);
        }
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repository = git.getRepository();
            ObjectId resolved = repository.resolve(revision.trim());
            if (resolved == null) {
                throw new InvalidGitRevisionException(revision.trim());
            }
            try (RevWalk revWalk = new RevWalk(repository)) {
                RevCommit commit = revWalk.parseCommit(resolved);
                return commit.getId().getName();
            } catch (org.eclipse.jgit.errors.MissingObjectException
                    | org.eclipse.jgit.errors.IncorrectObjectTypeException e) {
                throw new InvalidGitRevisionException(revision.trim());
            }
        } catch (InvalidGitRevisionException e) {
            throw e;
        } catch (IOException e) {
            log.error("Failed to resolve revision '{}' at {}: {}", revision, projectPath, e.getMessage());
            throw new GitOperationException("Failed to resolve Git revision: " + e.getMessage(), e);
        }
    }

    /**
     * Executes a guarded definition mutation (create or update) within a
     * project-scoped lock:
     * 1. Acquires the project-scoped lock.
     * 2. Validates If-Match against current HEAD before any disk mutation occurs
     * (fails fast with 409).
     * 3. Backs up the target file if it exists.
     * 4. Executes the filesystem mutation action.
     * 5. Stages and commits the change to Git.
     * 6. On failure: restores only the target file, preserving unrelated
     * uncommitted files.
     */
    public <T> T executeGuardedMutation(Path projectPath, String relativePath, String commitMessage,
            String ifMatch, Supplier<T> filesystemAction) {
        if (projectChangeService != null && projectChangeService.hasActiveSession(projectPath)) {
            ProjectChangeService.ChangeSession session = projectChangeService.getActiveSession(projectPath);
            Path targetFile = projectPath.resolve(relativePath).normalize();
            session.recordMutation(targetFile, relativePath);
            return filesystemAction != null ? filesystemAction.get() : null;
        } else if (projectChangeService != null) {
            return projectChangeService.executeChange(projectPath, commitMessage, null, ifMatch, () -> {
                ProjectChangeService.ChangeSession session = projectChangeService.getActiveSession(projectPath);
                Path targetFile = projectPath.resolve(relativePath).normalize();
                if (session != null) {
                    session.recordMutation(targetFile, relativePath);
                }
                return filesystemAction != null ? filesystemAction.get() : null;
            });
        } else {
            return executeGuarded(projectPath, relativePath, commitMessage, ifMatch, false, filesystemAction);
        }
    }

    /**
     * Executes a guarded definition deletion within a project-scoped lock.
     */
    public <T> T executeGuardedDeletion(Path projectPath, String relativePath, String commitMessage,
            String ifMatch, Supplier<T> filesystemAction) {
        if (projectChangeService != null && projectChangeService.hasActiveSession(projectPath)) {
            ProjectChangeService.ChangeSession session = projectChangeService.getActiveSession(projectPath);
            Path targetFile = projectPath.resolve(relativePath).normalize();
            session.recordDeletion(targetFile, relativePath);
            return filesystemAction != null ? filesystemAction.get() : null;
        } else if (projectChangeService != null) {
            return projectChangeService.executeChange(projectPath, commitMessage, null, ifMatch, () -> {
                ProjectChangeService.ChangeSession session = projectChangeService.getActiveSession(projectPath);
                Path targetFile = projectPath.resolve(relativePath).normalize();
                if (session != null) {
                    session.recordDeletion(targetFile, relativePath);
                }
                return filesystemAction != null ? filesystemAction.get() : null;
            });
        } else {
            return executeGuarded(projectPath, relativePath, commitMessage, ifMatch, true, filesystemAction);
        }
    }

    private <T> T executeGuarded(Path projectPath, String relativePath, String commitMessage,
            String ifMatch, boolean isDeletion, Supplier<T> filesystemAction) {
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            validateIfMatch(projectPath, ifMatch);

            Path targetFile = projectPath.resolve(relativePath).normalize();
            boolean existedBefore = Files.exists(targetFile);
            byte[] backupBytes = null;
            if (existedBefore) {
                try {
                    backupBytes = Files.readAllBytes(targetFile);
                } catch (IOException e) {
                    log.error("Failed to backup target file {} before mutation: {}", targetFile, e.getMessage());
                    throw new GitOperationException("Failed to backup file before mutation: " + e.getMessage(), e);
                }
            }

            T result = null;
            if (filesystemAction != null) {
                try {
                    result = filesystemAction.get();
                } catch (RuntimeException e) {
                    restoreFileState(targetFile, existedBefore, backupBytes);
                    throw e;
                } catch (Exception e) {
                    restoreFileState(targetFile, existedBefore, backupBytes);
                    throw new GitOperationException("Filesystem mutation failed: " + e.getMessage(), e);
                }
            }

            try (Git git = Git.open(projectPath.toFile())) {
                String normalizedPath = relativePath.replace('\\', '/');
                if (isDeletion) {
                    git.rm().addFilepattern(normalizedPath).call();
                } else {
                    git.add().addFilepattern(normalizedPath).call();
                }

                RevCommit commit = git.commit()
                        .setMessage(commitMessage)
                        .setAuthor(DEFAULT_AUTHOR_NAME, DEFAULT_AUTHOR_EMAIL)
                        .call();

                String newSha = commit.getId().getName();
                log.info("Committed {} on '{}' ({}) at {}", isDeletion ? "deletion" : "change", relativePath, newSha,
                        projectPath);
            } catch (Exception e) {
                log.error("Git commit failed for '{}' at {}, rolling back file state: {}", relativePath, projectPath,
                        e.getMessage(), e);
                try (Git git = Git.open(projectPath.toFile())) {
                    git.reset().addPath(relativePath.replace('\\', '/')).call();
                } catch (Exception resetEx) {
                    log.warn("Failed to unstage path {}: {}", relativePath, resetEx.getMessage());
                }
                restoreFileState(targetFile, existedBefore, backupBytes);
                throw new GitOperationException("Failed to commit change to Git: " + e.getMessage(), e);
            }

            return result;
        } finally {
            lock.unlock();
        }
    }

    private void restoreFileState(Path targetFile, boolean existedBefore, byte[] backupBytes) {
        try {
            if (existedBefore && backupBytes != null) {
                if (targetFile.getParent() != null) {
                    Files.createDirectories(targetFile.getParent());
                }
                Files.write(targetFile, backupBytes);
                log.info("Restored original file state for {}", targetFile);
            } else if (!existedBefore) {
                Files.deleteIfExists(targetFile);
                log.info("Cleaned up newly created file {}", targetFile);
            }
        } catch (IOException ex) {
            log.error("Failed to restore file state for {}: {}", targetFile, ex.getMessage(), ex);
        }
    }

    public String commitFileChange(Path projectPath, String relativePath, String commitMessage, String ifMatch) {
        executeGuarded(projectPath, relativePath, commitMessage, ifMatch, false, () -> null);
        return getCurrentRevision(projectPath);
    }

    public String commitFileDeletion(Path projectPath, String relativePath, String commitMessage, String ifMatch) {
        executeGuarded(projectPath, relativePath, commitMessage, ifMatch, true, () -> null);
        return getCurrentRevision(projectPath);
    }

    /**
     * Retrieves commit history for the project, newest first.
     */
    public List<GitCommitSummaryResponse> getCommitHistory(Path projectPath, int maxCount) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        List<GitCommitSummaryResponse> history = new ArrayList<>();

        try (Git git = Git.open(projectPath.toFile())) {
            Iterable<RevCommit> commits = git.log().setMaxCount(maxCount > 0 ? maxCount : 50).call();
            for (RevCommit c : commits) {
                history.add(new GitCommitSummaryResponse(
                        c.getId().getName(),
                        c.getShortMessage(),
                        c.getFullMessage(),
                        c.getAuthorIdent().getName(),
                        c.getAuthorIdent().getEmailAddress(),
                        Instant.ofEpochSecond(c.getCommitTime()).toString()));
            }
            return history;
        } catch (Exception e) {
            log.error("Failed to read commit history at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to retrieve Git history: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves comprehensive status of the Git repository.
     */
    public GitStatusResponse getRepositoryStatus(Path projectPath) {
        if (!isRepositoryInitialized(projectPath)) {
            GitStatusResponse resp = new GitStatusResponse(null, null, true, new ArrayList<>(), new ArrayList<>(), 0);
            resp.setInitialized(false);
            return resp;
        }

        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            String branch = repo.getBranch();
            ObjectId head = repo.resolve(Constants.HEAD);
            String headSha = head != null ? head.getName() : null;

            BranchTrackingStatus tracking = null;
            try {
                tracking = BranchTrackingStatus.of(repo, branch);
            } catch (Exception ignored) {
            }
            String upstream = (tracking != null && tracking.getRemoteTrackingBranch() != null)
                    ? Repository.shortenRefName(tracking.getRemoteTrackingBranch())
                    : null;
            Integer ahead = tracking != null ? tracking.getAheadCount() : 0;
            Integer behind = tracking != null ? tracking.getBehindCount() : 0;

            Status status = git.status().call();
            List<String> modified = new ArrayList<>(status.getModified());
            modified.addAll(status.getChanged());
            List<String> untracked = new ArrayList<>(status.getUntracked());
            List<String> staged = new ArrayList<>(status.getAdded());
            staged.addAll(status.getChanged());
            List<String> conflicting = new ArrayList<>(status.getConflicting());

            int commitCount = 0;
            String latestMsg = null;
            String latestAuthor = null;
            String latestTime = null;

            if (head != null) {
                RevWalk walk = new RevWalk(repo);
                RevCommit headCommit = walk.parseCommit(head);
                latestMsg = headCommit.getShortMessage();
                latestAuthor = headCommit.getAuthorIdent().getName();
                latestTime = Instant.ofEpochSecond(headCommit.getCommitTime()).toString();

                for (RevCommit ignored : git.log().call()) {
                    commitCount++;
                }
            }

            GitStatusResponse resp = new GitStatusResponse(
                    branch,
                    headSha,
                    status.isClean(),
                    modified,
                    untracked,
                    commitCount);
            resp.setInitialized(true);
            resp.setUpstreamBranch(upstream);
            resp.setAheadCount(ahead);
            resp.setBehindCount(behind);
            resp.setStagedFiles(staged);
            resp.setConflictingFiles(conflicting);
            resp.setLatestCommitMessage(latestMsg);
            resp.setLatestCommitAuthor(latestAuthor);
            resp.setLatestCommitAt(latestTime);
            return resp;
        } catch (Exception e) {
            log.error("Failed to get repository status at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to get Git status: " + e.getMessage(), e);
        }
    }

    /**
     * Pre-validates that the provided If-Match header matches the current HEAD
     * revision.
     */
    public void validateIfMatch(Path projectPath, String ifMatch) {
        if (ifMatch == null || ifMatch.trim().isEmpty()) {
            return;
        }
        String cleanIfMatch = ifMatch.replace("\"", "").replace("W/", "").trim();
        if (cleanIfMatch.equals("*")) {
            return;
        }
        String currentSha = getCurrentRevision(projectPath);
        if (currentSha != null && !currentSha.equalsIgnoreCase(cleanIfMatch)) {
            log.warn("Optimistic locking conflict: expected revision '{}', but current HEAD is '{}'",
                    cleanIfMatch, currentSha);
            throw new OptimisticLockingConflictException(
                    String.format(
                            "Resource has been modified concurrently. Expected revision '%s', but current revision is '%s'. Please refresh and try again.",
                            cleanIfMatch, currentSha),
                    cleanIfMatch,
                    currentSha);
        }
    }

    // ==========================================
    // Branch Management
    // ==========================================

    /**
     * Lists local and remote-tracking branches with current checkout indicators.
     */
    public List<GitBranchDto> listBranches(Path projectPath) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        List<GitBranchDto> branches = new ArrayList<>();

        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            String currentBranch = repo.getBranch();

            List<Ref> branchRefs = git.branchList().setListMode(ListBranchCommand.ListMode.ALL).call();
            RevWalk walk = new RevWalk(repo);

            for (Ref ref : branchRefs) {
                String refName = ref.getName();
                String displayName = Repository.shortenRefName(refName);
                if (displayName == null) {
                    displayName = refName;
                }
                boolean isRemote = refName.startsWith(Constants.R_REMOTES);

                // Filter out remote HEAD symbolic references (e.g. origin/HEAD)
                if (isRemote && (refName.endsWith("/HEAD") || displayName.endsWith("/HEAD"))) {
                    continue;
                }

                boolean isCurrent = !isRemote && displayName.equals(currentBranch);

                String upstreamBranch = null;
                if (!isRemote) {
                    try {
                        BranchTrackingStatus tracking = BranchTrackingStatus.of(repo, displayName);
                        if (tracking != null && tracking.getRemoteTrackingBranch() != null) {
                            upstreamBranch = Repository.shortenRefName(tracking.getRemoteTrackingBranch());
                        }
                    } catch (Exception ignored) {
                    }
                }

                ObjectId targetId = ref.getLeaf().getObjectId();
                String commitSha = targetId != null ? targetId.getName() : null;
                String commitMsg = null;
                String commitAuthor = null;
                String commitTime = null;

                if (targetId != null) {
                    try {
                        RevCommit c = walk.parseCommit(targetId);
                        commitMsg = c.getShortMessage();
                        commitAuthor = c.getAuthorIdent().getName();
                        commitTime = Instant.ofEpochSecond(c.getCommitTime()).toString();
                    } catch (Exception ignored) {
                    }
                }

                GitBranchDto dto = new GitBranchDto(
                        displayName,
                        refName,
                        isCurrent,
                        isRemote,
                        commitSha,
                        commitMsg,
                        commitAuthor,
                        commitTime);
                dto.setUpstreamBranch(upstreamBranch);
                branches.add(dto);
            }
            return branches;
        } catch (Exception e) {
            log.error("Failed to list branches for {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to list branches: " + e.getMessage(), e);
        }
    }

    /**
     * Creates a new branch from a specified commit or HEAD.
     */
    public GitBranchDto createBranch(Path projectPath, String branchName, String startPointSha) {
        if (branchName == null || branchName.trim().isEmpty()) {
            throw new GitOperationException("Branch name cannot be empty");
        }
        String cleanBranchName = branchName.trim();
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                Ref existing = repo.findRef(Constants.R_HEADS + cleanBranchName);
                if (existing != null) {
                    throw new GitConflictException("A local branch named '" + cleanBranchName + "' already exists.");
                }

                CreateBranchCommand cmd = git.branchCreate().setName(cleanBranchName);
                if (startPointSha != null && !startPointSha.isBlank()) {
                    ObjectId startCommit = repo.resolve(startPointSha.trim());
                    if (startCommit == null) {
                        throw new InvalidGitRevisionException(startPointSha.trim());
                    }
                    cmd.setStartPoint(startCommit.getName());
                }

                Ref ref = cmd.call();
                ObjectId id = ref.getObjectId();
                RevWalk walk = new RevWalk(repo);
                RevCommit c = walk.parseCommit(id);

                return new GitBranchDto(
                        cleanBranchName,
                        ref.getName(),
                        false,
                        false,
                        id.getName(),
                        c.getShortMessage(),
                        c.getAuthorIdent().getName(),
                        Instant.ofEpochSecond(c.getCommitTime()).toString());
            }
        } catch (RefAlreadyExistsException e) {
            log.warn("Branch '{}' already exists at {}", branchName, projectPath);
            throw new GitConflictException("A local branch named '" + cleanBranchName + "' already exists.", e);
        } catch (GitConflictException gce) {
            throw gce;
        } catch (GitOperationException goe) {
            throw goe;
        } catch (Exception e) {
            log.error("Failed to create branch '{}' at {}: {}", branchName, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to create branch: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Switches branches safely. Rejects if working tree has uncommitted
     * modifications.
     */
    public GitBranchDto checkoutBranch(Path projectPath, String branchName, boolean createBranchIfMissing) {
        return checkoutBranch(projectPath, branchName, createBranchIfMissing, null);
    }

    /**
     * Switches branches safely, with support for creating tracking branches from
     * remote-tracking references
     * or custom start points. Rejects if working tree has uncommitted
     * modifications.
     */
    public GitBranchDto checkoutBranch(Path projectPath, String branchName, boolean createBranchIfMissing,
            String startPoint) {
        if (branchName == null || branchName.trim().isEmpty()) {
            throw new GitOperationException("Branch name cannot be empty");
        }
        String cleanBranchName = branchName.trim();
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();

                // 1. Verify working tree is clean
                Status status = git.status().call();
                if (!status.isClean()) {
                    throw new GitConflictException(
                            "Cannot switch branches: working tree has uncommitted changes. Please commit or discard them before switching.");
                }

                // 2. Check if cleanBranchName refers to a remote-tracking branch (e.g.
                // origin/main or refs/remotes/origin/main)
                Ref remoteRef = null;
                if (cleanBranchName.startsWith(Constants.R_REMOTES)) {
                    remoteRef = repo.findRef(cleanBranchName);
                } else {
                    remoteRef = repo.findRef(Constants.R_REMOTES + cleanBranchName);
                }

                if (remoteRef != null) {
                    // Target is a remote-tracking branch. Determine local branch name to track it.
                    String remoteSubPath = remoteRef.getName().substring(Constants.R_REMOTES.length());
                    int slashIdx = remoteSubPath.indexOf('/');
                    String remoteName = slashIdx > 0 ? remoteSubPath.substring(0, slashIdx) : "origin";
                    String remoteBranchName = slashIdx > 0 ? remoteSubPath.substring(slashIdx + 1) : remoteSubPath;

                    String localTarget = remoteBranchName; // default local candidate (e.g. "main" for "origin/main")

                    Ref existingLocal = repo.findRef(Constants.R_HEADS + localTarget);
                    if (existingLocal != null) {
                        // Corresponding local branch exists: switch to it and ensure upstream tracking
                        git.checkout().setName(localTarget).call();
                        StoredConfig config = repo.getConfig();
                        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, localTarget,
                                ConfigConstants.CONFIG_KEY_REMOTE, remoteName);
                        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, localTarget,
                                ConfigConstants.CONFIG_KEY_MERGE, Constants.R_HEADS + remoteBranchName);
                        config.save();
                        log.info("Switched to existing local branch '{}' and configured tracking to '{}' at {}",
                                localTarget, remoteRef.getName(), projectPath);
                    } else {
                        // Create new local tracking branch
                        git.checkout()
                                .setCreateBranch(true)
                                .setName(localTarget)
                                .setStartPoint(remoteRef.getName())
                                .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.SET_UPSTREAM)
                                .call();
                        StoredConfig config = repo.getConfig();
                        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, localTarget,
                                ConfigConstants.CONFIG_KEY_REMOTE, remoteName);
                        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, localTarget,
                                ConfigConstants.CONFIG_KEY_MERGE, Constants.R_HEADS + remoteBranchName);
                        config.save();
                        log.info("Created local tracking branch '{}' tracking '{}' at {}", localTarget,
                                remoteRef.getName(), projectPath);
                    }
                } else if (startPoint != null && !startPoint.isBlank()) {
                    // Creating/checking out a branch with an explicit start point
                    if (!Repository.isValidRefName(Constants.R_HEADS + cleanBranchName)) {
                        throw new GitOperationException("Invalid branch name '" + cleanBranchName
                                + "'. Branch names must follow Git naming rules.");
                    }

                    Ref existingLocal = repo.findRef(Constants.R_HEADS + cleanBranchName);
                    if (existingLocal != null) {
                        throw new GitConflictException(
                                "A local branch named '" + cleanBranchName + "' already exists.");
                    }

                    // Resolve startPoint: could be remote tracking branch (e.g. origin/main) or
                    // commit
                    String cleanStart = startPoint.trim();
                    Ref startRef = repo.findRef(cleanStart);
                    if (startRef == null) {
                        startRef = repo.findRef(Constants.R_REMOTES + cleanStart);
                    }
                    if (startRef == null) {
                        startRef = repo.findRef(Constants.R_HEADS + cleanStart);
                    }

                    if (startRef != null && startRef.getName().startsWith(Constants.R_REMOTES)) {
                        String remoteSubPath = startRef.getName().substring(Constants.R_REMOTES.length());
                        int slashIdx = remoteSubPath.indexOf('/');
                        String remoteName = slashIdx > 0 ? remoteSubPath.substring(0, slashIdx) : "origin";
                        String remoteBranchName = slashIdx > 0 ? remoteSubPath.substring(slashIdx + 1) : remoteSubPath;

                        git.checkout()
                                .setCreateBranch(true)
                                .setName(cleanBranchName)
                                .setStartPoint(startRef.getName())
                                .setUpstreamMode(CreateBranchCommand.SetupUpstreamMode.SET_UPSTREAM)
                                .call();

                        StoredConfig config = repo.getConfig();
                        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, cleanBranchName,
                                ConfigConstants.CONFIG_KEY_REMOTE, remoteName);
                        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, cleanBranchName,
                                ConfigConstants.CONFIG_KEY_MERGE, Constants.R_HEADS + remoteBranchName);
                        config.save();
                        log.info("Created local tracking branch '{}' tracking '{}' at {}", cleanBranchName,
                                startRef.getName(), projectPath);
                    } else {
                        ObjectId startId = repo.resolve(cleanStart);
                        if (startId == null) {
                            throw new GitOperationException(
                                    "Start point revision or branch '" + cleanStart + "' not found.");
                        }
                        git.checkout()
                                .setCreateBranch(true)
                                .setName(cleanBranchName)
                                .setStartPoint(startId.getName())
                                .call();
                        log.info("Created local branch '{}' starting from '{}' at {}", cleanBranchName, cleanStart,
                                projectPath);
                    }
                } else {
                    // Regular local branch checkout
                    Ref localRef = repo.findRef(Constants.R_HEADS + cleanBranchName);
                    if (localRef == null) {
                        if (createBranchIfMissing) {
                            if (!Repository.isValidRefName(Constants.R_HEADS + cleanBranchName)) {
                                throw new GitOperationException("Invalid branch name '" + cleanBranchName
                                        + "'. Branch names must follow Git naming rules.");
                            }
                            git.checkout().setCreateBranch(true).setName(cleanBranchName).call();
                            log.info("Created and switched to local branch '{}' at {}", cleanBranchName, projectPath);
                        } else {
                            throw new GitOperationException(
                                    "Branch '" + cleanBranchName + "' does not exist in repository.");
                        }
                    } else {
                        String current = repo.getBranch();
                        if (!cleanBranchName.equals(current)) {
                            git.checkout().setName(cleanBranchName).call();
                            log.info("Switched to existing local branch '{}' at {}", cleanBranchName, projectPath);
                        }
                    }
                }

                // 3. Resolve actual checked out state safely (no null-ref assumptions)
                String currentBranch = repo.getBranch();
                String fullRef = repo.getFullBranch();
                if (fullRef == null) {
                    fullRef = Constants.R_HEADS + currentBranch;
                }

                ObjectId head = repo.resolve(Constants.HEAD);
                RevWalk walk = new RevWalk(repo);
                RevCommit c = head != null ? walk.parseCommit(head) : null;

                String upstream = null;
                try {
                    BranchTrackingStatus tracking = BranchTrackingStatus.of(repo, currentBranch);
                    if (tracking != null && tracking.getRemoteTrackingBranch() != null) {
                        upstream = Repository.shortenRefName(tracking.getRemoteTrackingBranch());
                    }
                } catch (Exception ignored) {
                }

                GitBranchDto dto = new GitBranchDto(
                        currentBranch,
                        fullRef,
                        true,
                        false,
                        head != null ? head.getName() : null,
                        c != null ? c.getShortMessage() : null,
                        c != null ? c.getAuthorIdent().getName() : null,
                        c != null ? Instant.ofEpochSecond(c.getCommitTime()).toString() : null);
                dto.setUpstreamBranch(upstream);
                return dto;
            }
        } catch (CheckoutConflictException cce) {
            log.warn("Checkout conflict when switching to branch '{}' at {}: {}", branchName, projectPath,
                    cce.getConflictingPaths());
            List<String> paths = cce.getConflictingPaths();
            String conflictDetails = (paths != null && !paths.isEmpty())
                    ? paths.stream().map(p -> (projectPath.isAbsolute() && p.startsWith(projectPath.toString()))
                            ? projectPath.relativize(Path.of(p)).toString()
                            : p).collect(Collectors.joining(", "))
                    : "conflicting files";
            throw new GitConflictException("Cannot switch branches: local modifications would be overwritten in: " +
                    conflictDetails + ". Please commit or stash your changes.");
        } catch (RefAlreadyExistsException rae) {
            log.warn("Branch '{}' already exists at {}", branchName, projectPath);
            throw new GitConflictException("A local branch named '" + cleanBranchName + "' already exists.", rae);
        } catch (GitConflictException gce) {
            throw gce;
        } catch (GitOperationException goe) {
            throw goe;
        } catch (Exception e) {
            log.error("Failed to switch to branch '{}' at {}: {}", branchName, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to switch branch: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Deletes a branch safely. Prevents deleting the current branch or default
     * 'main'/'master'.
     */
    public void deleteBranch(Path projectPath, String branchName, boolean force) {
        if (branchName == null || branchName.trim().isEmpty()) {
            throw new GitOperationException("Branch name cannot be empty");
        }
        String cleanBranchName = branchName.trim();
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                String currentBranch = repo.getBranch();
                if (cleanBranchName.equalsIgnoreCase("main") || cleanBranchName.equalsIgnoreCase("master")) {
                    throw new GitConflictException(
                            "Protected default branch '" + cleanBranchName + "' cannot be deleted.");
                }
                if (cleanBranchName.equals(currentBranch)) {
                    throw new GitConflictException("Cannot delete the currently checked-out branch '" + cleanBranchName
                            + "'. Switch to another branch first.");
                }

                git.branchDelete().setBranchNames(cleanBranchName).setForce(force).call();
                log.info("Deleted branch '{}' in repository at {}", cleanBranchName, projectPath);
            }
        } catch (GitConflictException gce) {
            throw gce;
        } catch (GitOperationException goe) {
            throw goe;
        } catch (Exception e) {
            log.error("Failed to delete branch '{}' at {}: {}", branchName, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to delete branch: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    // ==========================================
    // Remote Management
    // ==========================================

    /**
     * Lists remotes for the repository with credentials safely redacted from URLs.
     */
    public List<GitRemoteDto> listRemotes(Path projectPath) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        List<GitRemoteDto> remotes = new ArrayList<>();

        try (Git git = Git.open(projectPath.toFile())) {
            List<RemoteConfig> configs = git.remoteList().call();
            for (RemoteConfig rc : configs) {
                String fetchUrl = rc.getURIs().isEmpty() ? null : sanitizeUrl(rc.getURIs().get(0).toString());
                String pushUrl = rc.getPushURIs().isEmpty() ? fetchUrl
                        : sanitizeUrl(rc.getPushURIs().get(0).toString());
                remotes.add(new GitRemoteDto(rc.getName(), fetchUrl, pushUrl));
            }
            return remotes;
        } catch (Exception e) {
            log.error("Failed to list remotes at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to list remotes: " + e.getMessage(), e);
        }
    }

    /**
     * Adds a new remote configuration with sanitized URL storage.
     */
    public GitRemoteDto addRemote(Path projectPath, String name, String url) {
        if (name == null || name.trim().isEmpty()) {
            throw new GitOperationException("Remote name cannot be empty");
        }
        if (url == null || url.trim().isEmpty()) {
            throw new GitOperationException("Remote URL cannot be empty");
        }
        String cleanName = name.trim();
        validateRemoteUrl(url.trim());
        String cleanUrl = sanitizeUrl(url.trim());

        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                URIish uri = new URIish(cleanUrl);
                RemoteConfig rc = git.remoteAdd().setName(cleanName).setUri(uri).call();
                return new GitRemoteDto(rc.getName(), cleanUrl, cleanUrl);
            }
        } catch (Exception e) {
            log.error("Failed to add remote '{}' at {}: {}", name, projectPath, sanitizeUrl(e.getMessage()), e);
            throw new GitOperationException("Failed to add remote: " + sanitizeUrl(e.getMessage()), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Removes a remote configuration.
     */
    public void removeRemote(Path projectPath, String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new GitOperationException("Remote name cannot be empty");
        }
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                git.remoteRemove().setRemoteName(name.trim()).call();
                log.info("Removed remote '{}' at {}", name, projectPath);
            }
        } catch (Exception e) {
            log.error("Failed to remove remote '{}' at {}: {}", name, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to remove remote: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    // ==========================================
    // Remote Synchronization: Fetch, Pull, Push
    // ==========================================

    private CredentialsProvider createCredentials(String username, String token) {
        if (token != null && !token.isBlank()) {
            String user = (username != null && !username.isBlank()) ? username : "pat";
            return new UsernamePasswordCredentialsProvider(user, token);
        }
        return CredentialsProvider.getDefault();
    }

    public static String sanitizeUrl(String url) {
        if (url == null) {
            return null;
        }
        // 1. Strip basic-auth or embedded token credentials from URI authority (e.g.
        // https://token@host or https://user:pass@host)
        String sanitized = url.replaceAll("://[^@/\\s]+@", "://");
        // 2. Strip sensitive query parameters if present (e.g. ?token=...,
        // ?access_token=..., ?password=...)
        sanitized = sanitized.replaceAll("(?i)([?&](?:token|access_token|private_token|secret|password)=)[^&#\\s]+",
                "$1***");
        return sanitized;
    }

    public static void validateRemoteUrl(String url) {
        if (url == null || url.trim().isEmpty()) {
            throw new GitOperationException("Remote URL cannot be empty");
        }
        String trimmed = url.trim();
        if (trimmed.contains("\0") || trimmed.contains("\r") || trimmed.contains("\n")) {
            throw new GitOperationException("Remote URL contains illegal characters");
        }
        String lower = trimmed.toLowerCase();
        if (lower.startsWith("ext::") || lower.startsWith("fd::")) {
            throw new GitOperationException("Unsupported or dangerous Git remote protocol");
        }

        try {
            URIish uri = new URIish(trimmed);
            String scheme = uri.getScheme();
            if (scheme != null) {
                String s = scheme.toLowerCase();
                if (!Set.of("http", "https", "ssh", "git", "file").contains(s)) {
                    throw new GitOperationException("Unsupported Git remote scheme: " + scheme);
                }
            } else {
                if (!trimmed.contains("@") && !trimmed.contains(":") && !trimmed.startsWith("/")
                        && !trimmed.startsWith(".")) {
                    throw new GitOperationException("Invalid Git remote URL format: " + sanitizeUrl(trimmed));
                }
            }
        } catch (Exception e) {
            if (e instanceof GitOperationException) {
                throw (GitOperationException) e;
            }
            throw new GitOperationException("Invalid Git remote URL: " + sanitizeUrl(e.getMessage()), e);
        }
    }

    /**
     * Fetches refs from remote without modifying working tree.
     */
    public GitPullResponse fetch(Path projectPath, String remote, String username, String token) {
        String remoteName = (remote != null && !remote.isBlank()) ? remote.trim() : "origin";
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                CredentialsProvider cp = createCredentials(username, token);
                var fetchResult = git.fetch().setRemote(remoteName).setCredentialsProvider(cp).call();
                return new GitPullResponse(true, "FETCHED", "Successfully fetched from remote '" + remoteName + "'.",
                        Collections.emptyList(), null);
            }
        } catch (Exception e) {
            log.error("Fetch failed for remote '{}' at {}: {}", remoteName, projectPath, sanitizeUrl(e.getMessage()));
            throw new GitOperationException("Fetch failed: " + sanitizeUrl(e.getMessage()), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Pulls changes from remote. Rejects if working tree is dirty.
     * Detects merge conflicts cleanly and presents conflicting files.
     */
    public GitPullResponse pull(Path projectPath, String remote, String branch, String username, String token) {
        String remoteName = (remote != null && !remote.isBlank()) ? remote.trim() : "origin";
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                Status status = git.status().call();
                if (!status.isClean()) {
                    throw new GitConflictException(
                            "Cannot pull changes: working tree has uncommitted modifications. Please commit or stash changes before pulling.");
                }

                CredentialsProvider cp = createCredentials(username, token);
                var pullCmd = git.pull().setRemote(remoteName).setCredentialsProvider(cp);
                if (branch != null && !branch.isBlank()) {
                    pullCmd.setRemoteBranchName(branch.trim());
                }

                PullResult pullResult = pullCmd.call();
                boolean isSuccess = pullResult.isSuccessful();
                MergeResult mergeResult = pullResult.getMergeResult();
                String mergeStatus = mergeResult != null ? mergeResult.getMergeStatus().name() : "UP_TO_DATE";

                List<String> conflicts = new ArrayList<>();
                if (mergeResult != null && mergeResult.getConflicts() != null) {
                    conflicts.addAll(mergeResult.getConflicts().keySet());
                }

                ObjectId head = git.getRepository().resolve(Constants.HEAD);
                String newHeadSha = head != null ? head.getName() : null;

                String message;
                if ("CONFLICTING".equalsIgnoreCase(mergeStatus)) {
                    message = "Pull resulted in merge conflicts in " + conflicts.size()
                            + " file(s). Please resolve them before proceeding.";
                } else if (isSuccess) {
                    message = "Successfully pulled changes (status: " + mergeStatus + ").";
                } else {
                    message = "Pull completed with status: " + mergeStatus;
                }

                return new GitPullResponse(isSuccess, mergeStatus, message, conflicts, newHeadSha);
            }
        } catch (GitConflictException gce) {
            throw gce;
        } catch (GitOperationException goe) {
            throw goe;
        } catch (Exception e) {
            log.error("Pull failed at {}: {}", projectPath, sanitizeUrl(e.getMessage()));
            throw new GitOperationException("Pull failed: " + sanitizeUrl(e.getMessage()), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Pushes the current branch to configured remote.
     * Detects non-fast-forward rejection cleanly without force pushing.
     */
    public GitPushResponse push(Path projectPath, String remote, String branch, boolean force, String username,
            String token) {
        String remoteName = (remote != null && !remote.isBlank()) ? remote.trim() : "origin";
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                String targetBranch = (branch != null && !branch.isBlank()) ? branch.trim() : repo.getBranch();

                CredentialsProvider cp = createCredentials(username, token);
                Iterable<PushResult> pushResults = git.push()
                        .setRemote(remoteName)
                        .setForce(force)
                        .setCredentialsProvider(cp)
                        .call();

                for (PushResult result : pushResults) {
                    for (RemoteRefUpdate update : result.getRemoteUpdates()) {
                        RemoteRefUpdate.Status s = update.getStatus();
                        if (s == RemoteRefUpdate.Status.OK || s == RemoteRefUpdate.Status.UP_TO_DATE) {
                            ObjectId newId = update.getNewObjectId();
                            String newSha = newId != null ? newId.getName() : getCurrentRevision(projectPath);
                            return new GitPushResponse(true,
                                    "Successfully pushed branch '" + targetBranch + "' to '" + remoteName + "'.",
                                    newSha, false);
                        } else if (s == RemoteRefUpdate.Status.REJECTED_NONFASTFORWARD) {
                            return new GitPushResponse(false,
                                    "Push rejected: remote contains commits that do not exist locally. Please pull first.",
                                    null, true);
                        } else {
                            return new GitPushResponse(false,
                                    "Push rejected with status: " + s.name()
                                            + (update.getMessage() != null ? " (" + update.getMessage() + ")" : ""),
                                    null, false);
                        }
                    }
                }

                return new GitPushResponse(true, "Push completed with no updates needed.",
                        getCurrentRevision(projectPath), false);
            }
        } catch (Exception e) {
            log.error("Push failed at {}: {}", projectPath, sanitizeUrl(e.getMessage()));
            throw new GitOperationException("Push failed: " + sanitizeUrl(e.getMessage()), e);
        } finally {
            lock.unlock();
        }
    }

    // ==========================================
    // Diff Generation & Commit Details
    // ==========================================

    /**
     * Inspects a specific commit, returning metadata and line-level diffs for all
     * changed files.
     */
    public GitCommitDetailResponse getCommitDetails(Path projectPath, String commitSha) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            ObjectId commitId = repo.resolve(commitSha);
            if (commitId == null) {
                throw new InvalidGitRevisionException(commitSha);
            }

            RevWalk walk = new RevWalk(repo);
            RevCommit commit;
            try {
                commit = walk.parseCommit(commitId);
            } catch (org.eclipse.jgit.errors.MissingObjectException
                    | org.eclipse.jgit.errors.IncorrectObjectTypeException e) {
                throw new InvalidGitRevisionException(commitSha);
            }

            List<String> parentShas = new ArrayList<>();
            for (RevCommit p : commit.getParents()) {
                parentShas.add(p.getId().getName());
            }

            List<GitDiffEntryDto> diffEntries;
            if (commit.getParentCount() > 0) {
                RevCommit parentCommit = walk.parseCommit(commit.getParent(0));
                diffEntries = computeDiff(repo, parentCommit.getTree(), commit.getTree());
            } else {
                diffEntries = computeDiff(repo, null, commit.getTree());
            }

            return new GitCommitDetailResponse(
                    commit.getId().getName(),
                    commit.getShortMessage(),
                    commit.getFullMessage(),
                    commit.getAuthorIdent().getName(),
                    commit.getAuthorIdent().getEmailAddress(),
                    Instant.ofEpochSecond(commit.getCommitTime()).toString(),
                    parentShas,
                    diffEntries);
        } catch (InvalidGitRevisionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to get commit details for {} at {}: {}", commitSha, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to get commit details: " + e.getMessage(), e);
        }
    }

    /**
     * Compares two revisions, generating line-level unified diffs.
     */
    public List<GitDiffEntryDto> compareRevisions(Path projectPath, String oldSha, String newSha) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            ObjectId oldId = repo.resolve(oldSha);
            ObjectId newId = repo.resolve(newSha);
            if (oldId == null)
                throw new InvalidGitRevisionException(oldSha);
            if (newId == null)
                throw new InvalidGitRevisionException(newSha);

            RevWalk walk = new RevWalk(repo);
            RevCommit oldCommit;
            RevCommit newCommit;
            try {
                oldCommit = walk.parseCommit(oldId);
            } catch (org.eclipse.jgit.errors.MissingObjectException
                    | org.eclipse.jgit.errors.IncorrectObjectTypeException e) {
                throw new InvalidGitRevisionException(oldSha);
            }
            try {
                newCommit = walk.parseCommit(newId);
            } catch (org.eclipse.jgit.errors.MissingObjectException
                    | org.eclipse.jgit.errors.IncorrectObjectTypeException e) {
                throw new InvalidGitRevisionException(newSha);
            }

            return computeDiff(repo, oldCommit.getTree(), newCommit.getTree());
        } catch (InvalidGitRevisionException e) {
            throw e;
        } catch (Exception e) {
            log.error("Failed to compare revisions {}..{} at {}: {}", oldSha, newSha, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to compare revisions: " + e.getMessage(), e);
        }
    }

    /**
     * Computes diff between working tree and HEAD.
     */
    public List<GitDiffEntryDto> getWorkingTreeDiff(Path projectPath) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            ObjectId head = repo.resolve(Constants.HEAD);
            if (head == null)
                return Collections.emptyList();

            RevWalk walk = new RevWalk(repo);
            RevCommit headCommit = walk.parseCommit(head);

            CanonicalTreeParser headTreeIter = new CanonicalTreeParser();
            try (ObjectReader reader = repo.newObjectReader()) {
                headTreeIter.reset(reader, headCommit.getTree());
            }

            FileTreeIterator workTreeIter = new FileTreeIterator(repo);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            DiffFormatter df = new DiffFormatter(out);
            df.setRepository(repo);
            df.setDiffComparator(RawTextComparator.DEFAULT);
            df.setDetectRenames(true);

            List<DiffEntry> entries = df.scan(headTreeIter, workTreeIter);
            List<GitDiffEntryDto> result = new ArrayList<>();

            for (DiffEntry de : entries) {
                out.reset();
                df.format(de);
                String patch = out.toString(StandardCharsets.UTF_8);

                String relPath = de.getNewPath() != null && !"/dev/null".equals(de.getNewPath()) ? de.getNewPath()
                        : de.getOldPath();
                result.add(new GitDiffEntryDto(
                        relPath,
                        de.getOldPath(),
                        de.getChangeType().name(),
                        patch,
                        null,
                        null));
            }
            return result;
        } catch (Exception e) {
            log.error("Failed to compute working tree diff at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to compute working tree diff: " + e.getMessage(), e);
        }
    }

    private List<GitDiffEntryDto> computeDiff(Repository repo, RevTree oldTree, RevTree newTree) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        DiffFormatter df = new DiffFormatter(out);
        df.setRepository(repo);
        df.setDiffComparator(RawTextComparator.DEFAULT);
        df.setDetectRenames(true);

        AbstractTreeIterator oldTreeIter;
        if (oldTree != null) {
            CanonicalTreeParser parser = new CanonicalTreeParser();
            try (ObjectReader reader = repo.newObjectReader()) {
                parser.reset(reader, oldTree);
            }
            oldTreeIter = parser;
        } else {
            oldTreeIter = new CanonicalTreeParser();
        }

        CanonicalTreeParser newTreeIter = new CanonicalTreeParser();
        try (ObjectReader reader = repo.newObjectReader()) {
            newTreeIter.reset(reader, newTree);
        }

        List<DiffEntry> entries = df.scan(oldTreeIter, newTreeIter);
        List<GitDiffEntryDto> result = new ArrayList<>();

        for (DiffEntry de : entries) {
            out.reset();
            df.format(de);
            String patch = out.toString(StandardCharsets.UTF_8);

            String oldContent = null;
            String newContent = null;
            if (de.getOldId() != null && !de.getOldId().equals(ObjectId.zeroId())) {
                try {
                    ObjectLoader loader = repo.open(de.getOldId().toObjectId());
                    oldContent = new String(loader.getBytes(), StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                }
            }
            if (de.getNewId() != null && !de.getNewId().equals(ObjectId.zeroId())) {
                try {
                    ObjectLoader loader = repo.open(de.getNewId().toObjectId());
                    newContent = new String(loader.getBytes(), StandardCharsets.UTF_8);
                } catch (Exception ignored) {
                }
            }

            String relPath = de.getNewPath() != null && !"/dev/null".equals(de.getNewPath()) ? de.getNewPath()
                    : de.getOldPath();
            result.add(new GitDiffEntryDto(
                    relPath,
                    de.getOldPath(),
                    de.getChangeType().name(),
                    patch,
                    oldContent,
                    newContent));
        }

        return result;
    }

    // ==========================================
    // Merge & Conflict Resolution
    // ==========================================

    /**
     * Inspects files in conflicting state with local and incoming content.
     */
    public List<GitConflictFileDto> getConflictingFiles(Path projectPath) {
        ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
        List<GitConflictFileDto> conflictFiles = new ArrayList<>();

        try (Git git = Git.open(projectPath.toFile())) {
            Status status = git.status().call();
            Set<String> conflicting = status.getConflicting();

            for (String file : conflicting) {
                Path filePath = projectPath.resolve(file);
                String currentContent = Files.exists(filePath) ? Files.readString(filePath, StandardCharsets.UTF_8)
                        : "";
                conflictFiles.add(new GitConflictFileDto(
                        file,
                        "CONTENT_CONFLICT",
                        currentContent,
                        null,
                        false));
            }
            return conflictFiles;
        } catch (Exception e) {
            log.error("Failed to get conflicting files at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to get conflicting files: " + e.getMessage(), e);
        }
    }

    /**
     * Resolves a conflict on a file by picking OURS, THEIRS, or applying MANUAL
     * content.
     * Validates YAML syntax before staging if the target is a .yaml definition.
     */
    public void resolveConflict(Path projectPath, String relativePath,
            ResolveConflictRequest.ResolutionStrategy strategy, String manualContent) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new GitOperationException("Relative path cannot be empty");
        }
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            Path targetFile = projectPath.resolve(relativePath).normalize();

            String resolvedText;
            if (strategy == ResolveConflictRequest.ResolutionStrategy.MANUAL) {
                if (manualContent == null) {
                    throw new GitOperationException("Manual content cannot be null for MANUAL resolution");
                }
                resolvedText = manualContent;
            } else if (manualContent != null) {
                resolvedText = manualContent;
            } else {
                String rawContent = Files.exists(targetFile) ? Files.readString(targetFile, StandardCharsets.UTF_8)
                        : "";
                resolvedText = resolveConflictMarkers(rawContent, strategy);
            }

            // Check if resolved text still contains conflict markers
            if (resolvedText.contains("<<<<<<<") || resolvedText.contains("=======")
                    || resolvedText.contains(">>>>>>>")) {
                throw new GitConflictException(
                        "Cannot resolve conflict: file still contains unresolved conflict markers (<<<<<<<, =======, >>>>>>>)");
            }

            // Validate YAML syntax if target file is YAML
            if (relativePath.endsWith(".yaml") || relativePath.endsWith(".yml")) {
                try {
                    yamlMapper.readTree(resolvedText);
                } catch (Exception yamlEx) {
                    throw new GitOperationException(
                            "Invalid YAML syntax in resolved definition: " + yamlEx.getMessage(), yamlEx);
                }
            }

            // Write resolved content and stage
            Files.writeString(targetFile, resolvedText, StandardCharsets.UTF_8);

            try (Git git = Git.open(projectPath.toFile())) {
                git.add().addFilepattern(relativePath.replace('\\', '/')).call();
                log.info("Resolved and staged conflicting file '{}' with strategy {} at {}", relativePath, strategy,
                        projectPath);

                // If all conflicts are resolved, auto-commit merge
                Status status = git.status().call();
                if (status.getConflicting().isEmpty()) {
                    git.commit()
                            .setMessage("Merge resolution for " + relativePath)
                            .setAuthor(DEFAULT_AUTHOR_NAME, DEFAULT_AUTHOR_EMAIL)
                            .call();
                    log.info("Auto-committed merge resolution at {}", projectPath);
                }
            }
        } catch (GitConflictException gce) {
            throw gce;
        } catch (GitOperationException goe) {
            throw goe;
        } catch (Exception e) {
            log.error("Failed to resolve conflict for '{}' at {}: {}", relativePath, projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to resolve conflict: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Resolves Git conflict markers (<<<<<<< HEAD ... ======= ... >>>>>>>)
     * according to the strategy.
     * Supports multiple conflict blocks in the same file.
     */
    public String resolveConflictMarkers(String content, ResolveConflictRequest.ResolutionStrategy strategy) {
        if (content == null || !content.contains("<<<<<<<")) {
            return content != null ? content : "";
        }
        Pattern pattern = Pattern.compile(
                "(?s)<<<<<<< [^\\r\\n]*\\r?\\n(.*?)\\r?\\n=======\\r?\\n(.*?)\\r?\\n>>>>>>> [^\\r\\n]*\\r?\\n?");
        Matcher matcher = pattern.matcher(content);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String ours = matcher.group(1);
            String theirs = matcher.group(2);
            String cleanOurs = (ours.isEmpty() || ours.endsWith("\n")) ? ours : (ours + "\n");
            String cleanTheirs = (theirs.isEmpty() || theirs.endsWith("\n")) ? theirs : (theirs + "\n");
            String replacement;
            if (strategy == ResolveConflictRequest.ResolutionStrategy.OURS) {
                replacement = cleanOurs;
            } else if (strategy == ResolveConflictRequest.ResolutionStrategy.THEIRS) {
                replacement = cleanTheirs;
            } else if (strategy == ResolveConflictRequest.ResolutionStrategy.BOTH) {
                replacement = cleanOurs + cleanTheirs;
            } else {
                replacement = matcher.group(0);
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Aborts an in-progress merge, resetting repository state to HEAD safely.
     */
    public void abortMerge(Path projectPath) {
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());
            try (Git git = Git.open(projectPath.toFile())) {
                git.reset().setMode(org.eclipse.jgit.api.ResetCommand.ResetType.HARD).setRef(Constants.HEAD).call();
                git.getRepository().writeMergeHeads(null);
                git.getRepository().writeMergeCommitMsg(null);
                log.info("Successfully aborted merge and reset to HEAD at {}", projectPath);
            }
        } catch (Exception e) {
            log.error("Failed to abort merge at {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to abort merge: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Reverts a specific commit by creating a new inverse commit on HEAD.
     * Preserves entire historical timeline without history rewriting.
     */
    public GitCommitSummaryResponse revertCommit(Path projectPath, String commitSha, String customCommitMessage) {
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        boolean wasCleanAtStart = false;
        Set<String> affectedPaths = new LinkedHashSet<>();
        RevCommit headCommit = null;
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());

            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                // 1. Validate working tree is clean
                Status status = git.status().call();
                if (!status.isClean()) {
                    throw new GitConflictException(
                            "Cannot revert commit: working tree contains uncommitted changes. Please commit or stash changes first.");
                }
                wasCleanAtStart = true;

                // 2. Resolve commit to revert and HEAD
                ObjectId headId = repo.resolve(Constants.HEAD);
                if (headId == null) {
                    throw new GitOperationException("HEAD revision could not be resolved");
                }
                ObjectId resolved = repo.resolve(commitSha.trim());
                if (resolved == null) {
                    throw new InvalidGitRevisionException(commitSha.trim());
                }

                RevCommit targetCommit;
                try (RevWalk rw = new RevWalk(repo)) {
                    headCommit = rw.parseCommit(headId);
                    targetCommit = rw.parseCommit(resolved);

                    // Scan paths touched by targetCommit
                    try (DiffFormatter df = new DiffFormatter(new ByteArrayOutputStream())) {
                        df.setRepository(repo);
                        RevCommit parent = targetCommit.getParentCount() > 0 ? rw.parseCommit(targetCommit.getParent(0))
                                : null;
                        RevTree parentTree = parent != null ? parent.getTree() : null;
                        List<DiffEntry> diffs = df.scan(parentTree, targetCommit.getTree());
                        for (DiffEntry diff : diffs) {
                            if (diff.getOldPath() != null && !diff.getOldPath().equals(DiffEntry.DEV_NULL)) {
                                affectedPaths.add(diff.getOldPath());
                            }
                            if (diff.getNewPath() != null && !diff.getNewPath().equals(DiffEntry.DEV_NULL)) {
                                affectedPaths.add(diff.getNewPath());
                            }
                        }
                    }
                }

                // 3. Execute RevertCommand
                RevertCommand revertCmd = git.revert().include(targetCommit);
                RevCommit revertCommit = revertCmd.call();

                // Check for conflicts and failing revert results
                Status postStatus = git.status().call();
                boolean hasConflicts = !postStatus.getConflicting().isEmpty()
                        || (revertCmd.getFailingResult() != null
                                && !revertCmd.getFailingResult().getMergeStatus().isSuccessful())
                        || (revertCmd.getUnmergedPaths() != null && !revertCmd.getUnmergedPaths().isEmpty());

                if (hasConflicts || revertCommit == null) {
                    affectedPaths.addAll(postStatus.getConflicting());
                    if (revertCmd.getUnmergedPaths() != null) {
                        affectedPaths.addAll(revertCmd.getUnmergedPaths());
                    }
                    affectedPaths.addAll(postStatus.getAdded());
                    affectedPaths.addAll(postStatus.getChanged());
                    affectedPaths.addAll(postStatus.getModified());
                    affectedPaths.addAll(postStatus.getRemoved());

                    List<String> unrecovered = abortRevertSafely(git, repo, headCommit, affectedPaths, projectPath);

                    Set<String> conflictFiles = new LinkedHashSet<>(postStatus.getConflicting());
                    if (revertCmd.getUnmergedPaths() != null) {
                        conflictFiles.addAll(revertCmd.getUnmergedPaths());
                    }

                    String conflictMsg;
                    if (!conflictFiles.isEmpty()) {
                        conflictMsg = "Revert resulted in merge conflicts in " + conflictFiles
                                + ". The operation has been aborted to preserve repository stability.";
                    } else {
                        conflictMsg = "Revert could not be applied cleanly to the current revision. The operation has been aborted to preserve repository stability.";
                    }

                    if (!unrecovered.isEmpty()) {
                        conflictMsg += " Unrecovered paths requiring manual review: " + unrecovered;
                    }
                    throw new GitConflictException(conflictMsg);
                }

                if (customCommitMessage != null && !customCommitMessage.isBlank()) {
                    git.commit().setAmend(true).setMessage(customCommitMessage.trim()).call();
                    try (RevWalk rw = new RevWalk(repo)) {
                        ObjectId curHead = repo.resolve(Constants.HEAD);
                        revertCommit = rw.parseCommit(curHead);
                    }
                }

                Instant committedAt = Instant.ofEpochSecond(revertCommit.getCommitTime());
                log.info("Reverted commit {} as new commit {} at {}", commitSha, revertCommit.getId().getName(),
                        projectPath);
                return new GitCommitSummaryResponse(
                        revertCommit.getId().getName(),
                        revertCommit.getShortMessage(),
                        revertCommit.getFullMessage(),
                        revertCommit.getAuthorIdent().getName(),
                        revertCommit.getAuthorIdent().getEmailAddress(),
                        DateTimeFormatter.ISO_INSTANT.format(committedAt));
            } catch (GitConflictException e) {
                throw e;
            } catch (InvalidGitRevisionException e) {
                throw e;
            } catch (GitOperationException e) {
                if (wasCleanAtStart && headCommit != null) {
                    try (Git git = Git.open(projectPath.toFile())) {
                        Status postStatus = git.status().call();
                        affectedPaths.addAll(postStatus.getConflicting());
                        affectedPaths.addAll(postStatus.getAdded());
                        affectedPaths.addAll(postStatus.getChanged());
                        affectedPaths.addAll(postStatus.getModified());
                        affectedPaths.addAll(postStatus.getRemoved());
                        List<String> unrecovered = abortRevertSafely(git, git.getRepository(), headCommit,
                                affectedPaths, projectPath);
                        if (!unrecovered.isEmpty()) {
                            log.error("Revert abort encountered unrecovered paths: {}", unrecovered);
                        }
                    } catch (Exception ignored) {
                    }
                }
                throw e;
            } catch (Exception e) {
                if (wasCleanAtStart && headCommit != null) {
                    try (Git git = Git.open(projectPath.toFile())) {
                        Status postStatus = git.status().call();
                        affectedPaths.addAll(postStatus.getConflicting());
                        affectedPaths.addAll(postStatus.getAdded());
                        affectedPaths.addAll(postStatus.getChanged());
                        affectedPaths.addAll(postStatus.getModified());
                        affectedPaths.addAll(postStatus.getRemoved());
                        List<String> unrecovered = abortRevertSafely(git, git.getRepository(), headCommit,
                                affectedPaths, projectPath);
                        if (!unrecovered.isEmpty()) {
                            log.error("Revert abort encountered unrecovered paths: {}", unrecovered);
                        }
                    } catch (Exception ignored) {
                    }
                }
                log.error("Failed to revert commit {} at {}: {}", commitSha, projectPath, e.getMessage(), e);
                throw new GitOperationException("Failed to revert commit: " + e.getMessage(), e);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Safely aborts a failed or conflicted revert operation in an operation-scoped
     * manner.
     * Restores only the specific paths affected by the revert from HEAD, clears
     * conflict stages,
     * removes REVERT_HEAD metadata, and strictly preserves unrelated files and
     * untracked files.
     */
    protected List<String> abortRevertSafely(Git git, Repository repo, RevCommit headCommit, Set<String> affectedPaths,
            Path projectPath) {
        try {
            repo.writeRevertHead(null);
            repo.writeMergeCommitMsg(null);
        } catch (Exception ex) {
            log.warn("Failed to clear revert metadata during revert abort at {}: {}", projectPath, ex.getMessage());
        }

        List<String> failedCleanupPaths = new ArrayList<>();
        if (affectedPaths == null || affectedPaths.isEmpty() || headCommit == null) {
            return failedCleanupPaths;
        }

        for (String path : affectedPaths) {
            try {
                // 1. Reset index stage back to HEAD for this path
                git.reset().setRef(Constants.HEAD).addPath(path).call();

                // 2. Restore file content from HEAD tree, or delete if it didn't exist in HEAD
                try (TreeWalk tw = TreeWalk.forPath(repo, path, headCommit.getTree())) {
                    if (tw != null) {
                        checkoutPathFromTree(repo, headCommit.getTree(), path, projectPath);
                    } else {
                        Files.deleteIfExists(projectPath.resolve(path).normalize());
                    }
                }
            } catch (Exception ex) {
                log.warn("Failed to restore affected path '{}' during revert abort: {}", path, ex.getMessage());
                failedCleanupPaths.add(path);
            }
        }

        if (!failedCleanupPaths.isEmpty()) {
            log.error("Revert abort completed with unrecovered paths: {}", failedCleanupPaths);
        }
        return failedCleanupPaths;
    }

    /**
     * Restores Git-managed project definitions to match a selected historical
     * revision,
     * creating a new forward recovery commit.
     * Operates strictly on tracked definitions without running destructive broad
     * resets or cleans.
     * Preserves all historical commits, untracked runtime artifacts, and external
     * database state.
     */
    public GitCommitSummaryResponse restoreToRevision(Path projectPath, String revisionSha,
            String customCommitMessage) {
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        boolean wasCleanAtStart = false;
        Set<String> touchedPaths = new LinkedHashSet<>();
        RevCommit headCommit = null;
        try {
            ensureRepositoryInitialized(projectPath, projectPath.getFileName().toString());

            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                // 1. Verify working tree is clean
                Status status = git.status().call();
                if (!status.isClean()) {
                    throw new GitConflictException(
                            "Cannot restore: working tree has uncommitted modifications. Working tree must be clean before restoring to a historical revision.");
                }
                wasCleanAtStart = true;

                // 2. Resolve target commit and HEAD
                ObjectId targetId = repo.resolve(revisionSha.trim());
                if (targetId == null) {
                    throw new InvalidGitRevisionException(revisionSha.trim());
                }
                RevCommit targetCommit;
                try (RevWalk rw = new RevWalk(repo)) {
                    targetCommit = rw.parseCommit(targetId);
                    ObjectId headId = repo.resolve(Constants.HEAD);
                    if (headId == null) {
                        throw new GitOperationException("HEAD revision could not be resolved");
                    }
                    headCommit = rw.parseCommit(headId);
                }

                if (targetCommit.getId().equals(headCommit.getId())) {
                    throw new GitConflictException("Project definitions are already at revision " + revisionSha.trim());
                }

                // 3. Diff trees between HEAD and target revision
                try (TreeWalk treeWalk = new TreeWalk(repo)) {
                    treeWalk.addTree(headCommit.getTree());
                    treeWalk.addTree(targetCommit.getTree());
                    treeWalk.setRecursive(true);

                    List<String> filesToDelete = new ArrayList<>();
                    List<String> filesToRestore = new ArrayList<>();

                    while (treeWalk.next()) {
                        String path = treeWalk.getPathString();
                        ObjectId headBlob = treeWalk.getObjectId(0);
                        ObjectId targetBlob = treeWalk.getObjectId(1);

                        if (!headBlob.equals(ObjectId.zeroId()) && targetBlob.equals(ObjectId.zeroId())) {
                            // File exists in HEAD, but deleted in target revision
                            filesToDelete.add(path);
                        } else if (!targetBlob.equals(ObjectId.zeroId()) && !targetBlob.equals(headBlob)) {
                            // File exists in target revision (new or modified)
                            filesToRestore.add(path);
                        }
                    }

                    // Track exact definition paths the restore operation intends to modify or
                    // delete
                    touchedPaths.addAll(filesToDelete);
                    touchedPaths.addAll(filesToRestore);

                    // Apply removals
                    for (String path : filesToDelete) {
                        Path filePath = projectPath.resolve(path).normalize();
                        Files.deleteIfExists(filePath);
                        git.rm().addFilepattern(path).call();
                    }

                    // Apply restores
                    for (String path : filesToRestore) {
                        checkoutPathFromTree(repo, targetCommit.getTree(), path, projectPath);
                        git.add().addFilepattern(path).call();
                    }

                    Status postStatus = git.status().call();
                    boolean hasChanges = !postStatus.getAdded().isEmpty()
                            || !postStatus.getChanged().isEmpty()
                            || !postStatus.getRemoved().isEmpty();

                    if (!hasChanges) {
                        throw new GitConflictException("Project definitions at revision " + revisionSha
                                + " are identical to HEAD. No changes restored.");
                    }

                    String shortSha = revisionSha.substring(0, Math.min(7, revisionSha.length()));
                    String msg = (customCommitMessage != null && !customCommitMessage.isBlank())
                            ? customCommitMessage.trim()
                            : "Restore project definitions to revision " + shortSha + " ("
                                    + targetCommit.getShortMessage() + ")";

                    RevCommit recoveryCommit = git.commit()
                            .setMessage(msg)
                            .setAuthor(DEFAULT_AUTHOR_NAME, DEFAULT_AUTHOR_EMAIL)
                            .call();

                    Instant committedAt = Instant.ofEpochSecond(recoveryCommit.getCommitTime());
                    log.info("Restored project definitions to revision {} as new commit {} at {}",
                            revisionSha, recoveryCommit.getId().getName(), projectPath);

                    return new GitCommitSummaryResponse(
                            recoveryCommit.getId().getName(),
                            recoveryCommit.getShortMessage(),
                            recoveryCommit.getFullMessage(),
                            recoveryCommit.getAuthorIdent().getName(),
                            recoveryCommit.getAuthorIdent().getEmailAddress(),
                            DateTimeFormatter.ISO_INSTANT.format(committedAt));
                }
            } catch (GitConflictException e) {
                if (wasCleanAtStart && headCommit != null && !touchedPaths.isEmpty()) {
                    try (Git git = Git.open(projectPath.toFile())) {
                        List<String> unrecovered = abortRestoreSafely(git, git.getRepository(), headCommit,
                                touchedPaths, projectPath);
                        if (!unrecovered.isEmpty()) {
                            log.error("Restore abort encountered unrecovered paths: {}", unrecovered);
                        }
                    } catch (Exception ignored) {
                    }
                }
                throw e;
            } catch (InvalidGitRevisionException e) {
                throw e;
            } catch (GitOperationException e) {
                if (wasCleanAtStart && headCommit != null && !touchedPaths.isEmpty()) {
                    try (Git git = Git.open(projectPath.toFile())) {
                        List<String> unrecovered = abortRestoreSafely(git, git.getRepository(), headCommit,
                                touchedPaths, projectPath);
                        if (!unrecovered.isEmpty()) {
                            log.error("Restore abort encountered unrecovered paths: {}", unrecovered);
                        }
                    } catch (Exception ignored) {
                    }
                }
                throw e;
            } catch (Exception e) {
                if (wasCleanAtStart && headCommit != null && !touchedPaths.isEmpty()) {
                    try (Git git = Git.open(projectPath.toFile())) {
                        List<String> unrecovered = abortRestoreSafely(git, git.getRepository(), headCommit,
                                touchedPaths, projectPath);
                        if (!unrecovered.isEmpty()) {
                            log.error("Restore abort encountered unrecovered paths: {}", unrecovered);
                        }
                    } catch (Exception ignored) {
                    }
                }
                log.error("Failed to restore revision {} at {}: {}", revisionSha, projectPath, e.getMessage(), e);
                throw new GitOperationException("Failed to restore revision: " + e.getMessage(), e);
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Safely aborts a failed restore operation in an operation-scoped manner.
     * Restores only the definition paths that were actually modified or deleted
     * during the restore attempt
     * back to their HEAD pre-operation state, unstages them from the index, and
     * strictly preserves
     * unrelated files, runtime reports, artifacts, and untracked files.
     */
    protected List<String> abortRestoreSafely(Git git, Repository repo, RevCommit headCommit, Set<String> touchedPaths,
            Path projectPath) {
        List<String> failedCleanupPaths = new ArrayList<>();
        if (touchedPaths == null || touchedPaths.isEmpty() || headCommit == null) {
            return failedCleanupPaths;
        }

        for (String path : touchedPaths) {
            try {
                // 1. Unstage path from index back to HEAD
                git.reset().setRef(Constants.HEAD).addPath(path).call();

                // 2. Restore file to HEAD state, or delete if it didn't exist in HEAD
                try (TreeWalk tw = TreeWalk.forPath(repo, path, headCommit.getTree())) {
                    if (tw != null) {
                        checkoutPathFromTree(repo, headCommit.getTree(), path, projectPath);
                    } else {
                        Files.deleteIfExists(projectPath.resolve(path).normalize());
                    }
                }
            } catch (Exception ex) {
                log.warn("Failed to restore touched path '{}' during restore abort: {}", path, ex.getMessage());
                failedCleanupPaths.add(path);
            }
        }

        if (!failedCleanupPaths.isEmpty()) {
            log.error("Restore abort completed with unrecovered paths: {}", failedCleanupPaths);
        }
        return failedCleanupPaths;
    }

    protected void checkoutPathFromTree(Repository repo, RevTree tree, String relativePath, Path projectRoot)
            throws Exception {
        try (TreeWalk treeWalk = TreeWalk.forPath(repo, relativePath, tree)) {
            if (treeWalk == null) {
                throw new GitOperationException("File '" + relativePath + "' not found in target tree");
            }
            ObjectId blobId = treeWalk.getObjectId(0);
            ObjectLoader loader = repo.open(blobId);
            Path targetPath = projectRoot.resolve(relativePath).normalize();
            if (targetPath.getParent() != null && !Files.exists(targetPath.getParent())) {
                Files.createDirectories(targetPath.getParent());
            }
            Files.write(targetPath, loader.getBytes());
        }
    }

    /**
     * Inspects the Git state of a project directory before deletion under
     * per-project lock.
     * Checks uncommitted changes and unpushed commits against upstream or remote.
     */
    public ProjectDeletionCheckResponse checkProjectDeletionStatus(Path projectPath, String projectId,
            String projectName) {
        ReentrantLock lock = getProjectLock(projectPath);
        lock.lock();
        try {
            if (!Files.exists(projectPath) || !Files.isDirectory(projectPath)
                    || !isRepositoryInitialized(projectPath)) {
                return new ProjectDeletionCheckResponse(
                        projectId,
                        projectName,
                        projectPath.toString(),
                        false,
                        false,
                        Collections.emptyList(),
                        false,
                        0,
                        null,
                        null,
                        "NOT_GIT",
                        null,
                        Collections.emptyList(),
                        false);
            }

            try (Git git = Git.open(projectPath.toFile())) {
                Repository repo = git.getRepository();
                String branch = repo.getBranch();
                ObjectId head = repo.resolve(Constants.HEAD);

                Status status = git.status().call();
                List<String> uncommitted = new ArrayList<>();
                uncommitted.addAll(status.getModified());
                uncommitted.addAll(status.getChanged());
                uncommitted.addAll(status.getAdded());
                uncommitted.addAll(status.getRemoved());
                uncommitted.addAll(status.getMissing());
                uncommitted.addAll(status.getUntracked());
                uncommitted.addAll(status.getConflicting());
                uncommitted = new ArrayList<>(new LinkedHashSet<>(uncommitted));
                boolean hasUncommittedChanges = !status.isClean();

                if (head == null) {
                    return new ProjectDeletionCheckResponse(
                            projectId,
                            projectName,
                            projectPath.toString(),
                            true,
                            hasUncommittedChanges,
                            uncommitted,
                            false,
                            0,
                            branch,
                            null,
                            "EMPTY_REPO",
                            null,
                            Collections.emptyList(),
                            false);
                }

                // Check remotes
                List<RemoteConfig> remotes = git.remoteList().call();
                String remoteUrl = null;
                String defaultRemote = null;
                if (!remotes.isEmpty()) {
                    RemoteConfig rc = remotes.get(0);
                    defaultRemote = rc.getName();
                    if (!rc.getURIs().isEmpty()) {
                        remoteUrl = sanitizeUrl(rc.getURIs().get(0).toString());
                    }
                }

                BranchTrackingStatus tracking = null;
                try {
                    tracking = BranchTrackingStatus.of(repo, branch);
                } catch (Exception ignored) {
                }

                String upstream = (tracking != null && tracking.getRemoteTrackingBranch() != null)
                        ? Repository.shortenRefName(tracking.getRemoteTrackingBranch())
                        : null;

                boolean hasUnpushed = false;
                int aheadCount = 0;
                String pushStatus;
                boolean canPush = false;
                List<String> unpushedSummary = new ArrayList<>();

                if (tracking != null) {
                    aheadCount = tracking.getAheadCount();
                    int behindCount = tracking.getBehindCount();
                    canPush = true;
                    if (behindCount > 0 && aheadCount > 0) {
                        pushStatus = "DIVERGED";
                        hasUnpushed = true;
                    } else if (aheadCount > 0) {
                        pushStatus = "UNPUSHED";
                        hasUnpushed = true;
                    } else {
                        pushStatus = "PUSHED";
                        hasUnpushed = false;
                    }

                    if (aheadCount > 0) {
                        try {
                            Ref trackingRef = repo.findRef(tracking.getRemoteTrackingBranch());
                            if (trackingRef != null) {
                                for (RevCommit commit : git.log().add(head).not(trackingRef.getObjectId()).call()) {
                                    String shortSha = commit.getName().substring(0,
                                            Math.min(7, commit.getName().length()));
                                    unpushedSummary.add(shortSha + " - " + commit.getShortMessage());
                                }
                            }
                        } catch (Exception ex) {
                            log.warn("Could not walk unpushed commits: {}", ex.getMessage());
                        }
                    }
                } else if (remotes.isEmpty()) {
                    pushStatus = "NO_REMOTE";
                    hasUnpushed = false;
                    canPush = false;
                } else {
                    pushStatus = "NO_UPSTREAM";
                    canPush = true;
                    try {
                        Ref remoteBranchRef = repo.findRef("refs/remotes/" + defaultRemote + "/" + branch);
                        if (remoteBranchRef != null && remoteBranchRef.getObjectId() != null) {
                            RevWalk walk = new RevWalk(repo);
                            RevCommit localCommit = walk.parseCommit(head);
                            RevCommit remoteCommit = walk.parseCommit(remoteBranchRef.getObjectId());
                            walk.setRevFilter(org.eclipse.jgit.revwalk.filter.RevFilter.MERGE_BASE);
                            walk.markStart(localCommit);
                            walk.markStart(remoteCommit);
                            RevCommit base = walk.next();
                            if (base != null) {
                                if (base.equals(localCommit) && !localCommit.equals(remoteCommit)) {
                                    pushStatus = "BEHIND";
                                } else if (base.equals(remoteCommit) && !localCommit.equals(remoteCommit)) {
                                    pushStatus = "UNPUSHED";
                                    hasUnpushed = true;
                                    for (RevCommit c : git.log().add(head).not(remoteBranchRef.getObjectId()).call()) {
                                        aheadCount++;
                                        String shortSha = c.getName().substring(0, Math.min(7, c.getName().length()));
                                        unpushedSummary.add(shortSha + " - " + c.getShortMessage());
                                    }
                                } else if (!localCommit.equals(remoteCommit)) {
                                    pushStatus = "DIVERGED";
                                    hasUnpushed = true;
                                } else {
                                    pushStatus = "PUSHED";
                                }
                            }
                        } else {
                            hasUnpushed = true;
                            for (RevCommit c : git.log().add(head).call()) {
                                aheadCount++;
                                String shortSha = c.getName().substring(0, Math.min(7, c.getName().length()));
                                if (unpushedSummary.size() < 10) {
                                    unpushedSummary.add(shortSha + " - " + c.getShortMessage());
                                }
                            }
                        }
                    } catch (Exception ex) {
                        log.warn("Could not determine tracking relationship for branch {}: {}", branch,
                                ex.getMessage());
                    }
                }

                return new ProjectDeletionCheckResponse(
                        projectId,
                        projectName,
                        projectPath.toString(),
                        true,
                        hasUncommittedChanges,
                        uncommitted,
                        hasUnpushed,
                        aheadCount,
                        branch,
                        upstream,
                        pushStatus,
                        remoteUrl,
                        unpushedSummary,
                        canPush);
            }
        } catch (Exception e) {
            log.error("Failed to check project deletion status for {}: {}", projectPath, e.getMessage(), e);
            throw new GitOperationException("Failed to check project deletion status: " + e.getMessage(), e);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Compares the HEAD commit SHA of a local repository with the selected remote
     * branch or tag
     * without modifying the local working directory or cloning files.
     */
    public GitHeadComparisonResult compareRemoteAndLocalHead(Path projectPath, String remoteUrl, String branchOrTag,
            String username, String token) {
        if (!isRepositoryInitialized(projectPath)) {
            return GitHeadComparisonResult.notGit("Local directory is not a Git repository.");
        }

        try (Git git = Git.open(projectPath.toFile())) {
            Repository repo = git.getRepository();
            ObjectId localHeadId = repo.resolve(Constants.HEAD);
            if (localHeadId == null) {
                return GitHeadComparisonResult.emptyRepo("Local repository has no commits.");
            }
            String localSha = localHeadId.getName();

            if (remoteUrl == null || remoteUrl.isBlank()) {
                return GitHeadComparisonResult.remoteUnavailable(localSha, "No remote URL provided.");
            }

            CredentialsProvider cp = createCredentials(username, token);
            java.util.Collection<Ref> remoteRefs;
            try {
                remoteRefs = Git.lsRemoteRepository()
                        .setRemote(remoteUrl.trim())
                        .setCredentialsProvider(cp)
                        .call();
            } catch (Exception e) {
                log.warn("lsRemoteRepository failed for {}: {}", sanitizeUrl(remoteUrl), e.getMessage());
                return GitHeadComparisonResult.remoteUnavailable(localSha, sanitizeUrl(e.getMessage()));
            }

            if (remoteRefs == null || remoteRefs.isEmpty()) {
                return GitHeadComparisonResult.remoteUnavailable(localSha, "Remote repository returned no references.");
            }

            Ref matchedRef = null;
            if (branchOrTag != null && !branchOrTag.isBlank()) {
                String target = branchOrTag.trim();
                for (Ref ref : remoteRefs) {
                    if (ref.getName().equals("refs/heads/" + target) || ref.getName().equals("refs/tags/" + target)) {
                        matchedRef = ref;
                        break;
                    }
                }
            }

            if (matchedRef == null) {
                for (Ref ref : remoteRefs) {
                    if (ref.getName().equals(Constants.HEAD)) {
                        matchedRef = ref;
                        break;
                    }
                }
                if (matchedRef == null) {
                    for (Ref ref : remoteRefs) {
                        if (ref.getName().equals("refs/heads/main") || ref.getName().equals("refs/heads/master")) {
                            matchedRef = ref;
                            break;
                        }
                    }
                }
            }

            if (matchedRef == null || matchedRef.getObjectId() == null) {
                return GitHeadComparisonResult.remoteUnavailable(localSha,
                        "Could not resolve remote branch or HEAD ref.");
            }

            String remoteSha = matchedRef.getObjectId().getName();
            if (localSha.equalsIgnoreCase(remoteSha)) {
                return GitHeadComparisonResult.match(localSha);
            } else {
                return GitHeadComparisonResult.differ(localSha, remoteSha);
            }
        } catch (Exception e) {
            log.error("Error comparing HEAD for project at {}: {}", projectPath, e.getMessage(), e);
            return GitHeadComparisonResult.remoteUnavailable(null, e.getMessage());
        }
    }
}
