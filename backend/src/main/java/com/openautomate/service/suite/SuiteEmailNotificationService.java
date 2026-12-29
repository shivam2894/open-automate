package com.openautomate.service.suite;

import com.openautomate.model.suite.NotificationTrigger;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.model.suite.SuiteNotificationConfig;
import com.openautomate.model.suite.TestCaseExecutionSummary;
import com.openautomate.model.suite.TestSuite;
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
import java.util.List;

/**
 * Dispatches HTML email notifications when a Test Suite finishes execution.
 * Runs asynchronously on a virtual thread so mail delivery never blocks or
 * fails execution finalization.
 */
@Service
public class SuiteEmailNotificationService {

  private static final Logger log = LoggerFactory.getLogger(SuiteEmailNotificationService.class);

  private final JavaMailSender mailSender;
  private final String mailHost;
  private final String fromAddress;
  private final String appBaseUrl;
  private com.openautomate.service.admin.PlatformSmtpConfigService smtpConfigService;

  @Autowired(required = false)
  public void setSmtpConfigService(com.openautomate.service.admin.PlatformSmtpConfigService smtpConfigService) {
    this.smtpConfigService = smtpConfigService;
  }

  @Autowired
  public SuiteEmailNotificationService(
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

  /**
   * Checks suite notification rules and dispatches email asynchronously if
   * triggered.
   */
  public void notifySuiteCompletedAsync(TestSuite suite, SuiteExecutionResult result, String projectName) {
    if (!shouldNotify(suite, result)) {
      return;
    }
    List<String> recipients = List.copyOf(suite.getNotifications().getRecipientEmails());
    Thread.startVirtualThread(() -> sendSuiteReportEmail(suite, result, projectName, recipients));
  }

  boolean shouldNotify(TestSuite suite, SuiteExecutionResult result) {
    if (suite == null || result == null) {
      return false;
    }
    SuiteNotificationConfig config = suite.getNotifications();
    if (config == null || !config.isEmailEnabled() || config.getRecipientEmails() == null
        || config.getRecipientEmails().isEmpty()) {
      return false;
    }
    if (config.getNotifyOn() == NotificationTrigger.ON_FAILURE) {
      SuiteExecutionStatus status = result.getStatus();
      return status == SuiteExecutionStatus.FAILED || status == SuiteExecutionStatus.ERROR;
    }
    return true;
  }

  void sendSuiteReportEmail(TestSuite suite, SuiteExecutionResult result, String projectName, List<String> recipients) {
    String subject = buildSubject(suite, result);
    JavaMailSender activeSender = mailSender;
    String activeHost = mailHost;
    String activeFrom = fromAddress;
    String activeBaseUrl = appBaseUrl;
    boolean enabled = true;

    if (smtpConfigService != null) {
      var runtime = smtpConfigService.resolveRuntime();
      enabled = runtime.enabled();
      activeSender = runtime.mailSender();
      activeHost = runtime.host() != null ? runtime.host() : "";
      activeFrom = runtime.fromAddress() != null && !runtime.fromAddress().isBlank() ? runtime.fromAddress()
          : fromAddress;
      activeBaseUrl = runtime.appBaseUrl() != null && !runtime.appBaseUrl().isBlank() ? runtime.appBaseUrl()
          : appBaseUrl;
    }

    if (!enabled || activeSender == null || activeHost.isEmpty()) {
      log.warn("SMTP is not configured/enabled. Skipping email '{}' to recipients {}",
          subject, recipients);
      return;
    }

    try {
      MimeMessage message = activeSender.createMimeMessage();
      MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
      helper.setFrom(activeFrom);
      helper.setTo(recipients.toArray(String[]::new));
      helper.setSubject(subject);
      helper.setText(buildHtmlBody(suite, result, projectName, activeBaseUrl), true);
      activeSender.send(message);
      log.info("Sent suite execution email '{}' for execution {} to {} recipient(s)",
          subject, result.getSuiteExecutionId(), recipients.size());
    } catch (Exception ex) {
      log.error("Failed to send suite execution email for execution {} to {}: {}",
          result.getSuiteExecutionId(), recipients, ex.getMessage(), ex);
    }
  }

  String buildSubject(TestSuite suite, SuiteExecutionResult result) {
    String status = result.getStatus() != null ? result.getStatus().name() : "COMPLETED";
    return String.format("[OpenAutomate] Suite \"%s\" %s (%d/%d passed)",
        suite.getName(), status, result.getPassedCount(), result.getTotalTestCases());
  }

  String buildHtmlBody(TestSuite suite, SuiteExecutionResult result, String projectName) {
    return buildHtmlBody(suite, result, projectName, appBaseUrl);
  }

  String buildHtmlBody(TestSuite suite, SuiteExecutionResult result, String projectName, String baseUrl) {
    String status = result.getStatus() != null ? result.getStatus().name() : "UNKNOWN";
    String badgeColor = switch (status) {
      case "PASSED" -> "#10b981";
      case "FAILED", "ERROR" -> "#ef4444";
      case "CANCELLED" -> "#f59e0b";
      default -> "#64748b";
    };
    String safeProjectName = HtmlUtils
        .htmlEscape(projectName != null && !projectName.isBlank() ? projectName : result.getProjectId());
    String safeSuiteName = HtmlUtils.htmlEscape(suite.getName() != null ? suite.getName() : "");
    String safeExecId = HtmlUtils.htmlEscape(result.getSuiteExecutionId() != null ? result.getSuiteExecutionId() : "");
    String normalizedBase = (baseUrl != null && !baseUrl.isBlank()) ? baseUrl.trim().replaceAll("/+$", "") : appBaseUrl;
    String workspaceUrl = HtmlUtils.htmlEscape(normalizedBase + "/workspace/" + result.getProjectId() + "?tab=suites");

    StringBuilder rows = new StringBuilder();
    if (result.getTestCaseResults() != null) {
      for (TestCaseExecutionSummary tc : result.getTestCaseResults()) {
        String tcName = HtmlUtils.htmlEscape(tc.getTestCaseName() != null ? tc.getTestCaseName() : tc.getTestCaseId());
        String tcStatus = tc.getStatus() != null ? tc.getStatus().name() : "UNKNOWN";
        String tcColor = "PASSED".equals(tcStatus) ? "#10b981"
            : ("FAILED".equals(tcStatus) || "ERROR".equals(tcStatus) ? "#ef4444" : "#94a3b8");
        rows.append("<tr>")
            .append("<td style=\"padding:8px 12px;border-bottom:1px solid #e2e8f0;\">").append(tcName).append("</td>")
            .append("<td style=\"padding:8px 12px;border-bottom:1px solid #e2e8f0;font-weight:600;color:")
            .append(tcColor).append(";\">").append(HtmlUtils.htmlEscape(tcStatus)).append("</td>")
            .append("<td style=\"padding:8px 12px;border-bottom:1px solid #e2e8f0;\">")
            .append(formatDuration(tc.getDurationMs())).append("</td>")
            .append("</tr>");
      }
    }

    String failureBlock = (result.getFailureSummary() != null && !result.getFailureSummary().isBlank())
        ? "<div style=\"margin:16px 0;padding:12px;background:#fef2f2;border:1px solid #fecaca;border-radius:6px;color:#991b1b;font-size:13px;\"><strong>Failure Summary:</strong> "
            + HtmlUtils.htmlEscape(result.getFailureSummary()) + "</div>"
        : "";

    return """
        <!DOCTYPE html>
        <html>
        <body style="font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;background:#f8fafc;color:#0f172a;padding:24px;">
          <div style="max-width:640px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:10px;overflow:hidden;">
            <div style="background:#0f172a;color:#ffffff;padding:18px 24px;">
              <div style="font-size:12px;text-transform:uppercase;letter-spacing:0.08em;color:#94a3b8;">OpenAutomate Test Suite Report</div>
              <h2 style="margin:6px 0 0;font-size:20px;">%s</h2>
            </div>
            <div style="padding:20px 24px;">
              <div style="margin-bottom:16px;">
                <span style="display:inline-block;padding:4px 10px;border-radius:999px;background:%s;color:#ffffff;font-weight:700;font-size:12px;">%s</span>
                <span style="margin-left:10px;font-size:13px;color:#475569;">Project: <strong>%s</strong></span>
              </div>
              <table style="width:100%%;border-collapse:collapse;margin-bottom:16px;font-size:13px;">
                <tr><td style="padding:4px 0;color:#64748b;">Execution ID</td><td style="padding:4px 0;font-family:monospace;">%s</td></tr>
                <tr><td style="padding:4px 0;color:#64748b;">Summary</td><td style="padding:4px 0;"><strong>%d</strong> Passed &middot; <strong>%d</strong> Failed &middot; <strong>%d</strong> Not Run (Total %d)</td></tr>
                <tr><td style="padding:4px 0;color:#64748b;">Duration</td><td style="padding:4px 0;">%s</td></tr>
              </table>
              %s
              <table style="width:100%%;border-collapse:collapse;font-size:13px;border:1px solid #e2e8f0;">
                <thead>
                  <tr style="background:#f1f5f9;text-align:left;">
                    <th style="padding:8px 12px;border-bottom:1px solid #e2e8f0;">Test Case</th>
                    <th style="padding:8px 12px;border-bottom:1px solid #e2e8f0;">Status</th>
                    <th style="padding:8px 12px;border-bottom:1px solid #e2e8f0;">Duration</th>
                  </tr>
                </thead>
                <tbody>%s</tbody>
              </table>
              <div style="margin-top:20px;">
                <a href="%s" style="display:inline-block;padding:10px 16px;background:#0284c7;color:#ffffff;text-decoration:none;border-radius:6px;font-size:13px;font-weight:600;">Open in OpenAutomate</a>
              </div>
            </div>
          </div>
        </body>
        </html>
        """
        .formatted(
            safeSuiteName,
            badgeColor,
            HtmlUtils.htmlEscape(status),
            safeProjectName,
            safeExecId,
            result.getPassedCount(),
            result.getFailedCount(),
            result.getNotRunCount(),
            result.getTotalTestCases(),
            formatDuration(result.getDurationMs()),
            failureBlock,
            rows.toString(),
            workspaceUrl);
  }

  private String formatDuration(long durationMs) {
    if (durationMs < 1000) {
      return durationMs + " ms";
    }
    long seconds = durationMs / 1000;
    long minutes = seconds / 60;
    long remSeconds = seconds % 60;
    return minutes > 0 ? String.format("%dm %ds", minutes, remSeconds) : String.format("%ds", remSeconds);
  }
}
