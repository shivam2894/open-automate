package com.openautomate.repository;

import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionWorkerJpaRepository extends JpaRepository<ExecutionWorkerEntity, ExecutionWorkerEntity.ExecutionWorkerId> {

    Optional<ExecutionWorkerEntity> findByWorkerIdAndWorkerIncarnationId(String workerId, String workerIncarnationId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT w FROM ExecutionWorkerEntity w WHERE w.workerId = :workerId AND w.workerIncarnationId = :workerIncarnationId")
    Optional<ExecutionWorkerEntity> findByWorkerIdAndWorkerIncarnationIdForUpdate(@org.springframework.data.repository.query.Param("workerId") String workerId,
                                                                                  @org.springframework.data.repository.query.Param("workerIncarnationId") String workerIncarnationId);

    @Query(value = "SELECT openautomate_system.decrement_worker_capacity(:workerId, :workerIncarnationId, :decrementCount)", nativeQuery = true)
    int decrementWorkerCapacity(@Param("workerId") String workerId,
                                @Param("workerIncarnationId") String workerIncarnationId,
                                @Param("decrementCount") int decrementCount);

    Optional<ExecutionWorkerEntity> findBySessionTokenHash(String sessionTokenHash);

    List<ExecutionWorkerEntity> findAllByWorkerId(String workerId);

    List<ExecutionWorkerEntity> findAllByWorkerIdAndStatusNotIn(String workerId, Collection<WorkerStatus> statuses);

    List<ExecutionWorkerEntity> findAllByStatusNotIn(Collection<WorkerStatus> statuses);

    List<ExecutionWorkerEntity> findAllByStatus(WorkerStatus status);

    List<ExecutionWorkerEntity> findByStatusAndLastHeartbeatAtBefore(WorkerStatus status, Instant cutoff);

    @Query("SELECT w FROM ExecutionWorkerEntity w WHERE w.status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING') AND w.lastHeartbeatAt < :threshold")
    List<ExecutionWorkerEntity> findStaleActiveWorkers(@Param("threshold") Instant threshold);

    @Modifying
    @Query("UPDATE ExecutionWorkerEntity w SET w.status = :newStatus, w.drainedAt = :now, w.updatedAt = :now " +
           "WHERE w.workerId = :workerId AND w.workerIncarnationId = :workerIncarnationId AND w.status = :expectedStatus")
    int transitionStatusIfStatus(@Param("workerId") String workerId,
                                 @Param("workerIncarnationId") String workerIncarnationId,
                                 @Param("expectedStatus") WorkerStatus expectedStatus,
                                 @Param("newStatus") WorkerStatus newStatus,
                                 @Param("now") Instant now);

    @Modifying(clearAutomatically = true)
    @Query(value = "UPDATE public.execution_workers SET " +
                   "status = 'DRAINING', " +
                   "drain_started_at = COALESCE(drain_started_at, clock_timestamp()), " +
                   "drained_at = NULL, " +
                   "updated_at = clock_timestamp() " +
                   "WHERE worker_id = :workerId AND worker_incarnation_id = :workerIncarnationId " +
                   "AND status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING') AND is_fenced = false",
           nativeQuery = true)
    int initiateDrainDbClock(@Param("workerId") String workerId,
                             @Param("workerIncarnationId") String workerIncarnationId);

    @Modifying(clearAutomatically = true)
    @Query(value = "UPDATE public.execution_workers SET " +
                   "status = :newStatus, " +
                   "drained_at = clock_timestamp(), " +
                   "updated_at = clock_timestamp() " +
                   "WHERE worker_id = :workerId AND worker_incarnation_id = :workerIncarnationId " +
                   "AND status = :expectedStatus AND is_fenced = false",
           nativeQuery = true)
    int completeDrainDbClock(@Param("workerId") String workerId,
                             @Param("workerIncarnationId") String workerIncarnationId,
                             @Param("expectedStatus") String expectedStatus,
                             @Param("newStatus") String newStatus);

    @Modifying(clearAutomatically = true)
    @Query(value = "UPDATE public.execution_workers SET " +
                   "status = CASE WHEN active_concurrency >= max_concurrency THEN 'BUSY' ELSE 'ONLINE' END, " +
                   "drain_started_at = NULL, " +
                   "drained_at = NULL, " +
                   "updated_at = clock_timestamp() " +
                   "WHERE worker_id = :workerId AND worker_incarnation_id = :workerIncarnationId " +
                   "AND status = 'DRAINING' AND is_fenced = false",
           nativeQuery = true)
    int resumeDrainDbClock(@Param("workerId") String workerId,
                           @Param("workerIncarnationId") String workerIncarnationId);

    @Modifying(clearAutomatically = true)
    @Query("DELETE FROM ExecutionWorkerEntity w WHERE w.status = 'TERMINATED' AND w.terminatedAt < :cutoff " +
           "AND NOT EXISTS (SELECT 1 FROM ExecutionWorkerAssignmentEntity a " +
           "WHERE a.workerId = w.workerId AND a.workerIncarnationId = w.workerIncarnationId)")
    int pruneTerminatedWorkers(@Param("cutoff") Instant cutoff);

    @Modifying(clearAutomatically = true)
    @Query("UPDATE ExecutionWorkerEntity w SET w.status = :newStatus, w.terminatedAt = :now, w.sessionTokenHash = null, w.isFenced = true " +
           "WHERE w.workerId = :workerId AND w.status NOT IN :excludedStatuses")
    int terminatePriorIncarnations(@Param("workerId") String workerId,
                                  @Param("newStatus") WorkerStatus newStatus,
                                  @Param("now") Instant now,
                                  @Param("excludedStatuses") Collection<WorkerStatus> excludedStatuses);
}

