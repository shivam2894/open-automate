package com.openautomate.service.git;

import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.OptimisticLockingConflictException;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.revwalk.RevCommit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Centralized service managing logical project change transactions and operation-based Git commits.
 *
 * Guarantees that:
 * 1. Exactly one successfully completed logical user operation creates exactly one Git commit.
 * 2. Nested service operations participate in the active logical change rather than independently committing.
 * 3. Only intended, explicitly recorded changed files are staged; unrelated working tree files are untouched.
 * 4. Operations that make no disk modifications produce no empty Git commits.
 * 5. Pre-operation state is captured so that failures safely roll back partial filesystem writes and unstage paths.
 */
@Service
public class ProjectChangeService {

    private static final Logger log = LoggerFactory.getLogger(ProjectChangeService.class);

    private final GitRepositoryService gitRepositoryService;
    private final ThreadLocal<ChangeSession> activeSession = new ThreadLocal<>();

    public ProjectChangeService(@Lazy GitRepositoryService gitRepositoryService) {
        this.gitRepositoryService = gitRepositoryService;
    }

    /**
     * Session context tracking state and rollback records for an ongoing logical operation.
     */
    public static class ChangeSession {
        private final Path projectPath;
        private final String defaultCommitMessage;
        private final String customCommitMessage;
        private final String ifMatch;

        private final Set<String> modifiedRelativePaths = new LinkedHashSet<>();
        private final Set<String> deletedRelativePaths = new LinkedHashSet<>();

        private final Map<Path, byte[]> originalFileBytes = new LinkedHashMap<>();
        private final Set<Path> createdFiles = new LinkedHashSet<>();

        private int nestingDepth = 0;

        public ChangeSession(Path projectPath, String defaultCommitMessage, String customCommitMessage, String ifMatch) {
            this.projectPath = projectPath.toAbsolutePath().normalize();
            this.defaultCommitMessage = defaultCommitMessage;
            this.customCommitMessage = customCommitMessage;
            this.ifMatch = ifMatch;
        }

        public Path getProjectPath() {
            return projectPath;
        }

        public String getDefaultCommitMessage() {
            return defaultCommitMessage;
        }

        public String getCustomCommitMessage() {
            return customCommitMessage;
        }

        public String getIfMatch() {
            return ifMatch;
        }

        public Set<String> getModifiedRelativePaths() {
            return modifiedRelativePaths;
        }

        public Set<String> getDeletedRelativePaths() {
            return deletedRelativePaths;
        }

        public void recordMutation(Path targetFile, String relativePath) {
            Path norm = targetFile.toAbsolutePath().normalize();
            if (!originalFileBytes.containsKey(norm) && !createdFiles.contains(norm)) {
                if (Files.exists(norm)) {
                    try {
                        originalFileBytes.put(norm, Files.readAllBytes(norm));
                    } catch (IOException e) {
                        throw new GitOperationException("Failed to backup file before mutation: " + norm, e);
                    }
                } else {
                    createdFiles.add(norm);
                }
            }
            String normalizedRelative = relativePath.replace('\\', '/');
            modifiedRelativePaths.add(normalizedRelative);
            deletedRelativePaths.remove(normalizedRelative);
        }

        public void recordDeletion(Path targetFile, String relativePath) {
            Path norm = targetFile.toAbsolutePath().normalize();
            if (!originalFileBytes.containsKey(norm) && !createdFiles.contains(norm)) {
                if (Files.exists(norm)) {
                    try {
                        originalFileBytes.put(norm, Files.readAllBytes(norm));
                    } catch (IOException e) {
                        throw new GitOperationException("Failed to backup file before deletion: " + norm, e);
                    }
                }
            }
            String normalizedRelative = relativePath.replace('\\', '/');
            deletedRelativePaths.add(normalizedRelative);
            modifiedRelativePaths.remove(normalizedRelative);
        }

        public void rollback() {
            // Delete newly created files
            for (Path created : createdFiles) {
                try {
                    Files.deleteIfExists(created);
                } catch (Exception e) {
                    log.warn("Failed to delete created file during rollback: {}", created, e);
                }
            }
            // Restore original bytes for modified or deleted files
            for (Map.Entry<Path, byte[]> entry : originalFileBytes.entrySet()) {
                try {
                    Path file = entry.getKey();
                    if (file.getParent() != null && !Files.exists(file.getParent())) {
                        Files.createDirectories(file.getParent());
                    }
                    Files.write(file, entry.getValue());
                } catch (Exception e) {
                    log.warn("Failed to restore original file content during rollback: {}", entry.getKey(), e);
                }
            }
        }
    }

    /**
     * Checks if there is an active logical change session for the specified project on the current thread.
     */
    public boolean hasActiveSession(Path projectPath) {
        ChangeSession session = activeSession.get();
        return session != null && session.getProjectPath().equals(projectPath.toAbsolutePath().normalize());
    }

