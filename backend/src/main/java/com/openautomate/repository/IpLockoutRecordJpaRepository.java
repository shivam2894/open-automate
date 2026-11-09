package com.openautomate.repository;

import com.openautomate.repository.entity.IpLockoutRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Optional;

@Repository
public interface IpLockoutRecordJpaRepository extends JpaRepository<IpLockoutRecordEntity, String> {

    @Query(value = "SELECT * FROM ip_lockout_records WHERE ip_address = CAST(:ipAddress AS INET)", nativeQuery = true)
    Optional<IpLockoutRecordEntity> findByIpAddress(@Param("ipAddress") String ipAddress);

    @Query(value = "SELECT locked_until FROM ip_lockout_records WHERE ip_address = CAST(:ipAddress AS INET) AND locked_until > clock_timestamp()", nativeQuery = true)
    Optional<Instant> findActiveLockout(@Param("ipAddress") String ipAddress);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.transaction.annotation.Transactional
    @Query(value = "DELETE FROM ip_lockout_records WHERE ip_address = CAST(:ipAddress AS INET)", nativeQuery = true)
    void deleteByIpAddress(@Param("ipAddress") String ipAddress);
}
