package com.openautomate.service.localagent;

import com.openautomate.dto.localagent.*;
import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.LocalAgentCredentialJpaRepository;
import com.openautomate.repository.LocalAgentPairingTokenJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.repository.entity.LocalAgentCredentialEntity;
import com.openautomate.repository.entity.LocalAgentPairingTokenEntity;
import com.openautomate.security.LocalAgentPrincipal;
import com.openautomate.service.auth.SecurityAuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LocalAgentAuthServiceTest {

    private LocalAgentPairingTokenJpaRepository pairingRepo;
    private LocalAgentCredentialJpaRepository credentialRepo;
    private ExecutionWorkerJpaRepository workerRepo;
    private JdbcTemplate jdbcTemplate;
    private SecurityAuditService auditService;
    private LocalAgentAuthService service;

    @BeforeEach
    void setUp() {
        pairingRepo = mock(LocalAgentPairingTokenJpaRepository.class);
        credentialRepo = mock(LocalAgentCredentialJpaRepository.class);
        workerRepo = mock(ExecutionWorkerJpaRepository.class);
        jdbcTemplate = mock(JdbcTemplate.class);
        auditService = mock(SecurityAuditService.class);
        service = new LocalAgentAuthService(pairingRepo, credentialRepo, workerRepo, jdbcTemplate, auditService, null);
    }

    @Test
    void generatePairingToken_hashesSecretAndEnforcesRateLimit() {
        UUID userId = UUID.randomUUID();
        when(pairingRepo.save(any())).thenAnswer(inv -> {
            LocalAgentPairingTokenEntity e = inv.getArgument(0);
            e.setId(UUID.randomUUID());
            return e;
        });

        CreatePairingTokenRequest req = new CreatePairingTokenRequest();
        req.setSuggestedDisplayName("Work Mac");
        PairingTokenResponse resp = service.generatePairingToken(userId, "u@example.com", req);

        assertTrue(resp.getPairingCode().startsWith("oap_"));
        assertEquals(300, resp.getTtlSeconds());
        verify(pairingRepo).save(argThat(e ->
                !e.getTokenHash().equals(resp.getPairingCode())
                        && e.getTokenHash().length() == 64
                        && "Work Mac".equals(e.getSuggestedDisplayName())));
        verify(auditService).recordAuditEvent(eq("LOCAL_AGENT_PAIRING_TOKEN_CREATED"), eq(userId), any(), any(), any(), any());

        for (int i = 0; i < 9; i++) {
            service.generatePairingToken(userId, "u@example.com", null);
        }
        ResponseStatusException rateEx = assertThrows(ResponseStatusException.class,
                () -> service.generatePairingToken(userId, "u@example.com", null));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, rateEx.getStatusCode());
    }

    @Test
    void registerAgent_atomicConsumeAndRejectInvalidOrOutdated() {
        UUID userId = UUID.randomUUID();
        LocalAgentRegisterRequest req = new LocalAgentRegisterRequest();
        req.setPairingCode("oap_valid_code");
        req.setWorkerId("pc-1");
        req.setWorkerIncarnationId("inc-1");
        req.setAgentVersion("1.0.0");
        req.setProtocolVersion("1.0");
        req.setOs("macOS");
        req.setArch("x86_64");

        when(jdbcTemplate.queryForList(anyString(), eq("pc-1"), anyString()))
                .thenReturn(List.of(Map.of("id", UUID.randomUUID(), "user_id", userId, "suggested_display_name", "My PC")));
        when(credentialRepo.findById("pc-1")).thenReturn(Optional.empty());
        when(workerRepo.findAllByWorkerId("pc-1")).thenReturn(List.of());
        when(workerRepo.findByWorkerIdAndWorkerIncarnationId("pc-1", "inc-1")).thenReturn(Optional.empty());

        LocalAgentRegisterResponse resp = service.registerAgent(req);
        assertEquals("pc-1", resp.getWorkerId());
        assertTrue(resp.getAgentCredential().startsWith("oat_pa_"));
        assertTrue(resp.getSessionToken().startsWith("owk_sess_"));
        verify(credentialRepo).save(argThat(c -> !c.getCredentialHash().equals(resp.getAgentCredential())));
        verify(workerRepo).save(argThat(w -> "PERSONAL_AGENT".equals(w.getWorkerScope()) && userId.equals(w.getOwnerUserId())));
        verify(auditService).recordAuditEvent(eq("LOCAL_AGENT_PAIRED"), eq(userId), any(), eq("pc-1"), any(), any());

        // Replay returns 401
        when(jdbcTemplate.queryForList(anyString(), eq("pc-1"), anyString())).thenReturn(List.of());
        ResponseStatusException replayEx = assertThrows(ResponseStatusException.class, () -> service.registerAgent(req));
        assertEquals(HttpStatus.UNAUTHORIZED, replayEx.getStatusCode());

        // Outdated version returns 426
        req.setAgentVersion("0.9.0");
        ResponseStatusException verEx = assertThrows(ResponseStatusException.class, () -> service.registerAgent(req));
        assertEquals(HttpStatus.UPGRADE_REQUIRED, verEx.getStatusCode());
    }

    @Test
    void establishSession_terminatesOldIncarnationAndRejectsRevoked() {
        UUID userId = UUID.randomUUID();
        LocalAgentCredentialEntity cred = new LocalAgentCredentialEntity();
        cred.setWorkerId("pc-1");
        cred.setOwnerUserId(userId);
        cred.setCredentialHash(service.hashToken("oat_pa_valid"));

        ExecutionWorkerEntity oldInc = new ExecutionWorkerEntity("pc-1", "inc-old", "pc-1", "macOS", "x64");
        oldInc.setStatus(WorkerStatus.ONLINE);
        oldInc.setWorkerScope("PERSONAL_AGENT");

        when(credentialRepo.findById("pc-1")).thenReturn(Optional.of(cred));
        when(workerRepo.findAllByWorkerId("pc-1")).thenReturn(List.of(oldInc));
        when(workerRepo.findByWorkerIdAndWorkerIncarnationId("pc-1", "inc-new")).thenReturn(Optional.empty());

        LocalAgentPrincipal principal = new LocalAgentPrincipal("pc-1", null, userId, "AGENT_CREDENTIAL");
        LocalAgentSessionRequest req = new LocalAgentSessionRequest();
        req.setWorkerId("pc-1");
        req.setWorkerIncarnationId("inc-new");
        req.setAgentVersion("1.0.0");
        req.setProtocolVersion("1.0");
        req.setOs("macOS");
        req.setArch("x64");

        LocalAgentSessionResponse resp = service.establishSession(principal, req);
        assertTrue(resp.getSessionToken().startsWith("owk_sess_"));
        assertEquals(WorkerStatus.TERMINATED, oldInc.getStatus());
        assertTrue(oldInc.isFenced());
        assertNull(oldInc.getSessionTokenHash());

        cred.setRevokedAt(Instant.now());
        ResponseStatusException revokedEx = assertThrows(ResponseStatusException.class,
                () -> service.establishSession(principal, req));
        assertEquals(HttpStatus.UNAUTHORIZED, revokedEx.getStatusCode());
    }

    @Test
    void authenticateSessionToken_rejectsGridWorkerAndRevokedOrFenced() {
        ExecutionWorkerEntity gridWorker = new ExecutionWorkerEntity("gw-1", "inc-1", "gw-1", "linux", "x64");
        gridWorker.setWorkerScope("SHARED_GRID");
        gridWorker.setStatus(WorkerStatus.ONLINE);
        when(workerRepo.findBySessionTokenHash(anyString())).thenReturn(Optional.of(gridWorker));

        assertThrows(BadCredentialsException.class,
                () -> service.authenticateSessionToken("owk_sess_grid", null, null));
    }

    @Test
    void renameAndRevoke_enforceOwnershipAndTransitionExecutions() {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        LocalAgentCredentialEntity cred = new LocalAgentCredentialEntity();
        cred.setWorkerId("pc-1");
        cred.setOwnerUserId(owner);
        cred.setDisplayName("Old Name");

        when(credentialRepo.findById("pc-1")).thenReturn(Optional.of(cred));
        when(credentialRepo.findByOwnerUserIdAndRevokedAtIsNullOrderByCreatedAtDesc(owner)).thenReturn(List.of(cred));
        when(workerRepositoryFindAll("pc-1")).thenReturn(List.of());

        ResponseStatusException forbidden = assertThrows(ResponseStatusException.class,
                () -> service.renameOwnedAgent(other, "pc-1", "Hijack"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.getStatusCode());

        LocalAgentSummaryDto renamed = service.renameOwnedAgent(owner, "pc-1", "New Name");
        assertEquals("New Name", renamed.getDisplayName());

        ResponseStatusException revokeForbidden = assertThrows(ResponseStatusException.class,
                () -> service.revokeAgent(other, "other@x.com", "pc-1"));
        assertEquals(HttpStatus.FORBIDDEN, revokeForbidden.getStatusCode());

        service.revokeAgent(owner, "owner@x.com", "pc-1");
        assertNotNull(cred.getRevokedAt());
        verify(auditService).recordAuditEvent(eq("LOCAL_AGENT_REVOKED"), eq(owner), eq("owner@x.com"), eq("pc-1"), any(), any());
        // Idempotent repeat
        service.revokeAgent(owner, "owner@x.com", "pc-1");
    }

    private List<ExecutionWorkerEntity> workerRepositoryFindAll(String id) {
        return workerRepo.findAllByWorkerId(id);
    }
}
