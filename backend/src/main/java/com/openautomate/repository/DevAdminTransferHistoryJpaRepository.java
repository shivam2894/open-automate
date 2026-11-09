package com.openautomate.repository;

import com.openautomate.repository.entity.DevAdminTransferHistoryEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DevAdminTransferHistoryJpaRepository extends JpaRepository<DevAdminTransferHistoryEntity, UUID> {

    List<DevAdminTransferHistoryEntity> findAllByOrderByCreatedAtDesc();
}

