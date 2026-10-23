package com.openautomate.service;

import com.openautomate.dto.token.CreateServiceAccountRequest;
import com.openautomate.dto.token.ServiceAccountResponse;
import com.openautomate.dto.token.UpdateServiceAccountRequest;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ServiceAccountJpaRepository;
import com.openautomate.repository.entity.ServiceAccountEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

@Service
public class ServiceAccountService {

    private static final Logger log = LoggerFactory.getLogger(ServiceAccountService.class);

    private final ServiceAccountJpaRepository serviceAccountRepository;
    private final ProjectJpaRepository projectRepository;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;

    public ServiceAccountService(ServiceAccountJpaRepository serviceAccountRepository,
                                 ProjectJpaRepository projectRepository,
                                 ProjectSecurityService securityService,
                                 SecurityAuditService auditService) {
        this.serviceAccountRepository = serviceAccountRepository;
        this.projectRepository = projectRepository;
        this.securityService = securityService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ServiceAccountResponse> listServiceAccounts(String projectId) {
        securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        return serviceAccountRepository.findAllByProjectId(projectId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ServiceAccountResponse getServiceAccount(String projectId, UUID serviceAccountId) {
        securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        ServiceAccountEntity entity = serviceAccountRepository.findByIdAndProjectId(serviceAccountId, projectId)
                .orElseThrow(() -> new NoSuchElementException("Service account not found: " + serviceAccountId));
        return toResponse(entity);
    }

    @Transactional
    public ServiceAccountResponse createServiceAccount(String projectId, CreateServiceAccountRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        if (!projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException("Project not found: " + projectId);
        }

        if (serviceAccountRepository.existsByProjectIdAndName(projectId, request.name())) {
            throw new ProjectConflictException("A service account named '" + request.name() + "' already exists in project " + projectId);
        }

        UserEntity currentUser = securityService.getCurrentUser();
        String role = (request.role() != null && !request.role().isBlank()) ? request.role() : "MAINTAINER";

        ServiceAccountEntity entity = new ServiceAccountEntity(
                projectId,
                request.name().trim(),
                request.description(),
                role,
                "ACTIVE",
                currentUser.getId()
        );

        ServiceAccountEntity saved = serviceAccountRepository.save(entity);

        auditService.recordProjectAuditEventTransactional(
                "SERVICE_ACCOUNT_CREATED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "serviceAccountId", saved.getId().toString(),
                        "name", saved.getName(),
                        "role", saved.getRole()
                )
        );

        log.info("Created service account '{}' ({}) in project '{}' with role {}",
                saved.getName(), saved.getId(), projectId, saved.getRole());

        return toResponse(saved);
    }

    @Transactional
    public ServiceAccountResponse updateServiceAccount(String projectId, UUID serviceAccountId, UpdateServiceAccountRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ServiceAccountEntity entity = serviceAccountRepository.findByIdAndProjectId(serviceAccountId, projectId)
                .orElseThrow(() -> new NoSuchElementException("Service account not found: " + serviceAccountId));

        UserEntity currentUser = securityService.getCurrentUser();

        if (request.description() != null) {
            entity.setDescription(request.description());
        }
        if (request.role() != null && !request.role().isBlank()) {
            entity.setRole(request.role());
        }
        if (request.status() != null && !request.status().isBlank()) {
            entity.setStatus(request.status());
        }
        entity.setUpdatedAt(Instant.now());

        ServiceAccountEntity updated = serviceAccountRepository.save(entity);

        auditService.recordProjectAuditEventTransactional(
                "SERVICE_ACCOUNT_UPDATED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "serviceAccountId", updated.getId().toString(),
                        "name", updated.getName(),
                        "role", updated.getRole(),
                        "status", updated.getStatus()
                )
        );

        log.info("Updated service account '{}' ({}) in project '{}'",
                updated.getName(), updated.getId(), projectId);

        return toResponse(updated);
    }

    @Transactional
    public void deleteServiceAccount(String projectId, UUID serviceAccountId) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ServiceAccountEntity entity = serviceAccountRepository.findByIdAndProjectId(serviceAccountId, projectId)
                .orElseThrow(() -> new NoSuchElementException("Service account not found: " + serviceAccountId));

        UserEntity currentUser = securityService.getCurrentUser();

        serviceAccountRepository.delete(entity);

        auditService.recordProjectAuditEventTransactional(
                "SERVICE_ACCOUNT_DELETED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "serviceAccountId", serviceAccountId.toString(),
                        "name", entity.getName()
                )
        );

        log.info("Deleted service account '{}' ({}) from project '{}'",
                entity.getName(), serviceAccountId, projectId);
    }

    private ServiceAccountResponse toResponse(ServiceAccountEntity entity) {
        return new ServiceAccountResponse(
                entity.getId(),
                entity.getProjectId(),
                entity.getName(),
                entity.getDescription(),
                entity.getRole(),
                entity.getStatus(),
                entity.getCreatedByUserId(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
