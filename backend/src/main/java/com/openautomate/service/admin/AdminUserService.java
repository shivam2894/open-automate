package com.openautomate.service.admin;

import com.openautomate.dto.admin.*;
import com.openautomate.exception.ProjectConflictException;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.session.SessionRevocationCacheService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.persistence.DevAdminTransferService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service managing platform user provisioning and account lifecycle (Stage 8E10).
 *
 * Invariants:
 * 1. Only accessible by callers with ROLE_ADMIN.
 * 2. Does not grant implicit project membership or bypass project isolation.
 * 3. Newly provisioned users require password change on first login.
 * 4. Protects the last active platform administrator from deactivation.
 * 5. Prevents an administrator from deactivating their own currently authenticated account.
 * 6. Prevents deactivating a user who owns active projects until project ownership has been transferred.
 * 7. Generates cryptographically secure temporary passwords; never persists or logs plaintext passwords.
 * 8. Records structured audit events in security_audit_events without leaking credentials.
 */
@Service
@PreAuthorize("hasRole('ROLE_ADMIN')")
public class AdminUserService {

    private static final Logger log = LoggerFactory.getLogger(AdminUserService.class);

    private final UserJpaRepository userRepository;
    private final ProjectJpaRepository projectRepository;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final SessionRevocationCacheService sessionRevocationCacheService;
    private final DevAdminTransferService devAdminTransferService;
    private final SecureRandom secureRandom = new SecureRandom();

    public AdminUserService(UserJpaRepository userRepository,
                            ProjectJpaRepository projectRepository,
                            ProjectSecurityService securityService,
                            SecurityAuditService auditService,
                            PasswordEncoder passwordEncoder) {
        this(userRepository, projectRepository, securityService, auditService, passwordEncoder, null, null);
    }

    @Autowired
    public AdminUserService(UserJpaRepository userRepository,
                            ProjectJpaRepository projectRepository,
                            ProjectSecurityService securityService,
                            SecurityAuditService auditService,
                            PasswordEncoder passwordEncoder,
                            @Autowired(required = false) SessionRevocationCacheService sessionRevocationCacheService,
                            @Autowired(required = false) DevAdminTransferService devAdminTransferService) {
        this.userRepository = userRepository;
        this.projectRepository = projectRepository;
        this.securityService = securityService;
        this.auditService = auditService;
        this.passwordEncoder = passwordEncoder;
        this.sessionRevocationCacheService = sessionRevocationCacheService;
        this.devAdminTransferService = devAdminTransferService;
    }

    @Transactional
    public CreateUserResponse createUser(CreateUserRequest request) {
        String normalizedEmail = request.getEmail() != null ? request.getEmail().trim().toLowerCase() : "";
        if (normalizedEmail.isBlank()) {
            throw new IllegalArgumentException("Email address cannot be blank");
        }

        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new ProjectConflictException("A user with email '" + normalizedEmail + "' already exists");
        }

        String rawTemporaryPassword = generateSecureRandomPassword();
        String passwordHash = passwordEncoder.encode(rawTemporaryPassword);

        UserEntity user = new UserEntity(normalizedEmail, passwordHash, request.getFullName().trim());
        user.setStatus(UserStatus.ACTIVE);
        user.setMustChangePassword(true);
        user.addRole(PlatformRole.ROLE_USER);

        if (request.isAdmin()) {
            user.addRole(PlatformRole.ROLE_ADMIN);
        }

        UserEntity saved = userRepository.saveAndFlush(user);

