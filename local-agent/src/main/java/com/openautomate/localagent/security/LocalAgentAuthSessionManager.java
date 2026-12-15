package com.openautomate.localagent.security;

import com.openautomate.localagent.config.AgentIdentityStore;
import com.openautomate.localagent.config.LocalAgentProperties;
import com.openautomate.localagent.credentials.CredentialStoreFactory;
import com.openautomate.localagent.credentials.CredentialStoreProvider;
import com.openautomate.localagent.execution.BrowserProvisioningService;
import com.openautomate.localagent.net.ControlPlaneException;
import com.openautomate.localagent.net.LocalAgentControlPlaneClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Manages Personal Agent pairing, CredentialStore persistence, incarnation identity,
 * and short-lived session establishment/renewal.
 */
@Component
public class LocalAgentAuthSessionManager {

    private static final Logger log = LoggerFactory.getLogger(LocalAgentAuthSessionManager.class);

    private final LocalAgentProperties properties;
    private final AgentIdentityStore identityStore;
    private final LocalAgentControlPlaneClient client;
    private final KeysetTrustValidator keysetValidator;
    private final BrowserProvisioningService browserProvisioningService;
    private final Clock clock;

    private final String incarnationId = UUID.randomUUID().toString();
    private final AtomicBoolean authInvalidated = new AtomicBoolean(false);

    private volatile CredentialStoreProvider credentialStore;
    private volatile String workerId;
    private volatile String sessionToken;
    private volatile Instant sessionExpiresAt;

    public LocalAgentAuthSessionManager(
            LocalAgentProperties properties,
            AgentIdentityStore identityStore,
            LocalAgentControlPlaneClient client,
            KeysetTrustValidator keysetValidator) {
        this(properties, identityStore, client, keysetValidator, new BrowserProvisioningService(properties));
    }

    @Autowired
    public LocalAgentAuthSessionManager(
            LocalAgentProperties properties,
            AgentIdentityStore identityStore,
            LocalAgentControlPlaneClient client,
            KeysetTrustValidator keysetValidator,
            BrowserProvisioningService browserProvisioningService) {
        this.properties = properties;
        this.identityStore = identityStore;
        this.client = client;
        this.keysetValidator = keysetValidator;
        this.browserProvisioningService = browserProvisioningService != null
                ? browserProvisioningService
                : new BrowserProvisioningService(properties);
        this.clock = Clock.systemUTC();
    }

    public CredentialStoreProvider getCredentialStore() {
        if (credentialStore == null) {
            synchronized (this) {
                if (credentialStore == null) {
                    CredentialStoreFactory.Mode mode = parseStoreMode(properties.getCredentialStoreMode());
                    char[] pass = properties.getEncryptedStorePassphrase() != null
                            ? properties.getEncryptedStorePassphrase().toCharArray()
                            : null;
                    credentialStore = CredentialStoreFactory.resolve(
                            mode,
                            properties.resolveStateDirectory(),
                            () -> pass,
                            false);
                }
            }
        }
        return credentialStore;
    }

