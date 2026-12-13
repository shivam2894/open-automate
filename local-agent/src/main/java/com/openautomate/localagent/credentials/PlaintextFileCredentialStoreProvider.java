package com.openautomate.localagent.credentials;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Explicit opt-in plaintext credential store (--allow-plaintext-credentials).
 * Never selected automatically; enforces 0600 permissions where POSIX is supported.
 */
public class PlaintextFileCredentialStoreProvider implements CredentialStoreProvider {

    private static final Logger log = LoggerFactory.getLogger(PlaintextFileCredentialStoreProvider.class);
    private final Path directory;
    private final boolean explicitOptIn;

    public PlaintextFileCredentialStoreProvider(Path directory, boolean explicitOptIn) {
        this.directory = directory;
        this.explicitOptIn = explicitOptIn;
    }

    @Override
    public String getProviderType() {
        return "PLAINTEXT_FILE";
    }

    @Override
    public boolean isAvailable() {
        return explicitOptIn;
    }

    @Override
    public void storeCredential(String workerId, String credential) {
        if (!explicitOptIn) {
            throw new CredentialStoreException("Plaintext credential storage requires explicit --allow-plaintext-credentials opt-in");
        }
        log.warn("Storing Local Agent credential in plaintext file due to explicit --allow-plaintext-credentials opt-in");
        try {
            Files.createDirectories(directory);
            Path path = fileFor(workerId);
            Files.writeString(path, credential, StandardCharsets.UTF_8);
            try {
                Set<PosixFilePermission> perms = EnumSet.of(
                        PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE);
                Files.setPosixFilePermissions(path, perms);
            } catch (UnsupportedOperationException ignored) {
            }
        } catch (IOException ex) {
            throw new CredentialStoreException("Failed to write plaintext credential file", ex);
        }
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        if (!explicitOptIn) {
            return Optional.empty();
        }
        Path path = fileFor(workerId);
        if (!Files.exists(path)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Files.readString(path, StandardCharsets.UTF_8).trim());
        } catch (IOException ex) {
            throw new CredentialStoreException("Failed to read plaintext credential file", ex);
        }
    }

    @Override
    public void deleteCredential(String workerId) {
        try {
            Files.deleteIfExists(fileFor(workerId));
        } catch (IOException ex) {
            throw new CredentialStoreException("Failed to delete plaintext credential file", ex);
        }
    }

    private Path fileFor(String workerId) {
        return directory.resolve(workerId.replaceAll("[^a-zA-Z0-9._-]", "_") + ".cred");
    }
}
