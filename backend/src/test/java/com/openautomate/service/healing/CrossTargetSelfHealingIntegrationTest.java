package com.openautomate.service.healing;

import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.openautomate.controller.GridAssignmentController;
import com.openautomate.controller.LocalAgentRuntimeController;
import com.openautomate.dto.CreateTestObjectRequest;
import com.openautomate.dto.TestObjectLocatorDto;
import com.openautomate.dto.TestObjectResponse;
import com.openautomate.dto.grid.RemoteHealingProposalRequestDto;
import com.openautomate.dto.grid.RemoteHealingProposalResponseDto;
import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.Project;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.TestStep;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.execution.ResolutionOutcome;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.model.healing.ElementFingerprint;
import com.openautomate.repository.ElementFingerprintJpaRepository;
import com.openautomate.repository.ExecutionDispatchQueueJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.LocatorHealingProposalJpaRepository;
import com.openautomate.repository.entity.ExecutionDispatchQueueEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.LocatorHealingProposalEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.service.ObjectRepositoryFilesystemService;
import com.openautomate.service.ObjectRepositoryService;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.NetworkSafetyValidator;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.execution.StepExecutor;
import com.openautomate.service.execution.advanced.AdvancedElementDispatcher;
import com.openautomate.service.execution.advanced.BrowserPermissionStrategyHandler;
import com.openautomate.service.execution.advanced.NetworkRouteStrategyHandler;
import com.openautomate.service.execution.assertion.AssertionActionHandler;
import com.openautomate.service.execution.healing.HealingProposalPublisher;
import com.openautomate.service.execution.healing.PlaywrightDomNodeExtractor;
import com.openautomate.service.execution.healing.SelfHealingEngine;
import com.openautomate.service.execution.wait.WaitActionHandler;
import com.openautomate.service.execution.wait.WaitConditionEvaluator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Cross-target Phase 5D integration tests covering LOCAL_ENGINE, DISTRIBUTED_GRID,
 * and PERSONAL_AGENT Control Plane endpoints, authorization, idempotency,
 * action-boundary revalidation, and real Chromium StepExecutor execution.
 */
class CrossTargetSelfHealingIntegrationTest {

    private static Playwright playwright;
    private static Browser browser;

    @TempDir
    Path tempDir;

    private LocatorHealingProposalJpaRepository proposalRepo;
    private ProjectSecurityService securityService;
    private ObjectRepositoryService objectRepositoryService;
    private HealingProposalService proposalService;
    private BackendHealingProposalPublisherFactory publisherFactory;
    private ExecutionWorkerAssignmentJpaRepository assignmentRepo;
    private ExecutionJpaRepository executionRepo;
    private ExecutionDispatchQueueJpaRepository queueRepo;
    private GridAssignmentController gridController;
    private LocalAgentRuntimeController localAgentController;

    private final String projectId = "proj-5d-parity";
    private final UUID ownerUserId = UUID.randomUUID();
    private final List<LocatorHealingProposalEntity> persisted = new ArrayList<>();

