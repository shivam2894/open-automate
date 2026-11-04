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

    Optional<ExecutionWorkerEntity> findBySessionTokenHash(String sessionTokenHash);

    List<ExecutionWorkerEntity> findAllByWorkerId(String workerId);

    List<ExecutionWorkerEntity> findAllByWorkerIdAndStatusNotIn(String workerId, Collection<WorkerStatus> statuses);

    List<ExecutionWorkerEntity> findAllByStatusNotIn(Collection<WorkerStatus> statuses);

    List<ExecutionWorkerEntity> findAllByStatus(WorkerStatus status);

    List<ExecutionWorkerEntity> findByStatusAndLastHeartbeatAtBefore(WorkerStatus status, Instant cutoff);

    @Query("SELECT w FROM ExecutionWorkerEntity w WHERE w.status IN ('REGISTERED', 'ONLINE', 'BUSY', 'DRAINING') AND w.lastHeartbeatAt < :threshold")
    List<ExecutionWorkerEntity> findStaleActiveWorkers(@Param("threshold") Instant threshold);

    @Modifying
    @Query("DELETE FROM ExecutionWorkerEntity w WHERE w.status = 'TERMINATED' AND w.terminatedAt < :cutoff")
    int pruneTerminatedWorkers(@Param("cutoff") Instant cutoff);

    @Modifying
    @Query("UPDATE ExecutionWorkerEntity w SET w.status = :newStatus, w.terminatedAt = :now, w.sessionTokenHash = null " +
           "WHERE w.workerId = :workerId AND w.status NOT IN :excludedStatuses")
    int terminatePriorIncarnations(@Param("workerId") String workerId,
                                  @Param("newStatus") WorkerStatus newStatus,
                                  @Param("now") Instant now,
                                  @Param("excludedStatuses") Collection<WorkerStatus> excludedStatuses);
}

