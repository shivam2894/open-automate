package com.openautomate.dto.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class UpdateEmailSettingsRequest {

    private boolean enabled = true;

    @NotBlank(message = "SMTP host is required")
    @Size(max = 255)
    private String host;

    @Min(value = 1, message = "Port must be between 1 and 65535")
    @Max(value = 65535, message = "Port must be between 1 and 65535")
    private int port = 587;

    @Size(max = 255)
    private String username;

    @Size(max = 512)
    private String password;

    private boolean clearPassword = false;
    private boolean smtpAuth = true;
    private boolean starttlsEnabled = true;

    @NotBlank(message = "From address is required")
    @Size(max = 255)
    private String fromAddress;

    @Size(max = 512)
    private String appBaseUrl;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getHost() { return host; }
    public void setHost(String host) { this.host = host; }

    public int getPort() { return port; }
    public void setPort(int port) { this.port = port; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public boolean isClearPassword() { return clearPassword; }
    public void setClearPassword(boolean clearPassword) { this.clearPassword = clearPassword; }

    public boolean isSmtpAuth() { return smtpAuth; }
    public void setSmtpAuth(boolean smtpAuth) { this.smtpAuth = smtpAuth; }

    public boolean isStarttlsEnabled() { return starttlsEnabled; }
    public void setStarttlsEnabled(boolean starttlsEnabled) { this.starttlsEnabled = starttlsEnabled; }

    public String getFromAddress() { return fromAddress; }
    public void setFromAddress(String fromAddress) { this.fromAddress = fromAddress; }

    public String getAppBaseUrl() { return appBaseUrl; }
    public void setAppBaseUrl(String appBaseUrl) { this.appBaseUrl = appBaseUrl; }
}
