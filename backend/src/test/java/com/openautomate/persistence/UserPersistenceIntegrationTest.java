package com.openautomate.persistence;

import com.openautomate.model.ProjectType;
import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SecurityAuditEventJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SecurityAuditEventEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserPersistenceIntegrationTest {

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private SecurityAuditEventJpaRepository auditRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        projectRepository.deleteAll();
        membershipRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void shouldPersistUserWithRolesAndHashedPassword() {
        UserEntity user = new UserEntity();
        user.setEmail("engineer@openautomate.local");
        user.setFullName("Test Engineer");
        user.setPasswordHash(passwordEncoder.encode("SecretPass123!"));
        user.setStatus(UserStatus.ACTIVE);
        user.addRole(PlatformRole.ROLE_USER);

        UserEntity saved = userRepository.saveAndFlush(user);

        assertThat(saved.getId()).isNotNull();
        assertThat(userRepository.existsById(saved.getId())).isTrue();

        Optional<UserEntity> loaded = userRepository.findByEmailIgnoreCase("ENGINEER@openautomate.local");
        assertThat(loaded).isPresent();
        assertThat(loaded.get().getFullName()).isEqualTo("Test Engineer");
        assertThat(loaded.get().hasRole(PlatformRole.ROLE_USER)).isTrue();
        assertThat(passwordEncoder.matches("SecretPass123!", loaded.get().getPasswordHash())).isTrue();
    }

    @Test
    void shouldEnforceCaseInsensitiveEmailUniqueness() {
        UserEntity user1 = new UserEntity("dev@openautomate.local", passwordEncoder.encode("Pass1!"), "Dev One");
        userRepository.saveAndFlush(user1);

        UserEntity user2 = new UserEntity("DEV@OpenAutomate.LOCAL", passwordEncoder.encode("Pass2!"), "Dev Two");
        assertThatThrownBy(() -> userRepository.saveAndFlush(user2))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldPersistProjectWithMandatoryOwnerAndMembership() {
        UserEntity owner = new UserEntity("owner@openautomate.local", passwordEncoder.encode("OwnerPass1!"), "Project Owner");
        owner.addRole(PlatformRole.ROLE_USER);
        UserEntity savedOwner = userRepository.saveAndFlush(owner);

        String projectId = "proj-" + UUID.randomUUID();
        ProjectEntity project = new ProjectEntity(
                projectId,
                "Secured Test Project",
                "A project testing mandatory ownership",
                ProjectType.WEB,
                "/tmp/test-path/" + projectId,
                Instant.now(),
                Instant.now(),
                savedOwner.getId()
        );
        ProjectEntity savedProject = projectRepository.saveAndFlush(project);

        assertThat(savedProject.getOwnerId()).isEqualTo(savedOwner.getId());

        ProjectMembershipEntity membership = new ProjectMembershipEntity(savedProject.getId(), savedOwner.getId(), ProjectRole.OWNER);
        ProjectMembershipEntity savedMembership = membershipRepository.saveAndFlush(membership);

        assertThat(savedMembership.getId()).isNotNull();
        assertThat(membershipRepository.existsByProjectIdAndUserId(savedProject.getId(), savedOwner.getId())).isTrue();
        assertThat(membershipRepository.countByProjectIdAndRole(savedProject.getId(), ProjectRole.OWNER)).isEqualTo(1);
    }

    @Test
    void shouldEnforceUniqueProjectUserMembershipConstraint() {
        UserEntity user = userRepository.saveAndFlush(new UserEntity("member@openautomate.local", "hash", "Member"));
        String projectId = "proj-dup-test";
        projectRepository.saveAndFlush(new ProjectEntity(projectId, "Dup Project", "desc", ProjectType.WEB, "/tmp/p1", Instant.now(), Instant.now(), user.getId()));

        membershipRepository.saveAndFlush(new ProjectMembershipEntity(projectId, user.getId(), ProjectRole.OWNER));

        // Duplicate membership for same (projectId, userId) must be rejected by unique constraint
        ProjectMembershipEntity duplicate = new ProjectMembershipEntity(projectId, user.getId(), ProjectRole.MAINTAINER);
        assertThatThrownBy(() -> membershipRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void shouldPersistSecurityAuditEvent() {
        UserEntity admin = userRepository.saveAndFlush(new UserEntity("audit-user@openautomate.local", "hash", "Admin"));

        String uniqueEventType = "USER_LOGIN_SUCCESS_" + UUID.randomUUID();
        SecurityAuditEventEntity event = new SecurityAuditEventEntity(
                uniqueEventType,
                admin.getId(),
                admin.getEmail(),
                "127.0.0.1",
                "Mozilla/5.0",
                null,
                "{\"authMethod\":\"PASSWORD\"}"
        );

        SecurityAuditEventEntity savedEvent = auditRepository.saveAndFlush(event);
        assertThat(savedEvent.getId()).isNotNull();
        assertThat(auditRepository.findByEventType(uniqueEventType)).hasSize(1);
    }
}
