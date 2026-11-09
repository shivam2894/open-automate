package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.analytics.ProjectExecutionAnalyticsResponse;
import com.openautomate.exception.GlobalExceptionHandler;
import com.openautomate.model.auth.ProjectPermission;
import com.openautomate.service.analytics.ExecutionAnalyticsService;
import com.openautomate.service.auth.ProjectSecurityService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = ExecutionAnalyticsController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(GlobalExceptionHandler.class)
class ExecutionAnalyticsControllerSecurityTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @MockitoBean
        private ExecutionAnalyticsService analyticsService;

        @MockitoBean
        private ProjectSecurityService securityService;

        @Test
        @DisplayName("Authorized user can retrieve project analytics successfully")
        void testGetProjectAnalyticsAuthorized() throws Exception {
                ProjectExecutionAnalyticsResponse response = new ProjectExecutionAnalyticsResponse();
                response.setProjectId("proj-1");
                response.setTimeRange("7d");
                response.setTotalExecutions(10);
                response.setPassedExecutions(8);
                response.setPassRate(80.0);

                doNothing().when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                when(analyticsService.getProjectExecutionAnalytics(eq("proj-1"), eq("7d"), any(), any()))
                                .thenReturn(response);

                mockMvc.perform(get("/api/v1/projects/proj-1/analytics/executions?timeRange=7d")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.projectId").value("proj-1"))
                                .andExpect(jsonPath("$.totalExecutions").value(10))
                                .andExpect(jsonPath("$.passRate").value(80.0));

                verify(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
        }

        @Test
        @DisplayName("Unauthorized user without EXECUTION_READ permission receives 403 Forbidden")
        void testGetProjectAnalyticsForbidden() throws Exception {
                doThrow(new AccessDeniedException("Access denied for project proj-1"))
                                .when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);

                mockMvc.perform(get("/api/v1/projects/proj-1/analytics/executions?timeRange=7d")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isForbidden());

                verify(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                verifyNoInteractions(analyticsService);
        }

        @Test
        @DisplayName("Unauthorized user accessing test case history receives 403 Forbidden")
        void testGetTestCaseHistoryForbidden() throws Exception {
                doThrow(new AccessDeniedException("Access denied"))
                                .when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);

                mockMvc.perform(get("/api/v1/projects/proj-1/analytics/test-cases/tc-1?timeRange=7d")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isForbidden());

                verify(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                verifyNoInteractions(analyticsService);
        }

        @Test
        @DisplayName("Unauthorized user accessing suite history receives 403 Forbidden")
        void testGetSuiteHistoryForbidden() throws Exception {
                doThrow(new AccessDeniedException("Access denied"))
                                .when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);

                mockMvc.perform(get("/api/v1/projects/proj-1/analytics/suites/s-1?timeRange=7d")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isForbidden());

                verify(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                verifyNoInteractions(analyticsService);
        }

        @Test
        @DisplayName("Cross-project test case access fails with 404 Not Found")
        void testCrossProjectTestCaseNotFound() throws Exception {
                doNothing().when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                when(analyticsService.getTestCaseHistory(eq("proj-1"), eq("tc-foreign"), any(), any(), any()))
                                .thenThrow(new com.openautomate.exception.TestCaseNotFoundException("proj-1",
                                                "tc-foreign"));

                mockMvc.perform(get("/api/v1/projects/proj-1/analytics/test-cases/tc-foreign?timeRange=7d")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isNotFound());

                verify(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
        }

        @Test
        @DisplayName("Cross-project suite access fails with 404 Not Found")
        void testCrossProjectSuiteNotFound() throws Exception {
                doNothing().when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                when(analyticsService.getSuiteHistory(eq("proj-1"), eq("s-foreign"), any(), any(), any()))
                                .thenThrow(new com.openautomate.exception.TestSuiteNotFoundException("proj-1",
                                                "s-foreign"));

                mockMvc.perform(get("/api/v1/projects/proj-1/analytics/suites/s-foreign?timeRange=7d")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isNotFound());

                verify(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
        }

        @Test
        @DisplayName("Invalid custom date range (reversed dates) returns 400 Bad Request")
        void testInvalidCustomDateRangeReturnsBadRequest() throws Exception {
                doNothing().when(securityService).requirePermission("proj-1", ProjectPermission.EXECUTION_READ);
                when(analyticsService.getProjectExecutionAnalytics(eq("proj-1"), eq("custom"), any(), any()))
                                .thenThrow(new IllegalArgumentException(
                                                "Start date ('from') must be strictly before end date ('to')."));

                mockMvc.perform(get(
                                "/api/v1/projects/proj-1/analytics/executions?timeRange=custom&from=2026-10-25T00:00:00Z&to=2026-10-20T00:00:00Z")
                                .contentType(MediaType.APPLICATION_JSON))
                                .andExpect(status().isBadRequest())
                                .andExpect(jsonPath("$.message")
                                                .value("Start date ('from') must be strictly before end date ('to')."));
        }
}
