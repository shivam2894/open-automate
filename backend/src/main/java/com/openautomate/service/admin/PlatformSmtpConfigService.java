package com.openautomate.service.admin;

import com.openautomate.dto.admin.EmailSettingsResponse;
import com.openautomate.dto.admin.TestEmailSettingsRequest;
import com.openautomate.dto.admin.TestEmailSettingsResponse;
import com.openautomate.dto.admin.UpdateEmailSettingsRequest;
import com.openautomate.repository.PlatformSmtpConfigJpaRepository;
import com.openautomate.repository.entity.PlatformSmtpConfigEntity;
import com.openautomate.repository.entity.UserEntity;
import com.openautomate.service.auth.ProjectSecurityService;
import com.openautomate.service.auth.SecurityAuditService;
import com.openautomate.service.git.GitCredentialEncryptionService;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/**
 * Manages platform-wide SMTP settings stored in PostgreSQL (with AES-256-GCM
 * encrypted password)
 * and builds dynamic {@link JavaMailSender} instances without requiring a
 * backend restart.
 */
@Service
public class PlatformSmtpConfigService {

    private static final Logger log = LoggerFactory.getLogger(PlatformSmtpConfigService.class);
    private static final int SINGLETON_ID = 1;

    public record ResolvedSmtpRuntime(
            boolean enabled,
            String host,
            int port,
            String username,
            String password,
            boolean smtpAuth,
            boolean starttlsEnabled,
            String fromAddress,
            String appBaseUrl,
            JavaMailSender mailSender,
            String source) {
        public boolean isReady() {
            return enabled && mailSender != null && host != null && !host.isBlank();
        }
    }

    private final PlatformSmtpConfigJpaRepository repository;
    private final GitCredentialEncryptionService encryptionService;
    private final ProjectSecurityService securityService;
    private final SecurityAuditService auditService;

    private final String fallbackHost;
    private final int fallbackPort;
    private final String fallbackUsername;
    private final String fallbackPassword;
    private final boolean fallbackAuth;
    private final boolean fallbackStarttls;
    private final String fallbackFrom;
    private final String fallbackAppBaseUrl;

    @Autowired
    public PlatformSmtpConfigService(
            PlatformSmtpConfigJpaRepository repository,
            GitCredentialEncryptionService encryptionService,
            ProjectSecurityService securityService,
            SecurityAuditService auditService,
            @Value("${spring.mail.host:}") String fallbackHost,
            @Value("${spring.mail.port:587}") int fallbackPort,
            @Value("${spring.mail.username:}") String fallbackUsername,
            @Value("${spring.mail.password:}") String fallbackPassword,
            @Value("${spring.mail.properties.mail.smtp.auth:true}") boolean fallbackAuth,
            @Value("${spring.mail.properties.mail.smtp.starttls.enable:true}") boolean fallbackStarttls,
            @Value("${openautomate.notifications.email.from:noreply@openautomate.local}") String fallbackFrom,
            @Value("${openautomate.notifications.app-base-url:https://egov-oam.pune.cdac.in}") String fallbackAppBaseUrl) {
        this.repository = repository;
        this.encryptionService = encryptionService;
        this.securityService = securityService;
        this.auditService = auditService;
        this.fallbackHost = fallbackHost != null ? fallbackHost.trim() : "";
        this.fallbackPort = fallbackPort > 0 ? fallbackPort : 587;
        this.fallbackUsername = fallbackUsername != null ? fallbackUsername.trim() : "";
        this.fallbackPassword = fallbackPassword != null ? fallbackPassword : "";
        this.fallbackAuth = fallbackAuth;
        this.fallbackStarttls = fallbackStarttls;
        this.fallbackFrom = (fallbackFrom != null && !fallbackFrom.isBlank()) ? fallbackFrom.trim()
                : "noreply@openautomate.local";
        this.fallbackAppBaseUrl = (fallbackAppBaseUrl != null && !fallbackAppBaseUrl.isBlank())
                ? fallbackAppBaseUrl.replaceAll("/+$", "")
                : "https://egov-oam.pune.cdac.in";
    }

