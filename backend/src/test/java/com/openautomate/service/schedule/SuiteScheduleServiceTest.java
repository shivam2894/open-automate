package com.openautomate.service.schedule;

import com.openautomate.dto.schedule.CreateScheduleRequest;
import com.openautomate.dto.schedule.ScheduleResponse;
import com.openautomate.dto.schedule.UpdateScheduleRequest;
import com.openautomate.exception.ScheduleNotFoundException;
import com.openautomate.exception.ScheduleValidationException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.dto.suite.TestSuiteResponse;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.model.suite.TestSuite;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteScheduleJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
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

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SuiteScheduleServiceTest {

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
    @DisplayName("Validates cron expression successfully")
    void shouldValidateCronExpression() {
        service.validateCronExpression("0 0 12 * * ?");
        service.validateCronExpression("0 */15 * * * *");
        service.validateCronExpression("0 0 0 * * ?");

        assertThatThrownBy(() -> service.validateCronExpression("invalid-cron"))
                .isInstanceOf(ScheduleValidationException.class)
                .hasMessageContaining("Invalid cron expression");

        assertThatThrownBy(() -> service.validateCronExpression(null))
                .isInstanceOf(ScheduleValidationException.class);
    }

    @Test
    @DisplayName("Validates timezone successfully")
    void shouldValidateTimeZone() {
        service.validateTimeZone("UTC");
        service.validateTimeZone("America/New_York");
        service.validateTimeZone("Asia/Kolkata");
        service.validateTimeZone("Europe/London");

        assertThatThrownBy(() -> service.validateTimeZone("Invalid/Unknown_Zone"))
                .isInstanceOf(ScheduleValidationException.class)
                .hasMessageContaining("Invalid timezone");
    }

    @Test
    @DisplayName("Validates worker bounds and browser mode compatibility")
    void shouldValidateWorkersAndBrowserMode() {
        service.validateWorkersAndBrowserMode(1, SuiteBrowserMode.ISOLATED);
        service.validateWorkersAndBrowserMode(4, SuiteBrowserMode.ISOLATED);
        service.validateWorkersAndBrowserMode(1, SuiteBrowserMode.SHARED_SESSION);

        assertThatThrownBy(() -> service.validateWorkersAndBrowserMode(0, SuiteBrowserMode.ISOLATED))
                .isInstanceOf(ScheduleValidationException.class)
                .hasMessageContaining("parallelWorkers must be between 1 and 8");

        assertThatThrownBy(() -> service.validateWorkersAndBrowserMode(9, SuiteBrowserMode.ISOLATED))
                .isInstanceOf(ScheduleValidationException.class)
                .hasMessageContaining("parallelWorkers must be between 1 and 8");

        assertThatThrownBy(() -> service.validateWorkersAndBrowserMode(2, SuiteBrowserMode.SHARED_SESSION))
                .isInstanceOf(ScheduleValidationException.class)
                .hasMessageContaining("Parallel execution requires ISOLATED browser mode");
    }

    @Test
    @DisplayName("Calculates next run with timezone sensitivity")
    void shouldCalculateNextRunAccurately() {
        // Daily at midnight UTC
        Instant baseTime = ZonedDateTime.of(2026, 10, 24, 10, 0, 0, 0, ZoneId.of("UTC")).toInstant();
        Instant nextRun = service.calculateNextRun("0 0 0 * * ?", "UTC", baseTime);

        ZonedDateTime nextZdt = nextRun.atZone(ZoneId.of("UTC"));
        assertThat(nextZdt.getYear()).isEqualTo(2026);
        assertThat(nextZdt.getMonthValue()).isEqualTo(10);
        assertThat(nextZdt.getDayOfMonth()).isEqualTo(25);
        assertThat(nextZdt.getHour()).isEqualTo(0);
        assertThat(nextZdt.getMinute()).isEqualTo(0);
    }

    @Test
    @DisplayName("Creates a valid schedule")
    void shouldCreateSchedule() {
        String projectId = "proj-1";
        ProjectEntity project = new ProjectEntity();
        project.setId(projectId);

        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail("tester@openautomate.local");

        TestSuiteResponse suite = new TestSuiteResponse();
        suite.setId("suite-1");
        suite.setName("Smoke Suite");

        when(projectRepository.findById(projectId)).thenReturn(Optional.of(project));
        when(projectSecurityService.getCurrentUser()).thenReturn(user);
        when(testSuiteService.getTestSuite(projectId, "suite-1")).thenReturn(suite);
        when(scheduleRepository.save(any(SuiteScheduleEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        CreateScheduleRequest req = new CreateScheduleRequest();
        req.setSuiteId("suite-1");
        req.setName("Nightly Smoke");
        req.setCronExpression("0 0 0 * * ?");
        req.setTimeZone("UTC");
        req.setParallelWorkers(2);
        req.setBrowserMode(SuiteBrowserMode.ISOLATED);
        req.setFailurePolicy(FailurePolicy.CONTINUE_ON_FAILURE);
        req.setHeadless(true);

        ScheduleResponse resp = service.createSchedule(projectId, req);

        assertThat(resp).isNotNull();
        assertThat(resp.getName()).isEqualTo("Nightly Smoke");
        assertThat(resp.getSuiteId()).isEqualTo("suite-1");
        assertThat(resp.isEnabled()).isTrue();
        assertThat(resp.getParallelWorkers()).isEqualTo(2);
        assertThat(resp.getNextRunAt()).isNotNull();

        verify(projectSecurityService).requirePermission(projectId, ProjectPermission.TEST_SUITE_WRITE);
        verify(securityAuditService).recordProjectAuditEvent(eq("SCHEDULE_CREATED"), any(), any(), eq(projectId), any());
    }

    @Test
    @DisplayName("Updates schedule and recalculates next run")
    void shouldUpdateSchedule() {
        String projectId = "proj-1";
        String scheduleId = "sched-1";

        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());
        user.setEmail("updater@openautomate.local");

        SuiteScheduleEntity entity = new SuiteScheduleEntity();
        entity.setId(scheduleId);
        entity.setName("Old Name");
        entity.setCronExpression("0 0 0 * * ?");
        entity.setTimeZone("UTC");
        entity.setEnabled(true);

        when(projectSecurityService.getCurrentUser()).thenReturn(user);
        when(scheduleRepository.findByIdAndProjectId(scheduleId, projectId)).thenReturn(Optional.of(entity));
        when(scheduleRepository.save(any(SuiteScheduleEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateScheduleRequest req = new UpdateScheduleRequest();
        req.setName("New Name");
        req.setCronExpression("0 0 12 * * ?");

        ScheduleResponse resp = service.updateSchedule(projectId, scheduleId, req);

        assertThat(resp.getName()).isEqualTo("New Name");
        assertThat(resp.getCronExpression()).isEqualTo("0 0 12 * * ?");
        verify(securityAuditService).recordProjectAuditEvent(eq("SCHEDULE_UPDATED"), any(), any(), eq(projectId), any());
    }

    @Test
    @DisplayName("Toggles schedule enabled status")
    void shouldToggleSchedule() {
        String projectId = "proj-1";
        String scheduleId = "sched-1";

        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());

        SuiteScheduleEntity entity = new SuiteScheduleEntity();
        entity.setId(scheduleId);
        entity.setEnabled(true);
        entity.setCronExpression("0 0 0 * * ?");
        entity.setTimeZone("UTC");

        when(projectSecurityService.getCurrentUser()).thenReturn(user);
        when(scheduleRepository.findByIdAndProjectId(scheduleId, projectId)).thenReturn(Optional.of(entity));
        when(scheduleRepository.save(any(SuiteScheduleEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        ScheduleResponse respDisabled = service.toggleSchedule(projectId, scheduleId, false);
        assertThat(respDisabled.isEnabled()).isFalse();
        assertThat(respDisabled.getNextRunAt()).isNull();

        ScheduleResponse respEnabled = service.toggleSchedule(projectId, scheduleId, true);
        assertThat(respEnabled.isEnabled()).isTrue();
        assertThat(respEnabled.getNextRunAt()).isNotNull();
    }

    @Test
    @DisplayName("Deletes schedule successfully")
    void shouldDeleteSchedule() {
        String projectId = "proj-1";
        String scheduleId = "sched-1";

        UserEntity user = new UserEntity();
        user.setId(UUID.randomUUID());

        SuiteScheduleEntity entity = new SuiteScheduleEntity();
        entity.setId(scheduleId);
        entity.setSuiteId("suite-1");

        when(projectSecurityService.getCurrentUser()).thenReturn(user);
        when(scheduleRepository.findByIdAndProjectId(scheduleId, projectId)).thenReturn(Optional.of(entity));

        service.deleteSchedule(projectId, scheduleId);

        verify(scheduleRepository).delete(entity);
        verify(securityAuditService).recordProjectAuditEvent(eq("SCHEDULE_DELETED"), any(), any(), eq(projectId), any());
    }

    @Test
    @DisplayName("Throws ScheduleNotFoundException when schedule not found")
    void shouldThrowWhenScheduleNotFound() {
        when(scheduleRepository.findByIdAndProjectId("sched-404", "proj-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getSchedule("proj-1", "sched-404"))
                .isInstanceOf(ScheduleNotFoundException.class);
    }
}
