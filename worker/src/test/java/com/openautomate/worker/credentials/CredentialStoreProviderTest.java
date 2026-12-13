package com.openautomate.worker.credentials;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CredentialStoreProviderTest {

    @Test
    void ephemeralMemoryProvider_storesRetrievesReplacesAndDeletes() {
        EphemeralMemoryCredentialStoreProvider provider = new EphemeralMemoryCredentialStoreProvider();
        assertEquals("EPHEMERAL_MEMORY", provider.getProviderType());
        assertTrue(provider.isAvailable());

        provider.storeCredential("w1", "oat_pa_secret_1");
        assertEquals(Optional.of("oat_pa_secret_1"), provider.retrieveCredential("w1"));

        provider.storeCredential("w1", "oat_pa_secret_2");
        assertEquals(Optional.of("oat_pa_secret_2"), provider.retrieveCredential("w1"));

        provider.deleteCredential("w1");
        assertEquals(Optional.empty(), provider.retrieveCredential("w1"));
    }

    @Test
    void encryptedFileProvider_encryptsWithoutPersistingPassphrase(@TempDir Path tempDir) throws Exception {
        char[] pass = "super-secret-passphrase".toCharArray();
        EncryptedFileCredentialStoreProvider provider =
                new EncryptedFileCredentialStoreProvider(tempDir, () -> pass);
        assertEquals("ENCRYPTED_FILE", provider.getProviderType());
        assertTrue(provider.isAvailable());

        provider.storeCredential("w-enc", "oat_pa_encrypted_val");
        Path encFile = tempDir.resolve("w-enc.cred.enc");
        assertTrue(Files.exists(encFile));
        String rawText = new String(Files.readAllBytes(encFile));
        assertFalse(rawText.contains("oat_pa_encrypted_val"));
        assertFalse(rawText.contains("super-secret-passphrase"));

        assertEquals(Optional.of("oat_pa_encrypted_val"), provider.retrieveCredential("w-enc"));

        EncryptedFileCredentialStoreProvider wrongPass =
                new EncryptedFileCredentialStoreProvider(tempDir, () -> "wrong".toCharArray());
        assertThrows(CredentialStoreException.class, () -> wrongPass.retrieveCredential("w-enc"));

        provider.deleteCredential("w-enc");
        assertFalse(Files.exists(encFile));
    }

    @Test
    void plaintextProvider_refusesWithoutExplicitOptIn(@TempDir Path tempDir) {
        PlaintextFileCredentialStoreProvider disabled =
                new PlaintextFileCredentialStoreProvider(tempDir, false);
        assertFalse(disabled.isAvailable());
        assertThrows(CredentialStoreException.class,
                () -> disabled.storeCredential("w-plain", "oat_pa_123"));

        PlaintextFileCredentialStoreProvider enabled =
                new PlaintextFileCredentialStoreProvider(tempDir, true);
        assertTrue(enabled.isAvailable());
        enabled.storeCredential("w-plain", "oat_pa_123");
        assertEquals(Optional.of("oat_pa_123"), enabled.retrieveCredential("w-plain"));
        enabled.deleteCredential("w-plain");
        assertEquals(Optional.empty(), enabled.retrieveCredential("w-plain"));
    }

    @Test
    void linuxSecretService_unavailableWithoutDbus() {
        LinuxSecretServiceCredentialStoreProvider noDbus =
                new LinuxSecretServiceCredentialStoreProvider(key -> null);
        assertFalse(noDbus.isAvailable());
        assertThrows(CredentialStoreException.class, () -> noDbus.storeCredential("w1", "secret"));
    }

    @Test
    void factory_headlessLinuxDefaultsToEphemeral_andFailsOnUnavailableMacWin(@TempDir Path tempDir) {
        CredentialStoreProvider unavailable = mock(CredentialStoreProvider.class);
        when(unavailable.isAvailable()).thenReturn(false);

        CredentialStoreProvider linuxHeadless = CredentialStoreFactory.resolveForOs(
                "Linux", CredentialStoreFactory.Mode.AUTO,
                unavailable, unavailable, unavailable, tempDir, null, false);
        assertEquals("EPHEMERAL_MEMORY", linuxHeadless.getProviderType());

        assertThrows(CredentialStoreException.class, () -> CredentialStoreFactory.resolveForOs(
                "Mac OS X", CredentialStoreFactory.Mode.AUTO,
                unavailable, unavailable, unavailable, tempDir, null, false));

        assertThrows(CredentialStoreException.class, () -> CredentialStoreFactory.resolveForOs(
                "Windows 11", CredentialStoreFactory.Mode.AUTO,
                unavailable, unavailable, unavailable, tempDir, null, false));
    }

    @Test
    void macOsKeychain_storeRetrieveDelete_whenRunningOnMacOs() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("mac")) {
            return;
        }
        MacOsKeychainCredentialStoreProvider mac = new MacOsKeychainCredentialStoreProvider();
        assertTrue(mac.isAvailable());
        String testWorker = "openautomate-phase2-unit-test";
        try {
            mac.storeCredential(testWorker, "oat_pa_unit_test_secret");
            assertEquals(Optional.of("oat_pa_unit_test_secret"), mac.retrieveCredential(testWorker));
        } finally {
            mac.deleteCredential(testWorker);
        }
        assertEquals(Optional.empty(), mac.retrieveCredential(testWorker));
    }
}
