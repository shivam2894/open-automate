package com.openautomate.service;

import tools.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.dto.GitHeadComparisonResult;
import com.openautomate.dto.GitImportRequest;
import com.openautomate.dto.InspectDestinationRequest;
import com.openautomate.dto.InspectDestinationResponse;
import com.openautomate.dto.ProjectSummaryResponse;
import com.openautomate.dto.RegisterExistingProjectRequest;
import com.openautomate.dto.git.SaveGitCredentialsRequest;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectDescriptor;
import com.openautomate.model.ProjectType;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.ProjectGitCredentialService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

@Service
public class ProjectImportService {

    private static final Logger log = LoggerFactory.getLogger(ProjectImportService.class);

    private static final long MAX_ZIP_UNCOMPRESSED_SIZE_BYTES = 250L * 1024 * 1024; // 250 MB
    private static final int MAX_ZIP_ENTRY_COUNT = 5000;

    private final ProjectFilesystemService filesystemService;
    private final ProjectRegistryService registryService;
    private final GitRepositoryService gitRepositoryService;
    private final ProjectGitCredentialService credentialService;
    private final com.openautomate.service.auth.ProjectSecurityService securityService;
    private final YAMLMapper yamlMapper = YAMLMapper.builder().build();

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectImportService(ProjectFilesystemService filesystemService,
                                ProjectRegistryService registryService,
                                GitRepositoryService gitRepositoryService,
                                ProjectGitCredentialService credentialService,
                                com.openautomate.service.auth.ProjectSecurityService securityService) {
        this.filesystemService = java.util.Objects.requireNonNull(filesystemService, "ProjectFilesystemService must not be null");
        this.registryService = java.util.Objects.requireNonNull(registryService, "ProjectRegistryService must not be null");
        this.gitRepositoryService = gitRepositoryService;
        this.credentialService = credentialService;
        this.securityService = java.util.Objects.requireNonNull(securityService, "ProjectSecurityService must not be null");
    }

