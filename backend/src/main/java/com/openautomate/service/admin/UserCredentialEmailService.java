package com.openautomate.service.admin;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;

/**
 * Sends onboarding credentials (username and temporary password) to newly
 * provisioned platform users over configured SMTP.
 */
@Service
public class UserCredentialEmailService {

    private static final Logger log = LoggerFactory.getLogger(UserCredentialEmailService.class);

    private final JavaMailSender mailSender;
    private final String mailHost;
    private final String fromAddress;
    private final String appBaseUrl;
    private PlatformSmtpConfigService smtpConfigService;

    @Autowired(required = false)
    public void setSmtpConfigService(PlatformSmtpConfigService smtpConfigService) {
        this.smtpConfigService = smtpConfigService;
    }

    @Autowired
    public UserCredentialEmailService(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${openautomate.notifications.email.from:noreply@openautomate.local}") String fromAddress,
            @Value("${openautomate.notifications.app-base-url:https://egov-oam.pune.cdac.in}") String appBaseUrl) {
        this.mailSender = mailSender;
        this.mailHost = mailHost != null ? mailHost.trim() : "";
        this.fromAddress = (fromAddress != null && !fromAddress.isBlank()) ? fromAddress.trim()
                : "noreply@openautomate.local";
        this.appBaseUrl = (appBaseUrl != null && !appBaseUrl.isBlank()) ? appBaseUrl.replaceAll("/+$", "")
                : "https://egov-oam.pune.cdac.in";
    }

    public record EmailDeliveryResult(boolean sent, String errorReason) {
    }

    /**
     * Attempts to send the temporary login credentials to the user's registered
     * email.
     *
     * @return {@code true} if the email was handed off to SMTP successfully,
     *         {@code false} if SMTP is
     *         unconfigured or delivery failed.
     */
    public boolean sendWelcomeCredentials(String toEmail, String fullName, String temporaryPassword) {
        return sendWelcomeCredentialsWithStatus(toEmail, fullName, temporaryPassword).sent();
    }

    public EmailDeliveryResult sendWelcomeCredentialsWithStatus(String toEmail, String fullName,
            String temporaryPassword) {
        return sendCredentialsEmail(
                toEmail,
                fullName,
                temporaryPassword,
                "[OpenAutomate] Your Account Credentials",
                "An administrator has created your OpenAutomate account. Use the credentials below to sign in:");
    }

    public EmailDeliveryResult sendPasswordResetCredentialsWithStatus(String toEmail, String fullName,
            String temporaryPassword) {
        return sendCredentialsEmail(
                toEmail,
                fullName,
                temporaryPassword,
                "[OpenAutomate] Your Password Has Been Reset",
                "An administrator has reset your OpenAutomate password. Use the temporary credentials below to sign in:");
    }

    private EmailDeliveryResult sendCredentialsEmail(
            String toEmail,
            String fullName,
            String temporaryPassword,
            String subject,
            String introMessage) {
        if (toEmail == null || toEmail.isBlank() || temporaryPassword == null || temporaryPassword.isBlank()) {
            return new EmailDeliveryResult(false, "Recipient email or temporary password is blank.");
        }
        JavaMailSender activeSender = mailSender;
        String activeHost = mailHost;
        String activeFrom = fromAddress;
        String activeBaseUrl = appBaseUrl;
        boolean enabled = true;

        if (smtpConfigService != null) {
            PlatformSmtpConfigService.ResolvedSmtpRuntime runtime = smtpConfigService.resolveRuntime();
            enabled = runtime.enabled();
            activeSender = runtime.mailSender();
            activeHost = runtime.host() != null ? runtime.host() : "";
            activeFrom = runtime.fromAddress() != null && !runtime.fromAddress().isBlank() ? runtime.fromAddress()
                    : fromAddress;
            activeBaseUrl = runtime.appBaseUrl() != null && !runtime.appBaseUrl().isBlank() ? runtime.appBaseUrl()
                    : appBaseUrl;
        }

        if (!enabled) {
            return new EmailDeliveryResult(false, "Email delivery is disabled in Admin Email Settings.");
        }
        if (activeSender == null || activeHost.isEmpty()) {
            String reason = "SMTP is not configured (mailSender=" + (activeSender != null ? "present" : "null")
                    + ", host='" + activeHost + "'). Configure it in Admin -> Email Settings.";
            log.warn("{} Skipping credentials email for '{}'.", reason, toEmail);
            return new EmailDeliveryResult(false, reason);
        }

        try {
            MimeMessage message = activeSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
            helper.setFrom(activeFrom);
            helper.setTo(toEmail.trim());
            helper.setSubject(subject);
            helper.setText(
                    buildCredentialsHtml(toEmail.trim(), fullName, temporaryPassword, introMessage, activeBaseUrl),
                    true);
            activeSender.send(message);
            log.info("Sent credentials email '{}' to '{}'", subject, toEmail.trim());
            return new EmailDeliveryResult(true, null);
        } catch (Exception ex) {
            String msg = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            log.error("Failed to send credentials email '{}' to '{}': {}", subject, toEmail, msg, ex);
            return new EmailDeliveryResult(false, "SMTP error: " + msg);
        }
    }

