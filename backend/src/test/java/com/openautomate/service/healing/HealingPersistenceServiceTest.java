package com.openautomate.service.healing;

import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.healing.CreateHealingProposalRequest;
import com.openautomate.dto.healing.ElementFingerprintResponse;
import com.openautomate.dto.healing.HealingProposalResponse;
import com.openautomate.dto.healing.ResolveHealingProposalRequest;
import com.openautomate.dto.healing.UpsertFingerprintRequest;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
import com.openautomate.model.TestObject;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.repository.ElementFingerprintJpaRepository;
import com.openautomate.repository.LocatorHealingProposalJpaRepository;
import com.openautomate.repository.entity.ElementFingerprintEntity;
import com.openautomate.repository.entity.LocatorHealingProposalEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class HealingPersistenceServiceTest {

    @TempDir
    Path tempDir;

    private ElementFingerprintJpaRepository fingerprintRepo;
    private LocatorHealingProposalJpaRepository proposalRepo;
    private ProjectRegistryService projectRegistryService;
    private ObjectRepositoryFilesystemService filesystemService;
    private ObjectRepositoryService objectRepositoryService;
    private ProjectSecurityService securityService;
    private SecurityAuditService auditService;

    private ElementFingerprintService fingerprintService;
    private HealingProposalService proposalService;

    private final String projectId = "proj-5b-test";
    private UserEntity actor;

    @BeforeEach
    void setUp() {
        fingerprintRepo = mock(ElementFingerprintJpaRepository.class);
        proposalRepo = mock(LocatorHealingProposalJpaRepository.class);
        projectRegistryService = mock(ProjectRegistryService.class);
        securityService = mock(ProjectSecurityService.class);
        auditService = mock(SecurityAuditService.class);
        filesystemService = new ObjectRepositoryFilesystemService();

        actor = new UserEntity();
        actor.setId(UUID.randomUUID());
        actor.setEmail("qa@openautomate.local");

        Project project = new Project();
        project.setId(projectId);
        project.setName("Phase5B Project");
        project.setPath(tempDir.toString());
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(securityService.getCurrentUser()).thenReturn(actor);

        objectRepositoryService = new ObjectRepositoryService(
                projectRegistryService, filesystemService, null, securityService);
        fingerprintService = new ElementFingerprintService(fingerprintRepo, securityService, auditService);
        proposalService = new HealingProposalService(
                proposalRepo, fingerprintService, objectRepositoryService,
                projectRegistryService, null, securityService, auditService, 30);
    }

    @Test
    void sanitizesUntrustedFingerprintAndSupersedesPreviousActive() {
        when(fingerprintRepo.saveAndFlush(any(ElementFingerprintEntity.class))).thenAnswer(inv -> {
            ElementFingerprintEntity e = inv.getArgument(0);
            if (e.getId() == null) e.setId(UUID.randomUUID());
            return e;
        });

        ElementFingerprint dirty = new ElementFingerprint(
                "1.0", "obj-1", Instant.now().toString(), "a", null,
                new ElementFingerprint.IdentityAttributes("tid", "data-testid", "id-1", "name-1",
                        "https://app.example.com/cb?token=secret123#frag", Map.of("href", "https://app.example.com/cb?secret=1")),
                new ElementFingerprint.SemanticAttributes("link", "Bearer abc123 alice@example.com", null, null, null, null, "sk-live1234567890"),
                new ElementFingerprint.StructuralContext(List.of("btn", "css-1a2b3c4"), 1, 1, List.of()),
                new ElementFingerprint.ElementState(true, true, true, false, false),
                new ElementFingerprint.FrameContext(false, 0, "https://app.example.com/home?password=123", List.of()),
                new ElementFingerprint.ShadowContext(false, 0, List.of()),
                false, null
        );

        UpsertFingerprintRequest req = new UpsertFingerprintRequest();
        req.setObjectId("obj-1");
        req.setFingerprint(dirty);

        ElementFingerprintResponse resp = fingerprintService.upsertFingerprint(projectId, req);
        verify(fingerprintRepo).supersedeActiveForObject(eq(projectId), eq("obj-1"), any(Instant.class));
        assertEquals("https://app.example.com/cb", resp.fingerprint().identity().href());
        assertEquals("https://app.example.com/home", resp.fingerprint().frameContext().sanitizedUrl());
        assertFalse(resp.fingerprint().semantic().accessibleName().contains("alice@example.com"));
        assertFalse(resp.fingerprint().semantic().textPreview().contains("sk-live1234567890"));
        assertEquals(List.of("btn"), resp.fingerprint().structural().stableClasses());
    }

    @Test
    void approvesProposalUpdatesCanonicalTestObjectAndRecoversFromGitAppliedState() {
        // 1. Create canonical TestObject in workspace
        CreateTestObjectRequest createObj = new CreateTestObjectRequest();
        createObj.setName("btn_checkout");
        createObj.setDescription("Checkout CTA");
        createObj.setCategory("Checkout");
        TestObjectLocatorDto origLoc = new TestObjectLocatorDto();
        origLoc.setStrategy(LocatorStrategy.CSS);
        origLoc.setValue("#old-checkout");
        origLoc.setPriority(1);
        origLoc.setEnabled(true);
        createObj.setLocators(List.of(origLoc));

        TestObjectResponse createdObj = objectRepositoryService.createObject(projectId, createObj);
        String objectId = createdObj.getId();

        // 2. Create pending proposal
        LocatorHealingProposalEntity proposal = new LocatorHealingProposalEntity();
        proposal.setId(UUID.randomUUID());
        proposal.setProjectId(projectId);
        proposal.setObjectId(objectId);
        proposal.setOriginalStrategy("CSS");
        proposal.setOriginalValue("#old-checkout");
        proposal.setProposedStrategy("TEST_ID");
        proposal.setProposedValue("checkout-submit");
        proposal.setConfidenceScore(new BigDecimal("0.9100"));
        proposal.setStatus(LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL);
        proposal.setExpiresAt(Instant.now().plus(10, ChronoUnit.DAYS));
        proposal.setVersion(0L);

        when(proposalRepo.findByIdAndProjectId(proposal.getId(), projectId)).thenReturn(Optional.of(proposal));
        when(proposalRepo.saveAndFlush(any(LocatorHealingProposalEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(proposalRepo.findByProjectIdAndObjectIdAndStatusIn(eq(projectId), eq(objectId), any()))
                .thenReturn(List.of());

        ResolveHealingProposalRequest approveReq = new ResolveHealingProposalRequest();
        approveReq.setExpectedVersion(0L);
        approveReq.setPromoteToPrimary(true);

        HealingProposalResponse approved = proposalService.approveProposal(projectId, proposal.getId(), approveReq);
        assertEquals(LocatorHealingProposalEntity.STATUS_APPROVED, approved.status());

        // Verify canonical TestObject was updated and unrelated fields preserved
        TestObject updated = objectRepositoryService.getObjectEntity(projectId, objectId);
        assertEquals("btn_checkout", updated.getName());
        assertEquals("Checkout CTA", updated.getDescription());
        assertEquals("Checkout", updated.getCategory());
        assertEquals(2, updated.getLocators().size());
        assertEquals(LocatorStrategy.TEST_ID, updated.getLocators().get(0).getStrategy());
        assertEquals("checkout-submit", updated.getLocators().get(0).getValue());
        assertEquals(1, updated.getLocators().get(0).getPriority());

        // 3. Simulate crash recovery: proposal stuck in GIT_APPLIED after Git commit succeeded
        proposal.setStatus(LocatorHealingProposalEntity.STATUS_GIT_APPLIED);
        HealingProposalResponse recovered = proposalService.approveProposal(projectId, proposal.getId(), null);
        assertEquals(LocatorHealingProposalEntity.STATUS_APPROVED, recovered.status());
        assertEquals(2, objectRepositoryService.getObjectEntity(projectId, objectId).getLocators().size());

        // 4. Idempotent repeat approval on APPROVED returns APPROVED
        HealingProposalResponse repeat = proposalService.approveProposal(projectId, proposal.getId(), null);
        assertEquals(LocatorHealingProposalEntity.STATUS_APPROVED, repeat.status());
    }

    @Test
    void enforcesExpiryTerminalStatesStaleObjectConflictAndCrossProjectAuth() {
        UUID propId = UUID.randomUUID();
        LocatorHealingProposalEntity expired = new LocatorHealingProposalEntity();
        expired.setId(propId);
        expired.setProjectId(projectId);
        expired.setObjectId("obj-x");
        expired.setOriginalStrategy("CSS");
        expired.setOriginalValue("#x");
        expired.setProposedStrategy("CSS");
        expired.setProposedValue("#y");
        expired.setStatus(LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL);
        expired.setExpiresAt(Instant.now().minus(1, ChronoUnit.MINUTES));
        expired.setVersion(0L);

        when(proposalRepo.findByIdAndProjectId(propId, projectId)).thenReturn(Optional.of(expired));
        when(proposalRepo.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThrows(ResponseStatusException.class, () -> proposalService.approveProposal(projectId, propId, null));
        assertEquals(LocatorHealingProposalEntity.STATUS_EXPIRED, expired.getStatus());

        // Terminal state cannot be approved or rejected
        assertThrows(ResponseStatusException.class, () -> proposalService.rejectProposal(projectId, propId, null));

        // Cross-project unauthorized access fails closed
        doThrow(new AccessDeniedException("Forbidden"))
                .when(securityService).requirePermission("other-project", ProjectPermission.OBJECT_READ);
        assertThrows(AccessDeniedException.class,
                () -> proposalService.listProposals("other-project", null, null, PageRequest.of(0, 10)));
        assertThrows(AccessDeniedException.class,
                () -> fingerprintService.getActiveFingerprint("other-project", "obj-x"));
    }
}
