package com.openautomate.localagent.config;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Optional;

/**
 * Persists non-secret agent installation identity (workerId, serverUrl, agentName).
 * Never stores pairing tokens, agent credentials, session tokens, or cancel-ack tokens.
 */
@Component
public class AgentIdentityStore {

    private static final String IDENTITY_FILE = "agent-identity.json";
    private final LocalAgentProperties properties;
    private final ObjectMapper objectMapper;

    public AgentIdentityStore(LocalAgentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public Optional<AgentIdentityRecord> load() {
        Path file = properties.resolveStateDirectory().resolve(IDENTITY_FILE);
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        try {
            AgentIdentityRecord rec = objectMapper.readValue(file.toFile(), AgentIdentityRecord.class);
            if (rec == null || rec.getWorkerId() == null || rec.getWorkerId().isBlank()) {
                return Optional.empty();
            }
            return Optional.of(rec);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read agent identity from " + file + ": " + e.getMessage(), e);
        }
    }

    public void save(AgentIdentityRecord record) {
        Path dir = properties.resolveStateDirectory();
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(IDENTITY_FILE);
            Path tmp = Files.createTempFile(dir, "agent-identity-", ".tmp");
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), record);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to persist agent identity: " + e.getMessage(), e);
        }
    }

    public void delete() {
        Path file = properties.resolveStateDirectory().resolve(IDENTITY_FILE);
        try {
            Files.deleteIfExists(file);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to delete agent identity: " + e.getMessage(), e);
        }
    }

    public static class AgentIdentityRecord {
        private String workerId;
        private String serverUrl;
        private String agentName;
        private String credentialProviderType;
        private Instant pairedAt;

        public String getWorkerId() {
            return workerId;
        }

        public void setWorkerId(String workerId) {
            this.workerId = workerId;
        }

        public String getServerUrl() {
            return serverUrl;
        }

        public void setServerUrl(String serverUrl) {
            this.serverUrl = serverUrl;
        }

        public String getAgentName() {
            return agentName;
        }

        public void setAgentName(String agentName) {
            this.agentName = agentName;
        }

        public String getCredentialProviderType() {
            return credentialProviderType;
        }

        public void setCredentialProviderType(String credentialProviderType) {
            this.credentialProviderType = credentialProviderType;
        }

        public Instant getPairedAt() {
            return pairedAt;
        }

        public void setPairedAt(Instant pairedAt) {
            this.pairedAt = pairedAt;
        }
    }
}