    public void pairAndRegister(String pairingCode) {
        if (pairingCode == null || pairingCode.isBlank()) {
            throw new IllegalArgumentException("Pairing token must not be blank");
        }
        Optional<AgentIdentityStore.AgentIdentityRecord> existing = identityStore.load();
        if (existing.isPresent()) {
            String existingId = existing.get().getWorkerId();
            if (getCredentialStore().retrieveCredential(existingId).isPresent()) {
                throw new IllegalStateException(
                        "Agent is already paired as workerId=" + existingId
                                + ". Unpair or revoke the existing agent before re-pairing.");
            }
            throw new IllegalStateException(
                    "Found existing agent identity workerId=" + existingId
                            + " without stored credential (possible interrupted registration). "
                            + "Do not silently generate a new identity; run 'unpair' or revoke in the web UI first.");
        }

        String newWorkerId = "pa-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String host = resolveHostname();
        String displayName = (properties.getAgentName() != null && !properties.getAgentName().isBlank())
                ? properties.getAgentName().trim()
                : host;

        Map<String, Object> req = new LinkedHashMap<>();
        req.put("pairingCode", pairingCode.trim());
        req.put("workerId", newWorkerId);
        req.put("workerIncarnationId", incarnationId);
        req.put("agentVersion", properties.getAgentVersion());
        req.put("protocolVersion", properties.getProtocolVersion());
        req.put("os", System.getProperty("os.name", "Unknown"));
        req.put("arch", System.getProperty("os.arch", "Unknown"));
        req.put("displayName", displayName);
        req.put("capabilities", browserProvisioningService.buildCapabilityPayloads());

        Map<String, Object> resp;
        try {
            resp = client.registerAgent(req);
        } catch (ControlPlaneException e) {
            throw new IllegalStateException(
                    "Registration failed (" + e.getMessage() + "). "
                            + "If the Control Plane already redeemed the pairing token before the response was lost, "
                            + "revoke the orphaned agent in OpenAutomate UI and generate a fresh pairing token.", e);
        }

        String credential = stringVal(resp.get("agentCredential"));
        String returnedSession = stringVal(resp.get("sessionToken"));
        if (credential == null || credential.isBlank()) {
            throw new IllegalStateException("Control Plane registration response missing agentCredential");
        }

        validateKeysetFromMap(resp);

        CredentialStoreProvider store = getCredentialStore();
        store.storeCredential(newWorkerId, credential);

        AgentIdentityStore.AgentIdentityRecord idRec = new AgentIdentityStore.AgentIdentityRecord();
        idRec.setWorkerId(newWorkerId);
        idRec.setServerUrl(properties.getServerUrl());
        idRec.setAgentName(displayName);
        idRec.setCredentialProviderType(store.getProviderType());
        idRec.setPairedAt(clock.instant());
        identityStore.save(idRec);

        this.workerId = newWorkerId;
        this.sessionToken = returnedSession;
        int ttl = intVal(resp.get("sessionExpiresInSeconds"), 1800);
        this.sessionExpiresAt = clock.instant().plusSeconds(ttl);
        this.authInvalidated.set(false);
        log.info("Successfully paired Local Agent workerId={} using credential store {}",
                newWorkerId, store.getProviderType());
    }

    public String ensureAuthenticatedSession() {
        if (authInvalidated.get()) {
            throw new ControlPlaneException(401, "Personal Agent authentication has been invalidated/revoked", true, false);
        }
        if (sessionToken != null && sessionExpiresAt != null
                && clock.instant().isBefore(sessionExpiresAt.minusSeconds(60))) {
            return sessionToken;
        }
        return establishSession();
    }

    public synchronized String establishSession() {
        AgentIdentityStore.AgentIdentityRecord idRec = identityStore.load()
                .orElseThrow(() -> new IllegalStateException(
                        "Local Agent is not paired. Run with --pair-token=<token> or 'pair --token <token>' first."));

        String wId = idRec.getWorkerId();
        String credential = getCredentialStore().retrieveCredential(wId)
                .orElseThrow(() -> new IllegalStateException(
                        "Agent credential not found in " + getCredentialStore().getProviderType()
                                + " for workerId=" + wId + ". Re-pair required."));

        Map<String, Object> req = new LinkedHashMap<>();
        req.put("workerId", wId);
        req.put("workerIncarnationId", incarnationId);
        req.put("agentVersion", properties.getAgentVersion());
        req.put("protocolVersion", properties.getProtocolVersion());
        req.put("os", System.getProperty("os.name", "Unknown"));
        req.put("arch", System.getProperty("os.arch", "Unknown"));
        req.put("hostname", resolveHostname());
        req.put("capabilities", browserProvisioningService.buildCapabilityPayloads());

        try {
            Map<String, Object> resp = client.establishSession(credential, wId, req);
            validateKeysetFromMap(resp);
            String tok = stringVal(resp.get("sessionToken"));
            if (tok == null || tok.isBlank()) {
                throw new IllegalStateException("Session response missing sessionToken");
            }
            int ttl = intVal(resp.get("sessionExpiresInSeconds"), 1800);
            this.workerId = wId;
            this.sessionToken = tok;
            this.sessionExpiresAt = clock.instant().plusSeconds(ttl);
            this.authInvalidated.set(false);
            log.info("Established authenticated session for workerId={} incarnationId={}", wId, incarnationId);
            return tok;
        } catch (ControlPlaneException cpe) {
            if (cpe.isAuthInvalid()) {
                markAuthInvalidated();
            }
            throw cpe;
        }
    }

