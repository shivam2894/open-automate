package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.schedule.CreateScheduleRequest;
import com.openautomate.dto.schedule.ScheduleResponse;
import com.openautomate.dto.schedule.UpdateScheduleRequest;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.exception.ScheduleNotFoundException;
import com.openautomate.model.schedule.MisfirePolicy;
import com.openautomate.model.suite.FailurePolicy;
import com.openautomate.model.suite.SuiteBrowserMode;
import com.openautomate.service.schedule.SuiteScheduleService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ScheduleController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class ScheduleControllerTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @MockitoBean
        private SuiteScheduleService suiteScheduleService;

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/schedules returns list")
        void shouldListSchedules() throws Exception {
                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-1");
                resp.setName("Smoke Schedule");
                resp.setSuiteId("suite-1");

                when(suiteScheduleService.getSchedules("proj-1")).thenReturn(List.of(resp));

                mockMvc.perform(get("/api/v1/projects/proj-1/schedules"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$[0].id").value("sched-1"))
                                .andExpect(jsonPath("$[0].name").value("Smoke Schedule"));
        }

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/schedules?suiteId=... filters by suite")
        void shouldFilterSchedulesBySuite() throws Exception {
                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-1");
                resp.setSuiteId("suite-1");

                when(suiteScheduleService.getSchedulesForSuite("proj-1", "suite-1")).thenReturn(List.of(resp));

                mockMvc.perform(get("/api/v1/projects/proj-1/schedules").param("suiteId", "suite-1"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$[0].id").value("sched-1"));
        }

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/schedules/{scheduleId} returns schedule")
        void shouldGetScheduleById() throws Exception {
                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-1");
                resp.setName("Daily Run");

                when(suiteScheduleService.getSchedule("proj-1", "sched-1")).thenReturn(resp);

                mockMvc.perform(get("/api/v1/projects/proj-1/schedules/sched-1"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id").value("sched-1"))
                                .andExpect(jsonPath("$.name").value("Daily Run"));
        }

        @Test
        @DisplayName("GET /api/v1/projects/{projectId}/schedules/{scheduleId} returns 404 when not found")
        void shouldReturn404WhenNotFound() throws Exception {
                when(suiteScheduleService.getSchedule("proj-1", "sched-404"))
                                .thenThrow(new ScheduleNotFoundException("proj-1", "sched-404"));

                mockMvc.perform(get("/api/v1/projects/proj-1/schedules/sched-404"))
                                .andExpect(status().isNotFound())
                                .andExpect(jsonPath("$.status").value(404));
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/schedules creates schedule (201 Created)")
        void shouldCreateSchedule() throws Exception {
                CreateScheduleRequest req = new CreateScheduleRequest();
                req.setSuiteId("suite-1");
                req.setName("Nightly Suite");
                req.setCronExpression("0 0 0 * * ?");
                req.setTimeZone("UTC");
                req.setParallelWorkers(1);

                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-new");
                resp.setName("Nightly Suite");
                resp.setCronExpression("0 0 0 * * ?");

                when(suiteScheduleService.createSchedule(eq("proj-1"), any(CreateScheduleRequest.class)))
                                .thenReturn(resp);

                mockMvc.perform(post("/api/v1/projects/proj-1/schedules")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id").value("sched-new"))
                                .andExpect(jsonPath("$.name").value("Nightly Suite"));
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/schedules returns 400 on invalid input")
        void shouldReturn400OnInvalidCreate() throws Exception {
                CreateScheduleRequest req = new CreateScheduleRequest();
                // Missing required suiteId, name, cronExpression

                mockMvc.perform(post("/api/v1/projects/proj-1/schedules")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.status").value(400));
        }

        @Test
        @DisplayName("PUT /api/v1/projects/{projectId}/schedules/{scheduleId} updates schedule")
        void shouldUpdateSchedule() throws Exception {
                UpdateScheduleRequest req = new UpdateScheduleRequest();
                req.setName("Updated Schedule");

                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-1");
                resp.setName("Updated Schedule");

                when(suiteScheduleService.updateSchedule(eq("proj-1"), eq("sched-1"), any(UpdateScheduleRequest.class)))
                                .thenReturn(resp);

                mockMvc.perform(put("/api/v1/projects/proj-1/schedules/sched-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(req)))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.name").value("Updated Schedule"));
        }

        @Test
        @DisplayName("PATCH /api/v1/projects/{projectId}/schedules/{scheduleId}/toggle toggles enabled state")
        void shouldToggleSchedule() throws Exception {
                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-1");
                resp.setEnabled(false);

                when(suiteScheduleService.toggleSchedule("proj-1", "sched-1", false)).thenReturn(resp);

                mockMvc.perform(patch("/api/v1/projects/proj-1/schedules/sched-1/toggle").param("enabled", "false"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.enabled").value(false));
        }

        @Test
        @DisplayName("DELETE /api/v1/projects/{projectId}/schedules/{scheduleId} returns 204 No Content")
        void shouldDeleteSchedule() throws Exception {
                doNothing().when(suiteScheduleService).deleteSchedule("proj-1", "sched-1");

                mockMvc.perform(delete("/api/v1/projects/proj-1/schedules/sched-1"))
                                .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("POST /api/v1/projects/{projectId}/schedules/{scheduleId}/trigger triggers occurrence now")
        void shouldTriggerScheduleNow() throws Exception {
                ScheduleResponse resp = new ScheduleResponse();
                resp.setId("sched-1");
                resp.setLastRunStatus("QUEUED");

                when(suiteScheduleService.getSchedule("proj-1", "sched-1")).thenReturn(resp);
                when(suiteScheduleService.processDueOccurrence(eq("sched-1"), any())).thenReturn(true);

                mockMvc.perform(post("/api/v1/projects/proj-1/schedules/sched-1/trigger"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id").value("sched-1"));
        }
}