    /**
     * Imports an existing project from a Git repository URL.
     * Clones the repository into a new managed project directory, validates structure,
     * and registers the project.
     */
    public ProjectSummaryResponse importFromGit(GitImportRequest request) {
        // Enforce server-side authoritative authenticated active user up-front
        com.openautomate.repository.entity.UserEntity currentUser = securityService.getCurrentUser();
        UUID ownerId = currentUser.getId();

        String trimmedName = request.getName().trim();

        // Check if project name already exists in registry
        if (registryService.findByName(trimmedName).isPresent()) {
            throw new ProjectConflictException("A project named '" + trimmedName + "' is already registered in OpenAutomate");
        }

        Path projectPath;
        boolean directoryCreatedByUs = false;

        if (request.isReuseExisting()) {
            projectPath = filesystemService.resolveProjectPath(request.getLocation(), trimmedName);
            if (!Files.exists(projectPath)) {
                throw new ProjectValidationException("Target directory does not exist to reuse: " + projectPath);
            }
            if (!Files.isDirectory(projectPath)) {
                throw new ProjectValidationException("Target location is not a directory: " + projectPath);
            }
            if (registryService.findByPath(projectPath.toString()).isPresent()) {
                throw new ProjectConflictException("A project at path '" + projectPath + "' is already registered in OpenAutomate");
            }
            directoryCreatedByUs = false;
        } else if (request.isOverwriteExisting()) {
            projectPath = filesystemService.resolveProjectPath(request.getLocation(), trimmedName);
            if (registryService.findByPath(projectPath.toString()).isPresent()) {
                throw new ProjectConflictException("A project at path '" + projectPath + "' is already registered in OpenAutomate");
            }
            if (Files.exists(projectPath)) {
                log.info("Deleting existing unregistered project directory before Git clone: {}", projectPath);
                filesystemService.deleteProjectDirectory(projectPath);
            }
            Path parentDir = projectPath.getParent();
            if (parentDir != null) {
                if (!Files.exists(parentDir)) {
                    try {
                        Files.createDirectories(parentDir);
                    } catch (IOException e) {
                        throw new FilesystemOperationException("Failed to create parent workspace directory: " + parentDir, e);
                    }
                }
                if (!Files.isDirectory(parentDir) || !Files.isWritable(parentDir)) {
                    throw new ProjectValidationException("The destination workspace location is not writable: " + parentDir);
                }
            }
            directoryCreatedByUs = true;
        } else {
            // Resolve and validate target path
            projectPath = filesystemService.resolveAndValidateProjectPath(request.getLocation(), trimmedName);
            if (registryService.findByPath(projectPath.toString()).isPresent()) {
                throw new ProjectConflictException("A project at path '" + projectPath + "' is already registered in OpenAutomate");
            }
            if (Files.exists(projectPath)) {
                throw new ProjectConflictException("Target directory already exists at: " + projectPath);
            }
            directoryCreatedByUs = true;
        }

        boolean success = false;
        try {
            if (!request.isReuseExisting()) {
                // 1. Clone repository via JGit
                gitRepositoryService.cloneRepository(
                        projectPath,
                        request.getRemoteUrl().trim(),
                        request.getBranchOrTag(),
                        request.getUsername(),
                        request.getToken()
                );
            }

            // 2. Validate OpenAutomate project structure or create baseline descriptor
            Path descriptorPath = projectPath.resolve(ProjectFilesystemService.DESCRIPTOR_FILE_NAME);
            String projectDescription = request.isReuseExisting() ? "Existing local project" : "Imported from Git repository";
            ProjectType projectType = ProjectType.WEB;
            if (Files.exists(descriptorPath)) {
                try {
                    ProjectDescriptor desc = yamlMapper.readValue(descriptorPath.toFile(), ProjectDescriptor.class);
                    if (desc.getDescription() != null && !desc.getDescription().isBlank()) {
                        projectDescription = desc.getDescription();
                    }
                    if (desc.getProjectType() != null) {
                        try {
                            projectType = ProjectType.valueOf(desc.getProjectType().toUpperCase());
                        } catch (Exception ignored) {}
                    }
                } catch (Exception ex) {
                    log.warn("Existing automate.yaml in cloned repo could not be parsed, keeping defaults: {}", ex.getMessage());
                }
            } else {
                log.info("automate.yaml missing from repository, generating baseline descriptor...");
                ProjectDescriptor descriptor = new ProjectDescriptor(
                        "1.0",
                        trimmedName,
                        "Imported from Git: " + request.getRemoteUrl(),
                        projectType.name(),
                        DateTimeFormatter.ISO_INSTANT.format(Instant.now())
                );
                yamlMapper.writeValue(descriptorPath.toFile(), descriptor);
            }

            // Ensure standard folders exist
            for (String folder : ProjectFilesystemService.STANDARD_PROJECT_FOLDERS) {
                Path subDir = projectPath.resolve(folder);
                if (!Files.exists(subDir)) {
                    Files.createDirectories(subDir);
                }
            }

            // 3. Register project
            String projectId = UUID.randomUUID().toString();
            Instant now = Instant.now();
            Project project = new Project(
                    projectId,
                    trimmedName,
                    projectDescription,
                    projectType,
                    projectPath.toString(),
                    now,
                    now,
                    ownerId,
                    ownerId.toString()
            );
            registryService.save(project);

            // 4. Save credentials if user opted in
            if (request.isSaveCredentials() && request.getToken() != null && !request.getToken().isBlank()) {
                credentialService.saveCredentials(projectId, new SaveGitCredentialsRequest("TOKEN", request.getUsername(), request.getToken().trim()));
            }

            success = true;
            log.info("Successfully imported project '{}' from Git into {}", trimmedName, projectPath);
            return ProjectSummaryResponse.from(project);
        } catch (Exception e) {
            log.error("Failed to import project from Git, cleaning up directory {}: {}", projectPath, e.getMessage(), e);
            throw (e instanceof RuntimeException) ? (RuntimeException) e : new FilesystemOperationException("Failed to import project: " + e.getMessage(), e);
        } finally {
            if (!success && directoryCreatedByUs && Files.exists(projectPath)) {
                FileSystemUtils.deleteRecursively(projectPath.toFile());
            }
        }
    }

