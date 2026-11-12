package com.openautomate.worker;

import com.openautomate.worker.capability.WorkerCapabilityDetector;
import com.openautomate.dto.grid.ExecutionAssignmentPackage;
import com.openautomate.worker.config.WorkerProperties;
import com.openautomate.worker.net.HandshakeResult;
import com.openautomate.worker.net.HandshakeStatus;
import com.openautomate.worker.net.WorkerControlPlaneClient;
import com.openautomate.worker.net.dto.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mockito;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkerLifecycleManagerTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Should initialize online state, register capabilities, and shutdown gracefully")
    void testSuccessfulLifecycle() throws Exception {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false); // Do not block in test
        properties.setBootstrapToken("owk_boot_test");
        properties.setHeartbeatFilePath(tempDir.resolve("hb-1.alive").toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-1", "inc-123", "owk_sess_test_token",
                        Instant.now().plusSeconds(30), 5, "REGISTERED", Instant.now())
        );
        when(mockClient.hasActiveSession()).thenReturn(true);

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();

        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);
        manager.run();

        assertThat(manager.isOnline()).isTrue();
        assertThat(manager.getLastHandshakeResult()).isNotNull();
        assertThat(manager.getLastHandshakeResult().isSuccess()).isTrue();
        assertThat(manager.getLastRegistrationResponse()).isNotNull();
        assertThat(manager.getLastRegistrationResponse().getSessionToken()).isEqualTo("owk_sess_test_token");
        assertThat(manager.getWorkerIncarnationId()).isNotBlank();

        verify(mockClient).register(any());

        // Trigger shutdown
        manager.initiateShutdown();
        assertThat(manager.isOnline()).isFalse();
        verify(mockClient).deregister(manager.getWorkerIncarnationId());
    }

    @Test
    @DisplayName("Should throw IllegalStateException when handshake fails")
    void testFailedHandshakeThrowsException() {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_invalid");
        properties.setHeartbeatFilePath(tempDir.resolve("hb-2.alive").toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.failure(HandshakeStatus.UNAUTHORIZED, 401, "Invalid token")
        );

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);

        assertThatThrownBy(manager::run)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("failed to establish bootstrap handshake");

        assertThat(manager.isOnline()).isFalse();
    }

    @Test
    @DisplayName("Should throw IllegalStateException when registration fails")
    void testFailedRegistrationThrowsException() {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setHeartbeatFilePath(tempDir.resolve("hb-3.alive").toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenThrow(
                new IllegalStateException("Registration rejected (HTTP 403)")
        );

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);

        assertThatThrownBy(manager::run)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Registration rejected");

        assertThat(manager.isOnline()).isFalse();
    }

    @Test
    @DisplayName("Should successfully poll, claim, acknowledge, and track active assignment")
    void testPollAndAcknowledgeAssignment() throws Exception {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setMaxConcurrency(2);
        properties.setPollEnabled(false); // test manual pollOnce invocation
        properties.setHeartbeatFilePath(tempDir.resolve("hb-4.alive").toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-1", "inc-123", "owk_sess_test_token",
                        Instant.now().plusSeconds(30), 5, "REGISTERED", Instant.now())
        );
        when(mockClient.hasActiveSession()).thenReturn(true);

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-1");
        pkg.setExecutionId("exec-1");
        pkg.setClaimGeneration(2L);
        pkg.setLeaseExpiresAt(Instant.now().plusSeconds(30));

        WorkerAssignmentPollResponse pollResp = new WorkerAssignmentPollResponse("ASSIGNED", pkg, 2, "Claimed");
        when(mockClient.pollAssignment(any())).thenReturn(pollResp);

        AssignmentAckResponse ackResp = new AssignmentAckResponse("assign-1", true, false, 2L, "RUNNING");
        when(mockClient.acknowledgeAssignment(Mockito.eq("assign-1"), any())).thenReturn(ackResp);

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);
        manager.run();

        assertThat(manager.getActiveConcurrency()).isEqualTo(0);
        assertThat(manager.getActiveAssignments()).isEmpty();

        WorkerAssignmentPollResponse result = manager.pollOnce();
        assertThat(result).isNotNull();
        assertThat(result.getStatus()).isEqualTo("ASSIGNED");

        assertThat(manager.getActiveConcurrency()).isEqualTo(1);
        assertThat(manager.getActiveAssignments()).containsKey("assign-1");

        WorkerLifecycleManager.ActiveAssignmentContext ctx = manager.getActiveAssignments().get("assign-1");
        assertThat(ctx.getAssignmentId()).isEqualTo("assign-1");
        assertThat(ctx.getExecutionId()).isEqualTo("exec-1");
        assertThat(ctx.getClaimGeneration()).isEqualTo(2L);

        // Test assignment heartbeat lease extension
        Instant newLease = Instant.now().plusSeconds(60);
        when(mockClient.sendAssignmentHeartbeat(Mockito.eq("assign-1"), any())).thenReturn(
                new AssignmentHeartbeatResponse("assign-1", true, false, false, null, newLease, 2L, "OK")
        );
        manager.performAssignmentHeartbeatTick();
        assertThat(ctx.getLeaseExpiresAt()).isEqualTo(newLease);
        assertThat(manager.getActiveConcurrency()).isEqualTo(1);

        // Test cancellation detection via assignment heartbeat
        when(mockClient.sendAssignmentHeartbeat(Mockito.eq("assign-1"), any())).thenReturn(
                new AssignmentHeartbeatResponse("assign-1", true, false, true, "User abort", newLease, 2L, "CANCELLED")
        );
        manager.performAssignmentHeartbeatTick();
        assertThat(manager.getActiveConcurrency()).isEqualTo(0);
        assertThat(manager.getActiveAssignments()).isEmpty();
    }

    @Test
    @DisplayName("Should release concurrency if assignment acknowledgment is fenced")
    void testAcknowledgeFencedReleasesSlot() throws Exception {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setPollEnabled(false);
        properties.setHeartbeatFilePath(tempDir.resolve("hb-5.alive").toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-1", "inc-123", "owk_sess_test_token",
                        Instant.now().plusSeconds(30), 5, "REGISTERED", Instant.now())
        );

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-2");
        pkg.setExecutionId("exec-2");
        pkg.setClaimGeneration(2L);

        when(mockClient.pollAssignment(any())).thenReturn(
                new WorkerAssignmentPollResponse("ASSIGNED", pkg, 2, "Claimed")
        );
        when(mockClient.acknowledgeAssignment(Mockito.eq("assign-2"), any())).thenReturn(
                new AssignmentAckResponse("assign-2", false, true, 3L, "Fenced")
        );

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);
        manager.run();

        WorkerAssignmentPollResponse result = manager.pollOnce();
        assertThat(result).isNotNull();
        // Concurrency rolled back
        assertThat(manager.getActiveConcurrency()).isEqualTo(0);
        assertThat(manager.getActiveAssignments()).isEmpty();
    }

    @Test
    @DisplayName("Should reject active assignment and decrement concurrency")
    void testRejectAssignment() throws Exception {
        WorkerProperties properties = new WorkerProperties();
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setPollEnabled(false);
        properties.setHeartbeatFilePath(tempDir.resolve("hb-6.alive").toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-1", 15L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-1", "inc-123", "owk_sess_test_token",
                        Instant.now().plusSeconds(30), 5, "REGISTERED", Instant.now())
        );

        ExecutionAssignmentPackage pkg = new ExecutionAssignmentPackage();
        pkg.setAssignmentId("assign-3");
        pkg.setExecutionId("exec-3");
        pkg.setClaimGeneration(1L);

        when(mockClient.pollAssignment(any())).thenReturn(
                new WorkerAssignmentPollResponse("ASSIGNED", pkg, 2, "Claimed")
        );
        when(mockClient.acknowledgeAssignment(Mockito.eq("assign-3"), any())).thenReturn(
                new AssignmentAckResponse("assign-3", true, false, 1L, "RUNNING")
        );
        when(mockClient.rejectAssignment(Mockito.eq("assign-3"), any())).thenReturn(
                new AssignmentRejectResponse("assign-3", true, true, "Requeued")
        );

        WorkerCapabilityDetector detector = new WorkerCapabilityDetector();
        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, detector);
        manager.run();

        manager.pollOnce();
        assertThat(manager.getActiveConcurrency()).isEqualTo(1);

        AssignmentRejectResponse rejectResp = manager.rejectAssignment("assign-3", "Browser crashed", true);
        assertThat(rejectResp).isNotNull();
        assertThat(rejectResp.isRejected()).isTrue();
        assertThat(manager.getActiveConcurrency()).isEqualTo(0);
        assertThat(manager.getActiveAssignments()).isEmpty();
        manager.initiateShutdown();
    }

    @Test
    @DisplayName("Should atomically write heartbeat file only after registration, refresh on ACK, and delete on shutdown")
    void testHeartbeatFileLifecycleOnSuccessAndShutdown(@TempDir Path tempDir) throws Exception {
        Path hbFile = tempDir.resolve("worker-heartbeat.alive");

        WorkerProperties properties = new WorkerProperties();
        properties.setWorkerId("worker-hb-test");
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setPollEnabled(false);
        properties.setHeartbeatFilePath(hbFile.toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-hb-test", 10L, Map.of())
        );
        when(mockClient.register(any())).thenReturn(
                new WorkerRegistrationResponse("worker-hb-test", "inc-hb-1", "owk_sess_hb",
                        Instant.now().plusSeconds(30), 60, "REGISTERED", Instant.now())
        );
        when(mockClient.hasActiveSession()).thenReturn(true);
        WorkerHeartbeatResponse hbResp = new WorkerHeartbeatResponse();
        hbResp.setWorkerId("worker-hb-test");
        hbResp.setWorkerIncarnationId("inc-hb-1");
        hbResp.setStatus("ACTIVE");
        hbResp.setAcknowledgedAt(Instant.now());
        hbResp.setSessionTokenExpiresAt(Instant.now().plusSeconds(30));
        hbResp.setDrainRequested(false);
        when(mockClient.sendHeartbeat(any())).thenReturn(hbResp);

        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, new WorkerCapabilityDetector());
        assertThat(hbFile).doesNotExist();

        manager.run();
        assertThat(hbFile).exists();
        String initialContent = Files.readString(hbFile);
        assertThat(initialContent).contains("worker-hb-test|" + manager.getWorkerIncarnationId() + "|");

        Thread.sleep(15);
        manager.performHeartbeatTick();
        String refreshedContent = Files.readString(hbFile);
        assertThat(refreshedContent).isNotEqualTo(initialContent);
        assertThat(refreshedContent).contains("worker-hb-test|");

        manager.initiateShutdown();
        assertThat(hbFile).doesNotExist();
    }

    @Test
    @DisplayName("Should not write heartbeat file on failed registration and remove it on unrecoverable session loss")
    void testHeartbeatFileFailureAndSessionLoss(@TempDir Path tempDir) throws Exception {
        Path hbFile = tempDir.resolve("worker-heartbeat-fail.alive");

        WorkerProperties properties = new WorkerProperties();
        properties.setWorkerId("worker-hb-fail");
        properties.setKeepAlive(false);
        properties.setBootstrapToken("owk_boot_test");
        properties.setPollEnabled(false);
        properties.setHeartbeatFilePath(hbFile.toString());

        WorkerControlPlaneClient mockClient = Mockito.mock(WorkerControlPlaneClient.class);
        when(mockClient.validateBootstrap()).thenReturn(
                HandshakeResult.success("0.1.0-SNAPSHOT", "worker-hb-fail", 10L, Map.of())
        );
        when(mockClient.register(any()))
                .thenReturn(new WorkerRegistrationResponse("worker-hb-fail", "inc-hb-2", "owk_sess_hb",
                        Instant.now().plusSeconds(30), 60, "REGISTERED", Instant.now()))
                .thenThrow(new IllegalStateException("Registration forbidden (403)"));
        when(mockClient.hasActiveSession()).thenReturn(true, true, false, false);
        when(mockClient.sendHeartbeat(any())).thenReturn(null);

        WorkerLifecycleManager manager = new WorkerLifecycleManager(properties, mockClient, new WorkerCapabilityDetector());
        manager.run();
        assertThat(hbFile).exists();
        String contentBeforeFailure = Files.readString(hbFile);

        // Transient heartbeat failure while session token still present -> file is NOT refreshed
        Thread.sleep(15);
        manager.performHeartbeatTick();
        assertThat(hbFile).exists();
        assertThat(Files.readString(hbFile)).isEqualTo(contentBeforeFailure);

        // Permanent session loss + failed re-registration -> heartbeat file removed immediately
        manager.performHeartbeatTick();
        assertThat(hbFile).doesNotExist();
    }
}
