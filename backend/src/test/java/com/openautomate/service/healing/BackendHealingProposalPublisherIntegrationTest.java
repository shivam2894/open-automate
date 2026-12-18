package com.openautomate.service.healing;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.repository.ElementFingerprintJpaRepository;
import com.openautomate.repository.LocatorHealingProposalJpaRepository;
import com.openautomate.repository.entity.LocatorHealingProposalEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.execution.healing.HealingProposalPublisher;
import com.openautomate.service.execution.healing.PlaywrightDomNodeExtractor;
import com.openautomate.service.execution.healing.SelfHealingEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.access.AccessDeniedException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Integration test proving SelfHealingEngine -> BackendHealingProposalPublisher ->
 * Phase 5B HealingProposalService persists proposals without mutating TestObjects,
 * while preserving project authorization, idempotency, and objectRevision.
 */
class BackendHealingProposalPublisherIntegrationTest {

    @TempDir
    Path tempDir;

    private ElementFingerprintJpaRepository fingerprintRepo;
    private LocatorHealingProposalJpaRepository proposalRepo;
    private ProjectSecurityService securityService;
    private ObjectRepositoryService objectRepositoryService;
    private HealingProposalService proposalService;
    private BackendHealingProposalPublisherFactory publisherFactory;
    private final String projectId = "proj-5c-int";

    private final List<LocatorHealingProposalEntity> persistedEntities = new ArrayList<>();

    @BeforeEach
    void setUp() {
        persistedEntities.clear();
        fingerprintRepo = mock(ElementFingerprintJpaRepository.class);
        proposalRepo = mock(LocatorHealingProposalJpaRepository.class);
        ProjectRegistryService projectRegistryService = mock(ProjectRegistryService.class);
        securityService = mock(ProjectSecurityService.class);
        SecurityAuditService auditService = mock(SecurityAuditService.class);
        ObjectRepositoryFilesystemService filesystemService = new ObjectRepositoryFilesystemService();

        UserEntity actor = new UserEntity();
        actor.setId(UUID.randomUUID());
        actor.setEmail("qa@openautomate.local");

        Project project = new Project();
        project.setId(projectId);
        project.setName("Phase5C Integration Project");
        project.setPath(tempDir.toString());
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(securityService.getCurrentUser()).thenReturn(actor);

        when(proposalRepo.saveAndFlush(any(LocatorHealingProposalEntity.class))).thenAnswer(inv -> {
            LocatorHealingProposalEntity e = inv.getArgument(0);
            if (e.getId() == null) e.setId(UUID.randomUUID());
            persistedEntities.add(e);
            return e;
        });
        when(proposalRepo.findByProjectIdAndIdempotencyKey(eq(projectId), anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(1);
            return persistedEntities.stream().filter(e -> key.equals(e.getIdempotencyKey())).findFirst();
        });

        objectRepositoryService = new ObjectRepositoryService(
                projectRegistryService, filesystemService, null, securityService);
        ElementFingerprintService fingerprintService =
                new ElementFingerprintService(fingerprintRepo, securityService, auditService);
        proposalService = new HealingProposalService(
                proposalRepo, fingerprintService, objectRepositoryService,
                projectRegistryService, null, securityService, auditService, 30);
        publisherFactory = new BackendHealingProposalPublisherFactory(proposalService);
    }

