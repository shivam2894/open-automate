package com.openautomate.repository;

import com.openautomate.repository.entity.DlqArchiveRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DlqArchiveRecordJpaRepository extends JpaRepository<DlqArchiveRecordEntity, UUID> {

    Optional<DlqArchiveRecordEntity> findByOriginalMessageId(String originalMessageId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT d FROM DlqArchiveRecordEntity d WHERE d.id = :id")
    Optional<DlqArchiveRecordEntity> findByIdForUpdate(@Param("id") UUID id);

    List<DlqArchiveRecordEntity> findByStatus(String status);

    List<DlqArchiveRecordEntity> findByStatusOrderByCreatedAtDesc(String status);

    List<DlqArchiveRecordEntity> findAllByOrderByCreatedAtDesc();
}