    /**
     * Imports an existing project from an uploaded ZIP archive with strict Zip Slip protection.
     */
    public ProjectSummaryResponse importFromZip(MultipartFile file, String name, String location) {
        // Enforce server-side authoritative authenticated active user up-front
        com.openautomate.repository.entity.UserEntity currentUser = securityService.getCurrentUser();
        UUID ownerId = currentUser.getId();

        if (file == null || file.isEmpty()) {
            throw new ProjectValidationException("ZIP file must not be empty");
        }
        String trimmedName = name != null ? name.trim() : "";
        if (trimmedName.isBlank()) {
            throw new ProjectValidationException("Project name is required");
        }

        // Check registry collisions
        if (registryService.findByName(trimmedName).isPresent()) {
            throw new ProjectConflictException("A project named '" + trimmedName + "' is already registered in OpenAutomate");
        }

        Path projectPath = filesystemService.resolveAndValidateProjectPath(location, trimmedName);
        if (registryService.findByPath(projectPath.toString()).isPresent()) {
            throw new ProjectConflictException("A project at path '" + projectPath + "' is already registered in OpenAutomate");
        }

        if (Files.exists(projectPath)) {
            throw new ProjectConflictException("Target directory already exists at: " + projectPath);
        }

        boolean success = false;
        boolean directoryCreatedByUs = false;
        try {
            directoryCreatedByUs = !Files.exists(projectPath);
            Files.createDirectories(projectPath);

            // Unzip with security checks (Zip Slip defense, size and entry limits)
            long totalBytesRead = 0;
            int totalEntries = 0;

            try (InputStream is = file.getInputStream();
                 ZipInputStream zipIn = new ZipInputStream(is)) {
                ZipEntry entry;
                while ((entry = zipIn.getNextEntry()) != null) {
                    totalEntries++;
                    if (totalEntries > MAX_ZIP_ENTRY_COUNT) {
                        throw new ProjectValidationException("ZIP archive exceeds maximum allowed entry count of " + MAX_ZIP_ENTRY_COUNT);
                    }

                    // Zip Slip validation: target path must normalize to within projectPath
                    Path resolvedEntryPath = projectPath.resolve(entry.getName()).normalize();
                    if (!resolvedEntryPath.startsWith(projectPath)) {
                        throw new SecurityException("Zip Slip attack detected: illegal entry path '" + entry.getName() + "'");
                    }

                    if (Files.isSymbolicLink(resolvedEntryPath)) {
                        throw new SecurityException("Symbolic links not permitted in project ZIP archive: " + entry.getName());
                    }

                    if (entry.isDirectory()) {
                        Files.createDirectories(resolvedEntryPath);
                    } else {
                        Path parent = resolvedEntryPath.getParent();
                        if (parent != null) {
                            if (Files.isSymbolicLink(parent)) {
                                throw new SecurityException("Symbolic link parent directories not permitted in project ZIP archive: " + entry.getName());
                            }
                            if (!Files.exists(parent)) {
                                Files.createDirectories(parent);
                            }
                        }

                        // Read bytes counting towards uncompressed size limit
                        byte[] buffer = new byte[8192];
                        int bytesRead;
                        try (var os = Files.newOutputStream(resolvedEntryPath)) {
                            while ((bytesRead = zipIn.read(buffer)) != -1) {
                                totalBytesRead += bytesRead;
                                if (totalBytesRead > MAX_ZIP_UNCOMPRESSED_SIZE_BYTES) {
                                    throw new ProjectValidationException("ZIP archive exceeds maximum allowed uncompressed size of 250MB");
                                }
                                os.write(buffer, 0, bytesRead);
                            }
                        }
                    }
                    zipIn.closeEntry();
                }
            }

            // If .git folder was preserved, use it. Otherwise initialize local Git repo
            if (!gitRepositoryService.isRepositoryInitialized(projectPath)) {
                gitRepositoryService.initRepository(projectPath, trimmedName);
            }

            // Ensure descriptor exists
            Path descriptorPath = projectPath.resolve(ProjectFilesystemService.DESCRIPTOR_FILE_NAME);
            String projectDescription = "Imported from ZIP archive";
            ProjectType projectType = ProjectType.WEB;
            if (Files.exists(descriptorPath)) {
                try {
                    ProjectDescriptor desc = yamlMapper.readValue(descriptorPath.toFile(), ProjectDescriptor.class);
                    if (desc.getDescription() != null && !desc.getDescription().isBlank()) {
                        projectDescription = desc.getDescription();
                    }
                    if (desc.getProjectType() != null) {
                        try {
                            projectType = ProjectType.valueOf(desc.getProjectType().toUpperCase());
                        } catch (Exception ignored) {}
                    }
                } catch (Exception ex) {
                    log.warn("Existing automate.yaml in ZIP could not be parsed, keeping defaults: {}", ex.getMessage());
                }
            } else {
                ProjectDescriptor descriptor = new ProjectDescriptor(
                        "1.0",
                        trimmedName,
                        "Imported from ZIP archive",
                        projectType.name(),
                        DateTimeFormatter.ISO_INSTANT.format(Instant.now())
                );
                yamlMapper.writeValue(descriptorPath.toFile(), descriptor);
            }

            // Ensure standard folders exist
            for (String folder : ProjectFilesystemService.STANDARD_PROJECT_FOLDERS) {
                Path subDir = projectPath.resolve(folder);
                if (!Files.exists(subDir)) {
                    Files.createDirectories(subDir);
                }
            }

            // Register project
            String projectId = UUID.randomUUID().toString();
            Instant now = Instant.now();
            Project project = new Project(
                    projectId,
                    trimmedName,
                    projectDescription,
                    projectType,
                    projectPath.toString(),
                    now,
                    now,
                    ownerId
            );
            registryService.save(project);

            success = true;
            log.info("Successfully imported project '{}' from ZIP archive into {}", trimmedName, projectPath);
            return ProjectSummaryResponse.from(project);
        } catch (Exception e) {
            log.error("Failed to import project from ZIP, rolling back directory {}: {}", projectPath, e.getMessage(), e);
            throw (e instanceof RuntimeException) ? (RuntimeException) e : new FilesystemOperationException("Failed to import project from ZIP: " + e.getMessage(), e);
        } finally {
            if (!success && directoryCreatedByUs && Files.exists(projectPath)) {
                FileSystemUtils.deleteRecursively(projectPath.toFile());
            }
        }
    }

