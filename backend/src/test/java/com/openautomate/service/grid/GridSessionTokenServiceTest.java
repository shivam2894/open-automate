package com.openautomate.service.grid;

import com.openautomate.model.grid.WorkerStatus;
import com.openautomate.repository.ExecutionWorkerJpaRepository;
import com.openautomate.repository.entity.ExecutionWorkerEntity;
import com.openautomate.security.GridWorkerPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

class GridSessionTokenServiceTest {

    private ExecutionWorkerJpaRepository workerRepository;
    private GridSessionTokenService sessionTokenService;

    @BeforeEach
    void setUp() {
        workerRepository = Mockito.mock(ExecutionWorkerJpaRepository.class);
        sessionTokenService = new GridSessionTokenService(workerRepository);
    }

    @Test
    @DisplayName("Should generate random session token matching format owk_sess_<keyId>_<secret>")
    void testGenerateSessionToken() {
        String token = sessionTokenService.generateSessionToken();
        assertThat(token).isNotBlank();
        assertThat(token).startsWith("owk_sess_");
        assertThat(token.length()).isGreaterThanOrEqualTo(40);

        String hash = sessionTokenService.hashToken(token);
        assertThat(hash).isNotBlank();
        assertThat(hash).hasSize(64); // SHA-256 hex
    }

    @Test
    @DisplayName("Should successfully authenticate valid session token")
    void testAuthenticateValidSessionToken() {
        String rawToken = "owk_sess_abc123_xyz789";
        String tokenHash = sessionTokenService.hashToken(rawToken);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash(tokenHash);
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(30));

        when(workerRepository.findBySessionTokenHash(tokenHash)).thenReturn(Optional.of(worker));

        Authentication auth = sessionTokenService.authenticateSessionToken(rawToken, "worker-1");
        assertThat(auth).isNotNull();
        assertThat(auth.isAuthenticated()).isTrue();
        assertThat(auth.getPrincipal()).isInstanceOf(GridWorkerPrincipal.class);

        GridWorkerPrincipal principal = (GridWorkerPrincipal) auth.getPrincipal();
        assertThat(principal.getWorkerId()).isEqualTo("worker-1");
        assertThat(principal.getWorkerIncarnationId()).isEqualTo("inc-1");
        assertThat(principal.getTokenType()).isEqualTo("SESSION");
    }

    @Test
    @DisplayName("Should reject expired session token")
    void testAuthenticateExpiredSessionToken() {
        String rawToken = "owk_sess_expired_token";
        String tokenHash = sessionTokenService.hashToken(rawToken);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash(tokenHash);
        worker.setSessionTokenExpiresAt(Instant.now().minusSeconds(5));

        when(workerRepository.findBySessionTokenHash(tokenHash)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> sessionTokenService.authenticateSessionToken(rawToken, "worker-1"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("expired");
    }

    @Test
    @DisplayName("Should reject terminated worker session")
    void testAuthenticateTerminatedWorkerSession() {
        String rawToken = "owk_sess_terminated_token";
        String tokenHash = sessionTokenService.hashToken(rawToken);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.TERMINATED);
        worker.setSessionTokenHash(tokenHash);

        when(workerRepository.findBySessionTokenHash(tokenHash)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> sessionTokenService.authenticateSessionToken(rawToken, "worker-1"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("terminated");
    }

    @Test
    @DisplayName("Should reject token when header workerId mismatches authenticated entity")
    void testAuthenticateMismatchedWorkerIdHeader() {
        String rawToken = "owk_sess_mismatched_token";
        String tokenHash = sessionTokenService.hashToken(rawToken);

        ExecutionWorkerEntity worker = new ExecutionWorkerEntity("worker-1", "inc-1", "host-1", "LINUX", "x86_64");
        worker.setStatus(WorkerStatus.ONLINE);
        worker.setSessionTokenHash(tokenHash);
        worker.setSessionTokenExpiresAt(Instant.now().plusSeconds(30));

        when(workerRepository.findBySessionTokenHash(tokenHash)).thenReturn(Optional.of(worker));

        assertThatThrownBy(() -> sessionTokenService.authenticateSessionToken(rawToken, "worker-2"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("X-Worker-Id header does not match");
    }
}