    @Transactional(readOnly = true)
    public EmailSettingsResponse getSettings() {
        Optional<PlatformSmtpConfigEntity> dbOpt = repository.findById(SINGLETON_ID);
        EmailSettingsResponse resp = new EmailSettingsResponse();
        if (dbOpt.isPresent()) {
            PlatformSmtpConfigEntity entity = dbOpt.get();
            resp.setEnabled(entity.isEnabled());
            resp.setHost(entity.getHost());
            resp.setPort(entity.getPort());
            resp.setUsername(entity.getUsername());
            resp.setHasPassword(entity.getEncryptedPassword() != null && !entity.getEncryptedPassword().isBlank());
            resp.setSmtpAuth(entity.isSmtpAuth());
            resp.setStarttlsEnabled(entity.isStarttlsEnabled());
            resp.setFromAddress(entity.getFromAddress());
            resp.setAppBaseUrl(entity.getAppBaseUrl());
            resp.setSource("DATABASE");
            resp.setUpdatedAt(entity.getUpdatedAt());
            resp.setUpdatedBy(entity.getUpdatedBy());
            return resp;
        }

        boolean hasProps = !fallbackHost.isEmpty();
        resp.setEnabled(hasProps);
        resp.setHost(fallbackHost);
        resp.setPort(fallbackPort);
        resp.setUsername(fallbackUsername);
        resp.setHasPassword(!fallbackPassword.isEmpty());
        resp.setSmtpAuth(fallbackAuth);
        resp.setStarttlsEnabled(fallbackStarttls);
        resp.setFromAddress(fallbackFrom);
        resp.setAppBaseUrl(fallbackAppBaseUrl);
        resp.setSource(hasProps ? "PROPERTIES" : "UNCONFIGURED");
        return resp;
    }

    @Transactional
    public EmailSettingsResponse updateSettings(UpdateEmailSettingsRequest request) {
        PlatformSmtpConfigEntity entity = repository.findById(SINGLETON_ID)
                .orElseGet(PlatformSmtpConfigEntity::new);

        entity.setId(SINGLETON_ID);
        entity.setEnabled(request.isEnabled());
        entity.setHost(request.getHost() != null ? request.getHost().trim() : "");
        entity.setPort(request.getPort());
        entity.setUsername(
                request.getUsername() != null && !request.getUsername().isBlank() ? request.getUsername().trim()
                        : null);

        if (request.isClearPassword()) {
            entity.setEncryptedPassword(null);
        } else if (request.getPassword() != null && !request.getPassword().isBlank()) {
            entity.setEncryptedPassword(encryptionService.encrypt(request.getPassword()));
        }

        entity.setSmtpAuth(request.isSmtpAuth());
        entity.setStarttlsEnabled(request.isStarttlsEnabled());
        entity.setFromAddress(request.getFromAddress() != null && !request.getFromAddress().isBlank()
                ? request.getFromAddress().trim()
                : fallbackFrom);
        entity.setAppBaseUrl(request.getAppBaseUrl() != null && !request.getAppBaseUrl().isBlank()
                ? request.getAppBaseUrl().trim().replaceAll("/+$", "")
                : fallbackAppBaseUrl);
        entity.setUpdatedAt(Instant.now());

        UserEntity currentUser = securityService.getCurrentUser();
        entity.setUpdatedBy(currentUser != null ? currentUser.getEmail() : "admin");

        repository.save(entity);

        if (currentUser != null) {
            auditService.recordAuditEvent(
                    "ADMIN_SMTP_CONFIG_UPDATED",
                    currentUser.getId(),
                    currentUser.getEmail(),
                    null,
                    null,
                    Map.of(
                            "enabled", entity.isEnabled(),
                            "host", entity.getHost(),
                            "port", entity.getPort(),
                            "smtpAuth", entity.isSmtpAuth(),
                            "starttlsEnabled", entity.isStarttlsEnabled()));
        }

        log.info("Updated platform SMTP configuration (host={}, port={}, enabled={}) by '{}'",
                entity.getHost(), entity.getPort(), entity.isEnabled(), entity.getUpdatedBy());

        return getSettings();
    }

