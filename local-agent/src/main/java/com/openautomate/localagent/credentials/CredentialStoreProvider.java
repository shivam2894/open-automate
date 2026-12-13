package com.openautomate.localagent.credentials;

import java.util.Optional;

/**
 * Abstraction for storing and retrieving the long-lived Personal Agent credential (oat_pa_...).
 * Implementations must never expose raw credentials in logs, exception messages, or toString().
 */
public interface CredentialStoreProvider {

    String getProviderType();

    boolean isAvailable();

    void storeCredential(String workerId, String credential);

    Optional<String> retrieveCredential(String workerId);

    void deleteCredential(String workerId);
}
