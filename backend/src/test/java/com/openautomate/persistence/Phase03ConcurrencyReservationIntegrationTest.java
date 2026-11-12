package com.openautomate.persistence;

import com.openautomate.repository.ConcurrencyReservationJpaRepository;
import com.openautomate.repository.ProjectConcurrencyQuotaJpaRepository;
import com.openautomate.repository.entity.ConcurrencyReservationEntity;
import com.openautomate.repository.entity.ProjectConcurrencyQuotaEntity;
import com.openautomate.service.persistence.ConcurrencyReservationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class Phase03ConcurrencyReservationIntegrationTest {

    @Autowired
    private ConcurrencyReservationService reservationService;

    @Autowired
    private ConcurrencyReservationJpaRepository reservationRepository;

    @Autowired
    private ProjectConcurrencyQuotaJpaRepository quotaRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private TransactionTemplate tx;

    private String projectId;
    private UUID ownerUserId;

    @BeforeEach
    void setUp() {
        tx = new TransactionTemplate(transactionManager);
        projectId = "proj-" + UUID.randomUUID().toString().substring(0, 8);

        // Provision owner user, project and quota
        tx.execute(status -> {
            ownerUserId = UUID.randomUUID();
            jdbcTemplate.update(
                    "INSERT INTO users (id, email, full_name, password_hash, status) VALUES (?, ?, ?, ?, 'ACTIVE')",
                    ownerUserId, "owner-" + projectId + "@test.local", "Project Owner", "hash"
            );

            jdbcTemplate.update(
                    "INSERT INTO projects (id, name, owner_id) VALUES (?, ?, ?)",
                    projectId, "Test Project " + projectId, ownerUserId
            );

            jdbcTemplate.update(
                    "INSERT INTO project_memberships (id, project_id, user_id, role, created_at, updated_at) VALUES (?, ?, ?, 'OWNER', clock_timestamp(), clock_timestamp())",
                    UUID.randomUUID(), projectId, ownerUserId
            );

            jdbcTemplate.update(
                    "INSERT INTO project_concurrency_quotas (project_id, max_concurrent_executions, allocated_executions) VALUES (?, 2, 0)",
                    projectId
            );
            return null;
        });
    }

    private String createExecution(String execId, String suiteExecId) {
        tx.execute(status -> {
            if (suiteExecId != null) {
                jdbcTemplate.update(
                        "INSERT INTO suite_executions (id, project_id, suite_id, suite_name, status, execution_mode, failure_policy, total_tests, triggered_by) " +
                                "VALUES (?, ?, 'suite-1', 'Suite 1', 'RUNNING', 'ISOLATED', 'CONTINUE_ON_FAILURE', 1, 'tester') " +
                                "ON CONFLICT (id) DO NOTHING",
                        suiteExecId, projectId
                );
            }

            jdbcTemplate.update(
                    "INSERT INTO executions (id, project_id, test_case_id, test_case_name, status, triggered_by) " +
                            "VALUES (?, ?, 'test-1', 'Test 1', 'RUNNING', 'tester')",
                    execId, projectId
            );
            return null;
        });
        return execId;
    }

    @Test
    @DisplayName("Verify authoritative concurrency allocation increments quota by exactly 1")
    void testAllocateConcurrencyReservation() {
        String execId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
        createExecution(execId, null);

        UUID resId = reservationService.allocateReservation(projectId, execId, null, 1L);
        assertThat(resId).isNotNull();

        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(1);

        ConcurrencyReservationEntity res = reservationRepository.findById(resId).orElseThrow();
        assertThat(res.getStatus()).isEqualTo("ACTIVE");
        assertThat(res.getProjectId()).isEqualTo(projectId);
        assertThat(res.getExecutionId()).isEqualTo(execId);
    }

    @Test
    @DisplayName("Verify idempotent re-allocation returns existing reservation without double incrementing")
    void testIdempotentAllocation() {
        String execId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
        createExecution(execId, null);

        UUID resId1 = reservationService.allocateReservation(projectId, execId, null, 1L);
        UUID resId2 = reservationService.allocateReservation(projectId, execId, null, 1L);

        assertThat(resId1).isEqualTo(resId2);

        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(1);
    }

    @Test
    @DisplayName("Verify quota capacity enforcement when allocated >= max_concurrent_executions")
    void testQuotaExhaustionEnforcement() {
        String exec1 = createExecution("exec-1-" + UUID.randomUUID().toString().substring(0, 8), null);
        String exec2 = createExecution("exec-2-" + UUID.randomUUID().toString().substring(0, 8), null);
        String exec3 = createExecution("exec-3-" + UUID.randomUUID().toString().substring(0, 8), null);

        // Max is 2
        reservationService.allocateReservation(projectId, exec1, null, 1L);
        reservationService.allocateReservation(projectId, exec2, null, 1L);

        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(2);

        // 3rd allocation must fail
        assertThatThrownBy(() -> reservationService.allocateReservation(projectId, exec3, null, 1L))
                .hasMessageContaining("Project concurrency quota exceeded");

        ProjectConcurrencyQuotaEntity quotaAfter = quotaRepository.findById(projectId).orElseThrow();
        assertThat(quotaAfter.getAllocatedExecutions()).isEqualTo(2);
    }

    @Test
    @DisplayName("Verify exact quota release decrements quota by exactly 1")
    void testExactQuotaRelease() {
        String execId = "exec-" + UUID.randomUUID().toString().substring(0, 8);
        createExecution(execId, null);

        UUID resId = reservationService.allocateReservation(projectId, execId, null, 1L);
        assertThat(quotaRepository.findById(projectId).orElseThrow().getAllocatedExecutions()).isEqualTo(1);

        reservationService.releaseReservation(resId, "EXECUTION_PASSED");

        assertThat(quotaRepository.findById(projectId).orElseThrow().getAllocatedExecutions()).isEqualTo(0);
        ConcurrencyReservationEntity res = reservationRepository.findById(resId).orElseThrow();
        assertThat(res.getStatus()).isEqualTo("RELEASED");
        assertThat(res.getReleasedAt()).isNotNull();

        // Repeated release is idempotent (returns false, does not decrement below 0)
        boolean secondRelease = reservationService.releaseReservation(resId, "EXECUTION_PASSED");
        assertThat(secondRelease).isFalse();
        assertThat(quotaRepository.findById(projectId).orElseThrow().getAllocatedExecutions()).isEqualTo(0);
    }

    @Test
    @DisplayName("Verify zero-active-safe quota reconciler reconciles drift")
    void testZeroActiveSafeQuotaReconciler() {
        // Manually introduce drift into allocated_executions
        tx.execute(status -> {
            jdbcTemplate.update(
                    "UPDATE project_concurrency_quotas SET allocated_executions = 2 WHERE project_id = ?",
                    projectId
            );
            return null;
        });

        assertThat(quotaRepository.findById(projectId).orElseThrow().getAllocatedExecutions()).isEqualTo(2);

        // Run reconciler (there are 0 active reservations)
        reservationService.reconcileProjectQuotas();

        ProjectConcurrencyQuotaEntity quota = quotaRepository.findById(projectId).orElseThrow();
        assertThat(quota.getAllocatedExecutions()).isEqualTo(0);
    }

    @org.junit.jupiter.api.AfterEach
    void tearDown() {
        tx.executeWithoutResult(status -> {
            jdbcTemplate.update("DELETE FROM concurrency_reservations WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM execution_artifacts WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
            jdbcTemplate.update("DELETE FROM step_execution_results WHERE execution_id IN (SELECT id FROM executions WHERE project_id = ?)", projectId);
            jdbcTemplate.update("DELETE FROM executions WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM suite_test_case_executions WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM suite_executions WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM project_concurrency_quotas WHERE project_id = ?", projectId);
            jdbcTemplate.update("DELETE FROM projects WHERE id = ?", projectId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", ownerUserId);
        });
    }
}

