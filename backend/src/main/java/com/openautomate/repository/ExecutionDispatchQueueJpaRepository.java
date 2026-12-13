package com.openautomate.repository;

import com.openautomate.model.grid.DispatchQueueStatus;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionDispatchQueueJpaRepository extends JpaRepository<ExecutionDispatchQueueEntity, String> {

    Optional<ExecutionDispatchQueueEntity> findByExecutionId(String executionId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT q FROM ExecutionDispatchQueueEntity q WHERE q.executionId = :executionId")
    Optional<ExecutionDispatchQueueEntity> findByExecutionIdForUpdate(@Param("executionId") String executionId);

    List<ExecutionDispatchQueueEntity> findByStatus(DispatchQueueStatus status);

    List<ExecutionDispatchQueueEntity> findByStatusIn(Collection<DispatchQueueStatus> statuses);

    List<ExecutionDispatchQueueEntity> findByProjectId(String projectId);

    /**
     * Atomically selects and locks the highest-priority eligible queued execution task using
     * PostgreSQL SELECT ... FOR UPDATE SKIP LOCKED.
     * Checks both initial QUEUED tasks and RETRY_PENDING tasks that have passed backoff delay.
     * Prevents lock contention and guarantees exactly-one claim across multiple concurrent workers and Control Plane nodes.
     */
    @Query(value = "SELECT * FROM execution_dispatch_queue " +
                   "WHERE status IN ('QUEUED', 'RETRY_PENDING') " +
                   "  AND next_visible_at <= clock_timestamp() " +
                   "  AND (target_scope IS NULL OR target_scope = 'SHARED_GRID') " +
                   "  AND required_browser_engine IN (:engines) " +
                   "ORDER BY priority ASC, next_visible_at ASC " +
                   "LIMIT 1 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<ExecutionDispatchQueueEntity> claimNextEligibleTask(@Param("engines") Collection<String> engines);

    @Query(value = "SELECT * FROM execution_dispatch_queue " +
                   "WHERE status IN ('QUEUED', 'RETRY_PENDING') " +
                   "  AND next_visible_at <= clock_timestamp() " +
                   "  AND (target_scope IS NULL OR target_scope = 'SHARED_GRID') " +
                   "ORDER BY priority ASC, next_visible_at ASC " +
                   "LIMIT 1 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<ExecutionDispatchQueueEntity> claimNextAnyEligibleTask();

    @Query(value = "SELECT * FROM execution_dispatch_queue " +
                   "WHERE status IN ('QUEUED', 'RETRY_PENDING') " +
                   "  AND next_visible_at <= clock_timestamp() " +
                   "  AND target_scope = 'PERSONAL_AGENT' " +
                   "  AND target_owner_user_id = :ownerUserId " +
                   "  AND (target_worker_id IS NULL OR target_worker_id = :workerId) " +
                   "  AND required_browser_engine IN (:engines) " +
                   "ORDER BY priority ASC, next_visible_at ASC " +
                   "LIMIT 1 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<ExecutionDispatchQueueEntity> claimNextPersonalAgentTask(
            @Param("ownerUserId") java.util.UUID ownerUserId,
            @Param("workerId") String workerId,
            @Param("engines") Collection<String> engines);

    @Query(value = "SELECT * FROM execution_dispatch_queue " +
                   "WHERE status IN ('QUEUED', 'RETRY_PENDING') " +
                   "  AND next_visible_at <= clock_timestamp() " +
                   "  AND target_scope = 'PERSONAL_AGENT' " +
                   "  AND target_owner_user_id = :ownerUserId " +
                   "  AND (target_worker_id IS NULL OR target_worker_id = :workerId) " +
                   "ORDER BY priority ASC, next_visible_at ASC " +
                   "LIMIT 1 FOR UPDATE SKIP LOCKED", nativeQuery = true)
    Optional<ExecutionDispatchQueueEntity> claimNextAnyPersonalAgentTask(
            @Param("ownerUserId") java.util.UUID ownerUserId,
            @Param("workerId") String workerId);

    default List<ExecutionDispatchQueueEntity> findInFlightTasks() {
        return findByStatusIn(List.of(DispatchQueueStatus.CLAIMED, DispatchQueueStatus.ASSIGNED));
    }

    List<ExecutionDispatchQueueEntity> findByStatusInAndAssignedWorkerId(Collection<DispatchQueueStatus> statuses, String assignedWorkerId);

    default List<ExecutionDispatchQueueEntity> findInFlightTasksByWorker(String workerId) {
        return findByStatusInAndAssignedWorkerId(List.of(DispatchQueueStatus.CLAIMED, DispatchQueueStatus.ASSIGNED), workerId);
    }

    @Modifying
    @Query("UPDATE ExecutionDispatchQueueEntity q SET q.status = :newStatus " +
           "WHERE q.executionId = :executionId AND q.status IN :activeStatuses")
    int cancelQueuedExecution(@Param("executionId") String executionId,
                             @Param("newStatus") DispatchQueueStatus newStatus,
                             @Param("activeStatuses") Collection<DispatchQueueStatus> activeStatuses);
}

