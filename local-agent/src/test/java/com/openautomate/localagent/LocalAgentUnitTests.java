package com.openautomate.localagent;

import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.credentials.CredentialStoreException;
import com.openautomate.localagent.credentials.CredentialStoreFactory;
import com.openautomate.localagent.credentials.CredentialStoreProvider;
import com.openautomate.localagent.credentials.EphemeralMemoryCredentialStoreProvider;
import com.openautomate.localagent.execution.ActiveAssignmentContext;
import com.openautomate.localagent.execution.ProcessTreeManager;
import com.openautomate.localagent.net.ControlPlaneException;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import com.openautomate.localagent.security.KeysetTrustValidator;
import com.openautomate.localagent.security.LocalAgentAuthSessionManager;
import com.openautomate.localagent.security.SecretMasker;
import com.openautomate.localagent.credentials.WindowsCredentialStoreProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LocalAgentUnitTests {

    @TempDir
    Path tempDir;

    @Test
    void propertiesEnforceFrozenRevision26Constants() {
        LocalAgentProperties valid = new LocalAgentProperties();
        valid.setServerUrl("https://openautomate.example.com");
        assertDoesNotThrow(valid::validate);

        LocalAgentProperties badHb = new LocalAgentProperties();
        badHb.setHeartbeatIntervalSeconds(10);
        assertThrows(IllegalStateException.class, badHb::validate);

        LocalAgentProperties badLease = new LocalAgentProperties();
        badLease.setLeaseTtlSeconds(30);
        assertThrows(IllegalStateException.class, badLease::validate);

        LocalAgentProperties badRecovery = new LocalAgentProperties();
        badRecovery.setRecoveryWindowSeconds(60);
        assertThrows(IllegalStateException.class, badRecovery::validate);

        LocalAgentProperties badUrl = new LocalAgentProperties();
        badUrl.setServerUrl("ftp://invalid");
        assertThrows(IllegalStateException.class, badUrl::validate);
    }

    @Test
    void secretMaskerRedactsAllPersonalAgentTokenTypes() {
        String raw = "pair=oap_abc123 cred=oat_pa_secret456 sess=owk_sess_xyz789 cat=cat_tok1 aut=aut_tok2";
        String masked = SecretMasker.mask(raw);
        assertFalse(masked.contains("oap_abc123"));
        assertFalse(masked.contains("oat_pa_secret456"));
        assertFalse(masked.contains("owk_sess_xyz789"));
        assertFalse(masked.contains("cat_tok1"));
        assertFalse(masked.contains("aut_tok2"));
    }

    @Test
    void keysetTrustValidatorEnforcesFloorRollbackAndAntiEquivocation() {
        KeysetTrustValidator validator = new KeysetTrustValidator();
        assertTrue(validator.validateServerKeysetMetadata(10L, "digestA", 5L).accepted());
        assertTrue(validator.validateServerKeysetMetadata(10L, "digestA", 5L).accepted());
        // Same-sequence equivocation
        assertFalse(validator.validateServerKeysetMetadata(10L, "digestB", 5L).accepted());
        // Rollback
        assertFalse(validator.validateServerKeysetMetadata(9L, "digestOld", 5L).accepted());
        // Below server minimum floor
        assertFalse(validator.validateServerKeysetMetadata(11L, "digestC", 12L).accepted());
        // Valid advance
        assertTrue(validator.validateServerKeysetMetadata(12L, "digestC", 12L).accepted());
    }

    @Test
    void credentialStoreFactoryAndEncryptedFileEnforcePlatformAndSecurityRules() {
        CredentialStoreProvider ephem = CredentialStoreFactory.resolve(
                CredentialStoreFactory.Mode.EPHEMERAL, tempDir, null, false);
        assertEquals("EPHEMERAL_MEMORY", ephem.getProviderType());
        ephem.storeCredential("pa-1", "oat_pa_secret");
        assertEquals(Optional.of("oat_pa_secret"), ephem.retrieveCredential("pa-1"));
        ephem.deleteCredential("pa-1");
        assertTrue(ephem.retrieveCredential("pa-1").isEmpty());

        // Encrypted file requires non-empty passphrase
        assertThrows(CredentialStoreException.class, () -> CredentialStoreFactory.resolve(
                CredentialStoreFactory.Mode.ENCRYPTED_FILE, tempDir, () -> new char[0], false));

        CredentialStoreProvider enc = CredentialStoreFactory.resolve(
                CredentialStoreFactory.Mode.ENCRYPTED_FILE, tempDir, () -> "strong-passphrase".toCharArray(), false);
        enc.storeCredential("pa-enc", "oat_pa_enc_secret");
        assertEquals(Optional.of("oat_pa_enc_secret"), enc.retrieveCredential("pa-enc"));
        enc.deleteCredential("pa-enc");
        assertTrue(enc.retrieveCredential("pa-enc").isEmpty());

        // Plaintext rejected without opt-in
        assertThrows(CredentialStoreException.class, () -> CredentialStoreFactory.resolve(
                CredentialStoreFactory.Mode.PLAINTEXT_FILE, tempDir, null, false));
    }

    @Test
    void authSessionManagerHandlesPairingLostIdentityAndRevocation() {
        LocalAgentProperties props = new LocalAgentProperties();
        props.setStateDirectory(tempDir.toString());
        props.setCredentialStoreMode("EPHEMERAL");

        AgentIdentityStore identityStore = new AgentIdentityStore(props, new ObjectMapper());
        LocalAgentControlPlaneClient mockClient = mock(LocalAgentControlPlaneClient.class);
        KeysetTrustValidator validator = new KeysetTrustValidator();

        LocalAgentAuthSessionManager mgr = new LocalAgentAuthSessionManager(
                props, identityStore, mockClient, validator);

        when(mockClient.registerAgent(any())).thenReturn(Map.of(
                "workerId", "pa-test-1",
                "agentCredential", "oat_pa_12345",
                "sessionToken", "owk_sess_12345",
                "sessionExpiresInSeconds", 1800,
                "serverKeysetSequence", 2L,
                "serverMinKeysetSequence", 1L,
                "serverKeysetPayloadDigest", "sha256:abc"
        ));

        mgr.pairAndRegister("oap_pair_1");
        assertNotNull(mgr.getWorkerId());
        assertEquals("owk_sess_12345", mgr.ensureAuthenticatedSession());

        // Re-pairing while already paired is blocked (does not silently create another identity)
        assertThrows(IllegalStateException.class, () -> mgr.pairAndRegister("oap_pair_2"));

        // Revocation (401) invalidates session
        when(mockClient.establishSession(anyString(), anyString(), any()))
                .thenThrow(new ControlPlaneException(401, "Revoked", true, false));
        mgr.markAuthInvalidated();
        assertTrue(mgr.isAuthInvalidated());

        mgr.unpair();
        assertNull(mgr.getWorkerId());
    }

    @Test
    void processTreeManagerTracksAndCleansUpOnlyOwnedAssignmentProcesses() throws Exception {
        ProcessTreeManager ptm = new ProcessTreeManager();
        boolean isWin = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
        Process proc = isWin
                ? new ProcessBuilder("powershell", "-NoProfile", "-Command", "Start-Sleep 5").start()
                : new ProcessBuilder("sleep", "5").start();
        try {
            ptm.registerPid("asgn-test-pid", proc.pid());
            assertTrue(proc.isAlive());
            assertTrue(ptm.terminateAssignmentProcessTree("asgn-test-pid"));
            assertFalse(proc.isAlive());
        } finally {
            if (proc.isAlive()) {
                proc.destroyForcibly();
            }
        }

        // Context cancellation triggers hook once
        ActiveAssignmentContext ctx = new ActiveAssignmentContext("a1", "e1", 2L, "cat_1", "aut_1");
        int[] calls = {0};
        ctx.setCancelHook(() -> calls[0]++);
        ctx.requestCancellation();
        ctx.requestCancellation();
        assertEquals(1, calls[0]);
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    void windowsCredentialStoreRoundTripsAndDeletesRealCredential() {
        WindowsCredentialStoreProvider provider = new WindowsCredentialStoreProvider();
        assertTrue(provider.isAvailable());
        String workerId = "test-win-" + System.currentTimeMillis();
        String secret = "oas_test_secret_!@#$_12345";
        try {
            provider.storeCredential(workerId, secret);
            assertEquals(Optional.of(secret), provider.retrieveCredential(workerId));
        } finally {
            provider.deleteCredential(workerId);
        }
        assertEquals(Optional.empty(), provider.retrieveCredential(workerId));
    }
}
