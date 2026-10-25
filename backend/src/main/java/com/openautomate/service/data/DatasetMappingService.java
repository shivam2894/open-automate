package com.openautomate.service.data;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.data.CreateDatasetMappingRequest;
import com.openautomate.dto.data.DatasetVariableMappingDto;
import com.openautomate.exception.DatasetNotFoundException;
import com.openautomate.exception.DatasetValidationException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.repository.DatasetJpaRepository;
import com.openautomate.repository.DatasetVariableMappingJpaRepository;
import com.openautomate.repository.entity.DatasetEntity;
import com.openautomate.repository.entity.DatasetVariableMappingEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

@Service
public class DatasetMappingService {

    private final DatasetVariableMappingJpaRepository mappingRepository;
    private final DatasetJpaRepository datasetRepository;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DatasetMappingService(DatasetVariableMappingJpaRepository mappingRepository,
                                 DatasetJpaRepository datasetRepository,
                                 ProjectSecurityService securityService,
                                 SecurityAuditService auditService) {
        this.mappingRepository = mappingRepository;
        this.datasetRepository = datasetRepository;
        this.securityService = securityService;
        this.auditService = auditService;
    }

    public List<DatasetVariableMappingDto> listMappings(String projectId, String datasetId) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        verifyDatasetBelongsToProject(projectId, datasetId);
        List<DatasetVariableMappingEntity> entities = mappingRepository.findByDatasetIdOrderByCreatedAtAsc(datasetId);
        return entities.stream().map(this::toDto).toList();
    }

    @Transactional
    public DatasetVariableMappingDto createMapping(String projectId, String datasetId, CreateDatasetMappingRequest request, UUID userId) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        DatasetEntity dataset = verifyDatasetBelongsToProject(projectId, datasetId);

        if (request.getName() == null || request.getName().isBlank()) {
            throw new DatasetValidationException("Mapping profile name must not be blank");
        }
        if (mappingRepository.existsByDatasetIdAndName(datasetId, request.getName().trim())) {
            throw new DatasetValidationException("A mapping profile with name '" + request.getName().trim() + "' already exists for this dataset");
        }

        validateColumnsExist(dataset, request.getMappingRules());

        if (request.isDefault()) {
            mappingRepository.findByDatasetIdAndIsDefaultTrue(datasetId).ifPresent(existingDefault -> {
                existingDefault.setDefault(false);
                existingDefault.setUpdatedAt(Instant.now());
                mappingRepository.save(existingDefault);
            });
        }

        DatasetVariableMappingEntity entity = new DatasetVariableMappingEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setProjectId(projectId);
        entity.setDatasetId(datasetId);
        entity.setName(request.getName().trim());
        entity.setDescription(request.getDescription());
        entity.setDefault(request.isDefault());
        try {
            entity.setMappingRules(objectMapper.writeValueAsString(request.getMappingRules() != null ? request.getMappingRules() : Map.of()));
        } catch (Exception ex) {
            entity.setMappingRules("{}");
        }
        entity.setCreatedAt(Instant.now());
        entity.setUpdatedAt(Instant.now());
        entity.setCreatedByUserId(userId);

        DatasetVariableMappingEntity saved = mappingRepository.save(entity);
        if (auditService != null) {
            auditService.recordProjectAuditEvent("DATASET_MAPPING_CREATED", userId, null, projectId,
                    Map.of("datasetId", datasetId, "mappingId", saved.getId(), "name", saved.getName()));
        }
        return toDto(saved);
    }

    @Transactional
    public DatasetVariableMappingDto updateMapping(String projectId, String datasetId, String mappingId, CreateDatasetMappingRequest request, UUID userId) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        DatasetEntity dataset = verifyDatasetBelongsToProject(projectId, datasetId);

        DatasetVariableMappingEntity entity = mappingRepository.findById(mappingId)
                .orElseThrow(() -> new DatasetNotFoundException("Mapping profile not found: " + mappingId));
        if (!entity.getDatasetId().equals(datasetId) || !entity.getProjectId().equals(projectId)) {
            throw new DatasetNotFoundException("Mapping profile not found in project: " + mappingId);
        }

        if (request.getName() != null && !request.getName().isBlank()) {
            String newName = request.getName().trim();
            if (!newName.equals(entity.getName()) && mappingRepository.existsByDatasetIdAndName(datasetId, newName)) {
                throw new DatasetValidationException("A mapping profile with name '" + newName + "' already exists for this dataset");
            }
            entity.setName(newName);
        }

        if (request.getDescription() != null) {
            entity.setDescription(request.getDescription());
        }

        if (request.getMappingRules() != null) {
            validateColumnsExist(dataset, request.getMappingRules());
            try {
                entity.setMappingRules(objectMapper.writeValueAsString(request.getMappingRules()));
            } catch (Exception ex) {
                entity.setMappingRules("{}");
            }
        }

        if (request.isDefault() && !entity.isDefault()) {
            mappingRepository.findByDatasetIdAndIsDefaultTrue(datasetId).ifPresent(existingDefault -> {
                existingDefault.setDefault(false);
                existingDefault.setUpdatedAt(Instant.now());
                mappingRepository.save(existingDefault);
            });
            entity.setDefault(true);
        } else if (!request.isDefault() && entity.isDefault()) {
            entity.setDefault(false);
        }

        entity.setUpdatedAt(Instant.now());
        DatasetVariableMappingEntity updated = mappingRepository.save(entity);
        if (auditService != null) {
            auditService.recordProjectAuditEvent("DATASET_MAPPING_UPDATED", userId, null, projectId,
                    Map.of("datasetId", datasetId, "mappingId", updated.getId(), "name", updated.getName()));
        }
        return toDto(updated);
    }

    @Transactional
    public void deleteMapping(String projectId, String datasetId, String mappingId) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_WRITE);
        verifyDatasetBelongsToProject(projectId, datasetId);

        DatasetVariableMappingEntity entity = mappingRepository.findById(mappingId)
                .orElseThrow(() -> new DatasetNotFoundException("Mapping profile not found: " + mappingId));
        if (!entity.getDatasetId().equals(datasetId) || !entity.getProjectId().equals(projectId)) {
            throw new DatasetNotFoundException("Mapping profile not found in project: " + mappingId);
        }

        mappingRepository.delete(entity);
        if (auditService != null) {
            auditService.recordProjectAuditEvent("DATASET_MAPPING_DELETED", null, null, projectId,
                    Map.of("datasetId", datasetId, "mappingId", mappingId));
        }
    }

    public Optional<DatasetVariableMappingEntity> getDefaultMapping(String datasetId) {
        return mappingRepository.findByDatasetIdAndIsDefaultTrue(datasetId);
    }

    public Map<String, String> autoMatchColumns(String projectId, String datasetId, List<String> testCaseVariables) {
        securityService.requirePermission(projectId, ProjectPermission.DATASET_READ);
        DatasetEntity dataset = verifyDatasetBelongsToProject(projectId, datasetId);
        List<String> columns = parseColumns(dataset.getColumns());

        Map<String, String> mapping = new LinkedHashMap<>();
        if (testCaseVariables == null) return mapping;

        for (String var : testCaseVariables) {
            for (String col : columns) {
                if (var.equalsIgnoreCase(col) || var.replace("_", "").equalsIgnoreCase(col.replace("_", ""))) {
                    mapping.put(var, col);
                    break;
                }
            }
        }
        return mapping;
    }

    private void validateColumnsExist(DatasetEntity dataset, Map<String, String> mappingRules) {
        if (mappingRules == null || mappingRules.isEmpty()) return;
        List<String> columns = parseColumns(dataset.getColumns());
        Set<String> columnSet = new HashSet<>(columns);
        for (Map.Entry<String, String> entry : mappingRules.entrySet()) {
            String targetCol = entry.getValue();
            if (targetCol != null && !targetCol.isBlank() && !columnSet.contains(targetCol)) {
                throw new DatasetValidationException("Target column '" + targetCol + "' for variable '" + entry.getKey() +
                        "' does not exist in dataset '" + dataset.getName() + "'. Available columns: " + columns);
            }
        }
    }

    private List<String> parseColumns(String columnsJson) {
        try {
            return objectMapper.readValue(columnsJson, new TypeReference<List<String>>() {});
        } catch (Exception ex) {
            return List.of();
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

    public DatasetVariableMappingDto toDto(DatasetVariableMappingEntity entity) {
        DatasetVariableMappingDto dto = new DatasetVariableMappingDto();
        dto.setId(entity.getId());
        dto.setProjectId(entity.getProjectId());
        dto.setDatasetId(entity.getDatasetId());
        dto.setName(entity.getName());
        dto.setDescription(entity.getDescription());
        dto.setDefault(entity.isDefault());
        try {
            dto.setMappingRules(objectMapper.readValue(entity.getMappingRules(), new TypeReference<Map<String, String>>() {}));
        } catch (Exception ex) {
            dto.setMappingRules(Map.of());
        }
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setUpdatedAt(entity.getUpdatedAt());
        dto.setCreatedByUserId(entity.getCreatedByUserId());
        return dto;
    }
}
