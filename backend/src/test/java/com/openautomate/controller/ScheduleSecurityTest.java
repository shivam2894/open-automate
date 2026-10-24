package com.openautomate.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openautomate.dto.schedule.CreateScheduleRequest;
import com.openautomate.dto.schedule.UpdateScheduleRequest;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.exception.ProjectNotFoundException;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.model.auth.UserStatus;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.ProjectMembershipJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.SuiteScheduleJpaRepository;
import com.openautomate.repository.UserJpaRepository;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.repository.entity.ProjectMembershipEntity;
import com.openautomate.repository.entity.SuiteScheduleEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.ProjectRegistryService;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitRepositoryService;
import com.openautomate.service.git.GitRevisionDefinitionResolver;
import com.openautomate.service.schedule.SuiteScheduleService;
import com.openautomate.service.suite.SuiteExecutionService;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ScheduleController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class ScheduleSecurityTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private SuiteScheduleService suiteScheduleService;

    @Nested
    @DisplayName("Endpoint Permission Enforcement")
    class EndpointPermissions {

        @Test
        @DisplayName("Unauthenticated or non-member request is denied (403 Forbidden)")
        void shouldDenyUnauthenticatedOrNonMember() throws Exception {
            when(suiteScheduleService.getSchedules("proj-denied"))
                    .thenThrow(new AccessDeniedException("Authentication required"));

            mockMvc.perform(get("/api/v1/projects/proj-denied/schedules"))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("Unknown project returns 404 Not Found")
        void shouldReturn404OnUnknownProject() throws Exception {
            when(suiteScheduleService.getSchedules("proj-404"))
                    .thenThrow(new ProjectNotFoundException("Project not found: proj-404"));

            mockMvc.perform(get("/api/v1/projects/proj-404/schedules"))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("VIEWER role cannot create schedules (403 Forbidden)")
        void shouldDenyCreateForViewer() throws Exception {
            CreateScheduleRequest req = new CreateScheduleRequest();
            req.setSuiteId("suite-1");
            req.setName("Nightly");
            req.setCronExpression("0 0 0 * * ?");

            when(suiteScheduleService.createSchedule(eq("proj-1"), any(CreateScheduleRequest.class)))
                    .thenThrow(new AccessDeniedException("Role VIEWER lacks permission TEST_SUITE_WRITE"));

            mockMvc.perform(post("/api/v1/projects/proj-1/schedules")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("VIEWER role cannot update schedules (403 Forbidden)")
        void shouldDenyUpdateForViewer() throws Exception {
            UpdateScheduleRequest req = new UpdateScheduleRequest();
            req.setName("Hacked Name");

            when(suiteScheduleService.updateSchedule(eq("proj-1"), eq("sched-1"), any(UpdateScheduleRequest.class)))
                    .thenThrow(new AccessDeniedException("Role VIEWER lacks permission TEST_SUITE_WRITE"));

            mockMvc.perform(put("/api/v1/projects/proj-1/schedules/sched-1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(req)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("VIEWER role cannot delete schedules (403 Forbidden)")
        void shouldDenyDeleteForViewer() throws Exception {
            doThrow(new AccessDeniedException("Role VIEWER lacks permission TEST_SUITE_WRITE"))
                    .when(suiteScheduleService).deleteSchedule("proj-1", "sched-1");

            mockMvc.perform(delete("/api/v1/projects/proj-1/schedules/sched-1"))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Trigger-Time Security and Creator Eligibility")
    class TriggerTimeSecurity {

        @Test
        @DisplayName("When creator is DEACTIVATED or SUSPENDED, trigger is blocked and schedule is auto-disabled")
        void shouldBlockAndAutoDisableWhenCreatorDeactivated() {
            SuiteScheduleJpaRepository scheduleRepo = mock(SuiteScheduleJpaRepository.class);
            ProjectJpaRepository projectRepo = mock(ProjectJpaRepository.class);
            ProjectRegistryService regService = mock(ProjectRegistryService.class);
            UserJpaRepository userRepo = mock(UserJpaRepository.class);
            ProjectMembershipJpaRepository memRepo = mock(ProjectMembershipJpaRepository.class);
            ProjectSecurityService secService = mock(ProjectSecurityService.class);
            SecurityAuditService auditService = mock(SecurityAuditService.class);
            SuiteExecutionService suiteExecService = mock(SuiteExecutionService.class);
            SuiteExecutionJpaRepository suiteExecRepo = mock(SuiteExecutionJpaRepository.class);
            GitRepositoryService gitService = mock(GitRepositoryService.class);
            GitRevisionDefinitionResolver gitResolver = mock(GitRevisionDefinitionResolver.class);
            TestSuiteService suiteService = mock(TestSuiteService.class);

            SuiteScheduleService directService = new SuiteScheduleService(
                    scheduleRepo, projectRepo, regService, userRepo, memRepo,
                    secService, auditService, suiteExecService, suiteExecRepo,
                    gitService, gitResolver, suiteService
            );

            String scheduleId = "sched-auto-disable";
            Instant dueTime = Instant.now();

            SuiteScheduleEntity schedule = new SuiteScheduleEntity();
            schedule.setId(scheduleId);
            schedule.setEnabled(true);
            ProjectEntity p = new ProjectEntity();
            p.setId("proj-1");
            schedule.setProject(p);
            UUID creatorId = UUID.randomUUID();
            schedule.setCreatedByUserId(creatorId);

            UserEntity deactivatedUser = new UserEntity();
            deactivatedUser.setId(creatorId);
            deactivatedUser.setStatus(UserStatus.DEACTIVATED);

            when(scheduleRepo.claimScheduleOccurrence(eq(scheduleId), eq(dueTime), any(), any())).thenReturn(1);
            when(scheduleRepo.findById(scheduleId)).thenReturn(Optional.of(schedule));
            when(userRepo.findById(creatorId)).thenReturn(Optional.of(deactivatedUser));

            boolean triggered = directService.processDueOccurrence(scheduleId, dueTime);

            assertThat(triggered).isFalse();
            verify(scheduleRepo).disableSchedule(eq(scheduleId), eq("BLOCKED_UNAUTHORIZED"), any());
            verify(auditService).recordProjectAuditEvent(eq("SCHEDULE_EXECUTION_BLOCKED_UNAUTHORIZED"), eq(creatorId), any(), eq("proj-1"), any());
            verifyNoInteractions(suiteExecService);
        }

        @Test
        @DisplayName("When creator is removed from project or lacks TEST_EXECUTE, trigger is blocked without disabling")
        void shouldBlockWhenCreatorLacksExecutePermission() {
            SuiteScheduleJpaRepository scheduleRepo = mock(SuiteScheduleJpaRepository.class);
            ProjectJpaRepository projectRepo = mock(ProjectJpaRepository.class);
            ProjectRegistryService regService = mock(ProjectRegistryService.class);
            UserJpaRepository userRepo = mock(UserJpaRepository.class);
            ProjectMembershipJpaRepository memRepo = mock(ProjectMembershipJpaRepository.class);
            ProjectSecurityService secService = mock(ProjectSecurityService.class);
            SecurityAuditService auditService = mock(SecurityAuditService.class);
            SuiteExecutionService suiteExecService = mock(SuiteExecutionService.class);
            SuiteExecutionJpaRepository suiteExecRepo = mock(SuiteExecutionJpaRepository.class);
            GitRepositoryService gitService = mock(GitRepositoryService.class);
            GitRevisionDefinitionResolver gitResolver = mock(GitRevisionDefinitionResolver.class);
            TestSuiteService suiteService = mock(TestSuiteService.class);

            SuiteScheduleService directService = new SuiteScheduleService(
                    scheduleRepo, projectRepo, regService, userRepo, memRepo,
                    secService, auditService, suiteExecService, suiteExecRepo,
                    gitService, gitResolver, suiteService
            );

            String scheduleId = "sched-blocked";
            Instant dueTime = Instant.now();

            SuiteScheduleEntity schedule = new SuiteScheduleEntity();
            schedule.setId(scheduleId);
            schedule.setEnabled(true);
            schedule.setCronExpression("0 0 0 * * ?");
            schedule.setTimeZone("UTC");
            ProjectEntity p = new ProjectEntity();
            p.setId("proj-1");
            schedule.setProject(p);
            UUID creatorId = UUID.randomUUID();
            schedule.setCreatedByUserId(creatorId);

            UserEntity activeUser = new UserEntity();
            activeUser.setId(creatorId);
            activeUser.setStatus(UserStatus.ACTIVE);

            when(scheduleRepo.claimScheduleOccurrence(eq(scheduleId), eq(dueTime), any(), any())).thenReturn(1);
            when(scheduleRepo.findById(scheduleId)).thenReturn(Optional.of(schedule));
            when(userRepo.findById(creatorId)).thenReturn(Optional.of(activeUser));
            // User is no longer a member of proj-1
            when(memRepo.findByProjectIdAndUserId("proj-1", creatorId)).thenReturn(Optional.empty());

            boolean triggered = directService.processDueOccurrence(scheduleId, dueTime);

            assertThat(triggered).isFalse();
            verify(scheduleRepo).advanceScheduleTelemetry(eq(scheduleId), eq(dueTime), eq(dueTime), eq("BLOCKED_UNAUTHORIZED"), any(), any());
            verify(auditService).recordProjectAuditEvent(eq("SCHEDULE_EXECUTION_BLOCKED_UNAUTHORIZED"), eq(creatorId), any(), eq("proj-1"), any());
            verifyNoInteractions(suiteExecService);
        }
    }
}
