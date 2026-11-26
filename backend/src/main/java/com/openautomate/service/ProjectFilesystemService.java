package com.openautomate.service;

import tools.jackson.dataformat.yaml.YAMLMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.FilesystemOperationException;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.model.Project;
import com.openautomate.model.ProjectDescriptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.FileSystemUtils;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

@Service
public class ProjectFilesystemService {

    private static final Logger log = LoggerFactory.getLogger(ProjectFilesystemService.class);

    public static final List<String> STANDARD_PROJECT_FOLDERS = List.of(
            "objects",
            "tests",
            "suites",
            "data",
            "keywords",
            "reports",
            "resources",
            ".automate"
    );

    public static final String DESCRIPTOR_FILE_NAME = "automate.yaml";

    private final OpenAutomateProperties properties;
    private final YAMLMapper yamlMapper;
    private final com.openautomate.service.git.GitRepositoryService gitRepositoryService;

    public Path resolveProjectResourceRoot(Path projectDir) {
        if (projectDir == null) {
            throw new IllegalArgumentException("Project directory cannot be null");
        }
        return projectDir.resolve("resources").normalize();
    }

    public ProjectFilesystemService(OpenAutomateProperties properties) {
        this(properties, null);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectFilesystemService(OpenAutomateProperties properties,
                                   com.openautomate.service.git.GitRepositoryService gitRepositoryService) {
        this.properties = properties;
        this.yamlMapper = YAMLMapper.builder().build();
        this.gitRepositoryService = gitRepositoryService;
    }

    /**
     * Resolves and validates the target project path.
     */
    public Path resolveProjectPath(String requestedLocation, String projectName) {
        if (projectName == null || projectName.trim().isEmpty()) {
            throw new ProjectValidationException("Project name cannot be empty");
        }

        // Validate project name doesn't contain path separators or illegal characters
        if (projectName.contains("/") || projectName.contains("\\") || projectName.contains("..") || projectName.contains("\0")) {
            throw new ProjectValidationException("Project name contains illegal path traversal or separator characters");
        }

        Path parentDir;
        if (requestedLocation == null || requestedLocation.trim().isEmpty()) {
            parentDir = properties.getDefaultWorkspacePath();
        } else {
            // Check for path traversal in location string
            if (requestedLocation.contains("\0")) {
                throw new ProjectValidationException("Location contains illegal characters");
            }
            parentDir = Paths.get(requestedLocation.trim()).toAbsolutePath().normalize();
        }

        // Validate allowed workspaces if configured
        validateAllowedLocation(parentDir);

        if (Files.exists(parentDir) && !Files.isDirectory(parentDir)) {
            throw new ProjectValidationException("The specified location is not a directory: " + parentDir);
        }

        Path projectDir = parentDir.resolve(projectName.trim()).normalize();

        // Safety check: ensure projectDir is indeed a direct child of parentDir
        if (projectDir.getParent() == null || !projectDir.getParent().equals(parentDir)) {
            throw new ProjectValidationException("Path traversal attempt detected");
        }

        return projectDir;
    }

    public Path resolveAndValidateProjectPath(String requestedLocation, String projectName) {
        Path projectDir = resolveProjectPath(requestedLocation, projectName);
        Path parentDir = projectDir.getParent();

        // Ensure parent directory exists or can be created
        if (!Files.exists(parentDir)) {
            try {
                Files.createDirectories(parentDir);
            } catch (IOException e) {
                throw new FilesystemOperationException("Failed to create parent workspace directory: " + parentDir, e);
            }
        }

        if (!Files.isDirectory(parentDir)) {
            throw new ProjectValidationException("The specified location is not a directory: " + parentDir);
        }

        if (!Files.isWritable(parentDir)) {
            throw new ProjectValidationException("The specified location is not writable: " + parentDir);
        }

        if (Files.exists(projectDir)) {
            throw new ProjectConflictException("A directory or file already exists at project location: " + projectDir);
        }

        return projectDir;
    }

    /**
     * Initializes project directories and writes automate.yaml.
     * Rolls back on any failure only if the directory was created by this operation.
     */
    public void initializeProjectDirectory(Path projectDir, Project project) {
        initializeProjectDirectory(projectDir, project, com.openautomate.dto.CreateProjectRequest.GitInitOption.INIT_LOCAL, null);
    }

    public void initializeProjectDirectory(Path projectDir, Project project,
                                           com.openautomate.dto.CreateProjectRequest.GitInitOption gitOption,
                                           String initialBranch) {
        log.info("Initializing project directory at {} with gitOption {}", projectDir, gitOption);
        boolean directoryCreatedByUs = false;
        boolean existedBefore = Files.exists(projectDir);
        if (existedBefore) {
            boolean onlyLease = false;
            try (java.util.stream.Stream<Path> stream = Files.list(projectDir)) {
                List<Path> contents = stream.toList();
                onlyLease = contents.size() == 1 &&
                        contents.get(0).getFileName().toString().equals(com.openautomate.model.WorkspaceCreationLease.LEASE_FILENAME);
            } catch (IOException ignored) {}

            if (!onlyLease) {
                throw new ProjectConflictException("A directory or file already exists at project location: " + projectDir);
            }
            directoryCreatedByUs = true;
        }
        boolean success = false;
        try {
            // 1. Create root project directory if not already present
            if (!Files.exists(projectDir)) {
                Files.createDirectories(projectDir);
                directoryCreatedByUs = true;
            }

            // 2. Create standard subdirectories
            for (String folder : STANDARD_PROJECT_FOLDERS) {
                Path subDir = projectDir.resolve(folder);
                Files.createDirectories(subDir);
            }

            // 3. Generate and write automate.yaml descriptor
            ProjectDescriptor descriptor = new ProjectDescriptor(
                    "1.0",
                    project.getName(),
                    project.getDescription(),
                    project.getProjectType().name(),
                    DateTimeFormatter.ISO_INSTANT.format(project.getCreatedAt())
            );

            Path descriptorPath = projectDir.resolve(DESCRIPTOR_FILE_NAME);
            yamlMapper.writeValue(descriptorPath.toFile(), descriptor);

            // 4. Initialize Git repository and create initial commit if requested
            if (gitOption != com.openautomate.dto.CreateProjectRequest.GitInitOption.DEFERRED && gitRepositoryService != null) {
                gitRepositoryService.initRepository(projectDir, project.getName(), initialBranch);
            }

            success = true;
            log.info("Successfully initialized project structure at {}", projectDir);
        } catch (Exception e) {
            log.error("Failed to initialize project directory, rolling back...", e);
            throw new FilesystemOperationException("Failed to initialize project filesystem structure: " + e.getMessage(), e);
        } finally {
            if (!success && directoryCreatedByUs && Files.exists(projectDir)) {
                rollbackDirectory(projectDir);
            }
        }
    }

    /**
     * Reads the automate.yaml descriptor from an existing project directory.
     */
    public ProjectDescriptor readDescriptor(Path projectDir) {
        Path descriptorPath = projectDir.resolve(DESCRIPTOR_FILE_NAME);
        if (!Files.exists(descriptorPath)) {
            return null;
        }

        try {
            return yamlMapper.readValue(descriptorPath.toFile(), ProjectDescriptor.class);
        } catch (Exception e) {
            log.warn("Failed to read descriptor from {}: {}", descriptorPath, e.getMessage());
            return null;
        }
    }

    /**
     * Scans which standard folders exist in the project directory.
     */
    public List<String> getExistingProjectFolders(Path projectDir) {
        List<String> existing = new ArrayList<>();
        if (!Files.exists(projectDir) || !Files.isDirectory(projectDir)) {
            return existing;
        }

        for (String folder : STANDARD_PROJECT_FOLDERS) {
            if (Files.exists(projectDir.resolve(folder))) {
                existing.add(folder);
            }
        }
        return existing;
    }

    /**
     * Checks if project directory exists and is readable.
     */
    public boolean isProjectDirectoryValid(Path projectDir) {
        return Files.exists(projectDir)
                && Files.isDirectory(projectDir)
                && Files.exists(projectDir.resolve(DESCRIPTOR_FILE_NAME));
    }

    public Path validateProjectDirectoryForDeletion(Path projectPath) {
        if (projectPath == null) {
            throw new ProjectValidationException("Project path cannot be null");
        }

        Path canonicalPath = toRealOrNormalized(projectPath);

        // Reject filesystem root
        if (canonicalPath.getParent() == null || canonicalPath.equals(canonicalPath.getRoot())) {
            throw new SecurityException("Cannot delete filesystem root directory: " + canonicalPath);
        }

        // Reject user home
        Path userHome = toRealOrNormalized(Paths.get(System.getProperty("user.home")));
        if (canonicalPath.equals(userHome) || userHome.startsWith(canonicalPath)) {
            throw new SecurityException("Cannot delete user home or parent of user home directory: " + canonicalPath);
        }

        // Reject default workspace root itself
        Path defaultWs = toRealOrNormalized(properties.getDefaultWorkspacePath());
        if (canonicalPath.equals(defaultWs) || defaultWs.startsWith(canonicalPath)) {
            throw new SecurityException("Cannot delete workspace root directory itself or its ancestors: " + canonicalPath);
        }

        // Must be located within allowed workspaces or default workspace
        List<String> allowed = properties.getAllowedWorkspaces();
        boolean insideAllowed = canonicalPath.startsWith(defaultWs);
        if (!insideAllowed && allowed != null && !allowed.isEmpty()) {
            insideAllowed = allowed.stream()
                    .map(p -> toRealOrNormalized(Paths.get(p)))
                    .anyMatch(canonicalPath::startsWith);
        }

        if (!insideAllowed) {
            throw new SecurityException("Cannot delete directory outside allowed workspaces: " + canonicalPath);
        }

        if (!Files.exists(canonicalPath)) {
            throw new ProjectValidationException("Project directory does not exist: " + canonicalPath);
        }
        if (!Files.isDirectory(canonicalPath)) {
            throw new ProjectValidationException("Project path is not a directory: " + canonicalPath);
        }

        return canonicalPath;
    }

    private Path toRealOrNormalized(Path path) {
        if (path == null) return null;
        Path normalized = path.toAbsolutePath().normalize();
        Path probe = normalized;
        java.util.Deque<Path> missingSegments = new java.util.ArrayDeque<>();
        while (probe != null && !Files.exists(probe)) {
            Path fileName = probe.getFileName();
            if (fileName != null) {
                missingSegments.addFirst(fileName);
            }
            probe = probe.getParent();
        }
        if (probe != null) {
            try {
                Path resolved = probe.toRealPath();
                for (Path segment : missingSegments) {
                    resolved = resolved.resolve(segment);
                }
                return resolved;
            } catch (IOException ignored) {
                // Fall back to normalized path below
            }
        }
        return normalized;
    }

    public void deleteProjectDirectory(Path projectPath) {
        Path validated = validateProjectDirectoryForDeletion(projectPath);
        try {
            if (Files.exists(validated)) {
                boolean deleted = FileSystemUtils.deleteRecursively(validated.toFile());
                if (!deleted || Files.exists(validated)) {
                    throw new FilesystemOperationException("Failed to completely delete project directory from disk: " + validated);
                }
            }
            log.info("Permanently deleted project directory from disk: {}", validated);
        } catch (Exception e) {
            throw (e instanceof RuntimeException) ? (RuntimeException) e : new FilesystemOperationException("Failed to delete project directory " + validated + ": " + e.getMessage(), e);
        }
    }

    public Path getDefaultWorkspacePath() {
        return properties.getDefaultWorkspacePath();
    }

    private void validateAllowedLocation(Path location) {
        List<String> allowed = properties.getAllowedWorkspaces();
        if (allowed == null || allowed.isEmpty()) {
            return;
        }

        boolean isAllowed = allowed.stream()
                .map(p -> Paths.get(p).toAbsolutePath().normalize())
                .anyMatch(location::startsWith);

        if (!isAllowed) {
            // Also allow the configured default workspace itself
            Path defaultWs = properties.getDefaultWorkspacePath();
            if (!location.startsWith(defaultWs)) {
                throw new ProjectValidationException("Location " + location + " is outside the allowed workspace directories");
            }
        }
    }

    private void rollbackDirectory(Path directory) {
        try (Stream<Path> walk = Files.walk(directory)) {
            walk.sorted(Comparator.reverseOrder())
                    .map(Path::toFile)
                    .forEach(File::delete);
            log.info("Rolled back project directory: {}", directory);
        } catch (Exception ex) {
            log.error("Failed to cleanly roll back directory: {}", directory, ex);
        }
    }
}
