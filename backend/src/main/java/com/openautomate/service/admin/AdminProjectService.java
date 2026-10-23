package com.openautomate.service.admin;

import com.openautomate.dto.admin.AdminProjectMemberResponse;
import com.openautomate.dto.admin.AdminProjectPageResponse;
import com.openautomate.dto.admin.AdminProjectSummaryResponse;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipRequest;
import com.openautomate.dto.admin.AdminTransferProjectOwnershipResponse;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.service.ProjectMembershipService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AdminProjectService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int DEFAULT_PAGE_SIZE = 15;

    private final ProjectJpaRepository projectRepository;
    private final ProjectMembershipService membershipService;

    public AdminProjectService(ProjectJpaRepository projectRepository,
                               ProjectMembershipService membershipService) {
        this.projectRepository = projectRepository;
        this.membershipService = membershipService;
    }

    @Transactional(readOnly = true)
    public AdminProjectPageResponse listProjects(String search, UserStatus ownerStatus, int page, int size) {
        int boundedPage = Math.max(0, page);
        int boundedSize = size <= 0 ? DEFAULT_PAGE_SIZE : Math.min(size, MAX_PAGE_SIZE);

        String searchPattern = (search != null && !search.trim().isBlank()) ? "%" + search.trim().toLowerCase() + "%" : null;

        Pageable pageable = PageRequest.of(boundedPage, boundedSize);
        Page<AdminProjectSummaryResponse> projectPage = projectRepository.findAdminProjectSummaries(
                searchPattern,
                ownerStatus,
                pageable
        );

        return new AdminProjectPageResponse(
                projectPage.getContent(),
                projectPage.getTotalElements(),
                projectPage.getTotalPages(),
                projectPage.getNumber(),
                projectPage.getSize()
        );
    }

    @Transactional(readOnly = true)
    public AdminProjectSummaryResponse getProjectGovernance(String projectId) {
        return projectRepository.findAdminProjectSummaryById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException("Project not found: " + projectId));
    }

    @Transactional(readOnly = true)
    public List<AdminProjectMemberResponse> getProjectMembers(String projectId) {
        return membershipService.listMembersForAdmin(projectId);
    }

    @Transactional
    public AdminTransferProjectOwnershipResponse transferOwnership(String projectId, AdminTransferProjectOwnershipRequest request) {
        return membershipService.transferOwnershipByAdmin(projectId, request);
    }
}