        UserEntity currentUser = securityService.getCurrentUser();
        auditService.recordAuditEvent(
                "ADMIN_USER_CREATED",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "createdUserId", saved.getId().toString(),
                        "createdEmail", saved.getEmail(),
                        "roles", saved.getRoles().stream().map(Enum::name).collect(Collectors.toList()),
                        "mustChangePassword", true
                )
        );

        log.info("Administrator '{}' provisioned new user '{}' (id: {}, admin: {})",
                currentUser.getEmail(), saved.getEmail(), saved.getId(), request.isAdmin());

        AdminUserResponse userResponse = AdminUserResponse.fromEntity(saved, 0);
        return new CreateUserResponse(userResponse, rawTemporaryPassword);
    }

    @Transactional(readOnly = true)
    public AdminUserPageResponse listUsers(String search, UserStatus status, int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(100, Math.max(1, size));
        Pageable pageable = PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt"));

        String cleanSearch = search != null ? search.trim() : null;
        Page<UserEntity> userPage = userRepository.searchUsers(cleanSearch, status, pageable);

        List<AdminUserResponse> dtos = userPage.getContent().stream().map(u -> {
            long ownedCount = projectRepository.countByOwnerId(u.getId());
            return AdminUserResponse.fromEntity(u, ownedCount);
        }).collect(Collectors.toList());

        return new AdminUserPageResponse(
                dtos,
                userPage.getNumber(),
                userPage.getSize(),
                userPage.getTotalElements(),
                userPage.getTotalPages(),
                userPage.isLast()
        );
    }

    @Transactional(readOnly = true)
    public AdminUserResponse getUser(UUID userId) {
        UserEntity user = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
        long ownedCount = projectRepository.countByOwnerId(user.getId());
        return AdminUserResponse.fromEntity(user, ownedCount);
    }

    @Transactional
    public AdminUserResponse updateUserStatus(UUID userId, UpdateUserStatusRequest request) {
        UserEntity targetUser = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));

        UserEntity currentUser = securityService.getCurrentUser();
        UserStatus newStatus = request.getStatus();

        // 1. Prevent self-deactivation or self-suspension
        if (currentUser.getId().equals(targetUser.getId()) && newStatus != UserStatus.ACTIVE) {
            throw new IllegalArgumentException("Cannot deactivate or suspend your own administrator account");
        }

        // 2. Prevent deactivating the last active administrator
        if (targetUser.hasRole(PlatformRole.ROLE_ADMIN) && targetUser.getStatus() == UserStatus.ACTIVE && newStatus != UserStatus.ACTIVE) {
            long activeAdminCount = userRepository.countByRoleAndStatus(PlatformRole.ROLE_ADMIN, UserStatus.ACTIVE);
            if (activeAdminCount <= 1) {
                throw new ProjectConflictException("Cannot deactivate the last active administrator on the platform");
            }
        }

        // 3. Preserve mandatory project ownership: reject deactivating users who own active projects
        if (newStatus != UserStatus.ACTIVE) {
            long ownedProjectCount = projectRepository.countByOwnerId(targetUser.getId());
            if (ownedProjectCount > 0) {
                List<ProjectEntity> ownedProjects = projectRepository.findByOwnerId(targetUser.getId());
                String projectNames = ownedProjects.stream().map(ProjectEntity::getName).limit(3).collect(Collectors.joining(", "));
                if (ownedProjects.size() > 3) {
                    projectNames += " and " + (ownedProjects.size() - 3) + " more";
                }
                throw new ProjectConflictException("Cannot deactivate user '" + targetUser.getEmail() +
                        "' because they are the primary owner of " + ownedProjectCount +
                        " project(s) (" + projectNames + "). Transfer project ownership before deactivating.");
            }
        }

        UserStatus previousStatus = targetUser.getStatus();
        targetUser.setStatus(newStatus);
        if (newStatus != UserStatus.ACTIVE) {
            targetUser.setSessionRevocationEpoch(targetUser.getSessionRevocationEpoch() + 1);
        }
        targetUser.setUpdatedAt(Instant.now());
        UserEntity saved = userRepository.saveAndFlush(targetUser);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(saved.getId());
        }

        auditService.recordAuditEvent(
                "ADMIN_USER_STATUS_CHANGED",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "targetUserId", saved.getId().toString(),
                        "targetEmail", saved.getEmail(),
                        "previousStatus", previousStatus.name(),
                        "newStatus", newStatus.name()
                )
        );

        log.info("Administrator '{}' changed status of user '{}' from {} to {}",
                currentUser.getEmail(), saved.getEmail(), previousStatus, newStatus);

        long ownedCount = projectRepository.countByOwnerId(saved.getId());
        return AdminUserResponse.fromEntity(saved, ownedCount);
    }

    @Transactional
    public AdminUserResponse updateUserRoles(UUID userId, UpdateUserRolesRequest request) {
        UserEntity targetUser = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));

        UserEntity currentUser = securityService.getCurrentUser();

        Set<PlatformRole> desiredRoles = new HashSet<>();
        if (request.getRoles() != null && !request.getRoles().isEmpty()) {
            desiredRoles.addAll(request.getRoles());
        } else if (request.getAdmin() != null) {
            desiredRoles.add(PlatformRole.ROLE_USER);
            if (request.getAdmin()) {
                desiredRoles.add(PlatformRole.ROLE_ADMIN);
            }
        } else {
            throw new IllegalArgumentException("Either 'roles' or 'admin' flag must be provided");
        }
        desiredRoles.add(PlatformRole.ROLE_USER);

        // DEV_ADMIN role cannot be granted through regular role assignment
        if (desiredRoles.contains(PlatformRole.ROLE_DEV_ADMIN) && !targetUser.hasRole(PlatformRole.ROLE_DEV_ADMIN)) {
            throw new IllegalArgumentException("DEV_ADMIN role cannot be assigned directly; use DEV_ADMIN transfer ownership.");
        }
        // Preserve DEV_ADMIN role if the user already holds it
        if (targetUser.hasRole(PlatformRole.ROLE_DEV_ADMIN)) {
            desiredRoles.add(PlatformRole.ROLE_DEV_ADMIN);
        }

        boolean currentlyAdmin = targetUser.hasRole(PlatformRole.ROLE_ADMIN);
        boolean willBeAdmin = desiredRoles.contains(PlatformRole.ROLE_ADMIN);

        // 1. Prevent self-demotion
        if (currentlyAdmin && !willBeAdmin && currentUser.getId().equals(targetUser.getId())) {
            throw new IllegalArgumentException("Cannot revoke administrator role from your own administrator account");
        }

        // 2. Prevent removing administrator role from the last active administrator
        if (currentlyAdmin && !willBeAdmin && targetUser.getStatus() == UserStatus.ACTIVE) {
            long activeAdminCount = userRepository.countByRoleAndStatus(PlatformRole.ROLE_ADMIN, UserStatus.ACTIVE);
            if (activeAdminCount <= 1) {
                throw new ProjectConflictException("Cannot remove administrator role from the last active administrator on the platform");
            }
        }

        Set<PlatformRole> previousRoles = new HashSet<>(targetUser.getRoles());
        targetUser.setRoles(desiredRoles);
        targetUser.setSessionRevocationEpoch(targetUser.getSessionRevocationEpoch() + 1);
        targetUser.setUpdatedAt(Instant.now());
        UserEntity saved = userRepository.saveAndFlush(targetUser);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(saved.getId());
        }

        auditService.recordAuditEvent(
                "ADMIN_USER_ROLES_CHANGED",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "targetUserId", saved.getId().toString(),
                        "targetEmail", saved.getEmail(),
                        "previousRoles", previousRoles.stream().map(Enum::name).collect(Collectors.toList()),
                        "newRoles", saved.getRoles().stream().map(Enum::name).collect(Collectors.toList())
                )
        );

        log.info("Administrator '{}' changed roles of user '{}' from {} to {}",
                currentUser.getEmail(), saved.getEmail(), previousRoles, saved.getRoles());

        long ownedCount = projectRepository.countByOwnerId(saved.getId());
        return AdminUserResponse.fromEntity(saved, ownedCount);
    }

    @Transactional
    public ResetPasswordResponse resetPassword(UUID userId) {
        UserEntity targetUser = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));

        String rawTemporaryPassword = generateSecureRandomPassword();
        targetUser.setPasswordHash(passwordEncoder.encode(rawTemporaryPassword));
        targetUser.setMustChangePassword(true);
        targetUser.setFailedLoginAttempts(0);
        targetUser.setLockedUntil(null);
        targetUser.setSessionRevocationEpoch(targetUser.getSessionRevocationEpoch() + 1);
        targetUser.setUpdatedAt(Instant.now());
        UserEntity saved = userRepository.saveAndFlush(targetUser);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(saved.getId());
        }

        UserEntity currentUser = securityService.getCurrentUser();
        auditService.recordAuditEvent(
                "ADMIN_USER_PASSWORD_RESET",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "targetUserId", saved.getId().toString(),
                        "targetEmail", saved.getEmail(),
                        "mustChangePassword", true
                )
        );

        log.info("Administrator '{}' generated a temporary password reset for user '{}'",
                currentUser.getEmail(), saved.getEmail());

        return new ResetPasswordResponse(saved.getId(), saved.getEmail(), rawTemporaryPassword);
    }

    @Transactional
    public AdminUserResponse unlockAccount(UUID userId) {
        UserEntity targetUser = userRepository.findById(userId)
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));

        int previousAttempts = targetUser.getFailedLoginAttempts();
        Instant previousLockedUntil = targetUser.getLockedUntil();

        targetUser.setFailedLoginAttempts(0);
        targetUser.setLockedUntil(null);
        targetUser.setUpdatedAt(Instant.now());
        UserEntity saved = userRepository.saveAndFlush(targetUser);
        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(saved.getId());
        }

        UserEntity currentUser = securityService.getCurrentUser();
        auditService.recordAuditEvent(
                "ADMIN_USER_UNLOCKED",
                currentUser.getId(),
                currentUser.getEmail(),
                null,
                null,
                Map.of(
                        "targetUserId", saved.getId().toString(),
                        "targetEmail", saved.getEmail(),
                        "previousFailedAttempts", previousAttempts,
                        "previousLockedUntil", previousLockedUntil != null ? previousLockedUntil.toString() : "none"
                )
        );

        log.info("Administrator '{}' unlocked account for user '{}'",
                currentUser.getEmail(), saved.getEmail());

        long ownedCount = projectRepository.countByOwnerId(saved.getId());
        return AdminUserResponse.fromEntity(saved, ownedCount);
    }

    @Transactional
    public TransferDevAdminResponse transferDevAdminOwnership(UUID targetUserId, TransferDevAdminRequest request, String clientIp) {
        if (devAdminTransferService == null) {
            throw new IllegalStateException("DEV_ADMIN transfer service is not available");
        }
        UserEntity currentUser = securityService.getCurrentUser();
        if (!currentUser.hasRole(PlatformRole.ROLE_DEV_ADMIN)) {
            throw new AccessDeniedException("Only the active Platform Developer Administrator (DEV_ADMIN) can transfer ownership");
        }

        devAdminTransferService.transferOwnership(
                currentUser.getId(),
                targetUserId,
                request.getReason(),
                clientIp != null ? clientIp : "127.0.0.1"
        );

        if (sessionRevocationCacheService != null) {
            sessionRevocationCacheService.evictSession(currentUser.getId());
            sessionRevocationCacheService.evictSession(targetUserId);
        }

        return new TransferDevAdminResponse(
                currentUser.getId(),
                targetUserId,
                "Platform Developer Administrator (DEV_ADMIN) ownership successfully transferred",
                Instant.now()
        );
    }

    private String generateSecureRandomPassword() {
        byte[] bytes = new byte[12];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
