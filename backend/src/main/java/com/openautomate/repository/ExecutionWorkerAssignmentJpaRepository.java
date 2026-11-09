package com.openautomate.repository;

import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ExecutionWorkerAssignmentJpaRepository extends JpaRepository<ExecutionWorkerAssignmentEntity, String> {

    Optional<ExecutionWorkerAssignmentEntity> findByAssignmentId(String assignmentId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("SELECT a FROM ExecutionWorkerAssignmentEntity a WHERE a.assignmentId = :assignmentId")
    Optional<ExecutionWorkerAssignmentEntity> findByAssignmentIdForUpdate(@org.springframework.data.repository.query.Param("assignmentId") String assignmentId);

    List<ExecutionWorkerAssignmentEntity> findByExecutionIdOrderByAttemptNumberAsc(String executionId);

    Optional<ExecutionWorkerAssignmentEntity> findByExecutionIdAndClaimGeneration(String executionId, long claimGeneration);

    List<ExecutionWorkerAssignmentEntity> findByWorkerIdAndStatus(String workerId, AssignmentStatus status);

    List<ExecutionWorkerAssignmentEntity> findByWorkerIdAndWorkerIncarnationId(String workerId, String workerIncarnationId);

    List<ExecutionWorkerAssignmentEntity> findByExecutionIdAndStatusIn(String executionId, java.util.Collection<AssignmentStatus> statuses);

    default List<ExecutionWorkerAssignmentEntity> findActiveByExecutionId(String executionId) {
        return findByExecutionIdAndStatusIn(executionId, List.of(AssignmentStatus.ASSIGNED, AssignmentStatus.RUNNING));
    }

    List<ExecutionWorkerAssignmentEntity> findByWorkerIdAndStatusIn(String workerId, java.util.Collection<AssignmentStatus> statuses);

    default List<ExecutionWorkerAssignmentEntity> findActiveByWorkerId(String workerId) {
        return findByWorkerIdAndStatusIn(workerId, List.of(AssignmentStatus.ASSIGNED, AssignmentStatus.RUNNING));
    }

    List<ExecutionWorkerAssignmentEntity> findByWorkerIdAndWorkerIncarnationIdAndStatusIn(String workerId, String workerIncarnationId, java.util.Collection<AssignmentStatus> statuses);

    default List<ExecutionWorkerAssignmentEntity> findActiveByWorkerIdAndIncarnationId(String workerId, String incarnationId) {
        return findByWorkerIdAndWorkerIncarnationIdAndStatusIn(workerId, incarnationId, List.of(AssignmentStatus.ASSIGNED, AssignmentStatus.RUNNING));
    }
}

