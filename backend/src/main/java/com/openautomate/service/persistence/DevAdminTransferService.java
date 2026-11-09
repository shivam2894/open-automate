package com.openautomate.service.persistence;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.DevAdminTransferHistoryJpaRepository;
import com.openautomate.repository.PlatformBootstrapStateJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.UserPlatformRoleJpaRepository;
import com.openautomate.repository.entity.DevAdminTransferHistoryEntity;
import com.openautomate.repository.entity.PlatformBootstrapStateEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.repository.entity.UserPlatformRoleEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Service managing atomic DEV_ADMIN ownership transfers strictly governed by
 * the Canonical Global Lock Hierarchy:
 * 1. platform_bootstrap_state (id ASC)
 * 2. users (id ASC)
 * 3. user_platform_roles (user_id ASC, role ASC)
 */
@Service
public class DevAdminTransferService {

    private static final Logger log = LoggerFactory.getLogger(DevAdminTransferService.class);

    private final PlatformBootstrapStateJpaRepository bootstrapRepository;
    private final UserJpaRepository userRepository;
    private final UserPlatformRoleJpaRepository roleRepository;
    private final DevAdminTransferHistoryJpaRepository historyRepository;
    private final SecurityAuditEventJpaRepository auditRepository;
    private final JdbcTemplate jdbcTemplate;

    public DevAdminTransferService(PlatformBootstrapStateJpaRepository bootstrapRepository,
                                  UserJpaRepository userRepository,
                                  UserPlatformRoleJpaRepository roleRepository,
                                  DevAdminTransferHistoryJpaRepository historyRepository,
                                  SecurityAuditEventJpaRepository auditRepository,
                                  JdbcTemplate jdbcTemplate) {
        this.bootstrapRepository = bootstrapRepository;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.historyRepository = historyRepository;
        this.auditRepository = auditRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Executes user-initiated transfer of DEV_ADMIN ownership to targetUserId.
     */
    @Transactional
    public void transferOwnership(UUID currentDevAdminId, UUID targetUserId, String reason, String clientIp) {
        if (targetUserId == null || Objects.equals(currentDevAdminId, targetUserId)) {
            throw new IllegalArgumentException("Target user must be different from current DEV_ADMIN");
        }
        if (reason == null || reason.trim().isBlank()) {
            throw new IllegalArgumentException("Transfer reason is mandatory");
        }

        // Canonical Position 1: Lock platform_bootstrap_state
        PlatformBootstrapStateEntity state = bootstrapRepository.findGlobalStateForUpdate()
                .orElseThrow(() -> new IllegalStateException("Bootstrap state anchor missing"));

        if (!state.isBootstrapped() || !Objects.equals(state.getDevAdminUserId(), currentDevAdminId)) {
            throw new IllegalStateException("Initiating user is not the active DEV_ADMIN");
        }

        // Canonical Position 2: Lock participating users in ASC primary key order
        UUID firstLock = currentDevAdminId.compareTo(targetUserId) < 0 ? currentDevAdminId : targetUserId;
        UUID secondLock = currentDevAdminId.compareTo(targetUserId) < 0 ? targetUserId : currentDevAdminId;

        UserEntity firstUser = userRepository.findByIdForUpdate(firstLock)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + firstLock));
        UserEntity secondUser = userRepository.findByIdForUpdate(secondLock)
                .orElseThrow(() -> new IllegalArgumentException("User not found: " + secondLock));

        UserEntity formerAdmin = Objects.equals(firstUser.getId(), currentDevAdminId) ? firstUser : secondUser;
        UserEntity targetUser = Objects.equals(firstUser.getId(), targetUserId) ? firstUser : secondUser;

        if (targetUser.getStatus() != UserStatus.ACTIVE) {
            throw new IllegalStateException("Target user is not ACTIVE (status: " + targetUser.getStatus() + ")");
        }

