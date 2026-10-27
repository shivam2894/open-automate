package com.openautomate.service.data;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.data.DatasetMetadataDto;
import com.openautomate.dto.data.DatasetUploadResponse;
import com.openautomate.exception.*;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.data.TabularDataset;
import com.openautomate.repository.DatasetExecutionSnapshotJpaRepository;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.data.format.DatasetFormatHandler;
import com.openautomate.service.data.format.DatasetFormatRegistry;
import com.openautomate.service.git.GitRepositoryService;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import java.util.stream.Stream;

@Service
public class ProjectDatasetService {

    private static final Logger log = LoggerFactory.getLogger(ProjectDatasetService.class);
    private static final Pattern SAFE_FILENAME_PATTERN = Pattern.compile("^[a-zA-Z0-9._-]+$");

    private final ProjectRegistryService projectRegistryService;
    private final ProjectSecurityService projectSecurityService;
    private final GitRepositoryService gitRepositoryService;
    private final DatasetJpaRepository datasetRepository;
    private final SuiteExecutionJpaRepository suiteExecutionRepository;
    private final DatasetFormatRegistry formatRegistry;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    public ProjectDatasetService(ProjectRegistryService projectRegistryService,
                                 ProjectSecurityService projectSecurityService,
                                 GitRepositoryService gitRepositoryService,
                                 DatasetJpaRepository datasetRepository,
                                 SuiteExecutionJpaRepository suiteExecutionRepository,
                                 DatasetFormatRegistry formatRegistry,
                                 SecurityAuditService securityAuditService) {
        this.projectRegistryService = projectRegistryService;
        this.projectSecurityService = projectSecurityService;
        this.gitRepositoryService = gitRepositoryService;
        this.datasetRepository = datasetRepository;
        this.suiteExecutionRepository = suiteExecutionRepository;
        this.formatRegistry = formatRegistry;
        this.securityAuditService = securityAuditService;
    }

    @PostConstruct
    public void init() {
        log.info("ProjectDatasetService initialized. Running startup reconciliation across project workspaces...");
        try {
            reconcileAllWorkspaces();
        } catch (Exception ex) {
            log.error("Startup dataset reconciliation encountered an issue: {}", ex.getMessage());
        }
    }

