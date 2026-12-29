package com.openautomate.repository;

import com.openautomate.repository.entity.PlatformSmtpConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface PlatformSmtpConfigJpaRepository extends JpaRepository<PlatformSmtpConfigEntity, Integer> {
}
