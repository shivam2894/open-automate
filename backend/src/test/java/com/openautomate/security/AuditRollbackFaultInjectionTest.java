package com.openautomate.security;

import com.openautomate.dto.auth.TransferProjectOwnershipRequest;
import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.*;
import com.openautomate.repository.entity.*;
import com.openautomate.service.ProjectMembershipService;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.File;
import java.nio.file.Files;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
public class AuditRollbackFaultInjectionTest {

        @Autowired
        private ProjectJpaRepository projectRepository;

        @Autowired
        private ProjectMembershipJpaRepository membershipRepository;

        @Autowired
        private UserJpaRepository userRepository;

        @Autowired
        private PasswordEncoder passwordEncoder;

        @Autowired
        private ProjectMembershipService projectMembershipService;

        @Autowired
        private SecurityAuditService auditService;

        @Autowired
        private PlatformTransactionManager transactionManager;

        @MockitoSpyBean
        private SecurityAuditEventJpaRepository auditRepository;

        private UserEntity ownerUser;
        private UserEntity maintainerUser;
        private ProjectEntity testProject;

        @BeforeEach
        void setUp() throws Exception {
                // Reset spy interactions and clean data
                reset(auditRepository);

                projectRepository.deleteAll();
                membershipRepository.deleteAll();
                userRepository.deleteAll();

                // 1. Create owner and maintainer users
                ownerUser = new UserEntity("owner@audit-fault.local", passwordEncoder.encode("Pass123!"), "Owner User");
                ownerUser.addRole(PlatformRole.ROLE_USER);
                ownerUser.setStatus(UserStatus.ACTIVE);
                ownerUser = userRepository.saveAndFlush(ownerUser);

                maintainerUser = new UserEntity("maintainer@audit-fault.local", passwordEncoder.encode("Pass123!"),
                                "Maintainer User");
                maintainerUser.addRole(PlatformRole.ROLE_USER);
                maintainerUser.setStatus(UserStatus.ACTIVE);
                maintainerUser = userRepository.saveAndFlush(maintainerUser);

                // 2. Create Project and Memberships in single transaction
                File dir = Files.createTempDirectory("oa-audit-fault-").toFile();
                dir.deleteOnExit();

                testProject = new ProjectEntity(
                                "audit-fault-proj",
                                "Fault Test Project",
                                "Description",
                                ProjectType.WEB,
                                dir.getAbsolutePath(),
                                Instant.now(),
                                Instant.now(),
                                ownerUser.getId());

                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                        projectRepository.save(testProject);
                        membershipRepository.save(new ProjectMembershipEntity(testProject.getId(), ownerUser.getId(),
                                        ProjectRole.OWNER));
                        membershipRepository.save(new ProjectMembershipEntity(testProject.getId(),
                                        maintainerUser.getId(), ProjectRole.MAINTAINER));
                });

                // 3. Authenticate as ownerUser in SecurityContextHolder
                SecurityUser securityUser = new SecurityUser(ownerUser);
                SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(securityUser, null,
                                                securityUser.getAuthorities()));
        }

        @Test
        @DisplayName("AUDIT-01: Failure to persist mandatory security audit event rolls back project mutation")
        void testAudit01_auditPersistenceFailureRollsBackProjectMutation() {
                // Inject fault: spy throws runtime exception when saving audit event
                doThrow(new RuntimeException("Simulated audit disk failure: table full"))
                                .when(auditRepository).save(any(SecurityAuditEventEntity.class));

                TransferProjectOwnershipRequest req = new TransferProjectOwnershipRequest(maintainerUser.getId());

                // Attempting ownership transfer must fail
                assertThatThrownBy(() -> projectMembershipService.transferOwnership(testProject.getId(), req))
                                .isInstanceOf(IllegalStateException.class)
                                .hasMessageContaining("Failed to persist security audit event");

                // Verify that database mutation was completely rolled back:
                // 1. Project owner is still ownerUser
                ProjectEntity reloadedProject = projectRepository.findById(testProject.getId()).orElseThrow();
                assertThat(reloadedProject.getOwnerId()).isEqualTo(ownerUser.getId());

                // 2. Owner user is still OWNER
                ProjectMembershipEntity ownerMembership = membershipRepository
                                .findByProjectIdAndUserId(testProject.getId(), ownerUser.getId()).orElseThrow();
                assertThat(ownerMembership.getRole()).isEqualTo(ProjectRole.OWNER);

                // 3. Maintainer user is still MAINTAINER (not promoted)
                ProjectMembershipEntity maintainerMembership = membershipRepository
                                .findByProjectIdAndUserId(testProject.getId(), maintainerUser.getId()).orElseThrow();
                assertThat(maintainerMembership.getRole()).isEqualTo(ProjectRole.MAINTAINER);
        }

        @Test
        @DisplayName("AUDIT-02: Business operation failure rolls back transactional audit event, preventing phantom records")
        void testAudit02_businessFailureRollsBackTransactionalAuditEvent() {
                reset(auditRepository);

                TransactionTemplate tx = new TransactionTemplate(transactionManager);

                assertThatThrownBy(() -> {
                        tx.executeWithoutResult(status -> {
                                // Record transactional audit event
                                auditService.recordProjectAuditEventTransactional(
                                                "TEST_PROJECT_OPERATION",
                                                ownerUser.getId(),
                                                ownerUser.getEmail(),
                                                testProject.getId(),
                                                Map.of("step", "in-progress"));

                                // Business logic fails later in transaction
                                throw new RuntimeException("Simulated downstream business error");
                        });
                }).hasMessageContaining("Simulated downstream business error");

                // Verify zero phantom audit records exist in database
                assertThat(auditRepository.findAll().stream()
                                .anyMatch(a -> "TEST_PROJECT_OPERATION".equals(a.getEventType()))).isFalse();
        }
}
