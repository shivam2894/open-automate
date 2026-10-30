package com.openautomate.repository;

import com.openautomate.model.cluster.ClusterNodeStatus;
import com.openautomate.repository.entity.ClusterNodeEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Repository
public interface ClusterNodeJpaRepository extends JpaRepository<ClusterNodeEntity, ClusterNodeEntity.ClusterNodeId> {

    List<ClusterNodeEntity> findByStatus(ClusterNodeStatus status);

    List<ClusterNodeEntity> findByStatusAndLastHeartbeatAtBefore(ClusterNodeStatus status, Instant cutoff);

    Optional<ClusterNodeEntity> findByNodeIdAndIncarnationId(String nodeId, String incarnationId);

    @Modifying
    @Query("DELETE FROM ClusterNodeEntity c WHERE c.lastHeartbeatAt < :cutoff")
    int deleteByLastHeartbeatAtBefore(@Param("cutoff") Instant cutoff);
}

