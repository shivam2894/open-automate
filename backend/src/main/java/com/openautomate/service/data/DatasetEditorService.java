package com.openautomate.service.data;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.data.DatasetGridResponse;
import com.openautomate.dto.data.DatasetMetadataDto;
import com.openautomate.dto.data.SaveDatasetEditsRequest;
import com.openautomate.exception.DatasetConflictException;
import com.openautomate.exception.DatasetNotFoundException;
import com.openautomate.exception.DatasetValidationException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.data.TabularDataset;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.data.format.DatasetFormatHandler;
import com.openautomate.service.data.format.DatasetFormatRegistry;
import com.openautomate.service.git.GitRepositoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

@Service
public class DatasetEditorService {

    private static final Logger log = LoggerFactory.getLogger(DatasetEditorService.class);

    private final DatasetJpaRepository datasetRepository;
    private final ProjectRegistryService projectRegistryService;
    private final ProjectSecurityService securityService;
    private final DatasetFormatRegistry formatRegistry;
    private final GitRepositoryService gitRepositoryService;
    private final SecurityAuditService auditService;
    private final PlatformTransactionManager transactionManager;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DatasetEditorService(DatasetJpaRepository datasetRepository,
                                ProjectRegistryService projectRegistryService,
                                ProjectSecurityService securityService,
                                DatasetFormatRegistry formatRegistry,
                                GitRepositoryService gitRepositoryService,
                                SecurityAuditService auditService,
                                PlatformTransactionManager transactionManager) {
        this.datasetRepository = datasetRepository;
        this.projectRegistryService = projectRegistryService;
        this.securityService = securityService;
        this.formatRegistry = formatRegistry;
        this.gitRepositoryService = gitRepositoryService;
        this.auditService = auditService;
        this.transactionManager = transactionManager;
    }

