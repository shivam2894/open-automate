package com.openautomate.localagent.credentials;

import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Selects the appropriate CredentialStoreProvider for the host OS and explicit CLI flags.
 * Headless Linux defaults to EphemeralMemoryCredentialStoreProvider (never silent plaintext).
 */
public class CredentialStoreFactory {

    public enum Mode {
        AUTO,
        EPHEMERAL,
        ENCRYPTED_FILE,
        PLAINTEXT_FILE
    }

    public static CredentialStoreProvider resolve(
            Mode mode,
            Path fallbackDirectory,
            Supplier<char[]> passphraseSupplier,
            boolean allowPlaintextOptIn) {
        return resolveForOs(
                System.getProperty("os.name", ""),
                mode,
                new MacOsKeychainCredentialStoreProvider(),
                new WindowsCredentialStoreProvider(),
                new LinuxSecretServiceCredentialStoreProvider(),
                fallbackDirectory,
                passphraseSupplier,
                allowPlaintextOptIn);
    }

    static CredentialStoreProvider resolveForOs(
            String osName,
            Mode mode,
            CredentialStoreProvider macProvider,
            CredentialStoreProvider winProvider,
            CredentialStoreProvider linuxSecretProvider,
            Path fallbackDirectory,
            Supplier<char[]> passphraseSupplier,
            boolean allowPlaintextOptIn) {

        Mode effective = mode != null ? mode : Mode.AUTO;
        if (effective == Mode.EPHEMERAL) {
            return new EphemeralMemoryCredentialStoreProvider();
        }
        if (effective == Mode.ENCRYPTED_FILE) {
            EncryptedFileCredentialStoreProvider p = new EncryptedFileCredentialStoreProvider(fallbackDirectory, passphraseSupplier);
            if (!p.isAvailable()) {
                throw new CredentialStoreException("encrypted-file mode requires a non-empty passphrase");
            }
            return p;
        }
        if (effective == Mode.PLAINTEXT_FILE) {
            PlaintextFileCredentialStoreProvider p = new PlaintextFileCredentialStoreProvider(fallbackDirectory, allowPlaintextOptIn);
            if (!p.isAvailable()) {
                throw new CredentialStoreException("plaintext-file mode requires explicit --allow-plaintext-credentials");
            }
            return p;
        }

        String os = osName != null ? osName.toLowerCase(Locale.ROOT) : "";
        if (os.contains("mac")) {
            if (macProvider.isAvailable()) {
                return macProvider;
            }
            throw new CredentialStoreException("macOS Keychain unavailable");
        }
        if (os.contains("win")) {
            if (winProvider.isAvailable()) {
                return winProvider;
            }
            throw new CredentialStoreException("Windows Credential Manager unavailable");
        }
        if (os.contains("linux")) {
            if (linuxSecretProvider.isAvailable()) {
                return linuxSecretProvider;
            }
            return new EphemeralMemoryCredentialStoreProvider();
        }
        return new EphemeralMemoryCredentialStoreProvider();
    }
}
