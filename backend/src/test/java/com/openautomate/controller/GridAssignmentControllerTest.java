package com.openautomate.controller;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.dto.grid.*;
import com.openautomate.security.GridWorkerAuthenticationToken;
import com.openautomate.security.GridWorkerPrincipal;
import com.openautomate.service.grid.ExecutionDispatchService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class GridAssignmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ExecutionDispatchService dispatchService;

    private GridWorkerAuthenticationToken createWorkerAuth(String workerId, String incarnationId) {
        GridWorkerPrincipal principal = new GridWorkerPrincipal(workerId, incarnationId, "SESSION");
        return new GridWorkerAuthenticationToken(principal);
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/poll: 401 when unauthenticated")
    void testPoll_Unauthenticated() throws Exception {
        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 1, List.of("CHROMIUM"), 5);

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/poll")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/poll: 403 when authenticated as regular user")
    @WithMockUser(roles = "USER")
    void testPoll_ForbiddenUserRole() throws Exception {
        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 1, List.of("CHROMIUM"), 5);

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/poll")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/poll: 403 IDOR when workerId in path doesn't match token")
    void testPoll_IdorProtection() throws Exception {
        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 1, List.of("CHROMIUM"), 5);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-A", "inc-1");

        mockMvc.perform(post("/api/v1/grid/workers/worker-B/assignments/poll")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/poll: 200 OK when valid worker polls")
    void testPoll_Success() throws Exception {
        WorkerAssignmentPollRequestDto req = new WorkerAssignmentPollRequestDto("inc-1", 1, List.of("CHROMIUM"), 5);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-1");
        pkg.setExecutionId("exec-1");
        pkg.setClaimGeneration(2L);

        when(dispatchService.pollAndClaimAssignment(eq("worker-1"), eq("inc-1"), any()))
                .thenReturn(WorkerAssignmentPollResponseDto.assigned(pkg));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/poll")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.hasAssignment").value(true))
                .andExpect(jsonPath("$.assignment.assignmentId").value("assign-1"))
                .andExpect(jsonPath("$.assignment.executionId").value("exec-1"));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/ack: 200 OK on valid acknowledgment")
    void testAck_Success() throws Exception {
        AssignmentAckRequestDto req = new AssignmentAckRequestDto("inc-1", "exec-1", 2L);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        when(dispatchService.acknowledgeAssignment(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenReturn(new AssignmentAckResponseDto(true, "RUNNING"));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/ack")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledged").value(true))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/heartbeat: 200 OK on valid heartbeat")
    void testHeartbeat_Success() throws Exception {
        AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto("inc-1", "exec-1", 2L);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        Instant leaseExpiresAt = Instant.now().plusSeconds(30);
        when(dispatchService.renewAssignmentLease(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenReturn(new AssignmentHeartbeatResponseDto(true, leaseExpiresAt, false));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/heartbeat")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.renewed").value(true))
                .andExpect(jsonPath("$.cancellationRequested").value(false));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/reject: 200 OK on valid rejection")
    void testReject_Success() throws Exception {
        AssignmentRejectRequestDto req = new AssignmentRejectRequestDto("inc-1", "exec-1", 2L, "Memory limit reached", true);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        when(dispatchService.rejectAssignment(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenReturn(new AssignmentRejectResponseDto(true, "QUEUED"));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/reject")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rejected").value(true))
                .andExpect(jsonPath("$.queueStatus").value("QUEUED"));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/progress: 401 when unauthenticated")
    void testProgress_Unauthenticated() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/progress")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/progress: 403 on IDOR mismatch")
    void testProgress_ForbiddenIdor() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-A", "inc-1");

        mockMvc.perform(post("/api/v1/grid/workers/worker-B/assignments/assign-1/progress")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/progress: 200 OK on valid progress telemetry")
    void testProgress_Success() throws Exception {
        AssignmentProgressRequestDto req = new AssignmentProgressRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStepIndex(1);
        req.setStepId("step-1");
        req.setAction("CLICK");
        req.setStatus("PASSED");
        req.setDurationMs(120);

        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        when(dispatchService.recordAssignmentProgress(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenReturn(new AssignmentProgressResponseDto(true, false));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/progress")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(true))
                .andExpect(jsonPath("$.cancellationRequested").value(false));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete: 401 when unauthenticated")
    void testComplete_Unauthenticated() throws Exception {
        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/complete")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete: 403 on IDOR mismatch")
    void testComplete_ForbiddenIdor() throws Exception {
        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-A", "inc-1");

        mockMvc.perform(post("/api/v1/grid/workers/worker-B/assignments/assign-1/complete")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete: 200 OK on valid completion submission")
    void testComplete_Success() throws Exception {
        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");
        req.setDurationMs(2500);

        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        when(dispatchService.completeAssignment(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenReturn(new AssignmentCompleteResponseDto(true, "exec-1", "PASSED"));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/complete")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalized").value(true))
                .andExpect(jsonPath("$.executionId").value("exec-1"))
                .andExpect(jsonPath("$.status").value("PASSED"));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/heartbeat: 503 Service Unavailable when database clock is unavailable")
    void testHeartbeat_DatabaseClockUnavailable_Returns503() throws Exception {
        AssignmentHeartbeatRequestDto req = new AssignmentHeartbeatRequestDto("inc-1", "exec-1", 2L);
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        when(dispatchService.renewAssignmentLease(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenThrow(new com.openautomate.exception.DatabaseClockUnavailableException("Authoritative database clock is unavailable"));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/heartbeat")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"));
    }

    @Test
    @DisplayName("POST /api/v1/grid/workers/{workerId}/assignments/{assignmentId}/complete: 503 Service Unavailable when database clock is unavailable")
    void testComplete_DatabaseClockUnavailable_Returns503() throws Exception {
        AssignmentCompleteRequestDto req = new AssignmentCompleteRequestDto();
        req.setExecutionId("exec-1");
        req.setWorkerIncarnationId("inc-1");
        req.setClaimGeneration(2L);
        req.setStatus("PASSED");
        GridWorkerAuthenticationToken auth = createWorkerAuth("worker-1", "inc-1");

        when(dispatchService.completeAssignment(eq("worker-1"), eq("inc-1"), eq("assign-1"), any()))
                .thenThrow(new com.openautomate.exception.DatabaseClockUnavailableException("Authoritative database clock is unavailable"));

        mockMvc.perform(post("/api/v1/grid/workers/worker-1/assignments/assign-1/complete")
                        .with(csrf())
                        .with(authentication(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"));
    }
}