    public DatasetGridResponse getDatasetGrid(String projectId, String datasetId) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        DatasetEntity dataset = verifyDatasetBelongsToProject(projectId, datasetId);
        Path targetFile = projectPath.resolve(dataset.getStoragePath()).normalize();

        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        try {
            if (!Files.exists(targetFile)) {
                throw new DatasetNotFoundException("Underlying dataset file not found: " + dataset.getStoragePath());
            }

            DatasetFormatHandler handler = formatRegistry.resolveHandler(dataset.getFormat());
            try (InputStream in = Files.newInputStream(targetFile)) {
                TabularDataset tabular = handler.parse(in, targetFile.getFileName().toString());
                return new DatasetGridResponse(
                        dataset.getId(),
                        dataset.getName(),
                        dataset.getFormat(),
                        dataset.getVersion(),
                        tabular.getColumns(),
                        tabular.getRows(),
                        tabular.getRows().size()
                );
            } catch (Exception ex) {
                if (ex instanceof DatasetValidationException) throw (DatasetValidationException) ex;
                throw new DatasetValidationException("Failed to read tabular dataset for grid: " + ex.getMessage());
            }
        } finally {
            lock.unlock();
        }
    }

    public DatasetMetadataDto saveDatasetEdits(String projectId, String datasetId, SaveDatasetEditsRequest request, UUID userId) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        Project project = projectRegistryService.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        Path projectPath = Paths.get(project.getPath());

        if (request.getRows() == null || request.getRows().isEmpty()) {
            throw new DatasetValidationException("Edited dataset must contain at least one data row");
        }
        if (request.getRows().size() > DatasetFormatHandler.MAX_DATASET_ROWS) {
            throw new DatasetValidationException("Edited dataset exceeds maximum allowed rows of " + DatasetFormatHandler.MAX_DATASET_ROWS);
        }

        ReentrantLock lock = gitRepositoryService.getProjectLock(projectPath);
        lock.lock();
        Path tmpFile = null;
        Path backupFile = null;
        Path targetFile = null;

        try {
            DatasetEntity dataset = verifyDatasetBelongsToProject(projectId, datasetId);
            targetFile = projectPath.resolve(dataset.getStoragePath()).normalize();

            // Validate columns and cells
            List<String> columns = null;
            if (request.getColumns() != null && !request.getColumns().isEmpty()) {
                columns = new ArrayList<>(request.getColumns());
            } else if (dataset.getColumns() != null && !dataset.getColumns().isBlank()) {
                try {
                    columns = objectMapper.readValue(dataset.getColumns(), new TypeReference<List<String>>() {});
                } catch (Exception ignored) {
                }
            }
            if ((columns == null || columns.isEmpty()) && !request.getRows().isEmpty()) {
                columns = new ArrayList<>(request.getRows().get(0).keySet());
            }
            if (columns == null) {
                columns = Collections.emptyList();
            }

            if (columns.size() > DatasetFormatHandler.MAX_DATASET_COLUMNS) {
                throw new DatasetValidationException("Edited dataset exceeds maximum allowed columns of " + DatasetFormatHandler.MAX_DATASET_COLUMNS);
            }

            long totalCells = (long) request.getRows().size() * columns.size();
            if (totalCells > DatasetFormatHandler.MAX_DATASET_CELLS) {
                throw new DatasetValidationException("Edited dataset exceeds maximum allowed cells limit of " + DatasetFormatHandler.MAX_DATASET_CELLS);
            }

            for (int r = 0; r < request.getRows().size(); r++) {
                Map<String, String> row = request.getRows().get(r);
                for (String col : columns) {
                    String val = row.get(col);
                    if (val != null && val.length() > DatasetFormatHandler.MAX_CELL_LENGTH) {
                        throw new DatasetValidationException("Row " + (r + 1) + ", column '" + col + "' exceeds maximum cell length of " + DatasetFormatHandler.MAX_CELL_LENGTH + " characters");
                    }
                }
            }

            // Step 1: Stage and Serialize updated file
            TabularDataset updatedTabular = new TabularDataset(dataset.getFormat(), null, columns, request.getRows());
            DatasetFormatHandler handler = formatRegistry.resolveHandler(dataset.getFormat());
            byte[] serializedBytes = handler.serialize(updatedTabular);

            if (serializedBytes.length > DatasetFormatHandler.MAX_FILE_SIZE) {
                throw new DatasetValidationException("Serialized dataset exceeds maximum allowed size of 5 MB (" + serializedBytes.length + " bytes)");
            }

            Path tmpDir = projectPath.resolve("data").resolve(".tmp");
            Files.createDirectories(tmpDir);
            tmpFile = tmpDir.resolve("edit_" + UUID.randomUUID() + ".tmp");
            Files.write(tmpFile, serializedBytes);

            String newSha256 = computeSha256(serializedBytes);

            // Step 2: Optimistic Lock Check via pessimistic row lock inside transaction
            int expectedVersion = request.getExpectedVersion();

            // Run DB update inside transaction
            Path finalTmpFile = tmpFile;
            Path finalTargetFile = targetFile;
            final List<String> finalColumns = columns;

            java.util.function.Supplier<DatasetEntity> updateAction = () -> {
                DatasetEntity locked = datasetRepository.findByIdForUpdate(datasetId)
                        .orElseThrow(() -> new DatasetNotFoundException("Dataset not found: " + datasetId));

                if (locked.getVersion() != expectedVersion) {
                    throw new DatasetConflictException("Concurrent edit detected: expected version " +
                            expectedVersion + ", but current version " + locked.getVersion());
                }

                // Step 3: Backup Pre-Edit Target File
                Path backup = tmpDir.resolve("backup_" + datasetId + "_v" + expectedVersion + ".bak");
                try {
                    if (Files.exists(finalTargetFile)) {
                        Files.copy(finalTargetFile, backup, StandardCopyOption.REPLACE_EXISTING);
                    }
                    // Step 4: Atomic File Promotion
                    Files.move(finalTmpFile, finalTargetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (Exception ex) {
                    log.error("Failed atomic move during dataset edit: {}", ex.getMessage());
                    throw new IllegalStateException("Failed to promote staged dataset file on disk: " + ex.getMessage(), ex);
                }

                // Step 5: Update DB record
                locked.setVersion(expectedVersion + 1);
                locked.setSha256Hash(newSha256);
                locked.setRowCount(request.getRows().size());
                locked.setColumnCount(finalColumns.size());
                locked.setSizeBytes(serializedBytes.length);
                locked.setUpdatedAt(Instant.now());
                locked.setUpdatedByUserId(userId);
                try {
                    locked.setColumns(objectMapper.writeValueAsString(finalColumns));
                } catch (Exception ignored) {
                }
                return datasetRepository.save(locked);
            };

            DatasetEntity updatedEntity;
            if (transactionManager != null) {
                TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
                txTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                updatedEntity = txTemplate.execute(status -> updateAction.get());
            } else {
                updatedEntity = updateAction.get();
            }

            // Step 6: Post-commit cleanup
            Path backup = tmpDir.resolve("backup_" + datasetId + "_v" + expectedVersion + ".bak");
            try {
                Files.deleteIfExists(backup);
            } catch (Exception ignored) {
            }

            if (auditService != null) {
                auditService.recordProjectAuditEvent("DATASET_UPDATED", userId, null, projectId,
                        Map.of("datasetId", datasetId, "newVersion", updatedEntity.getVersion(), "rows", updatedEntity.getRowCount()));
            }

            return toDto(updatedEntity);

        } catch (DatasetConflictException dce) {
            if (tmpFile != null) {
                try { Files.deleteIfExists(tmpFile); } catch (Exception ignored) {}
            }
            throw dce;
        } catch (Exception ex) {
            if (tmpFile != null) {
                try { Files.deleteIfExists(tmpFile); } catch (Exception ignored) {}
            }
            // Check if rollback of file is needed
            Path backup = projectPath.resolve("data").resolve(".tmp").resolve("backup_" + datasetId + "_v" + request.getExpectedVersion() + ".bak");
            if (Files.exists(backup) && targetFile != null) {
                try {
                    Files.move(backup, targetFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    log.info("Restored backup file after failed save: {}", targetFile);
                } catch (Exception restoreEx) {
                    log.error("Failed to restore backup file: {}", restoreEx.getMessage());
                }
            }
            if (ex instanceof RuntimeException) throw (RuntimeException) ex;
            throw new RuntimeException("Failed to save dataset edits: " + ex.getMessage(), ex);
        } finally {
            lock.unlock();
        }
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

    private DatasetEntity verifyDatasetBelongsToProject(String projectId, String datasetId) {
        DatasetEntity dataset = datasetRepository.findById(datasetId)
                .orElseThrow(() -> new DatasetNotFoundException("Dataset not found: " + datasetId));
        if (!dataset.getProjectId().equals(projectId)) {
            throw new DatasetNotFoundException("Dataset not found in project: " + datasetId);
        }
        return dataset;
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
