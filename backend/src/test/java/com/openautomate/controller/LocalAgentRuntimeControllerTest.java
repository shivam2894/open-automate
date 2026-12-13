package com.openautomate.controller;

import com.openautomate.dto.grid.*;
import com.openautomate.dto.localagent.*;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.grid.AssignmentStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.repository.entity.ProjectEntity;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.service.ProjectFilesystemService;
import com.openautomate.service.execution.ProjectResourcePathValidator;
import com.openautomate.service.grid.CanonicalExecutionCoordinationService;
import com.openautomate.service.grid.ExecutionDispatchService;
import com.openautomate.service.grid.GridArtifactService;
import com.openautomate.service.localagent.PersonalAgentLifecycleService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LocalAgentRuntimeControllerTest {

    @Mock
    private PersonalAgentLifecycleService lifecycleService;
    @Mock
    private ExecutionDispatchService dispatchService;
    @Mock
    private CanonicalExecutionCoordinationService coordinationService;
    @Mock
    private GridArtifactService artifactService;
    @Mock
    private ExecutionWorkerAssignmentJpaRepository assignmentRepository;
    @Mock
    private ExecutionJpaRepository executionRepository;
    @Mock
    private ProjectJpaRepository projectRepository;
    @Mock
    private ProjectFilesystemService projectFilesystemService;
    @Mock
    private ProjectResourcePathValidator pathValidator;

    private LocalAgentRuntimeController controller;
    private final String workerId = "pa-w-1";
    private final String incarnationId = "inc-1";
    private final String assignmentId = "asgn-1";
    private final UUID ownerId = UUID.randomUUID();
    private LocalAgentPrincipal sessionPrincipal;

    @BeforeEach
    void setUp() {
        controller = new LocalAgentRuntimeController(
                lifecycleService, dispatchService, coordinationService, artifactService,
                assignmentRepository, executionRepository, projectRepository,
                projectFilesystemService, pathValidator);
        sessionPrincipal = new LocalAgentPrincipal(workerId, incarnationId, ownerId, "SESSION");
    }

    @Test
    void heartbeatAndDeregisterDelegateAndEnforceSessionPrincipal() {
        PersonalAgentHeartbeatRequestDto hbReq = new PersonalAgentHeartbeatRequestDto();
        hbReq.setWorkerIncarnationId(incarnationId);
        PersonalAgentHeartbeatResponseDto hbResp = new PersonalAgentHeartbeatResponseDto();
        hbResp.setAcknowledged(true);
        when(lifecycleService.heartbeat(workerId, incarnationId, ownerId, hbReq)).thenReturn(hbResp);

        ResponseEntity<PersonalAgentHeartbeatResponseDto> resp =
                controller.heartbeat(workerId, hbReq, sessionPrincipal);
        assertEquals(HttpStatus.OK, resp.getStatusCode());
        assertTrue(resp.getBody().isAcknowledged());

        ResponseEntity<Map<String, Object>> deregResp =
                controller.deregister(workerId, hbReq, sessionPrincipal);
        assertEquals(HttpStatus.OK, deregResp.getStatusCode());
        assertEquals(Boolean.TRUE, deregResp.getBody().get("deregistered"));
        verify(lifecycleService).deregister(workerId, incarnationId, ownerId);

        // Reject mismatched workerId & AGENT_CREDENTIAL token type
        assertThrows(AccessDeniedException.class,
                () -> controller.heartbeat("other-worker", hbReq, sessionPrincipal));
        LocalAgentPrincipal credPrincipal = new LocalAgentPrincipal(workerId, incarnationId, ownerId, "AGENT_CREDENTIAL");
        assertThrows(AccessDeniedException.class,
                () -> controller.deregister(workerId, hbReq, credPrincipal));
    }

    @Test
    void pollAckAndStartHandleHappyPathAndStartConflict() {
        WorkerAssignmentPollRequestDto pollReq = new WorkerAssignmentPollRequestDto();
        pollReq.setWorkerIncarnationId(incarnationId);
        WorkerAssignmentPollResponseDto pollResp = WorkerAssignmentPollResponseDto.empty(1, false);
        when(dispatchService.pollAndClaimPersonalAgentAssignment(workerId, incarnationId, ownerId, pollReq))
                .thenReturn(pollResp);

        assertEquals(HttpStatus.OK, controller.pollAssignments(workerId, pollReq, sessionPrincipal).getStatusCode());

        AssignmentAckRequestDto ackReq = new AssignmentAckRequestDto();
        ackReq.setWorkerIncarnationId(incarnationId);
        ackReq.setExecutionId("exec-1");
        ackReq.setClaimGeneration(2L);
        when(dispatchService.acknowledgeAssignment(workerId, incarnationId, assignmentId, ackReq))
                .thenReturn(new AssignmentAckResponseDto(true, "ASSIGNED", false, 2L, assignmentId, "ok"));
        assertEquals(HttpStatus.OK,
                controller.acknowledgeAssignment(workerId, assignmentId, ackReq, sessionPrincipal).getStatusCode());

        AssignmentStartRequestDto startReq = new AssignmentStartRequestDto();
        startReq.setWorkerIncarnationId(incarnationId);
        startReq.setExecutionId("exec-1");
        startReq.setClaimGeneration(2L);
        when(coordinationService.confirmExecutionStart(anyString(), eq("exec-1"), eq(assignmentId),
                eq(workerId), eq(incarnationId), eq(2L))).thenReturn(true, false);

        ResponseEntity<AssignmentStartResponseDto> okStart =
                controller.startAssignment(workerId, assignmentId, startReq, sessionPrincipal);
        assertEquals(HttpStatus.OK, okStart.getStatusCode());
        assertTrue(okStart.getBody().isConfirmed());

        ResponseEntity<AssignmentStartResponseDto> conflictStart =
                controller.startAssignment(workerId, assignmentId, startReq, sessionPrincipal);
        assertEquals(HttpStatus.CONFLICT, conflictStart.getStatusCode());
        assertFalse(conflictStart.getBody().isConfirmed());
    }

    @Test
    void assignmentHeartbeatProgressCompleteRejectPauseAndCancelAck() {
        AssignmentHeartbeatRequestDto hbReq = new AssignmentHeartbeatRequestDto();
        hbReq.setWorkerIncarnationId(incarnationId);
        hbReq.setExecutionId("exec-1");
        hbReq.setClaimGeneration(2L);
        when(dispatchService.renewAssignmentLease(workerId, incarnationId, assignmentId, hbReq))
                .thenReturn(new AssignmentHeartbeatResponseDto(true, Instant.now().plusSeconds(90), false));
        assertEquals(HttpStatus.OK,
                controller.heartbeatAssignment(workerId, assignmentId, hbReq, sessionPrincipal).getStatusCode());

        AssignmentProgressRequestDto progReq = new AssignmentProgressRequestDto();
        progReq.setWorkerIncarnationId(incarnationId);
        progReq.setExecutionId("exec-1");
        progReq.setClaimGeneration(2L);
        when(dispatchService.recordAssignmentProgress(workerId, incarnationId, assignmentId, progReq))
                .thenReturn(new AssignmentProgressResponseDto());
        assertEquals(HttpStatus.OK,
                controller.reportProgress(workerId, assignmentId, progReq, sessionPrincipal).getStatusCode());

        AssignmentCompleteRequestDto compReq = new AssignmentCompleteRequestDto();
        compReq.setWorkerIncarnationId(incarnationId);
        compReq.setExecutionId("exec-1");
        compReq.setClaimGeneration(2L);
        when(dispatchService.completeAssignment(workerId, incarnationId, assignmentId, compReq))
                .thenReturn(new AssignmentCompleteResponseDto());
        assertEquals(HttpStatus.OK,
                controller.completeAssignment(workerId, assignmentId, compReq, sessionPrincipal).getStatusCode());

        AssignmentRejectRequestDto rejReq = new AssignmentRejectRequestDto();
        rejReq.setWorkerIncarnationId(incarnationId);
        rejReq.setExecutionId("exec-1");
        rejReq.setClaimGeneration(2L);
        when(dispatchService.rejectAssignment(workerId, incarnationId, assignmentId, rejReq))
                .thenReturn(new AssignmentRejectResponseDto(true, "rejected"));
        assertEquals(HttpStatus.OK,
                controller.rejectAssignment(workerId, assignmentId, rejReq, sessionPrincipal).getStatusCode());

        AssignmentPauseRequestDto pauseReq = new AssignmentPauseRequestDto();
        pauseReq.setWorkerIncarnationId(incarnationId);
        pauseReq.setExecutionId("exec-1");
        pauseReq.setClaimGeneration(2L);
        when(dispatchService.pauseAssignment(workerId, incarnationId, assignmentId, pauseReq))
                .thenReturn(new AssignmentHeartbeatResponseDto(true, Instant.now().plusSeconds(90), false));
        assertEquals(HttpStatus.OK,
                controller.pauseAssignment(workerId, assignmentId, pauseReq, sessionPrincipal).getStatusCode());

        PersonalAgentCancelAckRequestDto cancelReq = new PersonalAgentCancelAckRequestDto();
        cancelReq.setWorkerIncarnationId(incarnationId);
        cancelReq.setExecutionId("exec-1");
        cancelReq.setClaimGeneration(2L);
        LocalAgentPrincipal cancelAckPrincipal =
                new LocalAgentPrincipal(workerId, incarnationId, ownerId, "CANCEL_ACK_TOKEN");
        when(lifecycleService.acknowledgeCancellation(workerId, incarnationId, assignmentId, "cat_1", cancelReq))
                .thenReturn(new PersonalAgentCancelAckResponseDto(true, false, assignmentId, "exec-1",
                        "CANCELLED", Instant.now(), "ok"));
        assertEquals(HttpStatus.OK,
                controller.cancelAck(workerId, assignmentId, "cat_1", cancelReq, cancelAckPrincipal).getStatusCode());
    }

    @Test
    void artifactsResourcesAndResumeFileEnforceValidationAndServePayloads(@TempDir Path tempDir) throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "trace.zip", "application/zip", new byte[]{1, 2, 3});
        ArtifactUploadResponseDto upResp = new ArtifactUploadResponseDto();
        upResp.setIdempotentRetry(false);
        when(artifactService.uploadArtifact(eq(workerId), eq(incarnationId), eq(assignmentId), eq("aut_1"),
                eq("TRACE"), isNull(), eq("trace.zip"), isNull(), isNull(), isNull(), isNull(), isNull(), any()))
                .thenReturn(upResp);

        ResponseEntity<ArtifactUploadResponseDto> created = controller.uploadArtifact(
                workerId, assignmentId, file, "aut_1", null, "TRACE",
                null, null, null, null, null, null, sessionPrincipal);
        assertEquals(HttpStatus.CREATED, created.getStatusCode());

        // Missing upload token -> AccessDeniedException
        assertThrows(AccessDeniedException.class, () -> controller.uploadArtifact(
                workerId, assignmentId, file, null, null, "TRACE",
                null, null, null, null, null, null, sessionPrincipal));

        // Resource download
        Path resourceFile = tempDir.resolve("sample.csv");
        Files.writeString(resourceFile, "a,b\n1,2\n");
        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity(
                "exec-1", workerId, incarnationId, 2L, 1);
        assignment.setAssignmentId(assignmentId);
        assignment.setStatus(AssignmentStatus.RUNNING);
        ExecutionEntity execution = new ExecutionEntity();
        execution.setId("exec-1");
        execution.setStatus(ExecutionStatus.RUNNING);
        ProjectEntity project = new ProjectEntity();
        project.setId("proj-1");
        project.setFilesystemPath(tempDir.toString());
        execution.setProject(project);

        when(assignmentRepository.findByAssignmentId(assignmentId)).thenReturn(Optional.of(assignment));
        when(executionRepository.findById("exec-1")).thenReturn(Optional.of(execution));
        when(projectRepository.findById("proj-1")).thenReturn(Optional.of(project));
        when(projectFilesystemService.resolveProjectResourceRoot(tempDir)).thenReturn(tempDir);
        when(pathValidator.validateAndResolve(tempDir, "sample.csv")).thenReturn(resourceFile);

        ResponseEntity<Resource> resResp =
                controller.downloadAssignmentResource(workerId, assignmentId, "sample.csv", sessionPrincipal);
        assertEquals(HttpStatus.OK, resResp.getStatusCode());

        // Resume file download
        ExecutionDispatchService.ResumeFilePayload resumePayload = new ExecutionDispatchService.ResumeFilePayload(
                new ByteArrayResource("resume".getBytes()), "edited.pdf", "application/pdf");
        when(dispatchService.loadResumeFileForAssignment(workerId, incarnationId, assignmentId))
                .thenReturn(resumePayload);
        ResponseEntity<Resource> resumeResp =
                controller.downloadResumeFile(workerId, assignmentId, sessionPrincipal);
        assertEquals(HttpStatus.OK, resumeResp.getStatusCode());
        assertEquals("attachment; filename=\"edited.pdf\"",
                resumeResp.getHeaders().getFirst("Content-Disposition"));
    }
}
