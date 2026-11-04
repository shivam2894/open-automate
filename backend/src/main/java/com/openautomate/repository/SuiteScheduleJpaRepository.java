package com.openautomate.repository;

import com.openautomate.repository.entity.SuiteScheduleEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface SuiteScheduleJpaRepository extends JpaRepository<SuiteScheduleEntity, String> {

    @Query("SELECT s FROM SuiteScheduleEntity s WHERE s.project.id = :projectId ORDER BY s.createdAt DESC")
    List<SuiteScheduleEntity> findByProjectIdOrderByCreatedAtDesc(@Param("projectId") String projectId);

    @Query("SELECT s FROM SuiteScheduleEntity s WHERE s.project.id = :projectId AND s.suiteId = :suiteId ORDER BY s.createdAt DESC")
    List<SuiteScheduleEntity> findByProjectIdAndSuiteIdOrderByCreatedAtDesc(@Param("projectId") String projectId, @Param("suiteId") String suiteId);

    @Query("SELECT s FROM SuiteScheduleEntity s WHERE s.id = :scheduleId AND s.project.id = :projectId")
    Optional<SuiteScheduleEntity> findByIdAndProjectId(@Param("scheduleId") String scheduleId, @Param("projectId") String projectId);

    @Query("SELECT s FROM SuiteScheduleEntity s WHERE s.enabled = true AND s.nextRunAt <= :now AND (s.triggerLockUntil IS NULL OR s.triggerLockUntil < :now) ORDER BY s.nextRunAt ASC")
    List<SuiteScheduleEntity> findDueSchedules(@Param("now") Instant now, Pageable pageable);

    @Query("SELECT s FROM SuiteScheduleEntity s WHERE s.enabled = true")
    List<SuiteScheduleEntity> findAllEnabled();

    @org.springframework.transaction.annotation.Transactional
    @Modifying
    @Query("UPDATE SuiteScheduleEntity s SET s.triggerLockUntil = :lockUntil, s.updatedAt = :now " +
           "WHERE s.id = :scheduleId AND s.enabled = true AND s.nextRunAt = :expectedNextRunAt " +
           "AND (s.triggerLockUntil IS NULL OR s.triggerLockUntil < :now)")
    int claimScheduleOccurrence(@Param("scheduleId") String scheduleId,
                                @Param("expectedNextRunAt") Instant expectedNextRunAt,
                                @Param("lockUntil") Instant lockUntil,
                                @Param("now") Instant now);

    @org.springframework.transaction.annotation.Transactional
    @Modifying
    @Query("UPDATE SuiteScheduleEntity s SET s.lastRunAt = :lastRunAt, s.lastRunStatus = :lastRunStatus, " +
           "s.nextRunAt = :calculatedNextRunAt, s.triggerLockUntil = NULL, s.updatedAt = :now " +
           "WHERE s.id = :scheduleId AND s.nextRunAt = :expectedNextRunAt")
    int advanceScheduleTelemetry(@Param("scheduleId") String scheduleId,
                                 @Param("expectedNextRunAt") Instant expectedNextRunAt,
                                 @Param("lastRunAt") Instant lastRunAt,
                                 @Param("lastRunStatus") String lastRunStatus,
                                 @Param("calculatedNextRunAt") Instant calculatedNextRunAt,
                                 @Param("now") Instant now);

    @org.springframework.transaction.annotation.Transactional
    @Modifying
    @Query("UPDATE SuiteScheduleEntity s SET s.triggerLockUntil = NULL, s.updatedAt = :now WHERE s.id = :scheduleId")
    int releaseTriggerLock(@Param("scheduleId") String scheduleId, @Param("now") Instant now);

    @org.springframework.transaction.annotation.Transactional
    @Modifying
    @Query("UPDATE SuiteScheduleEntity s SET s.enabled = false, s.lastRunStatus = :status, s.triggerLockUntil = NULL, s.updatedAt = :now WHERE s.id = :scheduleId")
    int disableSchedule(@Param("scheduleId") String scheduleId, @Param("status") String status, @Param("now") Instant now);
}
