package com.openautomate.service;

import com.openautomate.model.Project;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.execution.ProjectResourceResolver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Service managing project registration and operational project metadata in
 * PostgreSQL.
 * Replaces the obsolete flat projects-registry.json file.
 */
@Service
public class ProjectRegistryService implements ProjectResourceResolver {

    private static final Logger log = LoggerFactory.getLogger(ProjectRegistryService.class);

    private final ProjectJpaRepository projectRepository;
    private final com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;

    @org.springframework.beans.factory.annotation.Autowired
    public ProjectRegistryService(ProjectJpaRepository projectRepository,
            com.openautomate.repository.ProjectMembershipJpaRepository membershipRepository) {
        this.projectRepository = java.util.Objects.requireNonNull(projectRepository,
                "ProjectJpaRepository must not be null");
        this.membershipRepository = java.util.Objects.requireNonNull(membershipRepository,
                "ProjectMembershipJpaRepository must not be null");
    }

    @Transactional(readOnly = true)
    public List<Project> findAll() {
        return projectRepository.findAll().stream()
                .map(ProjectEntity::toModel)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Optional<Project> findById(String id) {
        if (id == null)
            return Optional.empty();
        return projectRepository.findById(id).map(ProjectEntity::toModel);
    }

    @Transactional(readOnly = true)
    public Optional<Project> findByName(String name) {
        if (name == null || name.trim().isEmpty())
            return Optional.empty();
        return projectRepository.findByNameIgnoreCase(name.trim()).map(ProjectEntity::toModel);
    }

    @Transactional(readOnly = true)
    public Optional<Project> findByPath(String path) {
        if (path == null || path.trim().isEmpty())
            return Optional.empty();
        return projectRepository.findByFilesystemPath(path.trim()).map(ProjectEntity::toModel);
    }

    @Transactional
    public Project save(Project project) {
        if (project.getId() == null || project.getId().trim().isEmpty()) {
            project.setId(UUID.randomUUID().toString());
        }
        if (project.getCreatedAt() == null) {
            project.setCreatedAt(Instant.now());
        }
        project.setUpdatedAt(Instant.now());

        // Mandatory ownership invariant: ensure ownerId is populated
        if (project.getOwnerId() == null) {
            throw new IllegalStateException(
                    "Project ownerId is mandatory and must be populated from authenticated identity");
        }

        // Ensure createdBy audit column is populated
        if (project.getCreatedBy() == null && project.getOwnerId() != null) {
            project.setCreatedBy(project.getOwnerId().toString());
        }

        ProjectEntity entity = ProjectEntity.fromModel(project);
        ProjectEntity saved = projectRepository.save(entity);

        // Ensure matching OWNER membership exists in project_memberships
        if (!membershipRepository.existsByProjectIdAndUserId(saved.getId(), saved.getOwnerId())) {
            membershipRepository.save(new com.openautomate.repository.entity.ProjectMembershipEntity(
                    saved.getId(), saved.getOwnerId(), com.openautomate.model.auth.ProjectRole.OWNER));
        }

        log.info("Saved project '{}' with ID {} and owner {} to PostgreSQL", saved.getName(), saved.getId(),
                saved.getOwnerId());
        return saved.toModel();
    }

    /**
     * Unregisters a project from PostgreSQL.
     * Note: This does NOT delete the actual project definition files on disk.
     */
    @Transactional
    public boolean deleteById(String id) {
        if (id == null)
            return false;
        if (projectRepository.existsById(id)) {
            projectRepository.deleteById(id);
            log.info("Unregistered project ID {} from PostgreSQL", id);
            return true;
        }
        return false;
    }

    @Transactional
    public void clear() {
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("SET search_path TO public");
            jdbcTemplate.execute("UPDATE public.platform_bootstrap_state SET dev_admin_user_id = NULL");
            jdbcTemplate.execute(
                    "TRUNCATE public.dev_admin_transfer_history, public.project_memberships, public.project_git_credentials, public.service_accounts, public.project_concurrency_quotas, public.suite_test_case_executions, public.suite_executions, public.suite_schedules, public.execution_dispatch_queue, public.concurrency_reservations, public.worker_session_leases, public.imported_traces, public.datasets, public.dataset_variable_mappings, public.execution_artifacts, public.executions, public.projects CASCADE");
        } else {
            if (membershipRepository != null) {
                membershipRepository.deleteAll();
            }
            projectRepository.deleteAll();
        }
        log.info("Cleared all registered projects from PostgreSQL");
    }

    @Override
    @Transactional(readOnly = true)
    public Path resolveResourceRoot(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("Project ID cannot be null or blank");
        }
        return projectRepository.findById(projectId)
                .map(entity -> {
                    String fsPath = entity.getFilesystemPath();
                    if (fsPath == null || fsPath.isBlank()) {
                        throw new IllegalStateException("Project '" + projectId + "' has no configured filesystem path");
                    }
                    return Paths.get(fsPath).resolve("resources").normalize();
                })
                .orElseThrow(() -> new IllegalArgumentException("Project not found with ID: " + projectId));
    }
}
