package com.openautomate.service.trace;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.trace.ImportedTraceDto;
import com.openautomate.dto.trace.RenameTraceRequest;
import com.openautomate.dto.trace.TraceValidationResult;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.exception.TraceNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.ImportedTraceJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ImportedTraceEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.storage.ArtifactStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Service managing external Playwright trace lifecycle:
 * secure multipart ingestion, checksum deduplication, managed storage isolation,
 * metadata extraction, audit logging, renaming, streaming, and deletion.
 */
@Service
public class ImportedTraceService {

    private static final Logger log = LoggerFactory.getLogger(ImportedTraceService.class);
    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._\\-\\s()]+$");

    private final ImportedTraceJpaRepository traceRepository;
    private final ProjectJpaRepository projectRepository;
    private final ProjectRegistryService projectRegistryService;
    private final ProjectSecurityService projectSecurityService;
    private final ArtifactStorageService artifactStorageService;
    private final GitRepositoryService gitRepositoryService;
    private final PlaywrightTraceArchiveValidator archiveValidator;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public ImportedTraceService(ImportedTraceJpaRepository traceRepository,
                                ProjectJpaRepository projectRepository,
                                ProjectRegistryService projectRegistryService,
                                ProjectSecurityService projectSecurityService,
                                ArtifactStorageService artifactStorageService,
                                GitRepositoryService gitRepositoryService,
                                PlaywrightTraceArchiveValidator archiveValidator,
                                @Autowired(required = false) SecurityAuditService securityAuditService) {
        this.traceRepository = traceRepository;
        this.projectRepository = projectRepository;
        this.projectRegistryService = projectRegistryService;
        this.projectSecurityService = projectSecurityService;
        this.artifactStorageService = artifactStorageService;
        this.gitRepositoryService = gitRepositoryService;
        this.archiveValidator = archiveValidator;
        this.securityAuditService = securityAuditService;
    }

    /**
     * Uploads and validates an external Playwright trace ZIP file.
     */
    public ImportedTraceDto importTrace(String projectId, MultipartFile file) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        UUID userId = projectSecurityService.getCurrentUserId();

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        ProjectEntity projectEntity = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Trace archive file must not be empty");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.trim().isBlank()) {
            originalFilename = "external-trace.zip";
        }
        originalFilename = originalFilename.trim();

        if (originalFilename.contains("/") || originalFilename.contains("\\") || originalFilename.contains("..")) {
            throw new IllegalArgumentException("Invalid filename: path traversal characters not permitted");
        }
        if (!SAFE_FILENAME_PATTERN.matcher(originalFilename).matches()) {
            throw new IllegalArgumentException("Filename contains unsupported characters");
        }

        // Must be a .zip file
        if (!originalFilename.toLowerCase().endsWith(".zip")) {
            throw new IllegalArgumentException("Only .zip Playwright trace archives are supported");
        }

        Path projectPath = Paths.get(project.getPath());
        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();

        Path tempFile = null;
        try {
            // Stage to temp file while computing SHA-256
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            tempFile = Files.createTempFile("openautomate_trace_import_", ".zip");

            try (InputStream in = file.getInputStream();
                 DigestInputStream dis = new DigestInputStream(in, digest)) {
                Files.copy(dis, tempFile, StandardCopyOption.REPLACE_EXISTING);
            }

            byte[] hashBytes = digest.digest();
            StringBuilder hexString = new StringBuilder();
            for (byte b : hashBytes) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            String sha256 = hexString.toString();

            // Duplicate detection within project
            Optional<ImportedTraceEntity> existingDuplicate = traceRepository.findByProjectIdAndSha256Hash(projectId, sha256);
            if (existingDuplicate.isPresent()) {
                ImportedTraceEntity dup = existingDuplicate.get();
                log.info("Duplicate trace detected in project {} with SHA-256 {}: ID={}", projectId, sha256, dup.getId());
                return toDto(dup, projectId);
            }

            // Validate ZIP archive structure & limits
            TraceValidationResult valResult = archiveValidator.validateArchive(tempFile);
            if (!valResult.isValid()) {
                throw new IllegalArgumentException("Invalid Playwright trace: " + valResult.getErrorMessage());
            }

            // Save to managed storage under traces/imported/<traceId>/<safeFilename>
            String traceId = "trace-" + UUID.randomUUID().toString().substring(0, 12);
            String relativeKey = "traces/imported/" + traceId + "/" + originalFilename;

            try (InputStream uploadStream = Files.newInputStream(tempFile)) {
                artifactStorageService.storeExecutionArtifact(
                        projectPath,
                        projectId,
                        "imported-traces",
                        relativeKey,
                        uploadStream
                );
            }

            // Persist Entity
            ImportedTraceEntity entity = new ImportedTraceEntity();
            entity.setId(traceId);
            entity.setProject(projectEntity);
            entity.setName(stripZipExtension(originalFilename));
            entity.setOriginalFilename(originalFilename);
            entity.setStoragePath(relativeKey);
            entity.setSizeBytes(file.getSize());
            entity.setSha256Hash(sha256);
            entity.setValidationStatus("READY");
            entity.setBrowserName(valResult.getBrowserName());
            entity.setBrowserVersion(valResult.getBrowserVersion());
            entity.setTraceDurationMs(valResult.getDurationMs());
            entity.setMetadata(objectMapper.writeValueAsString(valResult.getDetails() != null ? valResult.getDetails() : Map.of()));
            entity.setCreatedAt(Instant.now());
            entity.setUpdatedAt(Instant.now());
            entity.setCreatedByUserId(userId);
            entity.setUpdatedByUserId(userId);

            ImportedTraceEntity saved = traceRepository.save(entity);

            if (securityAuditService != null) {
                securityAuditService.recordProjectAuditEvent("TRACE_IMPORTED", userId, null, projectId,
                        Map.of("traceId", traceId, "filename", originalFilename, "sizeBytes", file.getSize(), "sha256", sha256));
            }

            log.info("Successfully imported external Playwright trace '{}' (ID: {}) for project {}",
                    originalFilename, traceId, projectId);

            return toDto(saved, projectId);

        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            log.error("Failed to import trace archive for project {}: {}", projectId, ex.getMessage(), ex);
            throw new RuntimeException("Failed to process uploaded trace archive: " + ex.getMessage(), ex);
        } finally {
            if (tempFile != null) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (Exception ignored) {}
            }
            lock.unlock();
        }
    }

    /**
     * Lists all imported traces for a project.
     */
    @Transactional(readOnly = true)
    public List<ImportedTraceDto> listTraces(String projectId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        return traceRepository.findByProjectIdOrderByCreatedAtDesc(projectId).stream()
                .map(e -> toDto(e, projectId))
                .collect(Collectors.toList());
    }

    /**
     * Retrieves metadata for a single imported trace.
     */
    @Transactional(readOnly = true)
    public ImportedTraceDto getTrace(String projectId, String traceId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        ImportedTraceEntity entity = traceRepository.findByIdAndProjectId(traceId, projectId)
                .orElseThrow(() -> new TraceNotFoundException(projectId, traceId));
        return toDto(entity, projectId);
    }

    /**
     * Renames an imported trace display name.
     */
    @Transactional
    public ImportedTraceDto renameTrace(String projectId, String traceId, RenameTraceRequest request) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        UUID userId = projectSecurityService.getCurrentUserId();

        ImportedTraceEntity entity = traceRepository.findByIdAndProjectId(traceId, projectId)
                .orElseThrow(() -> new TraceNotFoundException(projectId, traceId));

        String oldName = entity.getName();
        entity.setName(request.getName().trim());
        entity.setUpdatedAt(Instant.now());
        entity.setUpdatedByUserId(userId);
        ImportedTraceEntity saved = traceRepository.save(entity);

        if (securityAuditService != null) {
            securityAuditService.recordProjectAuditEvent("TRACE_RENAMED", userId, null, projectId,
                    Map.of("traceId", traceId, "oldName", oldName, "newName", request.getName()));
        }

        return toDto(saved, projectId);
    }

    /**
     * Streams or downloads the trace ZIP archive.
     */
    @Transactional(readOnly = true)
    public Resource loadTraceResource(String projectId, String traceId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);

        ImportedTraceEntity entity = traceRepository.findByIdAndProjectId(traceId, projectId)
                .orElseThrow(() -> new TraceNotFoundException(projectId, traceId));

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        Resource resource = artifactStorageService.loadExecutionArtifact(
                projectPath,
                projectId,
                "imported-traces",
                entity.getStoragePath()
        );

        if (resource == null || !resource.exists()) {
            throw new TraceNotFoundException("Trace archive content not found in managed storage for ID: " + traceId);
        }

        return resource;
    }

    /**
     * Deletes an imported trace record and its stored file.
     */
    @Transactional
    public void deleteTrace(String projectId, String traceId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.ARTIFACT_READ);
        UUID userId = projectSecurityService.getCurrentUserId();

        ImportedTraceEntity entity = traceRepository.findByIdAndProjectId(traceId, projectId)
                .orElseThrow(() -> new TraceNotFoundException(projectId, traceId));

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        try {
            // Delete DB record
            traceRepository.delete(entity);

            // Check if any other records share the same SHA-256 storage path before deleting on disk
            List<ImportedTraceEntity> remainingWithStorage = traceRepository.findAll().stream()
                    .filter(e -> projectId.equals(e.getProject().getId()) && entity.getStoragePath().equals(e.getStoragePath()))
                    .toList();

            if (remainingWithStorage.isEmpty()) {
                artifactStorageService.deleteExecutionArtifact(projectPath, projectId, "imported-traces", entity.getStoragePath());
            }

            if (securityAuditService != null) {
                securityAuditService.recordProjectAuditEvent("TRACE_DELETED", userId, null, projectId,
                        Map.of("traceId", traceId, "name", entity.getName() != null ? entity.getName() : ""));
            }

            log.info("Successfully deleted imported trace ID {} in project {}", traceId, projectId);
        } finally {
            lock.unlock();
        }
    }

    private ImportedTraceDto toDto(ImportedTraceEntity entity, String projectId) {
        ImportedTraceDto dto = new ImportedTraceDto();
        dto.setId(entity.getId());
        dto.setProjectId(projectId);
        dto.setName(entity.getName());
        dto.setOriginalFilename(entity.getOriginalFilename());
        dto.setStoragePath(entity.getStoragePath());
        dto.setSizeBytes(entity.getSizeBytes());
        dto.setSha256Hash(entity.getSha256Hash());
        dto.setValidationStatus(entity.getValidationStatus());
        dto.setErrorMessage(entity.getErrorMessage());
        dto.setBrowserName(entity.getBrowserName());
        dto.setBrowserVersion(entity.getBrowserVersion());
        dto.setTraceDurationMs(entity.getTraceDurationMs());
        try {
            if (entity.getMetadata() != null && !entity.getMetadata().isBlank()) {
                dto.setMetadata(objectMapper.readValue(entity.getMetadata(), new TypeReference<Map<String, Object>>() {}));
            } else {
                dto.setMetadata(Map.of());
            }
        } catch (Exception ex) {
            dto.setMetadata(Map.of());
        }
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setCreatedByUserId(entity.getCreatedByUserId());
        dto.setUpdatedByUserId(entity.getUpdatedByUserId());

        String downloadUrl = String.format("/api/v1/projects/%s/traces/imported/%s/content", projectId, entity.getId());
        dto.setDownloadUrl(downloadUrl);
        dto.setViewerUrl(String.format("/trace-viewer/index.html?trace=%s", java.net.URLEncoder.encode(downloadUrl, java.nio.charset.StandardCharsets.UTF_8)));

        return dto;
    }

    private String stripZipExtension(String filename) {
        if (filename.toLowerCase().endsWith(".zip")) {
            return filename.substring(0, filename.length() - 4);
        }
        return filename;
    }
}