        // Canonical Position 3: Lock and update user_platform_roles (user_id ASC, role ASC)
        UUID firstUserRoles = firstLock;
        UUID secondUserRoles = secondLock;

        jdbcTemplate.query("SELECT user_id, role FROM user_platform_roles WHERE user_id IN (?, ?) ORDER BY user_id ASC, role ASC FOR UPDATE",
                (rs, rowNum) -> null, firstUserRoles, secondUserRoles);

        boolean formerHasAdmin = roleRepository.existsByUserIdAndRole(formerAdmin.getId(), PlatformRole.ROLE_ADMIN);
        boolean targetHasAdmin = roleRepository.existsByUserIdAndRole(targetUser.getId(), PlatformRole.ROLE_ADMIN);

        // Demote former DEV_ADMIN to ROLE_ADMIN
        roleRepository.deleteByUserIdAndRole(formerAdmin.getId(), PlatformRole.ROLE_DEV_ADMIN);
        if (!formerHasAdmin) {
            roleRepository.save(new UserPlatformRoleEntity(formerAdmin, PlatformRole.ROLE_ADMIN));
        }

        // Promote target to ROLE_DEV_ADMIN
        if (targetHasAdmin) {
            roleRepository.deleteByUserIdAndRole(targetUser.getId(), PlatformRole.ROLE_ADMIN);
        }
        roleRepository.save(new UserPlatformRoleEntity(targetUser, PlatformRole.ROLE_DEV_ADMIN));
        roleRepository.flush();

        // Update platform_bootstrap_state anchor
        state.setDevAdminUserId(targetUser.getId());
        bootstrapRepository.saveAndFlush(state);

        // Invalidate active sessions immediately
        formerAdmin.setSessionRevocationEpoch(formerAdmin.getSessionRevocationEpoch() + 1);
        formerAdmin.setUpdatedAt(Instant.now());
        targetUser.setSessionRevocationEpoch(targetUser.getSessionRevocationEpoch() + 1);
        targetUser.setUpdatedAt(Instant.now());
        userRepository.save(formerAdmin);
        userRepository.save(targetUser);
        userRepository.flush();

        // Record immutable transfer audit entry
        DevAdminTransferHistoryEntity history = new DevAdminTransferHistoryEntity();
        history.setPriorDevAdminId(formerAdmin.getId());
        history.setNewDevAdminId(targetUser.getId());
        history.setInitiatedBy(formerAdmin.getId());
        history.setTransferType("USER_INITIATED");
        history.setReason(reason.trim());
        history.setClientIp(clientIp);
        history.setCreatedAt(Instant.now());
        historyRepository.save(history);

        // Record security audit event
        SecurityAuditEventEntity audit = new SecurityAuditEventEntity();
        audit.setEventType("DEV_ADMIN_OWNERSHIP_TRANSFERRED");
        audit.setUserId(formerAdmin.getId());
        audit.setUserEmail(formerAdmin.getEmail());
        audit.setTargetResource("users");
        audit.setProjectId(targetUser.getId().toString());
        audit.setIpAddress(clientIp);
        audit.setDescription("DEV_ADMIN transferred from " + formerAdmin.getEmail() + " to " + targetUser.getEmail() + ": " + reason);
        audit.setCreatedAt(Instant.now());
        auditRepository.save(audit);

        log.info("Successfully transferred DEV_ADMIN from {} to {}", formerAdmin.getId(), targetUser.getId());
    }

    /**
     * Invokes the hardened emergency recovery stored procedure:
     * openautomate_system.emergency_transfer_dev_admin(UUID, TEXT, VARCHAR, VARCHAR)
     */
    @Transactional
    public void executeEmergencyCliRecovery(UUID targetUserId, String reason, String operatorId, String clientIp) {
        jdbcTemplate.update("CALL openautomate_system.emergency_transfer_dev_admin(?, ?, ?, ?)",
                targetUserId, reason, operatorId, clientIp);
    }
}

