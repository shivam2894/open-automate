package com.openautomate.repository;

import com.openautomate.repository.entity.SuiteExecutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface SuiteExecutionJpaRepository extends JpaRepository<SuiteExecutionEntity, String> {

    @Query("SELECT s FROM SuiteExecutionEntity s LEFT JOIN FETCH s.testCaseResults WHERE s.id = :id")
    Optional<SuiteExecutionEntity> findByIdWithDetails(@Param("id") String id);

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.project.id = :projectId ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByProjectIdOrderByStartTimeDesc(@Param("projectId") String projectId);

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.project.id = :projectId AND s.suiteId = :suiteId ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByProjectIdAndSuiteIdOrderByStartTimeDesc(
            @Param("projectId") String projectId,
            @Param("suiteId") String suiteId
    );

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.project.id = :projectId AND s.startTime >= :since AND s.startTime < :until ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByProjectIdAndStartTimeBetween(
            @Param("projectId") String projectId,
            @Param("since") java.time.Instant since,
            @Param("until") java.time.Instant until
    );

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.project.id = :projectId AND s.suiteId = :suiteId AND s.startTime >= :since AND s.startTime < :until ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByProjectIdAndSuiteIdAndStartTimeBetween(
            @Param("projectId") String projectId,
            @Param("suiteId") String suiteId,
            @Param("since") java.time.Instant since,
            @Param("until") java.time.Instant until
    );

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.triggerIdempotencyKey = :triggerIdempotencyKey")
    Optional<SuiteExecutionEntity> findByTriggerIdempotencyKey(@Param("triggerIdempotencyKey") String triggerIdempotencyKey);

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.scheduleId = :scheduleId ORDER BY s.startTime DESC")
    List<SuiteExecutionEntity> findByScheduleId(@Param("scheduleId") String scheduleId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.id = :id")
    Optional<SuiteExecutionEntity> findByIdForUpdate(@Param("id") String id);

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE SuiteExecutionEntity s SET s.status = :newStatus, s.cancellationRequestedAt = :requestedAt, s.cancellationReason = :reason WHERE s.id = :id AND s.status IN :expectedStatuses")
    int transitionStatusConditionally(
            @Param("id") String id,
            @Param("expectedStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> expectedStatuses,
            @Param("newStatus") com.openautomate.model.suite.SuiteExecutionStatus newStatus,
            @Param("requestedAt") java.time.Instant requestedAt,
            @Param("reason") String reason
    );

    @org.springframework.data.jpa.repository.Modifying
    @Query("UPDATE SuiteExecutionEntity s SET s.status = :newStatus, s.cleanupStatus = :cleanupStatus, s.endTime = :endTime, s.durationMs = :durationMs WHERE s.id = :id AND s.status = :expectedStatus")
    int finalizeCancellation(
            @Param("id") String id,
            @Param("expectedStatus") com.openautomate.model.suite.SuiteExecutionStatus expectedStatus,
            @Param("newStatus") com.openautomate.model.suite.SuiteExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SuiteExecutionEntity s SET s.lastHeartbeatAt = :heartbeatAt, s.claimExpiresAt = :claimExpiresAt " +
            "WHERE s.id = :id AND s.claimGeneration = :generation AND s.status IN :expectedStatuses " +
            "AND s.claimExpiresAt IS NOT NULL AND s.claimExpiresAt >= :now")
    int updateHeartbeat(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("heartbeatAt") java.time.Instant heartbeatAt,
            @Param("claimExpiresAt") java.time.Instant claimExpiresAt,
            @Param("expectedStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> expectedStatuses,
            @Param("now") java.time.Instant now
    );

    @Query("SELECT s FROM SuiteExecutionEntity s WHERE s.status IN :activeStatuses AND s.claimExpiresAt IS NOT NULL AND s.claimExpiresAt < :now")
    List<SuiteExecutionEntity> findExpiredSuiteExecutions(
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("now") java.time.Instant now
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SuiteExecutionEntity s SET s.claimedByWorker = :recoveryWorkerId, s.claimGeneration = s.claimGeneration + 1, " +
            "s.claimExpiresAt = :newExpiresAt, s.lastHeartbeatAt = :now, s.cleanupStatus = :cleanupStatus " +
            "WHERE s.id = :id AND s.status IN :activeStatuses AND s.claimGeneration = :expectedGeneration " +
            "AND s.claimExpiresAt IS NOT NULL AND s.claimExpiresAt < :now")
    int claimExpiredSuiteExecution(
            @Param("id") String id,
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("expectedGeneration") long expectedGeneration,
            @Param("recoveryWorkerId") String recoveryWorkerId,
            @Param("newExpiresAt") java.time.Instant newExpiresAt,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("now") java.time.Instant now
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SuiteExecutionEntity s SET s.claimExpiresAt = :newExpiresAt, s.lastHeartbeatAt = :now " +
            "WHERE s.id = :id AND s.claimGeneration = :recoveryGeneration AND s.claimedByWorker = :recoveryWorkerId " +
            "AND s.status IN :activeStatuses AND s.cleanupStatus = 'RECONCILIATION_IN_PROGRESS' " +
            "AND s.claimExpiresAt IS NOT NULL AND s.claimExpiresAt >= :now")
    int renewRecoveryLease(
            @Param("id") String id,
            @Param("recoveryGeneration") long recoveryGeneration,
            @Param("recoveryWorkerId") String recoveryWorkerId,
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("newExpiresAt") java.time.Instant newExpiresAt,
            @Param("now") java.time.Instant now
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SuiteExecutionEntity s SET s.status = :newStatus, s.cleanupStatus = :cleanupStatus, " +
            "s.stopReason = :stopReason, s.failureSummary = :failureSummary, " +
            "s.passedCount = :passedCount, s.failedCount = :failedCount, s.notRunCount = :notRunCount, " +
            "s.endTime = :endTime, s.durationMs = :durationMs " +
            "WHERE s.id = :id AND s.claimGeneration = :recoveryGeneration AND s.claimedByWorker = :recoveryWorkerId " +
            "AND s.status IN :activeStatuses AND s.cleanupStatus = 'RECONCILIATION_IN_PROGRESS' " +
            "AND s.claimExpiresAt IS NOT NULL AND s.claimExpiresAt >= :now")
    int finalizeSuiteFenced(
            @Param("id") String id,
            @Param("recoveryGeneration") long recoveryGeneration,
            @Param("recoveryWorkerId") String recoveryWorkerId,
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.suite.SuiteExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("stopReason") String stopReason,
            @Param("failureSummary") String failureSummary,
            @Param("passedCount") int passedCount,
            @Param("failedCount") int failedCount,
            @Param("notRunCount") int notRunCount,
            @Param("endTime") java.time.Instant endTime,
            @Param("durationMs") Long durationMs,
            @Param("now") java.time.Instant now
    );

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SuiteExecutionEntity s SET s.status = :newStatus, s.cleanupStatus = :cleanupStatus, s.endTime = :endTime, s.failureSummary = :failureSummary WHERE s.status IN :activeStatuses")
    int recoverOrphanedSuitesOnStartup(
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.suite.SuiteExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("failureSummary") String failureSummary
    );

    @org.springframework.transaction.annotation.Transactional
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE SuiteExecutionEntity s SET s.status = :newStatus, s.cleanupStatus = :cleanupStatus, " +
            "s.claimGeneration = s.claimGeneration + 1, s.endTime = :endTime, s.failureSummary = :failureSummary " +
            "WHERE s.status IN :activeStatuses AND (" +
            "  (s.claimExpiresAt IS NOT NULL AND s.claimExpiresAt < :now) " +
            "  OR (s.claimedByWorker IS NOT NULL AND s.claimedByWorker LIKE CONCAT(:localNodeId, ':%') AND s.claimedByWorker NOT LIKE CONCAT(:currentWorkerPrefix, '%')) " +
            "  OR (s.claimedByWorker IS NULL)" +
            ")")
    int recoverOrphanedSuitesOnStartupIsolated(
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.suite.SuiteExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("failureSummary") String failureSummary,
            @Param("localNodeId") String localNodeId,
            @Param("currentWorkerPrefix") String currentWorkerPrefix,
            @Param("now") java.time.Instant now
    );
}
