package com.openautomate.dto.admin;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public class TestEmailSettingsRequest {

    @NotBlank(message = "Recipient email is required")
    @Email(message = "Please enter a valid recipient email")
    private String recipientEmail;

    private String host;
    private Integer port;
    private String username;
    private String password;
    private Boolean smtpAuth;
    private Boolean starttlsEnabled;
    private String fromAddress;

    public String getRecipientEmail() { return recipientEmail; }
    public void setRecipientEmail(String recipientEmail) { this.recipientEmail = recipientEmail; }

    public String getHost() { return host; }
    public void setHost(String host) { this.host = host; }

    public Integer getPort() { return port; }
    public void setPort(Integer port) { this.port = port; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public Boolean getSmtpAuth() { return smtpAuth; }
    public void setSmtpAuth(Boolean smtpAuth) { this.smtpAuth = smtpAuth; }

    public Boolean getStarttlsEnabled() { return starttlsEnabled; }
    public void setStarttlsEnabled(Boolean starttlsEnabled) { this.starttlsEnabled = starttlsEnabled; }

    public String getFromAddress() { return fromAddress; }
    public void setFromAddress(String fromAddress) { this.fromAddress = fromAddress; }
}