    String buildWelcomeHtml(String email, String fullName, String temporaryPassword) {
        return buildCredentialsHtml(
                email,
                fullName,
                temporaryPassword,
                "An administrator has created your OpenAutomate account. Use the credentials below to sign in:");
    }

    String buildCredentialsHtml(String email, String fullName, String temporaryPassword, String introMessage) {
        return buildCredentialsHtml(email, fullName, temporaryPassword, introMessage, appBaseUrl);
    }

    String buildCredentialsHtml(String email, String fullName, String temporaryPassword, String introMessage,
            String baseUrl) {
        String safeName = HtmlUtils.htmlEscape(fullName != null && !fullName.isBlank() ? fullName.trim() : email);
        String safeEmail = HtmlUtils.htmlEscape(email);
        String safePassword = HtmlUtils.htmlEscape(temporaryPassword);
        String safeIntro = HtmlUtils.htmlEscape(introMessage);
        String normalizedBase = baseUrl != null ? baseUrl.trim().replaceAll("/+$", "") : appBaseUrl;
        String targetLogin = normalizedBase.endsWith("/login") ? normalizedBase : normalizedBase + "/login";
        String loginUrl = HtmlUtils.htmlEscape(targetLogin);

        return """
                <!DOCTYPE html>
                <html>
                <body style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#f8fafc;color:#0f172a;padding:24px;">
                  <div style="max-width:560px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:10px;overflow:hidden;">
                    <div style="background:#0f172a;color:#ffffff;padding:18px 24px;">
                      <div style="font-size:12px;text-transform:uppercase;letter-spacing:0.08em;color:#94a3b8;">OpenAutomate Platform</div>
                      <h2 style="margin:6px 0 0;font-size:20px;">Welcome, %s</h2>
                    </div>
                    <div style="padding:20px 24px;font-size:14px;line-height:1.6;">
                      <p style="margin-top:0;">%s</p>
                      <div style="margin:16px 0;padding:14px 16px;background:#f1f5f9;border:1px solid #cbd5e1;border-radius:8px;font-family:monospace;font-size:13px;">
                        <div style="margin-bottom:6px;"><strong style="font-family:sans-serif;color:#475569;">Username:</strong> %s</div>
                        <div><strong style="font-family:sans-serif;color:#475569;">Temporary Password:</strong> %s</div>
                      </div>
                      <p style="font-size:13px;color:#b45309;background:#fffbeb;border:1px solid #fde68a;padding:10px 12px;border-radius:6px;">
                        You will be prompted to change this temporary password immediately after your first login.
                      </p>
                      <div style="margin-top:20px;">
                        <a href="%s" style="display:inline-block;padding:10px 18px;background:#0284c7;color:#ffffff;text-decoration:none;border-radius:6px;font-size:13px;font-weight:600;">Sign In to OpenAutomate</a>
                      </div>
                    </div>
                  </div>
                </body>
                </html>
                """
                .formatted(safeName, safeIntro, safeEmail, safePassword, loginUrl);
    }
}
