package com.openautomate.service.grid;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.ArtifactUploadResponseDto;
import com.openautomate.model.storage.StoredArtifactMetadata;
import com.openautomate.repository.ExecutionArtifactJpaRepository;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ExecutionWorkerAssignmentJpaRepository;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.entity.ExecutionArtifactEntity;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.ExecutionWorkerAssignmentEntity;
import com.openautomate.service.storage.ArtifactStorageService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class Phase8GridArtifactInvocationCorrelationTest {

    @Test
    void uploadArtifactPersistsExplicitInvocationIdFromWorker() throws Exception {
        ExecutionJpaRepository executionRepo = mock(ExecutionJpaRepository.class);
        ExecutionWorkerAssignmentJpaRepository assignmentRepo = mock(ExecutionWorkerAssignmentJpaRepository.class);
        ExecutionArtifactJpaRepository artifactRepo = mock(ExecutionArtifactJpaRepository.class);
        ArtifactStorageService storageService = mock(ArtifactStorageService.class);
        StepExecutionResultJpaRepository stepRepo = mock(StepExecutionResultJpaRepository.class);
        OpenAutomateProperties props = new OpenAutomateProperties();

        GridArtifactService service = new GridArtifactService(
                executionRepo, assignmentRepo, artifactRepo, storageService, props, stepRepo);

        String token = "upload-token-xyz";
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] digest = md.digest(token.getBytes(StandardCharsets.UTF_8));
        StringBuilder hex = new StringBuilder();
        for (byte b : digest) hex.append(String.format("%02x", b));

        ExecutionWorkerAssignmentEntity assignment = new ExecutionWorkerAssignmentEntity();
        assignment.setAssignmentId("assign-1");
        assignment.setExecutionId("exec-1");
        assignment.setWorkerId("worker-1");
        assignment.setWorkerIncarnationId("inc-1");
        assignment.setClaimGeneration(2L);
        assignment.setUploadTokenHash(hex.toString());
        assignment.setUploadTokenExpiresAt(Instant.now().plusSeconds(300));

        ExecutionEntity execution = new ExecutionEntity();
        execution.setId("exec-1");
        execution.setClaimGeneration(2L);

        when(assignmentRepo.findByAssignmentId("assign-1")).thenReturn(Optional.of(assignment));
        when(executionRepo.findByIdForUpdate("exec-1")).thenReturn(Optional.of(execution));
        when(artifactRepo.findByExecutionIdAndClaimGenerationAndIdempotencyKey(anyString(), anyLong(), anyString()))
                .thenReturn(Optional.empty());

        StoredArtifactMetadata meta = new StoredArtifactMetadata(
                "screenshots/step-3-failure.png",
                "step-3-failure.png",
                12L,
                "abc123",
                "image/png",
                Instant.now(),
                null
        );
        when(storageService.storeArtifact(any(), any(), anyString(), anyString(), any(java.io.InputStream.class)))
                .thenReturn(meta);

        ArtifactUploadResponseDto resp = service.uploadArtifact(
                "worker-1",
                "inc-1",
                "assign-1",
                token,
                "STEP_FAILURE",
                "idem-shot-3",
                "step-3-failure.png",
                null,
                3,
                1,
                "FAILURE",
                "inv-loop-iter-3",
                new ByteArrayInputStream("png-bytes-12".getBytes(StandardCharsets.UTF_8))
        );

        assertThat(resp.getUploadStatus()).isEqualTo("COMPLETED");
        ArgumentCaptor<ExecutionArtifactEntity> captor = ArgumentCaptor.forClass(ExecutionArtifactEntity.class);
        verify(artifactRepo).save(captor.capture());
        assertThat(captor.getValue().getInvocationId()).isEqualTo("inv-loop-iter-3");
        assertThat(captor.getValue().getStepIndex()).isEqualTo(3);
    }
}
