package com.openautomate.service;

import com.openautomate.dto.CreateProjectRequest;
import com.openautomate.dto.DeleteProjectRequest;
import com.openautomate.dto.ProjectDeletionCheckResponse;
import com.openautomate.dto.ProjectDetailsResponse;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.dto.git.GitPushResponse;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.exception.GitOperationException;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProjectService {

    private static final Logger log = LoggerFactory.getLogger(ProjectService.class);

    private final ProjectFilesystemService filesystemService;
    private final ProjectRegistryService registryService;
    private final com.openautomate.service.git.GitRepositoryService gitRepositoryService;
    private final com.openautomate.service.git.ProjectGitCredentialService credentialService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final ProjectConcurrencyLockService lockService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    public ProjectService(ProjectFilesystemService filesystemService,
                          ProjectRegistryService registryService,
                          com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                          com.openautomate.service.git.ProjectGitCredentialService credentialService,
                          com.openautomate.service.auth.ProjectSecurityService securityService) {
        this(filesystemService, registryService, gitRepositoryService, credentialService, securityService, new ProjectConcurrencyLockService());
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectService(ProjectFilesystemService filesystemService,
                          ProjectRegistryService registryService,
                          com.openautomate.service.git.GitRepositoryService gitRepositoryService,
                          com.openautomate.service.git.ProjectGitCredentialService credentialService,
                          com.openautomate.service.auth.ProjectSecurityService securityService,
                          @org.springframework.beans.factory.annotation.Autowired(required = false) ProjectConcurrencyLockService lockService) {
        this.filesystemService = java.util.Objects.requireNonNull(filesystemService, "ProjectFilesystemService must not be null");
        this.registryService = java.util.Objects.requireNonNull(registryService, "ProjectRegistryService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.credentialService = credentialService;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
        this.lockService = lockService != null ? lockService : new ProjectConcurrencyLockService();
        this.objectMapper = new com.fasterxml.jackson.databind.ObjectMapper();
        this.objectMapper.findAndRegisterModules();
    }

    public ProjectSummaryResponse createProject(CreateProjectRequest request) {
        // Enforce server-side authoritative authenticated active user
        com.openautomate.repository.entity.UserEntity currentUser = securityService.getCurrentUser();
        UUID ownerId = currentUser.getId();

        String trimmedName = request.getName().trim();

        // Check if project name already exists in registry
        if (registryService.findByName(trimmedName).isPresent()) {
            throw new ProjectConflictException("A project named '" + trimmedName + "' is already registered in OpenAutomate");
        }

        // 1. Resolve and validate target path
        Path projectPath = filesystemService.resolveAndValidateProjectPath(request.getLocation(), trimmedName);

        // Check if path is already registered under another ID
        if (registryService.findByPath(projectPath.toString()).isPresent()) {
            throw new ProjectConflictException("A project at path '" + projectPath + "' is already registered in OpenAutomate");
        }

        String projectId = UUID.randomUUID().toString();
        Instant now = Instant.now();

        Project project = new Project(
                projectId,
                trimmedName,
                request.getDescription() != null ? request.getDescription().trim() : null,
                request.getProjectType(),
                projectPath.toString(),
                now,
                now,
                ownerId,
                ownerId.toString()
        );

        java.util.concurrent.locks.ReentrantLock lock = lockService.getProjectLock(projectPath);
        lock.lock();
        Path leaseFile = projectPath.resolve(com.openautomate.model.WorkspaceCreationLease.LEASE_FILENAME);
        try {
            // Write creation lease before filesystem initialization
            if (!Files.exists(projectPath)) {
                Files.createDirectories(projectPath);
            }
            com.openautomate.model.WorkspaceCreationLease lease = new com.openautomate.model.WorkspaceCreationLease(
                    UUID.randomUUID(),
                    projectId,
                    ownerId,
                    now,
                    now.plus(5, java.time.temporal.ChronoUnit.MINUTES),
                    com.openautomate.model.WorkspaceCreationLease.STATUS_INITIALIZING
            );
            objectMapper.writeValue(leaseFile.toFile(), lease);

            // 2. Initialize filesystem structure with chosen Git option
            filesystemService.initializeProjectDirectory(projectPath, project, request.getGitOption(), request.getInitialBranch());

            // Configure remote if requested
            if (request.getGitOption() == CreateProjectRequest.GitInitOption.CONNECT_REMOTE) {
                if (request.getRemoteUrl() != null && !request.getRemoteUrl().isBlank() && gitRepositoryService != null) {
                    gitRepositoryService.addRemote(projectPath, request.getRemoteName(), request.getRemoteUrl().trim());
                }
                if (request.isSaveCredentials() && request.getSyncToken() != null && !request.getSyncToken().isBlank() && credentialService != null) {
                    credentialService.saveCredentials(projectId, new com.openautomate.dto.git.SaveGitCredentialsRequest("TOKEN", request.getSyncUsername(), request.getSyncToken().trim()));
                }
            }

            // 3. Register project
            try {
                registryService.save(project);
            } catch (Exception ex) {
                log.error("Failed to register project after filesystem initialization, rolling back filesystem...", ex);
                try {
                    org.springframework.util.FileSystemUtils.deleteRecursively(projectPath);
                } catch (Exception e) {
                    log.error("Failed to clean up project directory after registry failure: {}", projectPath, e);
                }
                throw ex;
            }

            // Finalization: remove creation lease
            try {
                Files.deleteIfExists(leaseFile);
            } catch (Exception e) {
                log.warn("Failed to delete creation lease file: {}", leaseFile, e);
            }

            log.info("Project created and registered successfully: {} ({}) with owner {}", project.getName(), project.getId(), ownerId);
            return ProjectSummaryResponse.from(project);
        } catch (IOException ioEx) {
            throw new FilesystemOperationException("Failed to write creation lease: " + ioEx.getMessage(), ioEx);
        } finally {
            lock.unlock();
        }
    }

    public List<ProjectSummaryResponse> listProjects() {
        List<String> accessibleIds = securityService.getAccessibleProjectIds();
        return registryService.findAll().stream()
                .filter(p -> accessibleIds.contains(p.getId()))
                .map(ProjectSummaryResponse::from)
                .collect(Collectors.toList());
    }

    public ProjectDetailsResponse getProjectDetails(String id) {
        securityService.requirePermission(id, com.openautomate.model.auth.ProjectPermission.PROJECT_READ);
        Project project = registryService.findById(id)
                .orElseThrow(() -> new ProjectNotFoundException(id));

        Path path = Paths.get(project.getPath());
        List<String> existingFolders = filesystemService.getExistingProjectFolders(path);
        ProjectDescriptor descriptor = filesystemService.readDescriptor(path);
        boolean isValid = filesystemService.isProjectDirectoryValid(path);

        return ProjectDetailsResponse.from(project, existingFolders, descriptor, isValid);
    }

    public ProjectDeletionCheckResponse checkDeletion(String id) {
        securityService.requirePermission(id, com.openautomate.model.auth.ProjectPermission.PROJECT_DELETE);
        Project project = registryService.findById(id)
                .orElseThrow(() -> new ProjectNotFoundException(id));
        Path projectPath = Paths.get(project.getPath());
        return gitRepositoryService.checkProjectDeletionStatus(projectPath, id, project.getName());
    }

    public void deleteProject(String id, DeleteProjectRequest request) {
        securityService.requirePermission(id, com.openautomate.model.auth.ProjectPermission.PROJECT_DELETE);
        if (request == null) {
            request = new DeleteProjectRequest(false);
        }

        Project project = registryService.findById(id)
                .orElseThrow(() -> new ProjectNotFoundException(id));
        Path projectPath = Paths.get(project.getPath());

        if (!request.isDeleteFromDisk()) {
            // Option A: Remove from OpenAutomate (unregister only, preserve all filesystem files)
            boolean removed = registryService.deleteById(id);
            if (!removed) {
                throw new ProjectNotFoundException(id);
            }
            log.info("Unregistered project '{}' (ID: {}). Files and Git history preserved on disk at {}",
                    project.getName(), id, project.getPath());
            return;
        }

        // Option B: Delete Project from Disk
        // 1. Validate target directory safety (canonical path, not root, not user home, inside allowed workspace)
        Path canonicalPath = filesystemService.validateProjectDirectoryForDeletion(projectPath);

        // 2. Concurrency locking per project
        java.util.concurrent.locks.ReentrantLock lock = gitRepositoryService != null
                ? gitRepositoryService.getProjectLock(canonicalPath)
                : null;
        if (lock != null) {
            lock.lock();
        }
        try {
            // Recheck Git state under lock
            ProjectDeletionCheckResponse check = gitRepositoryService.checkProjectDeletionStatus(canonicalPath, id, project.getName());

            if (check.isGitRepo()) {
                // A. Check uncommitted changes
                if (check.isHasUncommittedChanges() && !request.isConfirmDeleteUncommitted()) {
                    throw new ProjectValidationException("Project has uncommitted changes that would be permanently lost. Explicit confirmation required.");
                }

                // B. Check unpushed commits
                if (check.isHasUnpushedCommits()) {
                    if (request.isPushBeforeDelete()) {
                        String username = request.getUsername();
                        String token = request.getToken();
                        if ((username == null || username.isBlank()) && (token == null || token.isBlank())) {
                            var savedOpt = credentialService.getDecryptedCredentials(id);
                            if (savedOpt.isPresent()) {
                                username = savedOpt.get().username();
                                token = savedOpt.get().token();
                            }
                        }

                        GitPushResponse pushResp = gitRepositoryService.push(
                                canonicalPath,
                                request.getRemote(),
                                request.getBranch(),
                                false,
                                username,
                                token
                        );

                        if (!pushResp.isSuccess()) {
                            throw new GitOperationException("Cannot delete project: Push failed: " + pushResp.getMessage() + ". Project files and registration have been preserved.");
                        }

                        // Re-verify push cleared all unpushed commits
                        ProjectDeletionCheckResponse postPushCheck = gitRepositoryService.checkProjectDeletionStatus(canonicalPath, id, project.getName());
                        if (postPushCheck.isHasUnpushedCommits()) {
                            throw new GitOperationException("Cannot delete project: Push completed but unpushed commits remain. Project files and registration have been preserved.");
                        }
                    } else if (request.isConfirmDeleteUnpushed()) {
                        // User explicitly confirmed deleting without pushing
                        log.warn("User explicitly confirmed deleting project '{}' with {} unpushed commits",
                                project.getName(), check.getUnpushedCommitCount());
                    } else {
                        throw new ProjectValidationException("Project has unpushed commits. Choose 'Push Changes and Delete' or confirm 'Delete Without Pushing'.");
                    }
                } else if ("NO_UPSTREAM".equals(check.getPushStatus())
                        || "NO_REMOTE".equals(check.getPushStatus())
                        || "DIVERGED".equals(check.getPushStatus())
                        || "UNREACHABLE_REMOTE".equals(check.getPushStatus())) {
                    if (!request.isConfirmDeleteUnpushed()) {
                        throw new ProjectValidationException("Push status cannot be reliably verified (Status: " + check.getPushStatus() + "). Explicit confirmation required to delete without pushing.");
                    }
                }
            }

            // Step 3. Permanently delete project directory from disk
            filesystemService.deleteProjectDirectory(canonicalPath);

            // Step 4. Unregister from PostgreSQL
            boolean removed = registryService.deleteById(id);
            if (!removed) {
                log.warn("Project directory deleted from disk, but project record {} was already missing in database", id);
            }

            log.info("Permanently deleted project '{}' (ID: {}) from disk at {} and unregisters from PostgreSQL",
                    project.getName(), id, canonicalPath);
        } finally {
            if (lock != null) {
                lock.unlock();
            }
        }
    }

    public void unregisterProject(String id) {
        deleteProject(id, new DeleteProjectRequest(false));
    }
}