    @Transactional(readOnly = true)
    public ResolvedSmtpRuntime resolveRuntime() {
        Optional<PlatformSmtpConfigEntity> dbOpt = repository.findById(SINGLETON_ID);
        if (dbOpt.isPresent()) {
            PlatformSmtpConfigEntity entity = dbOpt.get();
            String decryptedPassword = null;
            if (entity.getEncryptedPassword() != null && !entity.getEncryptedPassword().isBlank()) {
                try {
                    decryptedPassword = encryptionService.decrypt(entity.getEncryptedPassword());
                } catch (Exception ex) {
                    log.error("Failed to decrypt stored SMTP password: {}", ex.getMessage());
                }
            }
            JavaMailSender sender = entity.isEnabled() && entity.getHost() != null && !entity.getHost().isBlank()
                    ? buildJavaMailSender(entity.getHost(), entity.getPort(), entity.getUsername(), decryptedPassword,
                            entity.isSmtpAuth(), entity.isStarttlsEnabled())
                    : null;
            return new ResolvedSmtpRuntime(
                    entity.isEnabled(),
                    entity.getHost(),
                    entity.getPort(),
                    entity.getUsername(),
                    decryptedPassword,
                    entity.isSmtpAuth(),
                    entity.isStarttlsEnabled(),
                    entity.getFromAddress(),
                    entity.getAppBaseUrl(),
                    sender,
                    "DATABASE");
        }

        if (!fallbackHost.isEmpty()) {
            JavaMailSender sender = buildJavaMailSender(
                    fallbackHost, fallbackPort, fallbackUsername, fallbackPassword, fallbackAuth, fallbackStarttls);
            return new ResolvedSmtpRuntime(
                    true,
                    fallbackHost,
                    fallbackPort,
                    fallbackUsername,
                    fallbackPassword,
                    fallbackAuth,
                    fallbackStarttls,
                    fallbackFrom,
                    fallbackAppBaseUrl,
                    sender,
                    "PROPERTIES");
        }

        return new ResolvedSmtpRuntime(
                false, "", 587, "", "", true, true, fallbackFrom, fallbackAppBaseUrl, null, "UNCONFIGURED");
    }

    @Transactional(readOnly = true)
    public TestEmailSettingsResponse sendTestEmail(TestEmailSettingsRequest request) {
        ResolvedSmtpRuntime active = resolveRuntime();

        String host = request.getHost() != null && !request.getHost().isBlank() ? request.getHost().trim()
                : active.host();
        int port = request.getPort() != null ? request.getPort() : active.port();
        String username = request.getUsername() != null ? request.getUsername().trim() : active.username();
        String password = (request.getPassword() != null && !request.getPassword().isBlank())
                ? request.getPassword()
                : active.password();
        boolean smtpAuth = request.getSmtpAuth() != null ? request.getSmtpAuth() : active.smtpAuth();
        boolean starttls = request.getStarttlsEnabled() != null ? request.getStarttlsEnabled()
                : active.starttlsEnabled();
        String from = request.getFromAddress() != null && !request.getFromAddress().isBlank()
                ? request.getFromAddress().trim()
                : active.fromAddress();

        if (host == null || host.isBlank()) {
            return new TestEmailSettingsResponse(false, "SMTP host is required before sending a test email.");
        }

        try {
            JavaMailSender sender = buildJavaMailSender(host, port, username, password, smtpAuth, starttls);
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(from);
            helper.setTo(request.getRecipientEmail().trim());
            helper.setSubject("[OpenAutomate] SMTP Test Email");
            helper.setText(
                    "<p>This is a test email from <strong>OpenAutomate</strong>.</p>"
                            + "<p>Your SMTP configuration (<code>" + HtmlUtils.htmlEscape(host) + ":" + port
                            + "</code>) is working correctly.</p>",
                    true);
            sender.send(message);
            return new TestEmailSettingsResponse(true,
                    "Test email sent successfully to " + request.getRecipientEmail().trim());
        } catch (Exception ex) {
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            log.warn("SMTP test email failed for host {}:{} -> {}", host, port, msg);
            return new TestEmailSettingsResponse(false, "SMTP test failed: " + msg);
        }
    }

    private JavaMailSender buildJavaMailSender(
            String host,
            int port,
            String username,
            String password,
            boolean smtpAuth,
            boolean starttlsEnabled) {
        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setHost(host);
        impl.setPort(port);
        impl.setDefaultEncoding(StandardCharsets.UTF_8.name());
        if (username != null && !username.isBlank()) {
            impl.setUsername(username);
        }
        if (password != null && !password.isBlank()) {
            impl.setPassword(password);
        }
        Properties props = impl.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", Boolean.toString(smtpAuth));
        props.put("mail.smtp.starttls.enable", Boolean.toString(starttlsEnabled));
        props.put("mail.smtp.connectiontimeout", "5000");
        props.put("mail.smtp.timeout", "10000");
        props.put("mail.smtp.writetimeout", "10000");
        return impl;
    }
}
