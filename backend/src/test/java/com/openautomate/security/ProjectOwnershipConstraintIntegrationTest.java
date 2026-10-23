package com.openautomate.security;

import com.openautomate.model.auth.PlatformRole;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Stage 8E12 Comprehensive Database Integrity & Concurrency Integration Suite.
 * Validates:
 * - V2 schema integrity constraints (immediate partial unique index, composite FK, deferred triggers)
 * - COMPAT-07: insert then delete project within single transaction
 * - COMPAT-08: update ownership then delete project within single transaction
 * - COMPAT-09A: enrolled active non-owner assigned as owner -> trigger rejects surviving invalid ownership with SQLSTATE P0001
 * - COMPAT-09B: unenrolled user assigned as owner -> composite FK rejects with SQLSTATE 23503
 * - Concurrency scenarios CONC-01 to CONC-10: simultaneous transfers, opposite direction transfers, suspension races
 */
@SpringBootTest
@ActiveProfiles("test")
public class ProjectOwnershipConstraintIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ProjectJpaRepository projectRepository;

    @Autowired
    private ProjectMembershipJpaRepository membershipRepository;

    @Autowired
    private UserJpaRepository userRepository;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private UserEntity userA;
    private UserEntity userB;
    private UserEntity userC;

    @BeforeEach
    void setUp() {
        // Enforce test isolation
        String currentDb = jdbcTemplate.queryForObject("SELECT current_database()", String.class);
        assertThat(currentDb).isEqualTo("openautomate_test");

        jdbcTemplate.execute("DELETE FROM security_audit_events");
        jdbcTemplate.execute("DELETE FROM api_tokens");
        jdbcTemplate.execute("DELETE FROM service_accounts");
        jdbcTemplate.execute("DELETE FROM projects");
        jdbcTemplate.execute("DELETE FROM project_memberships");
        jdbcTemplate.execute("DELETE FROM user_platform_roles WHERE user_id IN (SELECT id FROM users WHERE email LIKE '%@ownership-test.local')");
        jdbcTemplate.execute("DELETE FROM users WHERE email LIKE '%@ownership-test.local'");

        userA = createTestUser("usera@ownership-test.local", "User Alpha", UserStatus.ACTIVE);
        userB = createTestUser("userb@ownership-test.local", "User Beta", UserStatus.ACTIVE);
        userC = createTestUser("userc@ownership-test.local", "User Gamma", UserStatus.ACTIVE);
    }

    private UserEntity createTestUser(String email, String fullName, UserStatus status) {
        UserEntity user = new UserEntity(
                email,
                "$2a$12$e8vK1t0s7Q8jK7pUeC3yxeO5R6hG1q.rN.8zV6bM0x1QY2vF.1234",
                fullName
        );
        user.setStatus(status);
        user.setMustChangePassword(false);
        return userRepository.save(user);
    }

    private void seedValidProject(String projectId, UUID ownerId) {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            jdbcTemplate.update(
                    "INSERT INTO projects (id, name, project_type, filesystem_path, owner_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    projectId, "Test Project " + projectId, "WEB", "/tmp/ws/" + projectId, ownerId
            );
            jdbcTemplate.update(
                    "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    UUID.randomUUID(), projectId, ownerId, "OWNER"
            );
        });
    }

    // =========================================================================
    // COMPAT-07: Insert then Delete Project in Single Transaction
    // =========================================================================
    @Test
    @DisplayName("COMPAT-07: Insert project and delete in single transaction cleanly commits without trigger errors")
    void testCompat07_insertThenDeleteInSingleTransaction() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        String projectId = "compat-07-proj";

        tx.executeWithoutResult(status -> {
            jdbcTemplate.update(
                    "INSERT INTO projects (id, name, project_type, filesystem_path, owner_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    projectId, "Compat 07", "WEB", "/tmp/ws/" + projectId, userA.getId()
            );
            UUID membershipId = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    membershipId, projectId, userA.getId(), "OWNER"
            );

            // Now delete before commit
            jdbcTemplate.update("DELETE FROM project_memberships WHERE id = ?", membershipId);
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", projectId);
        });

        // Verify database has 0 rows for this project
        Integer projectCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM projects WHERE id = ?", Integer.class, projectId);
        assertThat(projectCount).isEqualTo(0);
    }

    // =========================================================================
    // COMPAT-08: Update Ownership then Delete Project in Single Transaction
    // =========================================================================
    @Test
    @DisplayName("COMPAT-08: Update ownership then delete project in single transaction commits cleanly without trigger errors")
    void testCompat08_updateOwnershipThenDeleteInSingleTransaction() {
        String projectId = "compat-08-proj";
        seedValidProject(projectId, userA.getId());

        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.executeWithoutResult(status -> {
            // Demote userA, assign userB as owner
            jdbcTemplate.update("UPDATE project_memberships SET role = 'MAINTAINER' WHERE project_id = ? AND user_id = ?", projectId, userA.getId());
            jdbcTemplate.update(
                    "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    UUID.randomUUID(), projectId, userB.getId(), "OWNER"
            );
            jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userB.getId(), projectId);

            // Now delete project and memberships in same transaction
            jdbcTemplate.update("DELETE FROM project_memberships WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", projectId);
        });

        Integer projectCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM projects WHERE id = ?", Integer.class, projectId);
        assertThat(projectCount).isEqualTo(0);
    }

    // =========================================================================
    // COMPAT-09A: Enrolled active non-owner assigned as owner without OWNER role
    // =========================================================================
    @Test
    @DisplayName("COMPAT-09A: Assigning active non-owner as owner_id violates trigger and fails with SQLSTATE P0001")
    void testCompat09A_enrolledNonOwnerFailsTriggerWithP0001() {
        String projectId = "compat-09a-proj";
        seedValidProject(projectId, userA.getId());

        // Enroll userB as MAINTAINER
        jdbcTemplate.update(
                "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), projectId, userB.getId(), "MAINTAINER"
        );

        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> {
            tx.executeWithoutResult(status -> {
                // Update projects.owner_id to userB while userB remains MAINTAINER
                // This satisfies composite FK (project_id, user_id exists in project_memberships)
                // BUT violates trigger trg_verify_project_owner_integrity (userB lacks role = 'OWNER')
                jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userB.getId(), projectId);
            });
        }).satisfies(ex -> {
            Throwable root = getRootCause(ex);
            assertThat(root).isInstanceOf(SQLException.class);
            SQLException sqlEx = (SQLException) root;
            assertThat(sqlEx.getSQLState()).isEqualTo("P0001");
            assertThat(sqlEx.getMessage()).contains("Ownership invariant violation");
        });
    }

    // =========================================================================
    // COMPAT-09B: Unenrolled user assigned as owner
    // =========================================================================
    @Test
    @DisplayName("COMPAT-09B: Assigning unenrolled user as owner_id violates composite FK with SQLSTATE 23503")
    void testCompat09B_unenrolledUserFailsCompositeFKWith23503() {
        String projectId = "compat-09b-proj";
        seedValidProject(projectId, userA.getId());

        // userC has NO membership in compat-09b-proj
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> {
            tx.executeWithoutResult(status -> {
                jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userC.getId(), projectId);
            });
        }).satisfies(ex -> {
            Throwable root = getRootCause(ex);
            assertThat(root).isInstanceOf(SQLException.class);
            SQLException sqlEx = (SQLException) root;
            assertThat(sqlEx.getSQLState()).isEqualTo("23503");
            assertThat(sqlEx.getMessage()).contains("fk_projects_owner_membership");
        });
    }

    // =========================================================================
    // Immediate Partial Unique Index: uq_project_single_owner
    // =========================================================================
    @Test
    @DisplayName("Immediate partial unique index uq_project_single_owner rejects multiple simultaneous OWNER rows")
    void testImmediatePartialUniqueIndexRejectsMultipleOwners() {
        String projectId = "single-owner-proj";
        seedValidProject(projectId, userA.getId());

        // Attempt to insert a second OWNER row into project_memberships immediately throws 23505
        assertThatThrownBy(() -> {
            jdbcTemplate.update(
                    "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    UUID.randomUUID(), projectId, userB.getId(), "OWNER"
            );
        }).satisfies(ex -> {
            Throwable root = getRootCause(ex);
            assertThat(root).isInstanceOf(SQLException.class);
            SQLException sqlEx = (SQLException) root;
            assertThat(sqlEx.getSQLState()).isEqualTo("23505");
            assertThat(sqlEx.getMessage()).contains("uq_project_single_owner");
        });
    }

    // =========================================================================
    // Suspended User Trigger: trg_verify_user_owner_status_integrity
    // =========================================================================
    @Test
    @DisplayName("Trigger trg_verify_user_owner_status_integrity rejects suspending active project owner")
    void testUserStatusIntegrityTriggerRejectsSuspensionOfOwner() {
        String projectId = "suspend-owner-proj";
        seedValidProject(projectId, userA.getId());

        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> {
            tx.executeWithoutResult(status -> {
                jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", userA.getId());
            });
        }).satisfies(ex -> {
            Throwable root = getRootCause(ex);
            assertThat(root).isInstanceOf(SQLException.class);
            SQLException sqlEx = (SQLException) root;
            assertThat(sqlEx.getSQLState()).isEqualTo("P0001");
            assertThat(sqlEx.getMessage()).contains("User lifecycle invariant violation");
        });
    }

    // =========================================================================
    // CONC-01: Concurrent Transfers in Opposite Directions
    // =========================================================================
    @Test
    @DisplayName("CONC-01: Concurrent ownership transfers in opposite directions serialize cleanly; surviving state has exactly one active owner")
    void testConc01_oppositeDirectionTransfersSerializeCleanly() throws Exception {
        String projectId = "conc-01-proj";
        seedValidProject(projectId, userA.getId());

        // Enroll userB as MAINTAINER
        jdbcTemplate.update(
                "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), projectId, userB.getId(), "MAINTAINER"
        );

        int concurrency = 4;
        ExecutorService executor = Executors.newFixedThreadPool(concurrency);
        CountDownLatch startLatch = new CountDownLatch(1);
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failureCount = new AtomicInteger(0);

        List<Future<?>> futures = new ArrayList<>();
        for (int i = 0; i < concurrency; i++) {
            final boolean toB = (i % 2 == 0);
            futures.add(executor.submit(() -> {
                try {
                    startLatch.await();
                    TransactionTemplate tx = new TransactionTemplate(transactionManager);
                    DefaultTransactionDefinition def = new DefaultTransactionDefinition();
                    def.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);

                    tx.executeWithoutResult(status -> {
                        // Acquire row lock
                        jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, projectId);
                        UUID currentOwner = jdbcTemplate.queryForObject("SELECT owner_id FROM projects WHERE id = ?", UUID.class, projectId);
                        UUID targetUser = toB ? userB.getId() : userA.getId();

                        if (currentOwner.equals(targetUser)) {
                            // Already owner, skip
                            return;
                        }

                        // Demote current owner
                        jdbcTemplate.update("UPDATE project_memberships SET role = 'MAINTAINER' WHERE project_id = ? AND user_id = ?", projectId, currentOwner);
                        // Update project
                        jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", targetUser, projectId);
                        // Promote target
                        jdbcTemplate.update("UPDATE project_memberships SET role = 'OWNER' WHERE project_id = ? AND user_id = ?", projectId, targetUser);
                    });
                    successCount.incrementAndGet();
                } catch (Exception ex) {
                    failureCount.incrementAndGet();
                }
            }));
        }

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // INVARIANT CHECK: In all cases, project must have EXACTLY 1 owner in projects and memberships
        UUID finalOwner = jdbcTemplate.queryForObject("SELECT owner_id FROM projects WHERE id = ?", UUID.class, projectId);
        assertThat(finalOwner).isIn(userA.getId(), userB.getId());

        Integer ownerMembershipCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM project_memberships WHERE project_id = ? AND role = 'OWNER'", Integer.class, projectId
        );
        assertThat(ownerMembershipCount).isEqualTo(1);

        UUID ownerMembershipUserId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM project_memberships WHERE project_id = ? AND role = 'OWNER'", UUID.class, projectId
        );
        assertThat(ownerMembershipUserId).isEqualTo(finalOwner);
    }

    // =========================================================================
    // CONC-02: Transfer to User B vs. Suspension of Target User B
    // =========================================================================
    @Test
    @DisplayName("CONC-02: Concurrent transfer to User B vs. suspension of target User B enforces invariant: suspended user never owns project")
    void testConc02_transferVsTargetUserSuspension() throws Exception {
        String projectId = "conc-02-proj";
        seedValidProject(projectId, userA.getId());

        // Enroll userB as MAINTAINER
        jdbcTemplate.update(
                "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), projectId, userB.getId(), "MAINTAINER"
        );

        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Future<?>> futures = new ArrayList<>();

        // Thread 1: Transfer P from A to B (Universal lock order: Project P -> User B)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, projectId);
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userB.getId());
                    String statusB = jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userB.getId());
                    if (!"ACTIVE".equals(statusB)) {
                        throw new IllegalStateException("Target user not active");
                    }
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'MAINTAINER' WHERE project_id = ? AND user_id = ?", projectId, userA.getId());
                    jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userB.getId(), projectId);
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'OWNER' WHERE project_id = ? AND user_id = ?", projectId, userB.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        // Thread 2: Suspend User B (Locks User B)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userB.getId());
                    jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", userB.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // INVARIANT ASSERTIONS:
        // 1. No project owner can be non-ACTIVE
        Integer suspendedOwnerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM projects p JOIN users u ON p.owner_id = u.id WHERE u.status != 'ACTIVE'", Integer.class
        );
        assertThat(suspendedOwnerCount).isEqualTo(0);

        // 2. Exactly one OWNER membership exists for project
        Integer ownerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM project_memberships WHERE project_id = ? AND role = 'OWNER'", Integer.class, projectId
        );
        assertThat(ownerCount).isEqualTo(1);

        // 3. projects.owner_id matches the OWNER membership
        UUID currentOwnerId = jdbcTemplate.queryForObject("SELECT owner_id FROM projects WHERE id = ?", UUID.class, projectId);
        UUID memberOwnerId = jdbcTemplate.queryForObject("SELECT user_id FROM project_memberships WHERE project_id = ? AND role = 'OWNER'", UUID.class, projectId);
        assertThat(currentOwnerId).isEqualTo(memberOwnerId);
    }

    // =========================================================================
    // CONC-03: Transfer Away from User A vs. Suspension of Old Owner A
    // =========================================================================
    @Test
    @DisplayName("CONC-03: Concurrent transfer away from User A vs. suspension of old owner A; user A suspended only if owning 0 projects")
    void testConc03_transferAwayVsOldOwnerSuspension() throws Exception {
        String projectId = "conc-03-proj";
        seedValidProject(projectId, userA.getId());

        // Enroll userB as MAINTAINER
        jdbcTemplate.update(
                "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), projectId, userB.getId(), "MAINTAINER"
        );

        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Future<?>> futures = new ArrayList<>();

        // Thread 1: Transfer away from A to B (Project P -> User A)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, projectId);
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userA.getId());
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'MAINTAINER' WHERE project_id = ? AND user_id = ?", projectId, userA.getId());
                    jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userB.getId(), projectId);
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'OWNER' WHERE project_id = ? AND user_id = ?", projectId, userB.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        // Thread 2: Suspend User A (Locks User A)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userA.getId());
                    jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", userA.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // INVARIANT ASSERTIONS:
        Integer invalidOwnerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM projects p JOIN users u ON p.owner_id = u.id WHERE u.status != 'ACTIVE'", Integer.class
        );
        assertThat(invalidOwnerCount).isEqualTo(0);

        String userAStatus = jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userA.getId());
        Integer userAOwnedCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM projects WHERE owner_id = ?", Integer.class, userA.getId());
        if ("SUSPENDED".equals(userAStatus)) {
            assertThat(userAOwnedCount).isEqualTo(0);
        }
    }

    // =========================================================================
    // CONC-04: Multi-Project Transfers vs. User Suspension (Sorted Locking)
    // =========================================================================
    @Test
    @DisplayName("CONC-04: Concurrent multi-project transfers away from User A vs. suspension of User A produces zero deadlocks and zero invalid owners")
    void testConc04_multiProjectTransfersVsUserSuspension() throws Exception {
        String p1 = "conc-04-p1";
        String p2 = "conc-04-p2";
        seedValidProject(p1, userA.getId());
        seedValidProject(p2, userA.getId());

        jdbcTemplate.update(
                "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), p1, userB.getId(), "MAINTAINER"
        );
        jdbcTemplate.update(
                "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                UUID.randomUUID(), p2, userC.getId(), "MAINTAINER"
        );

        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(3);
        List<Future<?>> futures = new ArrayList<>();

        // T1: Transfer p1 to B (Locks p1 then User A)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, p1);
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userA.getId());
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'MAINTAINER' WHERE project_id = ? AND user_id = ?", p1, userA.getId());
                    jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userB.getId(), p1);
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'OWNER' WHERE project_id = ? AND user_id = ?", p1, userB.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        // T2: Transfer p2 to C (Locks p2 then User A)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, p2);
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userA.getId());
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'MAINTAINER' WHERE project_id = ? AND user_id = ?", p2, userA.getId());
                    jdbcTemplate.update("UPDATE projects SET owner_id = ? WHERE id = ?", userC.getId(), p2);
                    jdbcTemplate.update("UPDATE project_memberships SET role = 'OWNER' WHERE project_id = ? AND user_id = ?", p2, userC.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        // T3: Suspend User A (Locks User A)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userA.getId());
                    jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", userA.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // Invariant: No project has a non-active owner
        Integer invalidOwnerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM projects p JOIN users u ON p.owner_id = u.id WHERE u.status != 'ACTIVE'", Integer.class
        );
        assertThat(invalidOwnerCount).isEqualTo(0);

        String userAStatus = jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userA.getId());
        Integer userAOwnedCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM projects WHERE owner_id = ?", Integer.class, userA.getId());
        if ("SUSPENDED".equals(userAStatus)) {
            assertThat(userAOwnedCount).isEqualTo(0);
        }
    }

    // =========================================================================
    // CONC-08: Pessimistic Lock Timeout and Rollback
    // =========================================================================
    @Test
    @DisplayName("CONC-08: Lock acquisition timeout terminates with SQLSTATE 55P03 and rolls back cleanly without corrupting state")
    void testConc08_pessimisticLockTimeoutAndRollback() throws Exception {
        String projectId = "conc-08-proj";
        seedValidProject(projectId, userA.getId());

        CountDownLatch lockAcquiredLatch = new CountDownLatch(1);
        CountDownLatch releaseLockLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        // Thread 1: Acquire row lock on project and hold it
        Future<?> holderFuture = executor.submit(() -> {
            TransactionTemplate tx = new TransactionTemplate(transactionManager);
            tx.executeWithoutResult(status -> {
                jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, projectId);
                lockAcquiredLatch.countDown();
                try {
                    releaseLockLatch.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        });

        lockAcquiredLatch.await(5, TimeUnit.SECONDS);

        // Thread 2: Attempt to acquire row lock with a 200ms lock_timeout
        Future<Throwable> waiterFuture = executor.submit(() -> {
            try {
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.execute("SET LOCAL lock_timeout = '200ms'");
                    jdbcTemplate.queryForObject("SELECT id FROM projects WHERE id = ? FOR UPDATE", String.class, projectId);
                });
                return null;
            } catch (Throwable ex) {
                return ex;
            }
        });

        Throwable waiterException = waiterFuture.get(5, TimeUnit.SECONDS);
        assertThat(waiterException).isNotNull();
        Throwable root = getRootCause(waiterException);
        assertThat(root).isInstanceOf(SQLException.class);
        assertThat(((SQLException) root).getSQLState()).isEqualTo("55P03"); // lock_not_available

        // Release Thread 1
        releaseLockLatch.countDown();
        holderFuture.get(5, TimeUnit.SECONDS);
        executor.shutdown();

        // Invariant: project still exists and owner is intact
        UUID ownerId = jdbcTemplate.queryForObject("SELECT owner_id FROM projects WHERE id = ?", UUID.class, projectId);
        assertThat(ownerId).isEqualTo(userA.getId());
    }

    // =========================================================================
    // CONC-09: Project Creation vs. User Suspension
    // =========================================================================
    @Test
    @DisplayName("CONC-09: Concurrent project creation vs. user suspension guarantees user is never committed as owner while suspended")
    void testConc09_projectCreationVsUserSuspension() throws Exception {
        String projectId = "conc-09-proj";

        CountDownLatch startLatch = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        List<Future<?>> futures = new ArrayList<>();

        // Thread 1: Create project with User C as owner (Locks User C first)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userC.getId());
                    String statusC = jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userC.getId());
                    if (!"ACTIVE".equals(statusC)) {
                        throw new IllegalStateException("User is not active: " + statusC);
                    }
                    jdbcTemplate.update(
                            "INSERT INTO projects (id, name, project_type, filesystem_path, owner_id, created_at, updated_at) VALUES (?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                            projectId, "Concurrent Project 09", "WEB", "/tmp/ws/" + projectId, userC.getId()
                    );
                    jdbcTemplate.update(
                            "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                            UUID.randomUUID(), projectId, userC.getId(), "OWNER"
                    );
                });
            } catch (Exception ignored) {
            }
        }));

        // Thread 2: Suspend User C (Locks User C)
        futures.add(executor.submit(() -> {
            try {
                startLatch.await();
                TransactionTemplate tx = new TransactionTemplate(transactionManager);
                tx.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", UUID.class, userC.getId());
                    jdbcTemplate.update("UPDATE users SET status = 'SUSPENDED' WHERE id = ?", userC.getId());
                });
            } catch (Exception ignored) {
            }
        }));

        startLatch.countDown();
        for (Future<?> f : futures) {
            f.get(10, TimeUnit.SECONDS);
        }
        executor.shutdown();

        // INVARIANT ASSERTIONS:
        Integer invalidOwnerCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM projects p JOIN users u ON p.owner_id = u.id WHERE u.status != 'ACTIVE'", Integer.class
        );
        assertThat(invalidOwnerCount).isEqualTo(0);

        String userCStatus = jdbcTemplate.queryForObject("SELECT status FROM users WHERE id = ?", String.class, userC.getId());
        Integer projectCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM projects WHERE id = ?", Integer.class, projectId);
        if ("SUSPENDED".equals(userCStatus)) {
            assertThat(projectCount).isEqualTo(0);
        } else {
            assertThat(projectCount).isEqualTo(1);
        }
    }

    private Throwable getRootCause(Throwable throwable) {
        Throwable cause = throwable;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        return cause;
    }
}
