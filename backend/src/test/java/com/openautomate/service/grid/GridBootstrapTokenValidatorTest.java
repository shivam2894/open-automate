package com.openautomate.service.grid;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.security.GridWorkerPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GridBootstrapTokenValidatorTest {

    private OpenAutomateProperties properties;
    private GridBootstrapTokenValidator validator;

    @BeforeEach
    void setUp() {
        properties = new OpenAutomateProperties();
        properties.getGrid().setEnabled(true);
        properties.getGrid().setBootstrapToken("owk_boot_test12345678_secretValue9876543210abcdef");
        validator = new GridBootstrapTokenValidator(properties);
    }

    @Test
    @DisplayName("Should authenticate successfully with exact matching bootstrap token")
    void testAuthenticateSuccess() {
        Authentication auth = validator.authenticateBootstrapToken(
                "owk_boot_test12345678_secretValue9876543210abcdef",
                "worker-test-01"
        );

        assertThat(auth).isNotNull();
        assertThat(auth.isAuthenticated()).isTrue();
        assertThat(auth.getPrincipal()).isInstanceOf(GridWorkerPrincipal.class);
        GridWorkerPrincipal principal = (GridWorkerPrincipal) auth.getPrincipal();
        assertThat(principal.getWorkerId()).isEqualTo("worker-test-01");
        assertThat(principal.getTokenType()).isEqualTo("BOOTSTRAP");
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly("ROLE_GRID_WORKER");
    }

    @Test
    @DisplayName("Should fallback to default worker ID when X-Worker-Id header is null or blank")
    void testAuthenticateFallbackWorkerId() {
        Authentication auth = validator.authenticateBootstrapToken(
                "owk_boot_test12345678_secretValue9876543210abcdef",
                "   "
        );

        GridWorkerPrincipal principal = (GridWorkerPrincipal) auth.getPrincipal();
        assertThat(principal.getWorkerId()).isEqualTo("grid-worker");
    }

    @Test
    @DisplayName("Should reject mismatched bootstrap token with BadCredentialsException")
    void testAuthenticateMismatchedToken() {
        assertThatThrownBy(() -> validator.authenticateBootstrapToken(
                "owk_boot_invalid_token_1234567890abcdef",
                "worker-test-01"
        ))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("Worker bootstrap token verification failed");
    }

    @Test
    @DisplayName("Should reject null or blank token with BadCredentialsException")
    void testAuthenticateBlankToken() {
        assertThatThrownBy(() -> validator.authenticateBootstrapToken(
                "",
                "worker-test-01"
        ))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("Worker bootstrap token is missing");

        assertThatThrownBy(() -> validator.authenticateBootstrapToken(
                null,
                "worker-test-01"
        ))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("Worker bootstrap token is missing");
    }

    @Test
    @DisplayName("Should reject when grid subsystem is disabled with AccessDeniedException")
    void testGridDisabled() {
        properties.getGrid().setEnabled(false);

        assertThatThrownBy(() -> validator.authenticateBootstrapToken(
                "owk_boot_test12345678_secretValue9876543210abcdef",
                "worker-test-01"
        ))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("Distributed Grid subsystem is disabled");
    }

    @Test
    @DisplayName("Should reject when no bootstrap token is configured on Control Plane")
    void testNoBootstrapTokenConfigured() {
        properties.getGrid().setBootstrapToken("");

        assertThatThrownBy(() -> validator.authenticateBootstrapToken(
                "owk_boot_test12345678_secretValue9876543210abcdef",
                "worker-test-01"
        ))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessageContaining("Control Plane has no active grid bootstrap token configured");
    }
}