    public DatasetUploadResponse uploadDataset(String projectId, MultipartFile file, String formatHint, boolean overwrite) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        UUID userId = projectSecurityService.getCurrentUserId();

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("Uploaded dataset file must not be null or empty");
        }
        if (file.getSize() > DatasetFormatHandler.MAX_FILE_SIZE) {
            throw new DatasetValidationException("Dataset file exceeds maximum allowed size of 5 MB (" + file.getSize() + " bytes)");
        }

        String rawName = file.getOriginalFilename();
        if (rawName == null || rawName.trim().isEmpty()) {
            throw new IllegalArgumentException("Uploaded file must have a valid filename");
        }
        if (rawName.contains("/") || rawName.contains("\\") || rawName.contains("..")) {
            throw new IllegalArgumentException("Invalid dataset filename. Path traversal characters not allowed: " + rawName);
        }

        String sanitizedFilename = rawName.trim();
        if (!SAFE_FILENAME_PATTERN.matcher(sanitizedFilename).matches()) {
            throw new IllegalArgumentException("Filename contains invalid characters. Only alphanumeric, dot, underscore, and hyphen allowed.");
        }

        Path dataDir = projectPath.resolve("data");
        Path tmpDir = dataDir.resolve(".tmp");
        Path targetPath = dataDir.resolve(sanitizedFilename);

        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        Path stagedFile = null;

        try {
            Files.createDirectories(tmpDir);

            // Check if dataset exists
            Optional<DatasetEntity> existingOpt = datasetRepository.findByProjectIdAndStoragePath(projectId, "data/" + sanitizedFilename);
            if (existingOpt.isPresent() && !overwrite) {
                throw new DatasetConflictException("A dataset with filename '" + sanitizedFilename + "' already exists in project. Use overwrite=true to replace.");
            }

            // Step 1: Stage to .tmp/upload_<uuid>.part
            stagedFile = tmpDir.resolve("upload_" + UUID.randomUUID() + ".part");
            file.transferTo(stagedFile);

            // Step 2: Validate using format handler
            String format = formatHint != null && !formatHint.isBlank()
                    ? formatHint.trim().toUpperCase(Locale.ROOT)
                    : formatRegistry.inferFormat(sanitizedFilename);

            DatasetFormatHandler handler = formatRegistry.resolveHandler(format);
            TabularDataset parsed;
            byte[] fileBytes = Files.readAllBytes(stagedFile);
            String sha256 = computeSha256(fileBytes);

            try (InputStream in = Files.newInputStream(stagedFile)) {
                parsed = handler.parse(in, sanitizedFilename);
            }

            // Step 3: Atomic move from staging to target
            Files.move(stagedFile, targetPath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);

            // Step 4: Register / Update in PostgreSQL datasets table
            DatasetEntity dataset;
            int newVersion = 1;
            if (existingOpt.isPresent()) {
                dataset = existingOpt.get();
                newVersion = dataset.getVersion() + 1;
                dataset.setVersion(newVersion);
                dataset.setUpdatedAt(Instant.now());
                dataset.setUpdatedByUserId(userId);
            } else {
                dataset = new DatasetEntity();
                dataset.setId(UUID.randomUUID().toString());
                dataset.setProjectId(projectId);
                dataset.setName(sanitizedFilename);
                dataset.setOriginalFilename(sanitizedFilename);
                dataset.setStoragePath("data/" + sanitizedFilename);
                dataset.setVersion(1);
                dataset.setCreatedAt(Instant.now());
                dataset.setUpdatedAt(Instant.now());
                dataset.setCreatedByUserId(userId);
                dataset.setUpdatedByUserId(userId);
            }

            dataset.setFormat(parsed.getFormat());
            dataset.setSizeBytes(fileBytes.length);
            dataset.setRowCount(parsed.getRows().size());
            dataset.setColumnCount(parsed.getColumns().size());
            dataset.setColumns(objectMapper.writeValueAsString(parsed.getColumns()));
            dataset.setValidationStatus("VALID");
            dataset.setErrorMessage(null);
            dataset.setSha256Hash(sha256);
            dataset.setFormatMetadata(objectMapper.writeValueAsString(parsed.getFormatMetadata()));

            DatasetEntity saved = datasetRepository.save(dataset);
            log.info("Uploaded dataset '{}' (id={}) for project '{}' (format={}, sizeBytes={}, rows={}, columns={})",
                    saved.getName(), saved.getId(), projectId, saved.getFormat(), saved.getSizeBytes(), saved.getRowCount(), saved.getColumnCount());

            if (securityAuditService != null) {
                securityAuditService.recordProjectAuditEvent("DATASET_IMPORTED", userId, null, projectId,
                        Map.of("datasetId", saved.getId(), "name", saved.getName(), "format", saved.getFormat(), "rows", saved.getRowCount()));
            }

            DatasetMetadataDto metaDto = toDto(saved);
            List<Map<String, String>> previewRows = parsed.getRows().subList(0, Math.min(parsed.getRows().size(), 10));

            return new DatasetUploadResponse(
                    "data/" + sanitizedFilename,
                    sanitizedFilename,
                    saved.getFormat(),
                    saved.getSizeBytes(),
                    saved.getRowCount(),
                    parsed.getColumns(),
                    saved.getSha256Hash(),
                    true,
                    "Dataset uploaded, validated, and registered successfully",
                    previewRows
            );

        } catch (Exception ex) {
            if (stagedFile != null) {
                try { Files.deleteIfExists(stagedFile); } catch (Exception ignored) {}
            }
            if (ex instanceof DatasetConflictException) throw (DatasetConflictException) ex;
            if (ex instanceof DatasetValidationException) throw (DatasetValidationException) ex;
            if (ex instanceof IllegalArgumentException) throw (IllegalArgumentException) ex;
            throw new RuntimeException("Dataset upload failed: " + ex.getMessage(), ex);
        } finally {
            lock.unlock();
        }
    }

    public List<DatasetMetadataDto> listDatasets(String projectId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        List<DatasetEntity> entities = datasetRepository.findByProjectIdOrderByUpdatedAtDesc(projectId);
        return entities.stream().map(this::toDto).toList();
    }

    public DatasetMetadataDto getDataset(String projectId, String datasetId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        DatasetEntity entity = verifyDatasetBelongsToProject(projectId, datasetId);
        return toDto(entity);
    }

    public Resource downloadDataset(String projectId, String datasetId) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        DatasetEntity entity = verifyDatasetBelongsToProject(projectId, datasetId);
        Path filePath = projectPath.resolve(entity.getStoragePath()).normalize();

        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        try {
            if (!Files.exists(filePath)) {
                throw new DatasetNotFoundException("File not found on disk: " + entity.getStoragePath());
            }
            return new UrlResource(filePath.toUri());
        } catch (Exception ex) {
            throw new RuntimeException("Failed to download dataset file: " + ex.getMessage(), ex);
        } finally {
            lock.unlock();
        }
    }

    @Transactional
    public void deleteDataset(String projectId, String datasetId, boolean force) {
        projectSecurityService.requirePermission(projectId, ProjectPermission.DATASET_DELETE);
        UUID userId = projectSecurityService.getCurrentUserId();

        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        // Check if dataset is referenced by an actively running suite execution
        boolean hasRunningExecutions = suiteExecutionRepository.findByProjectIdOrderByStartTimeDesc(projectId)
                .stream()
                .anyMatch(se -> "RUNNING".equalsIgnoreCase(String.valueOf(se.getStatus())));

        if (hasRunningExecutions && !force) {
            throw new DatasetInUseException("Cannot delete dataset '" + datasetId + "': active suite executions are currently RUNNING in project.");
        }

        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        try {
            DatasetEntity dataset = verifyDatasetBelongsToProject(projectId, datasetId);
            Path filePath = projectPath.resolve(dataset.getStoragePath()).normalize();

            // Delete file on disk if exists
            try {
                Files.deleteIfExists(filePath);
            } catch (IOException ioEx) {
                log.warn("Failed to delete dataset file on disk '{}': {}", filePath, ioEx.getMessage());
            }

            // Delete DB record (mappings cascade; execution snapshots set dataset_id = NULL)
            datasetRepository.delete(dataset);
            log.info("Deleted dataset '{}' (id={}) from project '{}'", dataset.getName(), datasetId, projectId);

            if (securityAuditService != null) {
                securityAuditService.recordProjectAuditEvent("DATASET_DELETED", userId, null, projectId,
                        Map.of("datasetId", datasetId, "name", dataset.getName()));
            }

        } finally {
            lock.unlock();
        }
    }

    /**
     * Startup reconciler scanning projects for orphaned scratch files and pending backups.
     */
    public void reconcileAllWorkspaces() {
        List<Project> projects = projectRegistryService.findAll();
        for (Project project : projects) {
            try {
                Path projectPath = Paths.get(project.getPath());
                Path tmpDir = projectPath.resolve("data").resolve(".tmp");
                if (!Files.exists(tmpDir)) continue;

                ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
                lock.lock();
                try (Stream<Path> stream = Files.list(tmpDir)) {
                    Instant threshold = Instant.now().minusSeconds(15 * 60);

                    stream.forEach(file -> {
                        String name = file.getFileName().toString();
                        try {
                            if (name.endsWith(".part") || name.endsWith(".tmp")) {
                                if (Files.getLastModifiedTime(file).toInstant().isBefore(threshold)) {
                                    Files.deleteIfExists(file);
                                    log.info("Cleaned up orphaned scratch file: {}", file);
                                }
                            } else if (name.startsWith("backup_") && name.endsWith(".bak")) {
                                // Reconcile backup file
                                reconcileBackupFile(project.getId(), projectPath, file);
                            }
                        } catch (Exception ex) {
                            log.warn("Reconciliation check failed for {}: {}", file, ex.getMessage());
                        }
                    });
                } finally {
                    lock.unlock();
                }
            } catch (Exception ex) {
                log.warn("Failed to reconcile workspace for project {}: {}", project.getId(), ex.getMessage());
            }
        }
    }

    private void reconcileBackupFile(String projectId, Path projectPath, Path backupFile) {
        try {
            // backup_<datasetId>_v<ver>.bak
            String name = backupFile.getFileName().toString();
            String[] parts = name.replace(".bak", "").split("_");
            if (parts.length >= 3) {
                String datasetId = parts[1];
                Optional<DatasetEntity> datasetOpt = datasetRepository.findById(datasetId);
                if (datasetOpt.isEmpty()) {
                    Files.deleteIfExists(backupFile);
                    return;
                }

                DatasetEntity dataset = datasetOpt.get();
                Path targetFile = projectPath.resolve(dataset.getStoragePath()).normalize();
                byte[] bakBytes = Files.readAllBytes(backupFile);
                String bakSha = computeSha256(bakBytes);

                if (Files.exists(targetFile)) {
                    byte[] targetBytes = Files.readAllBytes(targetFile);
                    String targetSha = computeSha256(targetBytes);

                    if (dataset.getSha256Hash().equals(targetSha)) {
                        // DB matches target -> DB commit succeeded, delete obsolete backup
                        Files.deleteIfExists(backupFile);
                        log.info("Deleted obsolete backup file: {}", backupFile);
                    } else if (dataset.getSha256Hash().equals(bakSha)) {
                        // DB matches backup -> crash between move and DB commit, restore backup
                        Files.move(backupFile, targetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                        log.info("Restored backup file to target file during startup reconciliation: {}", targetFile);
                    } else {
                        // Neither matches -> delete backup
                        Files.deleteIfExists(backupFile);
                    }
                } else if (dataset.getSha256Hash().equals(bakSha)) {
                    Files.move(backupFile, targetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    log.info("Restored missing target file from backup during reconciliation: {}", targetFile);
                } else {
                    Files.deleteIfExists(backupFile);
                }
            }
        } catch (Exception ex) {
            log.error("Failed to reconcile backup file {}: {}", backupFile, ex.getMessage());
        }
    }

    private DatasetEntity verifyDatasetBelongsToProject(String projectId, String datasetId) {
        DatasetEntity dataset = datasetRepository.findById(datasetId)
                .orElseThrow(() -> new DatasetNotFoundException("Dataset not found: " + datasetId));
        if (!dataset.getProjectId().equals(projectId)) {
            throw new DatasetNotFoundException("Dataset not found in project: " + datasetId);
        }
        return dataset;
    }

    private String computeSha256(byte[] data) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(data);
            StringBuilder hexString = new StringBuilder();
            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);
                if (hex.length() == 1) hexString.append('0');
                hexString.append(hex);
            }
            return hexString.toString();
        } catch (Exception ex) {
            throw new RuntimeException("SHA-256 calculation failed", ex);
        }
    }

    public DatasetMetadataDto toDto(DatasetEntity entity) {
        DatasetMetadataDto dto = new DatasetMetadataDto();
        dto.setId(entity.getId());
        dto.setProjectId(entity.getProjectId());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());
        dto.setOriginalFilename(entity.getOriginalFilename());
        dto.setStoragePath(entity.getStoragePath());
        dto.setFormat(entity.getFormat());
        dto.setSizeBytes(entity.getSizeBytes());
        dto.setRowCount(entity.getRowCount());
        dto.setColumnCount(entity.getColumnCount());
        try {
            dto.setColumns(objectMapper.readValue(entity.getColumns(), new TypeReference<List<String>>() {}));
        } catch (Exception ex) {
            dto.setColumns(List.of());
        }
        dto.setValidationStatus(entity.getValidationStatus());
        dto.setErrorMessage(entity.getErrorMessage());
        dto.setSha256Hash(entity.getSha256Hash());
        dto.setVersion(entity.getVersion());
        try {
            dto.setFormatMetadata(objectMapper.readValue(entity.getFormatMetadata(), new TypeReference<Map<String, Object>>() {}));
        } catch (Exception ex) {
            dto.setFormatMetadata(Map.of());
        }
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setCreatedByUserId(entity.getCreatedByUserId());
        dto.setUpdatedByUserId(entity.getUpdatedByUserId());
        dto.setFileName(entity.getOriginalFilename());
        dto.setRelativePath(entity.getStoragePath());
        dto.setValid("VALID".equalsIgnoreCase(entity.getValidationStatus()));
        return dto;
    }
}
