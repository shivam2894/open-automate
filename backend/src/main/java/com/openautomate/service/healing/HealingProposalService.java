package com.openautomate.service.healing;

import com.openautomate.dto.FrameAncestryDto;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.UpdateTestObjectRequest;
import com.openautomate.dto.healing.CreateHealingProposalRequest;
import com.openautomate.dto.healing.HealingProposalResponse;
import com.openautomate.dto.healing.ResolveHealingProposalRequest;
import com.openautomate.exception.TestObjectConflictException;
import com.openautomate.exception.TestObjectNotFoundException;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.repository.LocatorHealingProposalJpaRepository;
import com.openautomate.repository.entity.LocatorHealingProposalEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.execution.healing.FingerprintSizeLimiter;
import com.openautomate.service.git.GitRepositoryService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class HealingProposalService {

    private static final Logger log = LoggerFactory.getLogger(HealingProposalService.class);
    private static final List<String> ACTIVE_STATUSES = List.of(
            LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL,
            LocatorHealingProposalEntity.STATUS_GIT_APPLIED
    );

    private final LocatorHealingProposalJpaRepository proposalRepository;
    private final ElementFingerprintService fingerprintService;
    private final ObjectRepositoryService objectRepositoryService;
    private final ProjectRegistryService projectRegistryService;
    private final GitRepositoryService gitRepositoryService;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final int proposalExpiryDays;

    @Autowired
    public HealingProposalService(
            LocatorHealingProposalJpaRepository proposalRepository,
            ElementFingerprintService fingerprintService,
            ObjectRepositoryService objectRepositoryService,
            ProjectRegistryService projectRegistryService,
            @Autowired(required = false) GitRepositoryService gitRepositoryService,
            ProjectSecurityService securityService,
            SecurityAuditService auditService,
            @Value("${openautomate.healing.proposal-expiry-days:30}") int proposalExpiryDays
    ) {
        this.proposalRepository = proposalRepository;
        this.fingerprintService = fingerprintService;
        this.objectRepositoryService = objectRepositoryService;
        this.projectRegistryService = projectRegistryService;
        this.gitRepositoryService = gitRepositoryService;
        this.securityService = securityService;
        this.auditService = auditService;
        this.proposalExpiryDays = Math.max(1, proposalExpiryDays);
    }

    @Transactional
    public HealingProposalResponse createProposal(String projectId, CreateHealingProposalRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        UserEntity actor = securityService.getCurrentUser();
        return persistProposal(projectId, actor.getId(), actor.getEmail(), request);
    }

    /**
     * Persists a healing proposal submitted through an authenticated Control Plane execution path
     * (DISTRIBUTED_GRID or PERSONAL_AGENT). When {@code actingUserId} is present, enforces
     * {@link ProjectPermission#OBJECT_WRITE} for that user.
     */
    @Transactional
    public HealingProposalResponse createProposalForTrustedExecution(
            String projectId,
            UUID actingUserId,
            CreateHealingProposalRequest request
    ) {
        UUID actorId = null;
        String actorEmail = "system-worker";
        if (actingUserId != null) {
            UserEntity actor = securityService.requirePermission(actingUserId, projectId, ProjectPermission.OBJECT_WRITE);
            actorId = actor.getId();
            actorEmail = actor.getEmail();
        } else if (projectRegistryService.findById(projectId).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Project not found: " + projectId);
        }
        return persistProposal(projectId, actorId, actorEmail, request);
    }

    private HealingProposalResponse persistProposal(
            String projectId,
            UUID actorId,
            String actorEmail,
            CreateHealingProposalRequest request
    ) {
        String idemKey = trimToNull(request.getIdempotencyKey());
        if (idemKey != null) {
            Optional<LocatorHealingProposalEntity> existing =
                    proposalRepository.findByProjectIdAndIdempotencyKey(projectId, idemKey);
            if (existing.isPresent()) {
                return toResponse(existing.get());
            }
        }

        String origStrat = request.getOriginalStrategy().name();
        String origVal = request.getOriginalValue().trim();
        String propStrat = request.getProposedStrategy().name();
        String propVal = request.getProposedValue().trim();

        Optional<LocatorHealingProposalEntity> duplicate = proposalRepository
                .findFirstByProjectIdAndObjectIdAndOriginalStrategyAndOriginalValueAndProposedStrategyAndProposedValueAndStatusIn(
                        projectId, request.getObjectId().trim(), origStrat, origVal, propStrat, propVal, ACTIVE_STATUSES);
        if (duplicate.isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "An active healing proposal already exists for this locator change");
        }

        String candidateFpJson = null;
        if (request.getCandidateFingerprint() != null) {
            ElementFingerprint clean = fingerprintService.sanitizeAndValidate(
                    request.getObjectId(), request.getCandidateFingerprint());
            candidateFpJson = new String(FingerprintSizeLimiter.serialize(clean), StandardCharsets.UTF_8);
        }

        Instant now = Instant.now();
        LocatorHealingProposalEntity entity = new LocatorHealingProposalEntity();
        entity.setProjectId(projectId);
        entity.setObjectId(request.getObjectId().trim());
        entity.setTestCaseId(trimToNull(request.getTestCaseId()));
        entity.setStepId(trimToNull(request.getStepId()));
        entity.setExecutionId(trimToNull(request.getExecutionId()));
        entity.setOriginalStrategy(origStrat);
        entity.setOriginalValue(origVal);
        entity.setProposedStrategy(propStrat);
        entity.setProposedValue(propVal);
        entity.setReferenceFingerprintId(request.getReferenceFingerprintId());
        entity.setCandidateFingerprintJson(candidateFpJson);
        entity.setConfidenceScore(request.getConfidenceScore());
        entity.setConfidenceEvidenceJson(serializeMap(request.getConfidenceEvidence()));
        entity.setActionRisk(trimToNull(request.getActionRisk()));
        entity.setStatus(LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL);
        entity.setIdempotencyKey(idemKey);
        entity.setObjectRevision(resolveCurrentRevision(projectId, request.getObjectRevision()));
        entity.setCreatedBy(actorId);
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        entity.setExpiresAt(now.plus(Duration.ofDays(proposalExpiryDays)));

        try {
            LocatorHealingProposalEntity saved = proposalRepository.saveAndFlush(entity);
            auditService.recordAuditEvent(
                    "HEALING_PROPOSAL_CREATED",
                    actorId, actorEmail, null, null,
                    Map.of("projectId", projectId, "proposalId", saved.getId().toString(), "objectId", saved.getObjectId())
            );
            return toResponse(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Duplicate active healing proposal or idempotency conflict");
        }
    }

    @Transactional(readOnly = true)
    public HealingProposalResponse getProposal(String projectId, UUID proposalId) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_READ);
        LocatorHealingProposalEntity entity = proposalRepository.findByIdAndProjectId(proposalId, projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Healing proposal not found"));
        return toResponse(entity);
    }

    @Transactional(readOnly = true)
    public com.openautomate.dto.healing.HealingProposalSummaryResponse getProposalSummary(String projectId) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_READ);
        return new com.openautomate.dto.healing.HealingProposalSummaryResponse(
                proposalRepository.countByProjectId(projectId),
                proposalRepository.countByProjectIdAndStatus(projectId, LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL),
                proposalRepository.countByProjectIdAndStatus(projectId, LocatorHealingProposalEntity.STATUS_GIT_APPLIED),
                proposalRepository.countByProjectIdAndStatus(projectId, LocatorHealingProposalEntity.STATUS_APPROVED),
                proposalRepository.countByProjectIdAndStatus(projectId, LocatorHealingProposalEntity.STATUS_REJECTED),
                proposalRepository.countByProjectIdAndStatus(projectId, LocatorHealingProposalEntity.STATUS_EXPIRED),
                proposalRepository.countByProjectIdAndStatus(projectId, LocatorHealingProposalEntity.STATUS_SUPERSEDED),
                proposalRepository.countDistinctObjectIdByProjectId(projectId)
        );
    }

    @Transactional(readOnly = true)
    public Page<HealingProposalResponse> listProposals(String projectId, String status, String objectId, Pageable pageable) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_READ);
        if (objectId != null && !objectId.isBlank()) {
            return proposalRepository.findByProjectIdAndObjectIdOrderByCreatedAtDesc(projectId, objectId.trim(), pageable)
                    .map(this::toResponse);
        }
        if (status != null && !status.isBlank()) {
            return proposalRepository.findByProjectIdAndStatusOrderByCreatedAtDesc(projectId, status.trim(), pageable)
                    .map(this::toResponse);
        }
        return proposalRepository.findByProjectIdOrderByCreatedAtDesc(projectId, pageable).map(this::toResponse);
    }

    /**
     * Approves a PENDING_APPROVAL (or recovers a GIT_APPLIED) proposal and updates the canonical
     * Git-backed TestObject via ObjectRepositoryService.
     */
    @Transactional
    public HealingProposalResponse approveProposal(String projectId, UUID proposalId, ResolveHealingProposalRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        UserEntity actor = securityService.getCurrentUser();

        LocatorHealingProposalEntity proposal = proposalRepository.findByIdAndProjectId(proposalId, projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Healing proposal not found"));

        if (request != null && request.getExpectedVersion() != null
                && !request.getExpectedVersion().equals(proposal.getVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Concurrent modification detected on healing proposal");
        }

        if (LocatorHealingProposalEntity.STATUS_APPROVED.equals(proposal.getStatus())) {
            return toResponse(proposal);
        }
        if (proposal.isTerminal()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot approve proposal in terminal state " + proposal.getStatus());
        }

        Instant now = Instant.now();
        if (LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL.equals(proposal.getStatus())
                && proposal.getExpiresAt().isBefore(now)) {
            proposal.setStatus(LocatorHealingProposalEntity.STATUS_EXPIRED);
            proposal.setResolvedAt(now);
            proposalRepository.saveAndFlush(proposal);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Healing proposal has expired");
        }

        // Load canonical TestObject and validate it has not been concurrently modified or deleted
        TestObject canonical;
        try {
            canonical = objectRepositoryService.getObjectEntity(projectId, proposal.getObjectId());
        } catch (TestObjectNotFoundException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Canonical TestObject '" + proposal.getObjectId() + "' no longer exists");
        }

        boolean alreadyAppliedInGit = LocatorHealingProposalEntity.STATUS_GIT_APPLIED.equals(proposal.getStatus())
                || hasLocator(canonical, proposal.getProposedStrategy(), proposal.getProposedValue());

        if (!alreadyAppliedInGit) {
            if (!hasLocator(canonical, proposal.getOriginalStrategy(), proposal.getOriginalValue())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Stale TestObject: original locator no longer matches canonical object");
            }
            UpdateTestObjectRequest updateReq = buildApprovedUpdateRequest(
                    canonical, proposal, request != null && request.isPromoteToPrimary());
            try {
                if (proposal.getObjectRevision() != null) {
                    objectRepositoryService.updateObject(
                            projectId, proposal.getObjectId(), updateReq, proposal.getObjectRevision());
                } else {
                    objectRepositoryService.updateObject(projectId, proposal.getObjectId(), updateReq);
                }
            } catch (TestObjectConflictException ex) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, ex.getMessage());
            }
            proposal.setStatus(LocatorHealingProposalEntity.STATUS_GIT_APPLIED);
            proposal.setResolvedRevision(resolveCurrentRevision(projectId, null));
            proposal = proposalRepository.saveAndFlush(proposal);
        }

        proposal.setStatus(LocatorHealingProposalEntity.STATUS_APPROVED);
        proposal.setResolvedBy(actor.getId());
        proposal.setResolvedAt(now);
        if (proposal.getResolvedRevision() == null) {
            proposal.setResolvedRevision(resolveCurrentRevision(projectId, null));
        }
        LocatorHealingProposalEntity finalized = proposalRepository.saveAndFlush(proposal);

        supersedeSiblingProposals(projectId, finalized, now);

        auditService.recordAuditEvent(
                "HEALING_PROPOSAL_APPROVED",
                actor.getId(), actor.getEmail(), null, null,
                Map.of(
                        "projectId", projectId,
                        "proposalId", finalized.getId().toString(),
                        "objectId", finalized.getObjectId(),
                        "resolvedRevision", finalized.getResolvedRevision() != null ? finalized.getResolvedRevision() : ""
                )
        );
        return toResponse(finalized);
    }

    @Transactional
    public HealingProposalResponse rejectProposal(String projectId, UUID proposalId, ResolveHealingProposalRequest request) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        UserEntity actor = securityService.getCurrentUser();

        LocatorHealingProposalEntity proposal = proposalRepository.findByIdAndProjectId(proposalId, projectId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Healing proposal not found"));

        if (request != null && request.getExpectedVersion() != null
                && !request.getExpectedVersion().equals(proposal.getVersion())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Concurrent modification detected on healing proposal");
        }
        if (proposal.isTerminal() || LocatorHealingProposalEntity.STATUS_GIT_APPLIED.equals(proposal.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cannot reject proposal in state " + proposal.getStatus());
        }

        Instant now = Instant.now();
        if (proposal.getExpiresAt().isBefore(now)) {
            proposal.setStatus(LocatorHealingProposalEntity.STATUS_EXPIRED);
            proposal.setResolvedAt(now);
            proposalRepository.saveAndFlush(proposal);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Healing proposal has expired");
        }

        proposal.setStatus(LocatorHealingProposalEntity.STATUS_REJECTED);
        proposal.setResolvedBy(actor.getId());
        proposal.setResolvedAt(now);
        proposal.setRejectionReason(request != null ? trimToNull(request.getReason()) : null);
        LocatorHealingProposalEntity saved = proposalRepository.saveAndFlush(proposal);

        auditService.recordAuditEvent(
                "HEALING_PROPOSAL_REJECTED",
                actor.getId(), actor.getEmail(), null, null,
                Map.of("projectId", projectId, "proposalId", saved.getId().toString(), "objectId", saved.getObjectId())
        );
        return toResponse(saved);
    }

    @Transactional
    public int supersedeProposalsForObject(String projectId, String objectId, String reason) {
        securityService.requirePermission(projectId, ProjectPermission.OBJECT_WRITE);
        UserEntity actor = securityService.getCurrentUser();
        Instant now = Instant.now();
        List<LocatorHealingProposalEntity> active = proposalRepository
                .findByProjectIdAndObjectIdAndStatusIn(projectId, objectId, ACTIVE_STATUSES);
        for (LocatorHealingProposalEntity p : active) {
            p.setStatus(LocatorHealingProposalEntity.STATUS_SUPERSEDED);
            p.setSupersessionReason(trimToNull(reason) != null ? reason.trim() : "Object modified or deleted");
            p.setResolvedBy(actor.getId());
            p.setResolvedAt(now);
        }
        proposalRepository.saveAll(active);
        return active.size();
    }

    @Transactional
    public int expirePendingProposalsBatch(int batchSize) {
        return proposalRepository.expireBatchSkipLocked(Instant.now(), Math.max(1, batchSize));
    }

    private void supersedeSiblingProposals(String projectId, LocatorHealingProposalEntity approved, Instant now) {
        List<LocatorHealingProposalEntity> siblings = proposalRepository.findByProjectIdAndObjectIdAndStatusIn(
                projectId, approved.getObjectId(), ACTIVE_STATUSES);
        for (LocatorHealingProposalEntity sib : siblings) {
            if (!sib.getId().equals(approved.getId())
                    && sib.getOriginalStrategy().equals(approved.getOriginalStrategy())
                    && sib.getOriginalValue().equals(approved.getOriginalValue())) {
                sib.setStatus(LocatorHealingProposalEntity.STATUS_SUPERSEDED);
                sib.setSupersessionReason("Superseded by approved proposal " + approved.getId());
                sib.setResolvedAt(now);
                proposalRepository.save(sib);
            }
        }
    }

    private UpdateTestObjectRequest buildApprovedUpdateRequest(
            TestObject canonical,
            LocatorHealingProposalEntity proposal,
            boolean promoteToPrimary
    ) {
        UpdateTestObjectRequest req = new UpdateTestObjectRequest();
        req.setName(canonical.getName());
        req.setDescription(canonical.getDescription());
        req.setCategory(canonical.getCategory());
        req.setTargetScope(canonical.getTargetScope());
        req.setIframeContainer(canonical.isIframeContainer());
        if (canonical.getFrameAncestry() != null) {
            req.setFrameAncestry(canonical.getFrameAncestry().stream().map(FrameAncestryDto::from).toList());
        }

        List<TestObjectLocatorDto> updated = new ArrayList<>();
        LocatorStrategy propStrat = LocatorStrategy.valueOf(proposal.getProposedStrategy());
        if (promoteToPrimary) {
            TestObjectLocatorDto newPrimary = new TestObjectLocatorDto();
            newPrimary.setStrategy(propStrat);
            newPrimary.setValue(proposal.getProposedValue());
            newPrimary.setPriority(1);
            newPrimary.setEnabled(true);
            updated.add(newPrimary);
        }
        int nextPriority = promoteToPrimary ? 2 : 1;
        if (canonical.getLocators() != null) {
            for (TestObjectLocator loc : canonical.getLocators()) {
                TestObjectLocatorDto dto = TestObjectLocatorDto.from(loc);
                dto.setPriority(nextPriority++);
                updated.add(dto);
            }
        }
        if (!promoteToPrimary) {
            TestObjectLocatorDto appended = new TestObjectLocatorDto();
            appended.setStrategy(propStrat);
            appended.setValue(proposal.getProposedValue());
            appended.setPriority(nextPriority);
            appended.setEnabled(true);
            updated.add(appended);
        }
        req.setLocators(updated);
        return req;
    }

    private static boolean hasLocator(TestObject obj, String strategy, String value) {
        if (obj.getLocators() == null) return false;
        return obj.getLocators().stream().anyMatch(l ->
                l.getStrategy() != null
                        && l.getStrategy().name().equals(strategy)
                        && l.getValue() != null
                        && l.getValue().trim().equals(value.trim()));
    }

    private String resolveCurrentRevision(String projectId, String supplied) {
        if (supplied != null && !supplied.isBlank()) return supplied.trim();
        if (gitRepositoryService == null || projectRegistryService == null) return null;
        return projectRegistryService.findById(projectId)
                .map(p -> gitRepositoryService.getCurrentRevision(Path.of(p.getPath())))
                .orElse(null);
    }

    private String serializeMap(Map<String, Object> map) {
        if (map == null || map.isEmpty()) return "{}";
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid confidenceEvidence JSON");
        }
    }

    private Map<String, Object> deserializeMap(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return objectMapper.readValue(json, new TypeReference<>() {});
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private HealingProposalResponse toResponse(LocatorHealingProposalEntity e) {
        return new HealingProposalResponse(
                e.getId(), e.getProjectId(), e.getObjectId(), e.getTestCaseId(), e.getStepId(), e.getExecutionId(),
                e.getOriginalStrategy(), e.getOriginalValue(), e.getProposedStrategy(), e.getProposedValue(),
                e.getReferenceFingerprintId(), e.getConfidenceScore(), deserializeMap(e.getConfidenceEvidenceJson()),
                e.getActionRisk(), e.getStatus(), e.getObjectRevision(), e.getResolvedRevision(),
                e.getRejectionReason(), e.getSupersessionReason(), e.getCreatedBy(), e.getResolvedBy(),
                e.getCreatedAt(), e.getUpdatedAt(), e.getExpiresAt(), e.getResolvedAt(), e.getVersion()
        );
    }

    private static String trimToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}
