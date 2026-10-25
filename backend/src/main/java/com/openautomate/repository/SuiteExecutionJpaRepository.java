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
    @Query("UPDATE SuiteExecutionEntity s SET s.status = :newStatus, s.cleanupStatus = :cleanupStatus, s.endTime = :endTime, s.failureSummary = :failureSummary WHERE s.status IN :activeStatuses")
    int recoverOrphanedSuitesOnStartup(
            @Param("activeStatuses") List<com.openautomate.model.suite.SuiteExecutionStatus> activeStatuses,
            @Param("newStatus") com.openautomate.model.suite.SuiteExecutionStatus newStatus,
            @Param("cleanupStatus") String cleanupStatus,
            @Param("endTime") java.time.Instant endTime,
            @Param("failureSummary") String failureSummary
    );
}
