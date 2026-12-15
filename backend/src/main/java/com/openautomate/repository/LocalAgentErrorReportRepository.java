package com.openautomate.repository;

import com.openautomate.model.localagent.LocalAgentErrorReportEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LocalAgentErrorReportRepository extends JpaRepository<LocalAgentErrorReportEntity, UUID> {

    List<LocalAgentErrorReportEntity> findAllByOrderByReportedAtDesc();
}
