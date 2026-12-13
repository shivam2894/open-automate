package com.openautomate.localagent.credentials;

import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Safe default for headless Linux environments lacking Secret Service.
 * Holds credentials in memory only; never persists plaintext to disk.
 */
public class EphemeralMemoryCredentialStoreProvider implements CredentialStoreProvider {

    private final ConcurrentHashMap<String, char[]> store = new ConcurrentHashMap<>();

    @Override
    public String getProviderType() {
        return "EPHEMERAL_MEMORY";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public void storeCredential(String workerId, String credential) {
        if (workerId == null || workerId.isBlank() || credential == null || credential.isBlank()) {
            throw new IllegalArgumentException("workerId and credential must be non-blank");
        }
        char[] prev = store.put(workerId.trim(), credential.toCharArray());
        if (prev != null) {
            Arrays.fill(prev, '\0');
        }
    }

    @Override
    public Optional<String> retrieveCredential(String workerId) {
        if (workerId == null || workerId.isBlank()) {
            return Optional.empty();
        }
        char[] val = store.get(workerId.trim());
        return val != null ? Optional.of(new String(val)) : Optional.empty();
    }

    @Override
    public void deleteCredential(String workerId) {
        if (workerId == null || workerId.isBlank()) {
            return;
        }
        char[] removed = store.remove(workerId.trim());
        if (removed != null) {
            Arrays.fill(removed, '\0');
        }
    }
}
