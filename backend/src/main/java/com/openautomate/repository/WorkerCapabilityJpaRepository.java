package com.openautomate.repository;

import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.repository.entity.WorkerCapabilityEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface WorkerCapabilityJpaRepository extends JpaRepository<WorkerCapabilityEntity, String> {

    List<WorkerCapabilityEntity> findByWorkerIdAndWorkerIncarnationId(String workerId, String workerIncarnationId);

    List<WorkerCapabilityEntity> findByBrowserEngine(BrowserEngine browserEngine);

    Optional<WorkerCapabilityEntity> findByWorkerIdAndWorkerIncarnationIdAndBrowserEngineAndBrowserChannel(
            String workerId, String workerIncarnationId, BrowserEngine browserEngine, String browserChannel);

    void deleteByWorkerIdAndWorkerIncarnationId(String workerId, String workerIncarnationId);
}