    public void unpair() {
        identityStore.load().ifPresent(rec -> {
            String wId = rec.getWorkerId();
            try {
                String tok = this.sessionToken;
                if (tok == null || tok.isBlank()) {
                    tok = establishSession();
                }
                client.unpair(wId, incarnationId, tok);
                log.info("Notified Control Plane to unpair/revoke Local Agent workerId={}.", wId);
            } catch (Exception e) {
                log.warn("Control Plane unpair notification skipped/failed for workerId={}: {}",
                        wId, SecretMasker.mask(e.getMessage()));
            }
        });
        unpairLocalOnly();
    }

    public void unpairLocalOnly() {
        identityStore.load().ifPresent(rec -> {
            try {
                getCredentialStore().deleteCredential(rec.getWorkerId());
            } catch (Exception e) {
                log.warn("Failed to delete credential from store during unpair: {}", SecretMasker.mask(e.getMessage()));
            }
        });
        identityStore.delete();
        this.workerId = null;
        this.sessionToken = null;
        this.sessionExpiresAt = null;
        this.authInvalidated.set(false);
        log.info("Local Agent unpaired and local identity/credentials removed.");
    }

    public void markAuthInvalidated() {
        authInvalidated.set(true);
        sessionToken = null;
        sessionExpiresAt = null;
    }

    public boolean isAuthInvalidated() {
        return authInvalidated.get();
    }

    public String getWorkerId() {
        if (workerId == null) {
            workerId = identityStore.load().map(AgentIdentityStore.AgentIdentityRecord::getWorkerId).orElse(null);
        }
        return workerId;
    }

    public String getIncarnationId() {
        return incarnationId;
    }

    public String getSessionTokenOrNull() {
        return sessionToken;
    }

    public void validateKeysetFromMap(Map<String, Object> resp) {
        if (resp == null) {
            return;
        }
        long seq = longVal(resp.get("serverKeysetSequence"), 0L);
        long minSeq = longVal(resp.get("serverMinKeysetSequence"), 0L);
        String digest = stringVal(resp.get("serverKeysetPayloadDigest"));
        if (seq > 0L && minSeq > 0L) {
            KeysetTrustValidator.ValidationResult res =
                    keysetValidator.validateServerKeysetMetadata(seq, digest, minSeq);
            if (!res.accepted()) {
                throw new SecurityException("Keyset trust validation failed: " + res.reason());
            }
        }
    }

    private static CredentialStoreFactory.Mode parseStoreMode(String mode) {
        if (mode == null || mode.isBlank() || "AUTO".equalsIgnoreCase(mode)) {
            return CredentialStoreFactory.Mode.AUTO;
        }
        if ("EPHEMERAL_MEMORY".equalsIgnoreCase(mode) || "EPHEMERAL".equalsIgnoreCase(mode)) {
            return CredentialStoreFactory.Mode.EPHEMERAL;
        }
        if ("ENCRYPTED_FILE".equalsIgnoreCase(mode)) {
            return CredentialStoreFactory.Mode.ENCRYPTED_FILE;
        }
        return CredentialStoreFactory.Mode.AUTO;
    }

    private static String resolveHostname() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "local-pc";
        }
    }

    private static String stringVal(Object o) {
        return o != null ? String.valueOf(o) : null;
    }

    private static int intVal(Object o, int def) {
        return o instanceof Number n ? n.intValue() : def;
    }

    private static long longVal(Object o, long def) {
        return o instanceof Number n ? n.longValue() : def;
    }
}
