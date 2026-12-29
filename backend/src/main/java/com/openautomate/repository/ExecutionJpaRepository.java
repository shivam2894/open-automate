package com.openautomate.repository;

import com.openautomate.repository.entity.ExecutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
@org.springframework.transaction.annotation.Transactional
public interface ExecutionJpaRepository extends JpaRepository<ExecutionEntity, String> {

    @Query("SELECT e.project.id FROM ExecutionEntity e WHERE e.id = :id")
    Optional<String> findProjectIdById(@Param("id") String id);

    @Query("SELECT DISTINCT e FROM ExecutionEntity e LEFT JOIN FETCH e.stepResults LEFT JOIN FETCH e.artifacts WHERE e.id = :id")
    Optional<ExecutionEntity> findByIdWithDetails(@Param("id") String id);

    @Query("SELECT DISTINCT e FROM ExecutionEntity e LEFT JOIN FETCH e.stepResults LEFT JOIN FETCH e.artifacts WHERE e.project.id = :projectId ORDER BY e.startTime DESC")
    List<ExecutionEntity> findByProjectIdOrderByStartTimeDesc(@Param("projectId") String projectId);

    @Query("SELECT e FROM ExecutionEntity e WHERE e.project.id = :projectId AND e.testCaseId = :testCaseId ORDER BY e.startTime DESC")
    List<ExecutionEntity> findByProjectIdAndTestCaseIdOrderByStartTimeDesc(
            @Param("projectId") String projectId,
            @Param("testCaseId") String testCaseId
    );

    @Query("SELECT e FROM ExecutionEntity e WHERE e.project.id = :projectId AND e.startTime >= :since AND e.startTime < :until ORDER BY e.startTime DESC")
    List<ExecutionEntity> findByProjectIdAndStartTimeBetween(
            @Param("projectId") String projectId,
            @Param("since") java.time.Instant since,
            @Param("until") java.time.Instant until
    );

    @Query("SELECT e FROM ExecutionEntity e WHERE e.project.id = :projectId AND e.testCaseId = :testCaseId AND e.startTime >= :since AND e.startTime < :until ORDER BY e.startTime DESC")
    List<ExecutionEntity> findByProjectIdAndTestCaseIdAndStartTimeBetween(
            @Param("projectId") String projectId,
            @Param("testCaseId") String testCaseId,
            @Param("since") java.time.Instant since,
            @Param("until") java.time.Instant until
    );

