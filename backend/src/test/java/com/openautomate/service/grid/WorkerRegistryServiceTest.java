package com.openautomate.service.grid;

import tools.jackson.databind.ObjectMapper;
import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.grid.GridWorkerSummaryDto;
import com.openautomate.dto.grid.WorkerCapabilityDto;
import com.openautomate.dto.grid.WorkerDeregisterResponseDto;
import com.openautomate.dto.grid.WorkerHeartbeatRequestDto;
import com.openautomate.dto.grid.WorkerHeartbeatResponseDto;
import com.openautomate.dto.grid.WorkerRegistrationRequestDto;
import com.openautomate.dto.grid.WorkerRegistrationResponseDto;
import com.openautomate.exception.StaleWorkerFencedException;
import com.openautomate.model.grid.BrowserEngine;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.WorkerCapabilityJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.WorkerCapabilityEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.security.access.AccessDeniedException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkerRegistryServiceTest {

    private ExecutionWorkerJpaRepository workerRepository;
    private WorkerCapabilityJpaRepository capabilityRepository;
    private GridSessionTokenService sessionTokenService;
    private OpenAutomateProperties properties;
    private WorkerRegistryService workerRegistryService;

    @BeforeEach
    void setUp() {
        workerRepository = Mockito.mock(ExecutionWorkerJpaRepository.class);
        capabilityRepository = Mockito.mock(WorkerCapabilityJpaRepository.class);
        sessionTokenService = Mockito.mock(GridSessionTokenService.class);
        properties = new OpenAutomateProperties();
        properties.getGrid().setEnabled(true);
        properties.getGrid().setSessionTokenTtlSeconds(30);
        properties.getGrid().setHeartbeatIntervalSeconds(5);

        workerRegistryService = new WorkerRegistryService(
                workerRepository,
                capabilityRepository,
                sessionTokenService,
                properties,
                null,
                new ObjectMapper()
        );
    }

    @Test
    @DisplayName("Should successfully register worker, fence prior incarnations, and issue session token")
    void testRegisterWorker() {
        WorkerRegistrationRequestDto request = new WorkerRegistrationRequestDto();
        request.setWorkerId("worker-node-1");
        request.setWorkerIncarnationId("inc-1234-uuid");
        request.setHostname("node-1.local");
        request.setOs("LINUX");
        request.setArchitecture("x86_64");
        request.setCpuCores(8);
        request.setMemoryMb(16384);
        request.setMaxConcurrency(4);
        request.setLabels(List.of("us-east", "gpu"));

        WorkerCapabilityDto cap = new WorkerCapabilityDto();
        cap.setBrowserEngine("CHROMIUM");
        cap.setBrowserChannel("chromium");
        cap.setBrowserVersion("130.0.6723.58");
        cap.setPlaywrightRevision("1140");
        cap.setSupportsHeadless(true);
        cap.setSupportsHeaded(false);
        request.setCapabilities(List.of(cap));

        when(sessionTokenService.generateSessionToken()).thenReturn("owk_sess_generated_123");
        when(sessionTokenService.hashToken("owk_sess_generated_123")).thenReturn("mocked_hash_value");

        WorkerRegistrationResponseDto response = workerRegistryService.registerWorker(request, "192.168.1.100");

        assertThat(response).isNotNull();
        assertThat(response.getWorkerId()).isEqualTo("worker-node-1");
        assertThat(response.getWorkerIncarnationId()).isEqualTo("inc-1234-uuid");
        assertThat(response.getSessionToken()).isEqualTo("owk_sess_generated_123");
        assertThat(response.getHeartbeatIntervalSeconds()).isEqualTo(5);
        assertThat(response.getStatus()).isEqualTo("REGISTERED");

        // Verify prior incarnations fenced
        verify(workerRepository).terminatePriorIncarnations(
                eq("worker-node-1"), eq(WorkerStatus.TERMINATED), any(Instant.class), anyCollection()
        );

        // Verify entity persisted and capability table flushed before insert
        ArgumentCaptor<ExecutionWorkerEntity> workerCaptor = ArgumentCaptor.forClass(ExecutionWorkerEntity.class);
        verify(workerRepository).saveAndFlush(workerCaptor.capture());
        ExecutionWorkerEntity savedWorker = workerCaptor.getValue();
        assertThat(savedWorker.getWorkerId()).isEqualTo("worker-node-1");
        assertThat(savedWorker.getSessionTokenHash()).isEqualTo("mocked_hash_value");
        assertThat(savedWorker.getMaxConcurrency()).isEqualTo(4);

        verify(capabilityRepository).deleteByWorkerIdAndWorkerIncarnationId("worker-node-1", "inc-1234-uuid");
        verify(capabilityRepository).flush();
        verify(capabilityRepository).save(any(WorkerCapabilityEntity.class));
    }

    @Test
    @DisplayName("Should reject registration if Grid subsystem is disabled")
    void testRegisterWorkerGridDisabled() {
        properties.getGrid().setEnabled(false);

        WorkerRegistrationRequestDto request = new WorkerRegistrationRequestDto();
        request.setWorkerId("worker-1");
        request.setWorkerIncarnationId("inc-1");
        request.setHostname("host-1");
        request.setOs("LINUX");
        request.setArchitecture("x86_64");

        assertThatThrownBy(() -> workerRegistryService.registerWorker(request, "127.0.0.1"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("disabled");
    }

    @Test
    @DisplayName("Should successfully record heartbeat, transition to ONLINE, and extend lease")
    void testRecordHeartbeat() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.REGISTERED);
        worker.setMaxConcurrency(2);
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(10));

        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        WorkerHeartbeatRequestDto request = new WorkerHeartbeatRequestDto("inc-1", 1, null);
        WorkerHeartbeatResponseDto response = workerRegistryService.recordHeartbeat("worker-1", "inc-1", request);

        assertThat(response).isNotNull();
        assertThat(response.getWorkerId()).isEqualTo("worker-1");
        assertThat(response.getStatus()).isEqualTo("ONLINE");
        assertThat(response.isDrainRequested()).isFalse();

        verify(workerRepository).save(worker);
        assertThat(worker.getStatus()).isEqualTo(WorkerStatus.ONLINE);
        assertThat(worker.getActiveConcurrency()).isEqualTo(1);
    }

    @Test
    @DisplayName("Should throw StaleWorkerFencedException when recording heartbeat for terminated worker")
    void testRecordHeartbeatTerminatedWorker() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.TERMINATED);

        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        WorkerHeartbeatRequestDto request = new WorkerHeartbeatRequestDto("inc-1", 0, null);

        assertThatThrownBy(() -> workerRegistryService.recordHeartbeat("worker-1", "inc-1", request))
                .isInstanceOf(StaleWorkerFencedException.class)
                .hasMessageContaining("terminated");
    }

    @Test
    @DisplayName("Should gracefully deregister worker and clear session token hash")
    void testDeregisterWorker() {
        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash("some_token_hash");

        when(workerRepository.findByWorkerIdAndWorkerIncarnationId("worker-1", "inc-1"))
                .thenReturn(Optional.of(worker));

        WorkerDeregisterResponseDto response = workerRegistryService.deregisterWorker("worker-1", "inc-1");

        assertThat(response).isNotNull();
        assertThat(response.getWorkerId()).isEqualTo("worker-1");
        assertThat(response.getStatus()).isEqualTo("TERMINATED");

        verify(workerRepository).save(worker);
        assertThat(worker.getStatus()).isEqualTo(WorkerStatus.TERMINATED);
        assertThat(worker.getSessionTokenHash()).isNull();
    }
}

