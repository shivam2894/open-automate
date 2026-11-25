package com.openautomate.service;

import com.openautomate.dto.ProjectResourceDto;
import com.openautomate.exception.ProjectValidationException;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.ResourceSecurityException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import java.util.stream.Stream;

/**
 * Service managing project test assets and dummy upload files in <projectRoot>/resources/.
 */
@Service
public class ProjectResourceService {

    private static final Logger log = LoggerFactory.getLogger(ProjectResourceService.class);

    private final ProjectRegistryService registryService;
    private final ProjectResourcePathValidator pathValidator;

    public ProjectResourceService(ProjectRegistryService registryService,
                                  @org.springframework.beans.factory.annotation.Autowired(required = false)
                                  ProjectResourcePathValidator pathValidator) {
        this.registryService = java.util.Objects.requireNonNull(registryService, "ProjectRegistryService must not be null");
        this.pathValidator = pathValidator != null ? pathValidator : new ProjectResourcePathValidator();
    }

    /**
     * Lists all resource files located within <projectDir>/resources/.
     */
    public List<ProjectResourceDto> listResources(String projectId) {
        Path resourceRoot = registryService.resolveResourceRoot(projectId);
        if (Files.notExists(resourceRoot)) {
            try {
                Files.createDirectories(resourceRoot);
            } catch (IOException e) {
                log.warn("Failed to create resources root directory: {}", resourceRoot, e);
                return Collections.emptyList();
            }
        }

        List<ProjectResourceDto> results = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(resourceRoot)) {
            stream.filter(Files::isRegularFile)
                  .forEach(filePath -> {
                      String fileName = filePath.getFileName().toString();
                      if (fileName.startsWith(".")) {
                          return; // Skip hidden / OS metadata files
                      }
                      Path relative = resourceRoot.relativize(filePath);
                      String relPathStr = relative.toString().replace('\\', '/');

                      try {
                          BasicFileAttributes attrs = Files.readAttributes(filePath, BasicFileAttributes.class);
                          long size = attrs.size();
                          Instant lastModified = attrs.lastModifiedTime().toInstant();
                          String ext = extractExtension(fileName);
                          results.add(new ProjectResourceDto(fileName, relPathStr, size, lastModified, ext));
                      } catch (IOException ex) {
                          log.warn("Failed to read file attributes for: {}", filePath, ex);
                      }
                  });
        } catch (IOException e) {
            log.error("Failed to list project resources for project: {}", projectId, e);
            throw new RuntimeException("Failed to scan project resources directory: " + e.getMessage(), e);
        }

        results.sort(Comparator.comparing(ProjectResourceDto::getRelativePath, String.CASE_INSENSITIVE_ORDER));
        return results;
    }

    /**
     * Uploads a dummy / test asset file into the project's resources directory.
     */
    public ProjectResourceDto uploadResource(String projectId, MultipartFile file, String subpath) {
        if (file == null || file.isEmpty()) {
            throw new ProjectValidationException("Cannot upload an empty file");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new ProjectValidationException("Filename must not be blank");
        }

        // Clean filename of path traversal characters
        String cleanFileName = Paths.get(originalFilename).getFileName().toString();
        if (cleanFileName.startsWith(".")) {
            cleanFileName = cleanFileName.replaceFirst("^\\.+", "file_");
        }

        String targetRelativePath;
        if (subpath != null && !subpath.isBlank()) {
            String cleanSubpath = subpath.trim().replace('\\', '/').replaceAll("^/+", "").replaceAll("/+$", "");
            targetRelativePath = cleanSubpath + "/" + cleanFileName;
        } else {
            targetRelativePath = cleanFileName;
        }

        // Validate relative path against traversal, null bytes, etc.
        pathValidator.validateRelativeReference(targetRelativePath);

        Path resourceRoot = registryService.resolveResourceRoot(projectId);
        try {
            Files.createDirectories(resourceRoot);
        } catch (IOException e) {
            throw new RuntimeException("Could not create project resources root: " + e.getMessage(), e);
        }

        Path destinationFile = resourceRoot.resolve(targetRelativePath).normalize();
        if (!destinationFile.startsWith(resourceRoot.normalize())) {
            throw new ResourceSecurityException("Target path escapes project resources root: " + targetRelativePath,
                    targetRelativePath, "ESCAPE_ROOT");
        }

        try {
            Path parentDir = destinationFile.getParent();
            if (parentDir != null && Files.notExists(parentDir)) {
                Files.createDirectories(parentDir);
            }

            try (InputStream in = file.getInputStream()) {
                Files.copy(in, destinationFile, StandardCopyOption.REPLACE_EXISTING);
            }

            long size = Files.size(destinationFile);
            Instant lastModified = Files.getLastModifiedTime(destinationFile).toInstant();
            String relPathStr = resourceRoot.relativize(destinationFile).toString().replace('\\', '/');
            String ext = extractExtension(cleanFileName);

            log.info("Uploaded project resource '{}' ({} bytes) for project {}", relPathStr, size, projectId);
            return new ProjectResourceDto(cleanFileName, relPathStr, size, lastModified, ext);
        } catch (IOException e) {
            log.error("Failed to save project resource: {}", destinationFile, e);
            throw new RuntimeException("Failed to save resource file: " + e.getMessage(), e);
        }
    }

    /**
     * Deletes a resource file from <projectDir>/resources/.
     */
    public void deleteResource(String projectId, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new ProjectValidationException("Resource path must not be blank");
        }

        pathValidator.validateRelativeReference(relativePath);

        Path resourceRoot = registryService.resolveResourceRoot(projectId);
        Path targetFile = resourceRoot.resolve(relativePath).normalize();

        if (!targetFile.startsWith(resourceRoot.normalize())) {
            throw new ResourceSecurityException("Target path escapes project resources root: " + relativePath,
                    relativePath, "ESCAPE_ROOT");
        }

        if (Files.notExists(targetFile)) {
            throw new ProjectValidationException("Resource file does not exist: " + relativePath);
        }

        try {
            Files.delete(targetFile);
            log.info("Deleted project resource '{}' for project {}", relativePath, projectId);
        } catch (IOException e) {
            log.error("Failed to delete project resource: {}", targetFile, e);
            throw new RuntimeException("Failed to delete resource file: " + e.getMessage(), e);
        }
    }

    /**
     * Retrieves a resource file for downloading.
     */
    public Resource getResourceFile(String projectId, String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new ProjectValidationException("Resource path must not be blank");
        }

        pathValidator.validateRelativeReference(relativePath);

        Path resourceRoot = registryService.resolveResourceRoot(projectId);
        Path targetFile = resourceRoot.resolve(relativePath).normalize();

        if (!targetFile.startsWith(resourceRoot.normalize())) {
            throw new ResourceSecurityException("Target path escapes project resources root: " + relativePath,
                    relativePath, "ESCAPE_ROOT");
        }

        if (Files.notExists(targetFile) || !Files.isRegularFile(targetFile)) {
            throw new ProjectValidationException("Resource file does not exist: " + relativePath);
        }

        return new FileSystemResource(targetFile);
    }

    private String extractExtension(String fileName) {
        int dotIdx = fileName.lastIndexOf('.');
        if (dotIdx > 0 && dotIdx < fileName.length() - 1) {
            return fileName.substring(dotIdx + 1).toLowerCase(Locale.ROOT);
        }
        return "";
    }
}
