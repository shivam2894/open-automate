package com.openautomate.service.persistence;

import com.openautomate.config.StartupReadinessCoordinator;
import com.openautomate.repository.ConcurrencyReservationJpaRepository;
import com.openautomate.repository.ProjectConcurrencyQuotaJpaRepository;
import com.openautomate.repository.entity.ConcurrencyReservationEntity;
import com.openautomate.repository.entity.ProjectConcurrencyQuotaEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Service managing execution concurrency reservations and project quotas
 * via the sole authoritative database engine openautomate_system.allocate_concurrency_reservation
 * and openautomate_system.release_concurrency_reservation.
 */
@Service
public class ConcurrencyReservationService {

    private static final Logger log = LoggerFactory.getLogger(ConcurrencyReservationService.class);

    private final JdbcTemplate jdbcTemplate;
    private final ConcurrencyReservationJpaRepository reservationRepository;
    private final ProjectConcurrencyQuotaJpaRepository quotaRepository;

    @Autowired(required = false)
    private StartupReadinessCoordinator startupReadinessCoordinator;

    @Lazy
    @Autowired(required = false)
    private ConcurrencyReservationService self;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlatformExecutionMetricsService platformExecutionMetricsService;

    public ConcurrencyReservationService(JdbcTemplate jdbcTemplate,
                                         ConcurrencyReservationJpaRepository reservationRepository,
                                         ProjectConcurrencyQuotaJpaRepository quotaRepository) {
        this.jdbcTemplate = jdbcTemplate;
        this.reservationRepository = reservationRepository;
        this.quotaRepository = quotaRepository;
    }

    /**
     * Allocates a concurrency reservation using the authoritative PL/pgSQL function.
     * Retries up to 3 times on serialization/deadlock failures (40P01, 40001).
     */
    @Transactional
    public UUID allocateReservation(String projectId, String executionId, String suiteExecutionId, long claimGeneration) {
        int maxAttempts = 3;
        int[] backoffsMs = {50, 150, 350};

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return jdbcTemplate.queryForObject(
                        "SELECT openautomate_system.allocate_concurrency_reservation(?, ?, ?, ?)",
                        UUID.class,
                        projectId,
                        executionId,
                        suiteExecutionId,
                        claimGeneration
                );
            } catch (Exception ex) {
                if (isTransientDeadlockOrSerialization(ex) && attempt < maxAttempts) {
                    int baseSleep = backoffsMs[attempt - 1];
                    int jitter = ThreadLocalRandom.current().nextInt(10, 30);
                    log.warn("Deadlock or serialization conflict allocating reservation for execution {} (attempt {}/{}). Retrying in {}ms",
                            executionId, attempt, maxAttempts, baseSleep + jitter);
                    try {
                        Thread.sleep(baseSleep + jitter);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new RuntimeException("Interrupted during reservation retry backoff", ie);
                    }
                } else {
                    throw ex;
                }
            }
        }
        throw new IllegalStateException("Failed to allocate reservation after " + maxAttempts + " attempts");
    }

    /**
     * Releases an active concurrency reservation using the authoritative PL/pgSQL function.
     * Decrements the project quota if and only if the reservation was ACTIVE.
     */
    @Transactional
    public boolean releaseReservation(UUID reservationId, String releaseReason) {
        if (reservationId == null) {
            return false;
        }
        Boolean result = jdbcTemplate.queryForObject(
                "SELECT openautomate_system.release_concurrency_reservation(?, ?)",
                Boolean.class,
                reservationId,
                releaseReason
        );
        return Boolean.TRUE.equals(result);
    }

    /**
     * Scheduled wrapper gating quota reconciliation behind startup readiness without opening idle DB transactions.
     */
    @Scheduled(fixedDelay = 900000, initialDelay = 60000)
    public void scheduledReconcileProjectQuotas() {
        if (startupReadinessCoordinator != null && !startupReadinessCoordinator.isBackgroundSchedulingAllowed()) {
            return;
        }
        (self != null ? self : this).reconcileProjectQuotas();
    }

    /**
     * Zero-Active-Safe Quota Reconciler:
     * Synchronizes project_concurrency_quotas.allocated_executions against the true count
     * of ACTIVE reservations in ascending project order.
     */
    @Transactional
    public void reconcileProjectQuotas() {
        log.info("Starting Zero-Active-Safe Quota Reconciliation");

        // 1. Self-heal: Insert missing quota rows for newly created projects
        jdbcTemplate.update("""
            INSERT INTO project_concurrency_quotas (project_id, max_concurrent_executions, allocated_executions)
            SELECT p.id, 4, 0
            FROM projects p
            LEFT JOIN project_concurrency_quotas q ON p.id = q.project_id
            WHERE q.project_id IS NULL
            ON CONFLICT (project_id) DO NOTHING
        """);

        // 2. Lock all quota rows in deterministic ascending order
        jdbcTemplate.query("SELECT project_id FROM project_concurrency_quotas ORDER BY project_id ASC FOR UPDATE",
                (rs, rowNum) -> rs.getString("project_id"));

        // 3. Synchronize allocated_executions against the true count of ACTIVE reservations
        int updated = jdbcTemplate.update("""
            WITH actual_active_counts AS (
                SELECT p.id AS project_id,
                       COALESCE(COUNT(r.id), 0)::INTEGER AS actual_active
                FROM projects p
                LEFT JOIN concurrency_reservations r 
                       ON r.project_id = p.id AND r.status = 'ACTIVE'
                GROUP BY p.id
            )
            UPDATE project_concurrency_quotas q
            SET allocated_executions = a.actual_active,
                updated_at = clock_timestamp()
            FROM actual_active_counts a
            WHERE q.project_id = a.project_id
              AND q.allocated_executions != a.actual_active
        """);

        if (updated > 0 && platformExecutionMetricsService != null) {
            platformExecutionMetricsService.recordQuotaReconciliationDrift(updated);
        }
        log.info("Zero-Active-Safe Quota Reconciliation completed: {} project quotas updated", updated);
    }

    public Optional<ConcurrencyReservationEntity> getReservationByExecutionId(String executionId) {
        return reservationRepository.findByExecutionId(executionId);
    }

    public Optional<ProjectConcurrencyQuotaEntity> getQuotaByProjectId(String projectId) {
        return quotaRepository.findById(projectId);
    }

    public List<ConcurrencyReservationEntity> getActiveReservationsForProject(String projectId) {
        return reservationRepository.findByProjectIdAndStatus(projectId, "ACTIVE");
    }

    private boolean isTransientDeadlockOrSerialization(Throwable ex) {
        if (ex instanceof ConcurrencyFailureException) {
            return true;
        }
        Throwable cause = ex;
        while (cause != null) {
            if (cause instanceof SQLException sqlEx) {
                String state = sqlEx.getSQLState();
                if ("40P01".equals(state) || "40001".equals(state)) {
                    return true;
                }
            }
            cause = cause.getCause();
        }
        return false;
    }
}