    /**
     * Retrieves the current active logical change session, or null if none is active.
     */
    public ChangeSession getActiveSession(Path projectPath) {
        ChangeSession session = activeSession.get();
        if (session != null && session.getProjectPath().equals(projectPath.toAbsolutePath().normalize())) {
            return session;
        }
        return null;
    }

    /**
     * Convenience overload for executing an operation-based change with default commit message.
     */
    public <T> T executeChange(Path projectPath, String defaultCommitMessage, Supplier<T> action) {
        return executeChange(projectPath, defaultCommitMessage, null, null, action);
    }

    /**
     * Executes a logical project change within an explicit unit-of-work boundary.
     *
     * - Acquires the project-scoped ReentrantLock.
     * - Defers commits for any nested service calls, combining all file changes into one commit.
     * - Stages only the files modified or deleted during this operation.
     * - Skips commit creation if the operation produced no net change.
     * - On error, rolls back filesystem changes made during this session and unstages touched paths.
     */
    public <T> T executeChange(Path projectPath, String defaultCommitMessage, String customCommitMessage,
                              String ifMatch, Supplier<T> action) {
        Path normalizedProject = projectPath.toAbsolutePath().normalize();
        ChangeSession existing = activeSession.get();

        if (existing != null && existing.getProjectPath().equals(normalizedProject)) {
            // Nested service call within existing logical change boundary
            existing.nestingDepth++;
            try {
                return action != null ? action.get() : null;
            } finally {
                existing.nestingDepth--;
            }
        }

        // Outermost root logical change boundary
        ReentrantLock lock = gitRepositoryService.getProjectLock(normalizedProject);
        lock.lock();
        ChangeSession session = new ChangeSession(normalizedProject, defaultCommitMessage, customCommitMessage, ifMatch);
        activeSession.set(session);

        try {
            gitRepositoryService.ensureRepositoryInitialized(normalizedProject, normalizedProject.getFileName().toString());
            if (ifMatch != null) {
                gitRepositoryService.validateIfMatch(normalizedProject, ifMatch);
            }

            T result = action != null ? action.get() : null;

            // Commit phase: stage and commit only explicitly touched files
            if (gitRepositoryService.isRepositoryInitialized(normalizedProject)) {
                try (Git git = Git.open(normalizedProject.toFile())) {
                    boolean stagedAny = false;
                    for (String path : session.getModifiedRelativePaths()) {
                        git.add().addFilepattern(path).call();
                        stagedAny = true;
                    }
                    for (String path : session.getDeletedRelativePaths()) {
                        git.rm().addFilepattern(path).call();
                        stagedAny = true;
                    }

                    if (stagedAny) {
                        Status status = git.status().call();
                        boolean hasStagedChanges = !status.getAdded().isEmpty()
                                || !status.getChanged().isEmpty()
                                || !status.getRemoved().isEmpty();

                        if (hasStagedChanges) {
                            String message = (session.getCustomCommitMessage() != null && !session.getCustomCommitMessage().isBlank())
                                    ? session.getCustomCommitMessage().trim()
                                    : session.getDefaultCommitMessage();

                            RevCommit commit = git.commit()
                                    .setMessage(message)
                                    .setAuthor(gitRepositoryService.getDefaultAuthorName(), gitRepositoryService.getDefaultAuthorEmail())
                                    .call();
                            log.info("Committed logical operation '{}' ({}) at {}", message, commit.getId().getName(), normalizedProject);
                        } else {
                            log.debug("No net changes to commit for operation '{}' at {}", session.getDefaultCommitMessage(), normalizedProject);
                        }
                    }
                }
            }

            return result;
        } catch (Exception ex) {
            log.error("Logical change failed at {}, rolling back session mutations: {}", normalizedProject, ex.getMessage());
            // Roll back file system state
            session.rollback();

            // Unstage only paths tracked in this session
            if (gitRepositoryService.isRepositoryInitialized(normalizedProject)) {
                try (Git git = Git.open(normalizedProject.toFile())) {
                    for (String path : session.getModifiedRelativePaths()) {
                        try {
                            git.reset().addPath(path).call();
                        } catch (Exception resetEx) {
                            log.warn("Failed to unstage path {} during rollback: {}", path, resetEx.getMessage());
                        }
                    }
                    for (String path : session.getDeletedRelativePaths()) {
                        try {
                            git.reset().addPath(path).call();
                        } catch (Exception resetEx) {
                            log.warn("Failed to unstage deletion {} during rollback: {}", path, resetEx.getMessage());
                        }
                    }
                } catch (Exception gitEx) {
                    log.warn("Failed to open git repo during rollback unstage: {}", gitEx.getMessage());
                }
            }

            if (ex instanceof RuntimeException) {
                throw (RuntimeException) ex;
            }
            throw new GitOperationException("Failed to complete project change: " + ex.getMessage(), ex);
        } finally {
            activeSession.remove();
            lock.unlock();
        }
    }
}