    @Query("SELECT e FROM ExecutionEntity e WHERE e.suiteExecutionId = :suiteExecutionId")
    List<ExecutionEntity> findBySuiteExecutionId(@Param("suiteExecutionId") String suiteExecutionId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"stepResults", "artifacts"})
    @Query("SELECT e FROM ExecutionEntity e WHERE e.parentExecutionId = :parentExecutionId ORDER BY e.dataIterationIndex ASC")
    List<ExecutionEntity> findByParentExecutionIdOrderByDataIterationIndexAsc(@Param("parentExecutionId") String parentExecutionId);

    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"stepResults", "artifacts"})
    @Query("SELECT e FROM ExecutionEntity e WHERE e.suiteExecutionId = :suiteExecutionId AND e.testCaseId = :testCaseId ORDER BY e.dataIterationIndex ASC")
    List<ExecutionEntity> findBySuiteExecutionIdAndTestCaseIdOrderByDataIterationIndexAsc(
            @Param("suiteExecutionId") String suiteExecutionId,
            @Param("testCaseId") String testCaseId);

    @Query("SELECT e FROM ExecutionEntity e WHERE e.parentExecutionId = :parentExecutionId")
    List<ExecutionEntity> findByParentExecutionId(@Param("parentExecutionId") String parentExecutionId);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cancellationRequestedAt = :requestedAt, e.cancellationReason = :reason WHERE e.id = :id AND e.status = :expectedStatus")
    int transitionStatusConditionally(
            @Param("id") String id,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("requestedAt") java.time.Instant requestedAt,
            @Param("reason") String reason
    );

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.endTime = :endTime, e.durationMs = :durationMs WHERE e.id = :id AND e.status = :expectedStatus")
    int finalizeCancellation(
            @Param("id") String id,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs
    );

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_READ)
    @Query("SELECT e FROM ExecutionEntity e WHERE e.id = :id")
    Optional<ExecutionEntity> findByIdForShare(@Param("id") String id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM ExecutionEntity e WHERE e.id = :id")
    Optional<ExecutionEntity> findByIdForUpdate(@Param("id") String id);

    /**
     * Evaluates whether an execution's claim lease is still valid under Policy A directly within PostgreSQL.
     * Evaluates: (claim_expires_at IS NOT NULL AND claim_expires_at >= clock_timestamp()).
     * Must be invoked under pessimistic row lock (findByIdForUpdate).
     */
    @Query(value = "SELECT CASE " +
                   "    WHEN claim_expires_at IS NOT NULL AND claim_expires_at >= clock_timestamp() " +
                   "    THEN TRUE " +
                   "    ELSE FALSE " +
                   "END " +
                   "FROM executions WHERE id = :executionId", nativeQuery = true)
    Boolean isClaimLeaseValid(@Param("executionId") String executionId);

    /**
     * Retrieves the authoritative current timestamp from PostgreSQL using clock_timestamp().
     */
    @Query(value = "SELECT clock_timestamp()", nativeQuery = true)
    java.time.Instant getCurrentDatabaseTime();

    /**
     * Atomically extends an execution's claim lease in PostgreSQL if and only if:
     * 1. The claim generation matches the worker's expected generation.
     * 2. The worker identity matches.
     * 3. The claim lease has NOT expired at the moment of update (claim_expires_at >= clock_timestamp()).
     * Computes new claim_expires_at = clock_timestamp() + leaseSeconds.
     */
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = false)
    @Query(value = "UPDATE executions " +
                   "SET claim_expires_at = clock_timestamp() + (:leaseSeconds * INTERVAL '1 second'), " +
                   "    last_heartbeat_at = clock_timestamp() " +
                   "WHERE id = :executionId " +
                   "  AND claim_generation = :claimGeneration " +
                   "  AND claimed_by_worker = :claimedByWorker " +
                   "  AND status IN ('RUNNING', 'CANCEL_PENDING', 'WAITING_FOR_USER') " +
                   "  AND claim_expires_at IS NOT NULL " +
                   "  AND claim_expires_at >= clock_timestamp()", nativeQuery = true)
    int renewClaimLeaseAtomic(
            @Param("executionId") String executionId,
            @Param("claimGeneration") long claimGeneration,
            @Param("claimedByWorker") String claimedByWorker,
            @Param("leaseSeconds") int leaseSeconds
    );

    /**
     * Atomically marks an execution terminal (COMPLETED, FAILED, CANCELLED) if and only if:
     * 1. The claim generation matches.
     * 2. The worker identity matches.
     * 3. The current execution status is non-terminal (RUNNING or CANCEL_PENDING).
     * 4. The claim lease has NOT expired at the moment of update (claim_expires_at >= clock_timestamp()).
     */
    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = false)
    @Query(value = "UPDATE executions " +
                   "SET status = :status, " +
                   "    cleanup_status = :cleanupStatus, " +
                   "    end_time = :endTime, " +
                   "    duration_ms = :durationMs, " +
                   "    error_message = :errorMessage, " +
                   "    failed_step_index = :failedStepIndex " +
                   "WHERE id = :executionId " +
                   "  AND claim_generation = :claimGeneration " +
                   "  AND claimed_by_worker = :claimedByWorker " +
                   "  AND status IN ('RUNNING', 'CANCEL_PENDING', 'WAITING_FOR_USER') " +
                   "  AND claim_expires_at IS NOT NULL " +
                   "  AND claim_expires_at >= clock_timestamp()", nativeQuery = true)
    int completeExecutionAtomic(
            @Param("executionId") String executionId,
            @Param("claimGeneration") long claimGeneration,
            @Param("claimedByWorker") String claimedByWorker,
            @Param("status") String status,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs,
            @Param("errorMessage") String errorMessage,
            @Param("failedStepIndex") Integer failedStepIndex
    );

    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = false)
    @Query(value = "UPDATE executions " +
                   "SET status = :status, " +
                   "    cleanup_status = :cleanupStatus, " +
                   "    end_time = :endTime, " +
                   "    duration_ms = :durationMs, " +
                   "    error_message = :errorMessage, " +
                   "    failed_step_index = :failedStepIndex, " +
                   "    failed_invocation_id = :failedInvocationId " +
                   "WHERE id = :executionId " +
                   "  AND claim_generation = :claimGeneration " +
                   "  AND claimed_by_worker = :claimedByWorker " +
                   "  AND status IN ('RUNNING', 'CANCEL_PENDING', 'WAITING_FOR_USER') " +
                   "  AND claim_expires_at IS NOT NULL " +
                   "  AND claim_expires_at >= clock_timestamp()", nativeQuery = true)
    int completeExecutionAtomicWithInvocation(
            @Param("executionId") String executionId,
            @Param("claimGeneration") long claimGeneration,
            @Param("claimedByWorker") String claimedByWorker,
            @Param("status") String status,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs,
            @Param("errorMessage") String errorMessage,
            @Param("failedStepIndex") Integer failedStepIndex,
            @Param("failedInvocationId") String failedInvocationId
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.lastHeartbeatAt = :heartbeatAt, e.claimExpiresAt = :claimExpiresAt " +
            "WHERE e.id = :id AND e.claimGeneration = :generation AND e.status IN :expectedStatuses " +
            "AND e.claimExpiresAt IS NOT NULL AND e.claimExpiresAt >= :now")
    int updateHeartbeat(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("heartbeatAt") java.time.Instant heartbeatAt,
            @Param("claimExpiresAt") java.time.Instant claimExpiresAt,
            @Param("expectedStatuses") List<com.openautomate.model.execution.ExecutionStatus> expectedStatuses,
            @Param("now") java.time.Instant now
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.lastHeartbeatAt = :heartbeatAt, e.claimExpiresAt = :claimExpiresAt " +
            "WHERE e.id = :id AND e.claimGeneration = :generation AND e.status = :expectedStatus " +
            "AND (e.claimExpiresAt IS NULL OR e.claimExpiresAt >= :heartbeatAt)")
    int updateHeartbeat(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("heartbeatAt") java.time.Instant heartbeatAt,
            @Param("claimExpiresAt") java.time.Instant claimExpiresAt,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.endTime = :endTime, e.durationMs = :durationMs, e.errorMessage = :errorMessage, e.failedStepIndex = :failedStepIndex, e.failedInvocationId = :failedInvocationId WHERE e.id = :id AND e.claimGeneration = :generation AND e.status = :expectedStatus")
    int finalizeExecutionFencedWithInvocation(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs,
            @Param("errorMessage") String errorMessage,
            @Param("failedStepIndex") Integer failedStepIndex,
            @Param("failedInvocationId") String failedInvocationId
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.endTime = :endTime, e.durationMs = :durationMs, e.errorMessage = :errorMessage, e.failedStepIndex = :failedStepIndex WHERE e.id = :id AND e.claimGeneration = :generation AND e.status = :expectedStatus")
    int finalizeExecutionFenced(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs,
            @Param("errorMessage") String errorMessage,
            @Param("failedStepIndex") Integer failedStepIndex
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.endTime = :endTime, e.durationMs = :durationMs WHERE e.id = :id AND e.claimGeneration = :generation AND e.status = :expectedStatus")
    int finalizeCancellationFenced(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs
    );

    @Query("SELECT e FROM ExecutionEntity e WHERE e.status IN (:activeStatuses) AND e.claimExpiresAt IS NOT NULL AND e.claimExpiresAt < :now")
    List<ExecutionEntity> findExpiredExecutions(
            @Param("activeStatuses") List<com.openautomate.model.execution.ExecutionStatus> activeStatuses,
            @Param("now") java.time.Instant now
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.currentAssignmentId = null, e.claimGeneration = e.claimGeneration + 1, e.endTime = :endTime, e.errorMessage = :errorMessage WHERE e.id = :id AND e.status IN (:activeStatuses) AND e.claimExpiresAt IS NOT NULL AND e.claimExpiresAt < :now")
    int recoverExpiredExecution(
            @Param("id") String id,
            @Param("activeStatuses") List<com.openautomate.model.execution.ExecutionStatus> activeStatuses,
            @Param("now") java.time.Instant now,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("errorMessage") String errorMessage
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.currentAssignmentId = null, e.claimGeneration = e.claimGeneration + 1, e.endTime = :endTime, e.errorMessage = :errorMessage WHERE e.status IN (:activeStatuses)")
    int recoverOrphanedOnStartup(
            @Param("activeStatuses") List<com.openautomate.model.execution.ExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("errorMessage") String errorMessage
    );

    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.currentAssignmentId = null, " +
            "e.claimGeneration = e.claimGeneration + 1, e.endTime = :endTime, e.errorMessage = :errorMessage " +
            "WHERE e.status IN (:activeStatuses) AND (" +
            "  (e.claimExpiresAt IS NOT NULL AND e.claimExpiresAt < :now) " +
            "  OR (e.claimedByWorker IS NOT NULL AND e.claimedByWorker LIKE CONCAT(:localNodeId, ':%') AND e.claimedByWorker NOT LIKE CONCAT(:currentWorkerPrefix, '%')) " +
            "  OR (e.claimedByWorker IS NULL)" +
            ")")
    int recoverOrphanedOnStartupIsolated(
            @Param("activeStatuses") List<com.openautomate.model.execution.ExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("errorMessage") String errorMessage,
            @Param("localNodeId") String localNodeId,
            @Param("currentWorkerPrefix") String currentWorkerPrefix,
            @Param("now") java.time.Instant now
    );

    @Query("SELECT e FROM ExecutionEntity e WHERE e.executionTarget = com.openautomate.model.execution.ExecutionTarget.PERSONAL_AGENT AND e.status IN (:activeStatuses)")
    List<ExecutionEntity> findActivePersonalAgentExecutions(
            @Param("activeStatuses") java.util.Collection<com.openautomate.model.execution.ExecutionStatus> activeStatuses
    );

    @Query(value = "SELECT openautomate_system.reclaim_stale_unstarted_dispatch(:executionId)", nativeQuery = true)
    Boolean reclaimStaleUnstartedDispatch(@Param("executionId") String executionId);

    @Query(value = "SELECT openautomate_system.recover_interrupted_execution(:executionId)", nativeQuery = true)
    Boolean recoverInterruptedExecution(@Param("executionId") String executionId);
}