    @BeforeAll
    static void initBrowser() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch(new BrowserType.LaunchOptions().setHeadless(true));
    }

    @AfterAll
    static void closeBrowser() {
        if (browser != null) browser.close();
        if (playwright != null) playwright.close();
    }

    @BeforeEach
    void setUp() {
        persisted.clear();
        ElementFingerprintJpaRepository fpRepo = mock(ElementFingerprintJpaRepository.class);
        proposalRepo = mock(LocatorHealingProposalJpaRepository.class);
        ProjectRegistryService projectRegistryService = mock(ProjectRegistryService.class);
        securityService = mock(ProjectSecurityService.class);
        SecurityAuditService auditService = mock(SecurityAuditService.class);
        assignmentRepo = mock(ExecutionWorkerAssignmentJpaRepository.class);
        executionRepo = mock(ExecutionJpaRepository.class);
        queueRepo = mock(ExecutionDispatchQueueJpaRepository.class);

        UserEntity actor = new UserEntity();
        actor.setId(ownerUserId);
        actor.setEmail("owner@openautomate.local");

        Project project = new Project();
        project.setId(projectId);
        project.setName("Phase 5D Project");
        project.setPath(tempDir.toString());
        when(projectRegistryService.findById(projectId)).thenReturn(Optional.of(project));
        when(securityService.getCurrentUser()).thenReturn(actor);
        when(securityService.requirePermission(ownerUserId, projectId, ProjectPermission.OBJECT_WRITE)).thenReturn(actor);

        when(proposalRepo.saveAndFlush(any(LocatorHealingProposalEntity.class))).thenAnswer(inv -> {
            LocatorHealingProposalEntity e = inv.getArgument(0);
            if (e.getId() == null) e.setId(UUID.randomUUID());
            persisted.add(e);
            return e;
        });
        when(proposalRepo.findByProjectIdAndIdempotencyKey(eq(projectId), anyString())).thenAnswer(inv -> {
            String key = inv.getArgument(1);
            return persisted.stream().filter(e -> key.equals(e.getIdempotencyKey())).findFirst();
        });

        objectRepositoryService = new ObjectRepositoryService(
                projectRegistryService, new ObjectRepositoryFilesystemService(), null, securityService);
        ElementFingerprintService fpService = new ElementFingerprintService(fpRepo, securityService, auditService);
        proposalService = new HealingProposalService(
                proposalRepo, fpService, objectRepositoryService,
                projectRegistryService, null, securityService, auditService, 30);
        publisherFactory = new BackendHealingProposalPublisherFactory(proposalService);

        gridController = new GridAssignmentController(
                null, null, null, assignmentRepo, executionRepo, queueRepo, null, null, null);
        gridController.setHealingProposalService(proposalService);

        localAgentController = new LocalAgentRuntimeController(
                null, null, null, null, assignmentRepo, executionRepo, null, null, null, null);
        localAgentController.setHealingProposalService(proposalService);
    }

    @Test
    void allThreeTargetsEnforceIdenticalHealingSemanticsAuthorizationAndIdempotency() {
        CreateTestObjectRequest createReq = new CreateTestObjectRequest();
        createReq.setName("Continue CTA");
        createReq.setLocators(List.of(new TestObjectLocatorDto(LocatorStrategy.CSS, "#old-id", 1)));
        TestObjectResponse createdObj = objectRepositoryService.createObject(projectId, createReq);
        String objectId = createdObj.getId();

        TestObject testObject = new TestObject();
        testObject.setId(objectId);
        testObject.setName(createdObj.getName());
        TestObjectLocator origLoc = new TestObjectLocator();
        origLoc.setStrategy(LocatorStrategy.CSS);
        origLoc.setValue("#old-id");
        origLoc.setPriority(1);
        origLoc.setEnabled(true);
        testObject.setLocators(List.of(origLoc));

        // Mock active assignment & execution for Grid and Personal Agent
        String gridWorkerId = "grid-worker-1";
        String gridIncarnation = "inc-grid-1";
        String gridAssignmentId = "assign-grid-1";
        String gridExecId = "exec-grid-1";

        String agentWorkerId = "agent-1";
        String agentIncarnation = "inc-agent-1";
        String agentAssignmentId = "assign-agent-1";
        String agentExecId = "exec-agent-1";

        ProjectEntity projectEntity = new ProjectEntity();
        projectEntity.setId(projectId);

        ExecutionEntity gridExec = new ExecutionEntity();
        gridExec.setId(gridExecId);
        gridExec.setProject(projectEntity);
        gridExec.setStatus(ExecutionStatus.RUNNING);

        ExecutionWorkerAssignmentEntity gridAssign = new ExecutionWorkerAssignmentEntity();
        gridAssign.setAssignmentId(gridAssignmentId);
        gridAssign.setExecutionId(gridExecId);
        gridAssign.setWorkerId(gridWorkerId);
        gridAssign.setWorkerIncarnationId(gridIncarnation);
        gridAssign.setStatus(AssignmentStatus.RUNNING);

        ExecutionDispatchQueueEntity queueEntry = new ExecutionDispatchQueueEntity();
        queueEntry.setExecutionId(gridExecId);
        queueEntry.setTargetOwnerUserId(ownerUserId);

        when(assignmentRepo.findByAssignmentId(gridAssignmentId)).thenReturn(Optional.of(gridAssign));
        when(executionRepo.findById(gridExecId)).thenReturn(Optional.of(gridExec));
        when(queueRepo.findByExecutionId(gridExecId)).thenReturn(Optional.of(queueEntry));

        ExecutionEntity agentExec = new ExecutionEntity();
        agentExec.setId(agentExecId);
        agentExec.setProject(projectEntity);
        agentExec.setStatus(ExecutionStatus.RUNNING);

        ExecutionWorkerAssignmentEntity agentAssign = new ExecutionWorkerAssignmentEntity();
        agentAssign.setAssignmentId(agentAssignmentId);
        agentAssign.setExecutionId(agentExecId);
        agentAssign.setWorkerId(agentWorkerId);
        agentAssign.setWorkerIncarnationId(agentIncarnation);
        agentAssign.setStatus(AssignmentStatus.RUNNING);

        when(assignmentRepo.findByAssignmentId(agentAssignmentId)).thenReturn(Optional.of(agentAssign));
        when(executionRepo.findById(agentExecId)).thenReturn(Optional.of(agentExec));

        try (BrowserContext ctx = browser.newContext()) {
            Page page = ctx.newPage();
            page.setContent("<form id='checkout'><button id='old-id' type='button' data-testid='continue-submit' class='btn primary' onclick='window.__clicked=(window.__clicked||0)+1'>Continue Order</button></form>");
            ElementFingerprint ref = new PlaywrightDomNodeExtractor()
                    .extract(page.locator("#old-id"), objectId, 0, List.of()).fingerprint();

            // 1. DISTRIBUTED_GRID via StepExecutor + GridAssignmentController
            page.setContent("<main><form id='checkout'><div class='actions'><button id='new-id' type='button' data-testid='continue-submit' class='btn primary' onclick='window.__clicked=(window.__clicked||0)+1'>Continue Order</button></div></form></main>");

            GridWorkerPrincipal gridPrincipal = new GridWorkerPrincipal(gridWorkerId, gridIncarnation, "SESSION");
            BrowserSessionContext gridSession = new BrowserSessionContext(page);
            gridSession.setExecutionTarget("DISTRIBUTED_GRID");
            gridSession.setWorkerId(gridWorkerId);
            gridSession.setTestCaseId("tc-1");
            gridSession.setObjectRevision("rev-grid-1");
            gridSession.setReferenceFingerprintLookup(id -> objectId.equals(id) ? ref : null);
            gridSession.setSelfHealingEngine(new SelfHealingEngine(record -> {
                RemoteHealingProposalRequestDto dto =
                        RemoteHealingProposalRequestDto.fromRecord(record, "DISTRIBUTED_GRID", gridWorkerId);
                ResponseEntity<RemoteHealingProposalResponseDto> resp =
                        gridController.submitHealingProposal(gridWorkerId, gridAssignmentId, dto.getIdempotencyKey(), dto, gridPrincipal);
                RemoteHealingProposalResponseDto body = resp.getBody();
                return new HealingProposalPublisher.PublishResult(
                        body != null && body.isPublished(),
                        body != null ? body.getProposalId() : null,
                        body != null ? body.getStatus() : "NULL",
                        body != null ? body.getErrorMessage() : null);
            }));

            StepExecutor executor = createStepExecutor();
            TestStep step = new TestStep();
            step.setId("step-1");
            step.setName("Click Continue");
            step.setAction(ActionType.CLICK);
            step.setObjectId(objectId);

            StepExecutionResult gridRes = executor.executeStep(gridSession, projectId, step, 1, 500, id -> testObject, null);
            assertEquals(StepExecutionStatus.PASSED, gridRes.getStatus());
            assertEquals(ResolutionOutcome.HEALED_RESOLUTION, gridRes.getResolutionOutcome());
            assertEquals(1, persisted.size());
            assertEquals("rev-grid-1", persisted.get(0).getObjectRevision());

            // Verify worker incarnation mismatch fails closed
            GridWorkerPrincipal staleGrid = new GridWorkerPrincipal(gridWorkerId, "stale-inc", "SESSION");
            RemoteHealingProposalRequestDto retryDto = new RemoteHealingProposalRequestDto();
            retryDto.setObjectId(objectId);
            retryDto.setOriginalStrategy(LocatorStrategy.CSS);
            retryDto.setOriginalValue("#old-id");
            retryDto.setProposedStrategy(LocatorStrategy.TEST_ID);
            retryDto.setProposedValue("continue-submit");
            assertThrows(AccessDeniedException.class, () ->
                    gridController.submitHealingProposal(gridWorkerId, gridAssignmentId, "idem-stale", retryDto, staleGrid));

            // 2. PERSONAL_AGENT via StepExecutor + LocalAgentRuntimeController
            LocalAgentPrincipal agentPrincipal = new LocalAgentPrincipal(agentWorkerId, agentIncarnation, ownerUserId, "SESSION");
            BrowserSessionContext agentSession = new BrowserSessionContext(page);
            agentSession.setExecutionTarget("PERSONAL_AGENT");
            agentSession.setWorkerId(agentWorkerId);
            agentSession.setTestCaseId("tc-1");
            agentSession.setObjectRevision("rev-agent-1");
            agentSession.setReferenceFingerprintLookup(id -> objectId.equals(id) ? ref : null);
            agentSession.setSelfHealingEngine(new SelfHealingEngine(record -> {
                RemoteHealingProposalRequestDto dto =
                        RemoteHealingProposalRequestDto.fromRecord(record, "PERSONAL_AGENT", agentWorkerId);
                ResponseEntity<RemoteHealingProposalResponseDto> resp =
                        localAgentController.submitHealingProposal(agentWorkerId, agentAssignmentId, dto.getIdempotencyKey(), dto, agentPrincipal);
                RemoteHealingProposalResponseDto body = resp.getBody();
                return new HealingProposalPublisher.PublishResult(
                        body != null && body.isPublished(),
                        body != null ? body.getProposalId() : null,
                        body != null ? body.getStatus() : "NULL",
                        body != null ? body.getErrorMessage() : null);
            }));

            StepExecutionResult agentRes = executor.executeStep(agentSession, projectId, step, 1, 500, id -> testObject, null);
            assertEquals(StepExecutionStatus.PASSED, agentRes.getStatus());
            assertEquals(ResolutionOutcome.HEALED_RESOLUTION, agentRes.getResolutionOutcome());
            assertEquals(2, persisted.size());
            assertEquals("rev-agent-1", persisted.get(1).getObjectRevision());

            // Verify idempotency retry on Personal Agent endpoint returns existing proposal without duplicating
            RemoteHealingProposalRequestDto agentDup = new RemoteHealingProposalRequestDto();
            agentDup.setObjectId(objectId);
            agentDup.setOriginalStrategy(LocatorStrategy.CSS);
            agentDup.setOriginalValue("#old-id");
            agentDup.setProposedStrategy(LocatorStrategy.TEST_ID);
            agentDup.setProposedValue("continue-submit");
            agentDup.setIdempotencyKey(persisted.get(1).getIdempotencyKey());
            ResponseEntity<RemoteHealingProposalResponseDto> dupResp =
                    localAgentController.submitHealingProposal(agentWorkerId, agentAssignmentId, agentDup.getIdempotencyKey(), agentDup, agentPrincipal);
            assertEquals(persisted.get(1).getId(), dupResp.getBody().getProposalId());
            assertEquals(2, persisted.size());

            // Verify authorization failure for Personal Agent owner lacking OBJECT_WRITE
            UUID unauthorizedUser = UUID.randomUUID();
            when(securityService.requirePermission(unauthorizedUser, projectId, ProjectPermission.OBJECT_WRITE))
                    .thenThrow(new AccessDeniedException("Missing OBJECT_WRITE"));
            LocalAgentPrincipal unauthAgent = new LocalAgentPrincipal(agentWorkerId, agentIncarnation, unauthorizedUser, "SESSION");
            assertThrows(AccessDeniedException.class, () ->
                    localAgentController.submitHealingProposal(agentWorkerId, agentAssignmentId, "idem-unauth", agentDup, unauthAgent));

            // 3. LOCAL_ENGINE via BackendHealingProposalPublisherFactory
            BrowserSessionContext localSession = new BrowserSessionContext(page);
            localSession.setExecutionTarget("LOCAL_ENGINE");
            localSession.setTestCaseId("tc-1");
            localSession.setObjectRevision("rev-local-1");
            localSession.setReferenceFingerprintLookup(id -> objectId.equals(id) ? ref : null);
            localSession.setSelfHealingEngine(new SelfHealingEngine(publisherFactory.forProject(projectId)));

            StepExecutionResult localRes = executor.executeStep(localSession, projectId, step, 1, 500, id -> testObject, null);
            assertEquals(StepExecutionStatus.PASSED, localRes.getStatus());
            assertEquals(ResolutionOutcome.HEALED_RESOLUTION, localRes.getResolutionOutcome());
            assertEquals(3, persisted.size());
            assertEquals("rev-local-1", persisted.get(2).getObjectRevision());

            // Verify TestObject on disk remained untouched across all 3 targets
            TestObject reloaded = objectRepositoryService.getObjectEntity(projectId, objectId);
            assertEquals(1, reloaded.getLocators().size());
            assertEquals("#old-id", reloaded.getLocators().get(0).getValue());
        }
    }

    private static StepExecutor createStepExecutor() {
        PlaywrightLocatorResolver resolver = new PlaywrightLocatorResolver();
        NetworkSafetyValidator validator = new NetworkSafetyValidator(true);
        return new StepExecutor(
                resolver,
                validator,
                new ProjectResourcePathValidator(),
                null,
                new WaitActionHandler(new WaitConditionEvaluator(), resolver),
                new AssertionActionHandler(resolver),
                new AdvancedElementDispatcher(resolver),
                new NetworkRouteStrategyHandler(validator),
                new BrowserPermissionStrategyHandler(new VariableInterpolator())
        );
    }
}
