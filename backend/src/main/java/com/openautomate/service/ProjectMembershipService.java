package com.openautomate.service;

import com.openautomate.dto.admin.AdminProjectMemberResponse;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipRequest;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipResponse;
import com.openautomate.dto.auth.AddProjectMemberRequest;
import com.openautomate.dto.auth.ProjectMemberResponse;
import com.openautomate.dto.auth.TransferProjectOwnershipRequest;
import com.openautomate.dto.auth.UpdateProjectMemberRoleRequest;
import com.openautomate.exception.InvalidMembershipOperationException;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectPermission;
import org.springframework.security.access.AccessDeniedException;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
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
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProjectMembershipService {

    private static final Logger log = LoggerFactory.getLogger(ProjectMembershipService.class);

    private final ProjectJpaRepository projectRepository;
    private final ProjectMembershipJpaRepository membershipRepository;
    private final UserJpaRepository userRepository;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;

    public ProjectMembershipService(ProjectJpaRepository projectRepository,
                                  ProjectMembershipJpaRepository membershipRepository,
                                  UserJpaRepository userRepository,
                                  ProjectSecurityService securityService,
                                  SecurityAuditService auditService) {
        this.projectRepository = projectRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.securityService = securityService;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<ProjectMemberResponse> listMembers(String projectId) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_READ);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        List<ProjectMembershipEntity> memberships = membershipRepository.findByProjectId(projectId);
        return memberships.stream().map(m -> {
            UserEntity user = m.getUser();
            if (user == null && m.getUserId() != null) {
                user = userRepository.findById(m.getUserId()).orElse(null);
            }
            String email = user != null ? user.getEmail() : "unknown";
            String fullName = user != null ? user.getFullName() : "Unknown User";
            boolean isOwner = project.getOwnerId() != null && project.getOwnerId().equals(m.getUserId());
            return new ProjectMemberResponse(
                    m.getId(),
                    m.getProjectId(),
                    m.getUserId(),
                    email,
                    fullName,
                    m.getRole(),
                    isOwner,
                    m.getCreatedAt()
            );
        }).collect(Collectors.toList());
    }

    @Transactional
    public ProjectMemberResponse addMember(String projectId, AddProjectMemberRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ProjectEntity project = projectRepository.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        if (request.getRole() == ProjectRole.OWNER) {
            throw new InvalidMembershipOperationException("Cannot assign OWNER role via addMember; use ownership transfer");
        }

        String normalizedEmail = request.getEmail().trim().toLowerCase();
        UserEntity targetUser = userRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseThrow(() -> new InvalidMembershipOperationException("No user found with email: " + normalizedEmail));

        if (targetUser.getStatus() != UserStatus.ACTIVE) {
            throw new InvalidMembershipOperationException("Cannot add user with status " + targetUser.getStatus() + " to project");
        }

        if (membershipRepository.existsByProjectIdAndUserId(projectId, targetUser.getId())) {
            throw new ProjectConflictException("User '" + normalizedEmail + "' is already a member of project '" + project.getName() + "'");
        }

        ProjectMembershipEntity membership = new ProjectMembershipEntity(projectId, targetUser.getId(), request.getRole());
        ProjectMembershipEntity saved = membershipRepository.save(membership);

        UserEntity currentUser = securityService.getCurrentUser();
        auditService.recordProjectAuditEvent(
                "PROJECT_MEMBER_ADDED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "targetUserId", targetUser.getId().toString(),
                        "targetEmail", targetUser.getEmail(),
                        "role", request.getRole().name()
                )
        );

        log.info("User '{}' added member '{}' as {} to project '{}'",
                currentUser.getEmail(), targetUser.getEmail(), request.getRole(), projectId);

        return new ProjectMemberResponse(
                saved.getId(),
                projectId,
                targetUser.getId(),
                targetUser.getEmail(),
                targetUser.getFullName(),
                saved.getRole(),
                project.getOwnerId() != null && project.getOwnerId().equals(targetUser.getId()),
                saved.getCreatedAt()
        );
    }

    @Transactional
    public ProjectMemberResponse updateMemberRole(String projectId, UUID membershipId, UpdateProjectMemberRoleRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        ProjectEntity project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        ProjectMembershipEntity membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new InvalidMembershipOperationException("Membership record not found: " + membershipId));

        if (!membership.getProjectId().equals(projectId)) {
            throw new InvalidMembershipOperationException("Membership record does not belong to project: " + projectId);
        }

        if (request.getRole() == ProjectRole.OWNER && membership.getRole() != ProjectRole.OWNER) {
            throw new InvalidMembershipOperationException("Cannot promote member to OWNER via updateMemberRole; use ownership transfer");
        }

        // Last owner invariant: prevent demoting the last owner
        if (membership.getRole() == ProjectRole.OWNER && request.getRole() != ProjectRole.OWNER) {
            long ownerCount = membershipRepository.countByProjectIdAndRole(projectId, ProjectRole.OWNER);
            if (ownerCount <= 1) {
                throw new InvalidMembershipOperationException("Cannot demote the last owner of the project");
            }
            // If this member was the project's primary owner_id, prevent leaving project owner inconsistent
            if (project.getOwnerId() != null && project.getOwnerId().equals(membership.getUserId())) {
                throw new InvalidMembershipOperationException("Cannot demote the primary project owner without transferring ownership");
            }
        }

        ProjectRole oldRole = membership.getRole();
        membership.setRole(request.getRole());
        membership.setUpdatedAt(Instant.now());
        ProjectMembershipEntity updated = membershipRepository.save(membership);

        UserEntity user = updated.getUser();
        if (user == null && updated.getUserId() != null) {
            user = userRepository.findById(updated.getUserId()).orElse(null);
        }

        UserEntity currentUser = securityService.getCurrentUser();
        auditService.recordProjectAuditEvent(
                "PROJECT_MEMBER_ROLE_CHANGED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "membershipId", membershipId.toString(),
                        "targetUserId", updated.getUserId().toString(),
                        "oldRole", oldRole.name(),
                        "newRole", request.getRole().name()
                )
        );

        log.info("User '{}' updated membership '{}' role from {} to {} in project '{}'",
                currentUser.getEmail(), membershipId, oldRole, request.getRole(), projectId);

        return new ProjectMemberResponse(
                updated.getId(),
                projectId,
                updated.getUserId(),
                user != null ? user.getEmail() : "unknown",
                user != null ? user.getFullName() : "Unknown User",
                updated.getRole(),
                project.getOwnerId() != null && project.getOwnerId().equals(updated.getUserId()),
                updated.getCreatedAt()
        );
    }

    @Transactional
    public void removeMember(String projectId, UUID membershipId) {
        ProjectEntity project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        ProjectMembershipEntity membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new InvalidMembershipOperationException("Membership record not found: " + membershipId));

        if (!membership.getProjectId().equals(projectId)) {
            throw new InvalidMembershipOperationException("Membership record does not belong to project: " + projectId);
        }

        UserEntity currentUser = securityService.getCurrentUser();
        boolean isSelfRemoval = currentUser.getId().equals(membership.getUserId());

        // If not self-removal, caller must have MEMBER_MANAGE permission
        if (!isSelfRemoval) {
            securityService.requirePermission(projectId, ProjectPermission.MEMBER_MANAGE);
        } else {
            securityService.requirePermission(projectId, ProjectPermission.PROJECT_READ);
        }

        // Last owner invariant: prevent removing the last owner
        if (membership.getRole() == ProjectRole.OWNER) {
            long ownerCount = membershipRepository.countByProjectIdAndRole(projectId, ProjectRole.OWNER);
            if (ownerCount <= 1) {
                throw new InvalidMembershipOperationException("Cannot remove the last owner of the project");
            }
            if (project.getOwnerId() != null && project.getOwnerId().equals(membership.getUserId())) {
                throw new InvalidMembershipOperationException("Cannot remove the primary project owner without transferring ownership");
            }
        }

        membershipRepository.delete(membership);

        auditService.recordProjectAuditEvent(
                "PROJECT_MEMBER_REMOVED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "membershipId", membershipId.toString(),
                        "removedUserId", membership.getUserId().toString(),
                        "isSelfRemoval", isSelfRemoval
                )
        );

        log.info("Member '{}' removed from project '{}' (selfRemoval: {})",
                membership.getUserId(), projectId, isSelfRemoval);
    }

    @Transactional
    public ProjectMemberResponse transferOwnership(String projectId, TransferProjectOwnershipRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.OWNERSHIP_TRANSFER);
        ProjectEntity project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        UserEntity newOwner;
        if (request.getNewOwnerUserId() != null) {
            newOwner = userRepository.findById(request.getNewOwnerUserId())
                    .orElseThrow(() -> new InvalidMembershipOperationException("Target user not found: " + request.getNewOwnerUserId()));
        } else if (request.getNewOwnerEmail() != null && !request.getNewOwnerEmail().isBlank()) {
            String email = request.getNewOwnerEmail().trim().toLowerCase();
            newOwner = userRepository.findByEmailIgnoreCase(email)
                    .orElseThrow(() -> new InvalidMembershipOperationException("Target user not found with email: " + email));
        } else {
            throw new InvalidMembershipOperationException("Either target user ID or email must be provided");
        }

        if (newOwner.getStatus() != UserStatus.ACTIVE) {
            throw new InvalidMembershipOperationException("Cannot transfer ownership to user with status: " + newOwner.getStatus());
        }

        if (project.getOwnerId() != null && project.getOwnerId().equals(newOwner.getId())) {
            throw new InvalidMembershipOperationException("User is already the primary owner of this project");
        }

        // Target user must be an existing member of the project to receive ownership
        ProjectMembershipEntity newOwnerMembership = membershipRepository.findByProjectIdAndUserId(projectId, newOwner.getId())
                .orElseThrow(() -> new InvalidMembershipOperationException("Target user '" + newOwner.getEmail() + "' must be an existing project member to receive ownership"));

        UUID previousOwnerId = project.getOwnerId();
        Instant now = Instant.now();

        // 1. Demote previous owner and flush so immediate partial unique index (uq_project_single_owner) is satisfied
        if (previousOwnerId != null) {
            membershipRepository.findByProjectIdAndUserId(projectId, previousOwnerId).ifPresent(prevMembership -> {
                prevMembership.setRole(ProjectRole.MAINTAINER);
                prevMembership.setUpdatedAt(now);
                membershipRepository.saveAndFlush(prevMembership);
            });
        }

        // 2. Update and flush the project's owner reference
        project.setOwnerId(newOwner.getId());
        project.setUpdatedAt(now);
        projectRepository.saveAndFlush(project);

        // 3. Promote recipient to OWNER and flush
        newOwnerMembership.setRole(ProjectRole.OWNER);
        newOwnerMembership.setUpdatedAt(now);
        ProjectMembershipEntity savedNewOwnerMembership = membershipRepository.saveAndFlush(newOwnerMembership);

        // 4. Record security audit event within active transaction (Propagation.REQUIRED)
        UserEntity currentUser = securityService.getCurrentUser();
        auditService.recordProjectAuditEventTransactional(
                "PROJECT_OWNERSHIP_TRANSFERRED",
                currentUser.getId(),
                currentUser.getEmail(),
                projectId,
                Map.of(
                        "previousOwnerId", previousOwnerId != null ? previousOwnerId.toString() : "none",
                        "newOwnerId", newOwner.getId().toString(),
                        "newOwnerEmail", newOwner.getEmail()
                )
        );

        log.info("Ownership of project '{}' transferred from {} to '{}' ({})",
                projectId, previousOwnerId, newOwner.getEmail(), newOwner.getId());

        return new ProjectMemberResponse(
                savedNewOwnerMembership.getId(),
                projectId,
                newOwner.getId(),
                newOwner.getEmail(),
                newOwner.getFullName(),
                ProjectRole.OWNER,
                true,
                savedNewOwnerMembership.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public List<AdminProjectMemberResponse> listMembersForAdmin(String projectId) {
        UserEntity admin = securityService.getCurrentUser();
        if (admin.getRoles() == null || !admin.getRoles().contains(PlatformRole.ROLE_ADMIN)) {
            throw new AccessDeniedException("Administrative privileges (ROLE_ADMIN) required for governance membership inspection");
        }

        if (!projectRepository.existsById(projectId)) {
            throw new ProjectNotFoundException("Project not found: " + projectId);
        }

        List<ProjectMembershipEntity> memberships = membershipRepository.findByProjectId(projectId);
        return memberships.stream().map(m -> {
            UserEntity user = m.getUser();
            if (user == null && m.getUserId() != null) {
                user = userRepository.findById(m.getUserId()).orElse(null);
            }
            return new AdminProjectMemberResponse(
                    m.getId(),
                    m.getUserId(),
                    user != null ? user.getEmail() : "unknown",
                    user != null ? user.getFullName() : "Unknown User",
                    m.getRole(),
                    user != null ? user.getStatus() : null,
                    m.getCreatedAt()
            );
        }).toList();
    }

    @Transactional
    public AdminTransferProjectOwnershipResponse transferOwnershipByAdmin(String projectId, AdminTransferProjectOwnershipRequest request) {
        UserEntity admin = securityService.getCurrentUser();
        if (admin.getRoles() == null || !admin.getRoles().contains(PlatformRole.ROLE_ADMIN)) {
            throw new AccessDeniedException("Administrative privileges (ROLE_ADMIN) required for ownership override");
        }

        if (request == null) {
            throw new InvalidMembershipOperationException("Transfer request payload cannot be null");
        }

        boolean hasId = request.getNewOwnerUserId() != null;
        boolean hasEmail = request.getNewOwnerEmail() != null && !request.getNewOwnerEmail().isBlank();
        if ((hasId && hasEmail) || (!hasId && !hasEmail)) {
            throw new InvalidMembershipOperationException("Exactly one of newOwnerUserId or newOwnerEmail must be provided");
        }

        if (request.getReason() == null || request.getReason().trim().isBlank()) {
            throw new InvalidMembershipOperationException("Reason for administrative ownership override is required");
        }
        String sanitizedReason = request.getReason().trim();
        if (sanitizedReason.length() > 500) {
            throw new InvalidMembershipOperationException("Reason cannot exceed 500 characters");
        }

        ProjectEntity project = projectRepository.findByIdForUpdate(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));

        UserEntity newOwner;
        if (hasId) {
            newOwner = userRepository.findById(request.getNewOwnerUserId())
                    .orElseThrow(() -> new InvalidMembershipOperationException("Target user not found: " + request.getNewOwnerUserId()));
        } else {
            String email = request.getNewOwnerEmail().trim().toLowerCase();
            newOwner = userRepository.findByEmailIgnoreCase(email)
                    .orElseThrow(() -> new InvalidMembershipOperationException("Target user not found with email: " + email));
        }

        if (newOwner.getStatus() != UserStatus.ACTIVE) {
            throw new InvalidMembershipOperationException("Cannot transfer ownership to user with status: " + newOwner.getStatus());
        }

        if (project.getOwnerId() != null && project.getOwnerId().equals(newOwner.getId())) {
            throw new ProjectConflictException("User is already the primary owner of this project");
        }

        // Target user must be an existing member of the project to receive ownership
        ProjectMembershipEntity newOwnerMembership = membershipRepository.findByProjectIdAndUserId(projectId, newOwner.getId())
                .orElseThrow(() -> new InvalidMembershipOperationException("Target user '" + newOwner.getEmail() + "' must be an existing project member to receive ownership"));

        UUID previousOwnerId = project.getOwnerId();
        Instant now = Instant.now();

        // 1. Demote previous owner and flush so immediate partial unique index (uq_project_single_owner) is satisfied
        if (previousOwnerId != null) {
            membershipRepository.findByProjectIdAndUserId(projectId, previousOwnerId).ifPresent(prevMembership -> {
                prevMembership.setRole(ProjectRole.MAINTAINER);
                prevMembership.setUpdatedAt(now);
                membershipRepository.saveAndFlush(prevMembership);
            });
        }

        // 2. Update and flush the project's owner reference
        project.setOwnerId(newOwner.getId());
        project.setUpdatedAt(now);
        projectRepository.saveAndFlush(project);

        // 3. Promote recipient to OWNER and flush
        newOwnerMembership.setRole(ProjectRole.OWNER);
        newOwnerMembership.setUpdatedAt(now);
        membershipRepository.saveAndFlush(newOwnerMembership);

        // Record security audit event within active transaction (Propagation.REQUIRED)
        auditService.recordProjectAuditEventTransactional(
                "ADMIN_PROJECT_OWNERSHIP_OVERRIDE",
                admin.getId(),
                admin.getEmail(),
                projectId,
                Map.of(
                        "administratorId", admin.getId().toString(),
                        "administratorEmail", admin.getEmail(),
                        "previousOwnerId", previousOwnerId != null ? previousOwnerId.toString() : "none",
                        "newOwnerId", newOwner.getId().toString(),
                        "newOwnerEmail", newOwner.getEmail(),
                        "reason", sanitizedReason
                )
        );

        log.info("Administrative ownership override on project '{}' from {} to '{}' ({}) executed by admin '{}'",
                projectId, previousOwnerId, newOwner.getEmail(), newOwner.getId(), admin.getEmail());

        return new AdminTransferProjectOwnershipResponse(
                projectId,
                previousOwnerId,
                newOwner.getId(),
                newOwner.getEmail(),
                ProjectRole.OWNER,
                now
        );
    }
}
