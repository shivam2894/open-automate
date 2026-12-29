package com.openautomate.dto.admin;

import java.time.Instant;

public class EmailSettingsResponse {

    private boolean enabled;
    private String host;
    private int port;
    private String username;
    private boolean hasPassword;
    private boolean smtpAuth;
    private boolean starttlsEnabled;
    private String fromAddress;
    private String appBaseUrl;
    private String source; // DATABASE, PROPERTIES, UNCONFIGURED
    private Instant updatedAt;
    private String updatedBy;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getHost() { return host; }
    public void setHost(String host) { this.host = host; }

    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public boolean isHasPassword() { return hasPassword; }
    public void setHasPassword(boolean hasPassword) { this.hasPassword = hasPassword; }

    public boolean isSmtpAuth() { return smtpAuth; }
    public void setSmtpAuth(boolean smtpAuth) { this.smtpAuth = smtpAuth; }

    public boolean isStarttlsEnabled() { return starttlsEnabled; }
    public void setStarttlsEnabled(boolean starttlsEnabled) { this.starttlsEnabled = starttlsEnabled; }

    public String getFromAddress() { return fromAddress; }
    public void setFromAddress(String fromAddress) { this.fromAddress = fromAddress; }

    public String getAppBaseUrl() { return appBaseUrl; }
    public void setAppBaseUrl(String appBaseUrl) { this.appBaseUrl = appBaseUrl; }

    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public String getUpdatedBy() { return updatedBy; }
    public void setUpdatedBy(String updatedBy) { this.updatedBy = updatedBy; }
}
