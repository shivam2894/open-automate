package com.openautomate.repository;

import com.openautomate.repository.entity.ExecutionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionJpaRepository extends JpaRepository<ExecutionEntity, String> {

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

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionEntity e SET e.lastHeartbeatAt = :heartbeatAt, e.claimExpiresAt = :claimExpiresAt WHERE e.id = :id AND e.claimGeneration = :generation AND e.status = :expectedStatus")
    int updateHeartbeat(
            @Param("id") String id,
            @Param("generation") long generation,
            @Param("heartbeatAt") java.time.Instant heartbeatAt,
            @Param("claimExpiresAt") java.time.Instant claimExpiresAt,
            @Param("expectedStatus") com.openautomate.model.execution.ExecutionStatus expectedStatus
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
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.claimGeneration = e.claimGeneration + 1, e.endTime = :endTime, e.errorMessage = :errorMessage WHERE e.id = :id AND e.status IN (:activeStatuses) AND e.claimExpiresAt IS NOT NULL AND e.claimExpiresAt < :now")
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
    @Query("UPDATE ExecutionEntity e SET e.status = :newStatus, e.cleanupStatus = :cleanupStatus, e.claimGeneration = e.claimGeneration + 1, e.endTime = :endTime, e.errorMessage = :errorMessage WHERE e.status IN (:activeStatuses)")
    int recoverOrphanedOnStartup(
            @Param("activeStatuses") List<com.openautomate.model.execution.ExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.execution.ExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("errorMessage") String errorMessage
    );
}
