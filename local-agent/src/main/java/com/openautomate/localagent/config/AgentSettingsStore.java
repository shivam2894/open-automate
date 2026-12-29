package com.openautomate.localagent.config;

import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Persists non-secret user preferences for the Local Agent GUI and daemon.
 * Never stores pairing tokens, credentials, session tokens, or cancel-ack tokens.
 */
@Component
public class AgentSettingsStore {

    private static final String SETTINGS_FILE = "agent-settings.json";
    private final LocalAgentProperties properties;
    private final ObjectMapper objectMapper;

    public AgentSettingsStore(LocalAgentProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public AgentSettings load() {
        Path file = properties.resolveStateDirectory().resolve(SETTINGS_FILE);
        if (!Files.exists(file)) {
            AgentSettings defaults = new AgentSettings();
            defaults.setServerUrl(properties.getServerUrl());
            defaults.setAgentName(properties.getAgentName() != null ? properties.getAgentName() : "");
            return defaults;
        }
        try {
            AgentSettings settings = objectMapper.readValue(file.toFile(), AgentSettings.class);
            if (settings == null) {
                settings = new AgentSettings();
            }
            if (settings.getServerUrl() == null || settings.getServerUrl().isBlank()) {
                settings.setServerUrl(properties.getServerUrl());
            }
            if (settings.getTheme() == null || settings.getTheme().isBlank()) {
                settings.setTheme("dark");
            }
            if (settings.getDiagnosticLogging() == null || settings.getDiagnosticLogging().isBlank()) {
                settings.setDiagnosticLogging("INFO");
            }
            return settings;
        } catch (Exception e) {
            throw new IllegalStateException("Failed to read agent settings from " + file + ": " + e.getMessage(), e);
        }
    }

    public AgentSettings save(AgentSettings updated) {
        if (updated == null) {
            throw new IllegalArgumentException("Settings payload must not be null");
        }
        if (updated.getServerUrl() != null && !updated.getServerUrl().isBlank()) {
            String trimmedUrl = updated.getServerUrl().trim();
            URI uri = URI.create(trimmedUrl);
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("serverUrl must use http or https scheme");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new IllegalArgumentException("serverUrl must include a valid host");
            }
            updated.setServerUrl(trimmedUrl);
        } else {
            updated.setServerUrl(properties.getServerUrl());
        }

        if (updated.getAgentName() != null) {
            String trimmedName = updated.getAgentName().trim();
            if (trimmedName.length() > 80) {
                throw new IllegalArgumentException("agentName must be 80 characters or fewer");
            }
            updated.setAgentName(trimmedName);
        } else {
            updated.setAgentName("");
        }

        String theme = updated.getTheme() != null ? updated.getTheme().trim().toLowerCase() : "dark";
        if (!"dark".equals(theme) && !"light".equals(theme) && !"system".equals(theme)) {
            throw new IllegalArgumentException("theme must be dark, light, or system");
        }
        updated.setTheme(theme);

        String logLevel = updated.getDiagnosticLogging() != null
                ? updated.getDiagnosticLogging().trim().toUpperCase()
                : "INFO";
        if (!"INFO".equals(logLevel) && !"DEBUG".equals(logLevel) && !"WARN".equals(logLevel)) {
            throw new IllegalArgumentException("diagnosticLogging must be INFO, DEBUG, or WARN");
        }
        updated.setDiagnosticLogging(logLevel);
        if (updated.getCustomCaCertPath() != null) {
            updated.setCustomCaCertPath(updated.getCustomCaCertPath().trim());
        } else {
            updated.setCustomCaCertPath("");
        }

        Path dir = properties.resolveStateDirectory();
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve(SETTINGS_FILE);
            Path tmp = Files.createTempFile(dir, "agent-settings-", ".tmp");
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), updated);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return updated;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to persist agent settings: " + e.getMessage(), e);
        }
    }

    public static class AgentSettings {
        private String serverUrl = "https://egov-oam.pune.cdac.in";
        private String agentName = "";
        private boolean startAtLogin = false;
        private boolean autoStartDaemon = true;
        private String theme = "dark";
        private String diagnosticLogging = "INFO";
        private boolean allowSelfSignedTls = false;
        private String customCaCertPath = "";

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

        public boolean isStartAtLogin() {
            return startAtLogin;
        }

        public void setStartAtLogin(boolean startAtLogin) {
            this.startAtLogin = startAtLogin;
        }

        public boolean isAutoStartDaemon() {
            return autoStartDaemon;
        }

        public void setAutoStartDaemon(boolean autoStartDaemon) {
            this.autoStartDaemon = autoStartDaemon;
        }

        public String getTheme() {
            return theme;
        }

        public void setTheme(String theme) {
            this.theme = theme;
        }

        public String getDiagnosticLogging() {
            return diagnosticLogging;
        }

        public void setDiagnosticLogging(String diagnosticLogging) {
            this.diagnosticLogging = diagnosticLogging;
        }

        public boolean isAllowSelfSignedTls() {
            return allowSelfSignedTls;
        }

        public void setAllowSelfSignedTls(boolean allowSelfSignedTls) {
            this.allowSelfSignedTls = allowSelfSignedTls;
        }

        public String getCustomCaCertPath() {
            return customCaCertPath;
        }

        public void setCustomCaCertPath(String customCaCertPath) {
            this.customCaCertPath = customCaCertPath;
        }
    }
}