    /**
     * Inspects a potential destination directory before import, checking existence,
     * registration status, project validity, Git repository presence, and comparing
     * local HEAD with the remote repository HEAD commit.
     */
    public InspectDestinationResponse inspectDestination(InspectDestinationRequest request) {
        // Enforce authenticated active user
        securityService.getCurrentUser();
        String trimmedName = request.getName() != null ? request.getName().trim() : "";
        if (trimmedName.isBlank()) {
            throw new ProjectValidationException("Project name is required for inspection");
        }

        Path projectPath = filesystemService.resolveProjectPath(request.getLocation(), trimmedName);
        boolean exists = Files.exists(projectPath);
        boolean registered = false;
        String registeredId = null;
        String registeredName = null;
        boolean validProject = false;
        boolean isGit = false;
        String description = null;
        GitHeadComparisonResult comparison = null;

        Optional<Project> regOpt = registryService.findByPath(projectPath.toString());
        if (regOpt.isPresent()) {
            registered = true;
            registeredId = regOpt.get().getId();
            registeredName = regOpt.get().getName();
            description = regOpt.get().getDescription();
        }

        if (exists) {
            validProject = filesystemService.isProjectDirectoryValid(projectPath);
            isGit = gitRepositoryService.isRepositoryInitialized(projectPath);

            if (description == null) {
                ProjectDescriptor desc = filesystemService.readDescriptor(projectPath);
                if (desc != null) {
                    description = desc.getDescription();
                }
            }

            if (isGit && request.getRemoteUrl() != null && !request.getRemoteUrl().isBlank()) {
                comparison = gitRepositoryService.compareRemoteAndLocalHead(
                        projectPath,
                        request.getRemoteUrl().trim(),
                        request.getBranchOrTag(),
                        request.getUsername(),
                        request.getToken()
                );
            } else if (!isGit) {
                comparison = GitHeadComparisonResult.notGit("Existing directory is not a Git repository.");
            }
        }

        return new InspectDestinationResponse(
                projectPath.toString(),
                exists,
                registered,
                registeredId,
                registeredName,
                validProject,
                isGit,
                description,
                comparison
        );
    }

