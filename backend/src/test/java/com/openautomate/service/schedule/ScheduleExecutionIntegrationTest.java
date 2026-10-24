package com.openautomate.service.schedule;

import com.openautomate.dto.suite.StartSuiteExecutionRequest;
import com.openautomate.model.Project;
import com.openautomate.model.auth.ProjectRole;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteScheduleJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.GitRevisionDefinitionResolver;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleExecutionIntegrationTest {

    @Mock
    private SuiteScheduleJpaRepository scheduleRepository;

    @Mock
    private ProjectJpaRepository projectRepository;

    @Mock
    private ProjectRegistryService projectRegistryService;

    @Mock
    private UserJpaRepository userRepository;

    @Mock
    private ProjectMembershipJpaRepository membershipRepository;

    @Mock
    private ProjectSecurityService projectSecurityService;

    @Mock
    private SecurityAuditService securityAuditService;

    @Mock
    private SuiteExecutionService suiteExecutionService;

    @Mock
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @Mock
    private GitRepositoryService gitRepositoryService;

    @Mock
    private GitRevisionDefinitionResolver gitRevisionDefinitionResolver;

    @Mock
    private TestSuiteService testSuiteService;

    private SuiteScheduleService service;

    @BeforeEach
    void setUp() {
        service = new SuiteScheduleService(
                scheduleRepository,
                projectRepository,
                projectRegistryService,
                userRepository,
                membershipRepository,
                projectSecurityService,
                securityAuditService,
                suiteExecutionService,
                suiteExecutionRepository,
                gitRepositoryService,
                gitRevisionDefinitionResolver,
                testSuiteService
        );
    }

    @Test
    @DisplayName("SchedulerAtomicIdempotencyTest: Concurrently trigger same interval across 5 threads; exactly 1 wins claim")
    void testConcurrentTriggerAttemptsRaceOnlyOneWins() throws Exception {
        String scheduleId = "sched-concurrent";
        Instant expectedTime = Instant.parse("2026-10-24T12:00:00Z");

        AtomicInteger claimAttempts = new AtomicInteger(0);

        // Atomic conditional claim mock: exactly first thread gets 1, others get 0
        when(scheduleRepository.claimScheduleOccurrence(eq(scheduleId), eq(expectedTime), any(), any()))
                .thenAnswer(inv -> claimAttempts.incrementAndGet() == 1 ? 1 : 0);

        ProjectEntity p = new ProjectEntity();
        p.setId("proj-1");
        UUID creatorId = UUID.randomUUID();

        SuiteScheduleEntity schedule = new SuiteScheduleEntity();
        schedule.setId(scheduleId);
        schedule.setProject(p);
        schedule.setSuiteId("suite-1");
        schedule.setName("Concurrent Test");
        schedule.setCronExpression("0 0 12 * * ?");
        schedule.setTimeZone("UTC");
        schedule.setEnabled(true);
        schedule.setCreatedByUserId(creatorId);

        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));

        UserEntity creator = new UserEntity();
        creator.setId(creatorId);
        creator.setStatus(UserStatus.ACTIVE);
        creator.setEmail("creator@openautomate.local");
        when(userRepository.findById(creatorId)).thenReturn(Optional.of(creator));

        ProjectMembershipEntity membership = new ProjectMembershipEntity();
        membership.setRole(ProjectRole.OWNER);
        when(membershipRepository.findByProjectIdAndUserId("proj-1", creatorId)).thenReturn(Optional.of(membership));

        Project project = new Project();
        project.setId("proj-1");
        project.setPath("/tmp/proj-1");
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));

        TestSuite suiteEntity1 = new TestSuite();
        suiteEntity1.setId("suite-1");
        suiteEntity1.setName("Suite 1");
        when(testSuiteService.getTestSuiteEntity("proj-1", "suite-1")).thenReturn(suiteEntity1);

        int threadCount = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threadCount);
        CountDownLatch startLatch = new CountDownLatch(1);
        CountDownLatch finishLatch = new CountDownLatch(threadCount);
        List<Boolean> results = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < threadCount; i++) {
            executor.submit(() -> {
                try {
                    startLatch.await();
                    boolean triggered = service.processDueOccurrence(scheduleId, expectedTime);
                    results.add(triggered);
                } catch (Exception e) {
                    results.add(false);
                } finally {
                    finishLatch.countDown();
                }
            });
        }

        startLatch.countDown();
        assertThat(finishLatch.await(5, TimeUnit.SECONDS)).isTrue();
        executor.shutdown();

        long successCount = results.stream().filter(Boolean::booleanValue).count();
        assertThat(successCount).isEqualTo(1);
        assertThat(results.size()).isEqualTo(threadCount);

        verify(suiteExecutionService, times(1)).startSuiteExecution(eq("proj-1"), eq("suite-1"), any(StartSuiteExecutionRequest.class));
        verify(securityAuditService, times(1)).recordProjectAuditEvent(eq("SCHEDULE_EXECUTION_TRIGGERED"), any(), any(), eq("proj-1"), any());
    }

    @Test
    @DisplayName("DuplicateTriggerAfterCommitTest: Re-trigger with existing idempotency key advances schedule without duplicate execution")
    void testDuplicateTriggerAfterCommitAdvancesScheduleWithoutDuplicateExecution() {
        String scheduleId = "sched-dup";
        Instant expectedTime = Instant.parse("2026-10-24T12:00:00Z");
        String idempotencyKey = scheduleId + ":" + DateTimeFormatter.ISO_INSTANT.format(expectedTime);

        ProjectEntity p = new ProjectEntity();
        p.setId("proj-1");
        UUID creatorId = UUID.randomUUID();

        SuiteScheduleEntity schedule = new SuiteScheduleEntity();
        schedule.setId(scheduleId);
        schedule.setProject(p);
        schedule.setSuiteId("suite-1");
        schedule.setCronExpression("0 0 12 * * ?");
        schedule.setTimeZone("UTC");
        schedule.setEnabled(true);
        schedule.setCreatedByUserId(creatorId);

        when(scheduleRepository.claimScheduleOccurrence(eq(scheduleId), eq(expectedTime), any(), any())).thenReturn(1);
        when(scheduleRepository.findById(scheduleId)).thenReturn(Optional.of(schedule));

        UserEntity creator = new UserEntity();
        creator.setId(creatorId);
        creator.setStatus(UserStatus.ACTIVE);
        when(userRepository.findById(creatorId)).thenReturn(Optional.of(creator));

        ProjectMembershipEntity membership = new ProjectMembershipEntity();
        membership.setRole(ProjectRole.MAINTAINER);
        when(membershipRepository.findByProjectIdAndUserId("proj-1", creatorId)).thenReturn(Optional.of(membership));

        Project project = new Project();
        project.setId("proj-1");
        project.setPath("/tmp/proj-1");
        when(projectRegistryService.findById("proj-1")).thenReturn(Optional.of(project));
        TestSuite suiteEntity2 = new TestSuite();
        suiteEntity2.setId("suite-1");
        suiteEntity2.setName("Suite 1");
        when(testSuiteService.getTestSuiteEntity("proj-1", "suite-1")).thenReturn(suiteEntity2);

        // Simulate that an execution with this idempotency key already exists
        SuiteExecutionEntity existingExec = new SuiteExecutionEntity();
        existingExec.setId("sexec-already-ran");
        existingExec.setStatus(com.openautomate.model.suite.SuiteExecutionStatus.PASSED);
        when(suiteExecutionRepository.findByTriggerIdempotencyKey(idempotencyKey)).thenReturn(Optional.of(existingExec));

        boolean processed = service.processDueOccurrence(scheduleId, expectedTime);

        assertThat(processed).isTrue();
        // Crucial: no duplicate execution started!
        verifyNoInteractions(suiteExecutionService);
        // Telemetry was safely advanced using the existing execution status
        verify(scheduleRepository).advanceScheduleTelemetry(eq(scheduleId), eq(expectedTime), eq(expectedTime), eq("PASSED"), any(), any());
    }

    @Test
    @DisplayName("Startup Misfire Recovery: IGNORE discards missed intervals and advances nextRunAt into future")
    void testStartupMisfirePolicyIgnore() {
        SuiteScheduleEntity schedule = new SuiteScheduleEntity();
        schedule.setId("sched-ignore");
        schedule.setName("Ignore Policy");
        schedule.setCronExpression("0 0 0 * * ?");
        schedule.setTimeZone("UTC");
        schedule.setMisfirePolicy(MisfirePolicy.IGNORE);
        schedule.setEnabled(true);
        schedule.setNextRunAt(Instant.now().minus(Duration.ofHours(48))); // 2 days ago

        when(scheduleRepository.findAllEnabled()).thenReturn(List.of(schedule));

        service.reconcileMisfiresOnStartup();

        verify(scheduleRepository).advanceScheduleTelemetry(
                eq("sched-ignore"),
                any(),
                any(),
                eq("MISFIRE_IGNORED"),
                any(),
                any()
        );
        verifyNoInteractions(suiteExecutionService);
    }
}