    @Test
    void healedCandidatePersistsPhase5bProposalWithIdempotencyAndNoTestObjectMutation() {
        // Create real TestObject in ObjectRepositoryService
        CreateTestObjectRequest createReq = new CreateTestObjectRequest();
        createReq.setName("Continue Order Button");
        createReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#old-id", 1)));
        TestObjectResponse savedObjResp = objectRepositoryService.createObject(projectId, createReq);
        String objectId = savedObjResp.getId();

        TestObject testObject = new TestObject();
        testObject.setId(objectId);
        testObject.setName(savedObjResp.getName());
        TestObjectLocator origLoc = new TestObjectLocator();
        origLoc.setStrategy(LocatorStrategy.CSS);
        origLoc.setValue("#old-id");
        origLoc.setPriority(1);
        origLoc.setEnabled(true);
        testObject.setLocators(List.of(origLoc));

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext()) {
            Page page = ctx.newPage();
            page.setContent("<form id='checkout'><button id='old-id' data-testid='continue-submit' class='btn primary'>Continue Order</button></form>");
            ElementFingerprint ref = new PlaywrightDomNodeExtractor()
                    .extract(page.locator("#old-id"), objectId, 0, List.of()).fingerprint();

            // Mutate DOM so #old-id breaks
            page.setContent("<main><form id='checkout'><div class='actions'><button id='new-id' data-testid='continue-submit' class='btn primary'>Continue Order</button></div></form></main>");

            HealingProposalPublisher publisher = publisherFactory.forProject(projectId);
            SelfHealingEngine engine = new SelfHealingEngine(publisher);
            SelfHealingEngine.HealingContext hCtx = new SelfHealingEngine.HealingContext(
                    testObject, ref, UUID.randomUUID(), ActionType.CLICK,
                    "tc-1", "step-1", "exec-1", "rev-abc-123"
            );

            SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(page, hCtx);
            assertTrue(outcome.healed());
            assertTrue(outcome.proposalResult().published());
            assertEquals(1, persistedEntities.size());

            LocatorHealingProposalEntity persisted = persistedEntities.get(0);
            assertEquals(projectId, persisted.getProjectId());
            assertEquals(objectId, persisted.getObjectId());
            assertEquals("rev-abc-123", persisted.getObjectRevision());
            assertEquals(LocatorStrategy.TEST_ID.name(), persisted.getProposedStrategy());
            assertEquals("continue-submit", persisted.getProposedValue());
            assertEquals(LocatorHealingProposalEntity.STATUS_PENDING_APPROVAL, persisted.getStatus());

            // Verify authorization check was invoked
            verify(securityService, atLeastOnce()).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

            // Verify TestObject on disk was NOT mutated by proposal creation
            TestObject reloaded = objectRepositoryService.getObjectEntity(projectId, objectId);
            assertEquals(1, reloaded.getLocators().size());
            assertEquals("#old-id", reloaded.getLocators().get(0).getValue());

            // Verify idempotency: second attempt with same context returns existing proposal without duplicating
            SelfHealingEngine.HealingOutcome second = engine.attemptHeal(page, hCtx);
            assertTrue(second.proposalResult().published());
            assertEquals(persisted.getId(), second.proposalResult().proposalId());
            assertEquals(1, persistedEntities.size());
        }
    }

    @Test
    void unauthorizedProposalPublishDoesNotPersistAndHighRiskNeverAutoExecutes() {
        doThrow(new AccessDeniedException("Forbidden"))
                .when(securityService).requirePermission(projectId, ProjectPermission.OBJECT_WRITE);

        TestObject testObject = new TestObject();
        testObject.setId("obj-hr");
        testObject.setName("Delete Button");
        TestObjectLocator origLoc = new TestObjectLocator();
        origLoc.setStrategy(LocatorStrategy.CSS);
        origLoc.setValue("#old-del");
        origLoc.setPriority(1);
        origLoc.setEnabled(true);
        testObject.setLocators(List.of(origLoc));

        try (Playwright pw = Playwright.create();
             Browser browser = pw.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
             BrowserContext ctx = browser.newContext()) {
            Page page = ctx.newPage();
            page.setContent("<button id='old-del' data-testid='del-btn'>Delete Account</button>");
            ElementFingerprint ref = new PlaywrightDomNodeExtractor()
                    .extract(page.locator("#old-del"), "obj-hr", 0, List.of()).fingerprint();

            page.setContent("<div><button id='new-del' data-testid='del-btn'>Delete Account</button></div>");

            SelfHealingEngine engine = new SelfHealingEngine(publisherFactory.forProject(projectId));
            SelfHealingEngine.HealingOutcome outcome = engine.attemptHeal(
                    page,
                    new SelfHealingEngine.HealingContext(testObject, ref, null, ActionType.CLICK, "tc", "s1", "ex1", "rev-1")
            );

            assertFalse(outcome.proposalResult().published());
            assertEquals("PUBLISH_ERROR", outcome.proposalResult().status());
            assertEquals(0, persistedEntities.size());
            assertFalse(outcome.healed());
            assertFalse(outcome.autoExecuteAllowed());
            assertEquals("HIGH_RISK_ACTION_REQUIRES_APPROVAL", outcome.diagnostic().rejectionReason());
        }
    }
}