    /**
     * Registers an existing project directory without cloning or clobbering its files.
     */
    public ProjectSummaryResponse registerExistingProject(RegisterExistingProjectRequest request) {
        // Enforce server-side authoritative authenticated active user up-front
        com.openautomate.repository.entity.UserEntity currentUser = securityService.getCurrentUser();
        UUID ownerId = currentUser.getId();

        if (request.getPath() == null || request.getPath().trim().isBlank()) {
            throw new ProjectValidationException("Project path cannot be empty");
        }
        Path projectPath = Paths.get(request.getPath().trim()).toAbsolutePath().normalize();
        if (!Files.exists(projectPath) || !Files.isDirectory(projectPath)) {
            throw new ProjectValidationException("Project directory does not exist or is not a directory: " + projectPath);
        }

        // Check if already registered
        if (registryService.findByPath(projectPath.toString()).isPresent()) {
            throw new ProjectConflictException("A project at path '" + projectPath + "' is already registered in OpenAutomate");
        }

        String projectName = request.getName() != null && !request.getName().trim().isBlank()
                ? request.getName().trim()
                : null;
        String projectDescription = request.getDescription();
        ProjectType projectType = ProjectType.WEB;

        Path descriptorPath = projectPath.resolve(ProjectFilesystemService.DESCRIPTOR_FILE_NAME);
        if (Files.exists(descriptorPath)) {
            try {
                ProjectDescriptor desc = yamlMapper.readValue(descriptorPath.toFile(), ProjectDescriptor.class);
                if (projectName == null && desc.getName() != null && !desc.getName().isBlank()) {
                    projectName = desc.getName().trim();
                }
                if (projectDescription == null && desc.getDescription() != null && !desc.getDescription().isBlank()) {
                    projectDescription = desc.getDescription();
                }
                if (desc.getProjectType() != null) {
                    try {
                        projectType = ProjectType.valueOf(desc.getProjectType().toUpperCase());
                    } catch (Exception ignored) {}
                }
            } catch (Exception ex) {
                log.warn("Could not parse existing automate.yaml, using defaults: {}", ex.getMessage());
            }
        }

        if (projectName == null || projectName.isBlank()) {
            projectName = projectPath.getFileName().toString();
        }

        if (registryService.findByName(projectName).isPresent()) {
            throw new ProjectConflictException("A project named '" + projectName + "' is already registered in OpenAutomate");
        }

        if (!Files.exists(descriptorPath)) {
            ProjectDescriptor descriptor = new ProjectDescriptor(
                    "1.0",
                    projectName,
                    projectDescription != null ? projectDescription : "Existing project registered into OpenAutomate",
                    projectType.name(),
                    DateTimeFormatter.ISO_INSTANT.format(Instant.now())
            );
            try {
                yamlMapper.writeValue(descriptorPath.toFile(), descriptor);
            } catch (Exception e) {
                throw new FilesystemOperationException("Failed to write descriptor to existing project: " + e.getMessage(), e);
            }
        }

        // Ensure standard folders exist
        for (String folder : ProjectFilesystemService.STANDARD_PROJECT_FOLDERS) {
            Path subDir = projectPath.resolve(folder);
            if (!Files.exists(subDir)) {
                try {
                    Files.createDirectories(subDir);
                } catch (Exception ignored) {}
            }
        }

        String projectId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Project project = new Project(
                projectId,
                projectName,
                projectDescription != null ? projectDescription : "Existing local project",
                projectType,
                projectPath.toString(),
                now,
                now,
                ownerId
        );
        registryService.save(project);
        log.info("Successfully registered existing project '{}' (ID: {}) at {}", projectName, projectId, projectPath);
        return ProjectSummaryResponse.from(project);
    }
}
