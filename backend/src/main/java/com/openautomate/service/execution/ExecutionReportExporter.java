package com.openautomate.service.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.openautomate.model.execution.*;
import com.openautomate.model.suite.SuiteExecutionResult;
import com.openautomate.model.suite.TestCaseExecutionSummary;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Generates standalone, downloadable JSON and HTML reports for individual executions and test suites.
 * Ensures strict HTML entity escaping and sensitive credential masking.
 */
@Component
public class ExecutionReportExporter {

    private final ObjectMapper jsonMapper;
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")
            .withZone(ZoneId.systemDefault());

    private static final Pattern PASSWORD_PATTERN = Pattern.compile("(?i)(password|passwd|pwd|secret|token)(\\s*[:=]?\\s*['\"])([^'\"]+)(['\"])");

    public ExecutionReportExporter() {
        this.jsonMapper = new ObjectMapper()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .registerModule(new JavaTimeModule());
    }

    /**
     * Serializes an ExecutionResult to a sanitized JSON string.
     */
    public String exportExecutionToJson(ExecutionResult result) {
        try {
            String json = jsonMapper.writeValueAsString(result);
            return maskSensitive(json);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize execution result to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Serializes a SuiteExecutionResult to a sanitized JSON string.
     */
    public String exportSuiteToJson(SuiteExecutionResult result) {
        try {
            String json = jsonMapper.writeValueAsString(result);
            return maskSensitive(json);
        } catch (Exception e) {
            throw new RuntimeException("Failed to serialize suite execution result to JSON: " + e.getMessage(), e);
        }
    }

    /**
     * Generates a self-contained, beautifully styled HTML report for an individual test execution.
     */
    public String exportExecutionToHtml(ExecutionResult result) {
        StringBuilder sb = new StringBuilder();

        String status = result.getStatus() != null ? result.getStatus().name() : "UNKNOWN";
        String statusColor = switch (status) {
            case "PASSED" -> "#10b981";
            case "FAILED" -> "#ef4444";
            case "ERROR" -> "#f59e0b";
            default -> "#6b7280";
        };
        String statusBg = switch (status) {
            case "PASSED" -> "rgba(16, 185, 129, 0.15)";
            case "FAILED" -> "rgba(239, 68, 68, 0.15)";
            case "ERROR" -> "rgba(245, 158, 11, 0.15)";
            default -> "rgba(107, 114, 128, 0.15)";
        };

        String startTimeStr = result.getStartTime() != null ? TIME_FORMATTER.format(result.getStartTime()) : "N/A";
        String endTimeStr = result.getEndTime() != null ? TIME_FORMATTER.format(result.getEndTime()) : "N/A";
        String durationStr = String.format("%.2f s", result.getDurationMs() / 1000.0);

        List<StepExecutionResult> steps = result.getStepResults() != null ? result.getStepResults() : List.of();
        long passedCount = steps.stream().filter(s -> s.getStatus() == StepExecutionStatus.PASSED).count();
        long failedCount = steps.stream().filter(s -> s.getStatus() == StepExecutionStatus.FAILED || s.getStatus() == StepExecutionStatus.ERROR).count();
        long skippedCount = steps.stream().filter(s -> s.getStatus() == StepExecutionStatus.SKIPPED).count();

        sb.append("<!DOCTYPE html>\n");
        sb.append("<html lang=\"en\">\n");
        sb.append("<head>\n");
        sb.append("  <meta charset=\"UTF-8\" />\n");
        sb.append("  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />\n");
        sb.append("  <title>Execution Report - ").append(escapeHtml(result.getTestCaseName())).append("</title>\n");
        sb.append("  <style>\n");
        sb.append(getBaseCss());
        sb.append("  </style>\n");
        sb.append("</head>\n");
        sb.append("<body>\n");
        sb.append("  <div class=\"container\">\n");

        // Header
        sb.append("    <header class=\"header\">\n");
        sb.append("      <div class=\"brand\">OpenAutomate Execution Report</div>\n");
        sb.append("      <div class=\"title-row\">\n");
        sb.append("        <h1>").append(escapeHtml(result.getTestCaseName())).append("</h1>\n");
        sb.append("        <span class=\"badge\" style=\"background:").append(statusBg).append(";color:").append(statusColor).append(";border:1px solid ").append(statusColor).append(";\">")
                .append(escapeHtml(status)).append("</span>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"meta-row\">\n");
        sb.append("        <span><strong>Execution ID:</strong> <code>").append(escapeHtml(result.getExecutionId())).append("</code></span>\n");
        sb.append("        <span><strong>Project ID:</strong> <code>").append(escapeHtml(result.getProjectId())).append("</code></span>\n");
        sb.append("        <span><strong>Test Case ID:</strong> <code>").append(escapeHtml(result.getTestCaseId())).append("</code></span>\n");
        sb.append("      </div>\n");
        sb.append("    </header>\n");

        // Summary Metric Cards
        sb.append("    <div class=\"grid-metrics\">\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Duration</div>\n");
        sb.append("        <div class=\"metric-value\">").append(durationStr).append("</div>\n");
        sb.append("        <div class=\"metric-sub\">Started: ").append(escapeHtml(startTimeStr)).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Steps Total</div>\n");
        sb.append("        <div class=\"metric-value\">").append(result.getTotalSteps()).append("</div>\n");
        sb.append("        <div class=\"metric-sub\">Passed: ").append(passedCount).append(" | Failed: ").append(failedCount).append(" | Skipped: ").append(skippedCount).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Trace Recording</div>\n");
        String traceStatus = result.getTraceArtifact() != null && result.getTraceArtifact().getStatus() != null
                ? result.getTraceArtifact().getStatus().name() : "N/A";
        sb.append("        <div class=\"metric-value\">").append(escapeHtml(traceStatus)).append("</div>\n");
        if (result.getTraceArtifact() != null && result.getTraceArtifact().getStorageKey() != null) {
            sb.append("        <div class=\"metric-sub\"><a href=\"").append(escapeHtml(result.getTraceArtifact().getStorageKey())).append("\" download>Download trace.zip</a></div>\n");
        } else {
            sb.append("        <div class=\"metric-sub\">Archive: Not generated</div>\n");
        }
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Effective Execution Settings
        sb.append("    <div class=\"section-title\">Effective Execution Settings</div>\n");
        sb.append("    <div class=\"grid-metrics\" style=\"margin-bottom:28px;\">\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Trace Recording Mode</div>\n");
        String traceModeLabel = result.getTraceMode() != null ? result.getTraceMode().name() : "Unavailable (historical execution)";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(escapeHtml(traceModeLabel)).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Failure Screenshot</div>\n");
        String shotFail = result.getScreenshotOnFailure() != null ? (result.getScreenshotOnFailure() ? "Enabled" : "Disabled") : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(shotFail).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Step Screenshots</div>\n");
        String beforeStep = result.getScreenshotBeforeStep() != null ? (result.getScreenshotBeforeStep() ? "Before: Yes" : "Before: No") : "Before: N/A";
        String afterStep = result.getScreenshotAfterStep() != null ? (result.getScreenshotAfterStep() ? "After: Yes" : "After: No") : "After: N/A";
        sb.append("        <div class=\"metric-value\" style=\"font-size:14px;\">").append(beforeStep).append(" | ").append(afterStep).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Full Page Capture</div>\n");
        String fullPage = result.getFullPageScreenshot() != null ? (result.getFullPageScreenshot() ? "Enabled" : "Disabled") : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(fullPage).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Error Banner if failed
        if (result.getErrorMessage() != null && !result.getErrorMessage().isBlank()) {
            sb.append("    <div class=\"error-banner\">\n");
            sb.append("      <div class=\"error-title\">Execution Error</div>\n");
            sb.append("      <div class=\"error-message\">").append(escapeHtml(maskSensitive(result.getErrorMessage()))).append("</div>\n");

            if (result.getFailureDetails() != null && result.getFailureDetails().getLocatorAttempts() != null && !result.getFailureDetails().getLocatorAttempts().isEmpty()) {
                sb.append("      <div class=\"diagnostics-title\">Smart Locator Cascade Diagnostics:</div>\n");
                sb.append("      <div class=\"diagnostics-list\">\n");
                for (LocatorAttempt att : result.getFailureDetails().getLocatorAttempts()) {
                    sb.append("        <div class=\"diag-item\">\n");
                    sb.append("          <span class=\"diag-priority\">[Priority ").append(att.getPriority()).append("]</span>\n");
                    sb.append("          <span class=\"diag-strategy\">").append(escapeHtml(String.valueOf(att.getStrategy()))).append(":</span>\n");
                    sb.append("          <code class=\"diag-val\">\"").append(escapeHtml(att.getLocatorValue())).append("\"</code> &rarr;\n");
                    sb.append("          <span class=\"diag-msg\">").append(escapeHtml(att.getMessage())).append("</span>\n");
                    sb.append("        </div>\n");
                }
                sb.append("      </div>\n");
            }
            sb.append("    </div>\n");
        }

        // Screenshots Gallery (if any)
        if (result.getScreenshots() != null && !result.getScreenshots().isEmpty()) {
            sb.append("    <div class=\"section-title\">Execution Evidence Screenshots (").append(result.getScreenshots().size()).append(")</div>\n");
            sb.append("    <div class=\"screenshots-grid\">\n");
            for (ScreenshotArtifact shot : result.getScreenshots()) {
                sb.append("      <div class=\"screenshot-card\">\n");
                sb.append("        <div class=\"shot-header\">\n");
                sb.append("          <span>Step #").append(shot.getStepIndex()).append(" (").append(escapeHtml(String.valueOf(shot.getPhase()))).append(")</span>\n");
                sb.append("          <a href=\"").append(escapeHtml(shot.getStorageKey())).append("\" target=\"_blank\">View Full</a>\n");
                sb.append("        </div>\n");
                sb.append("        <a href=\"").append(escapeHtml(shot.getStorageKey())).append("\" target=\"_blank\">\n");
                sb.append("          <img src=\"").append(escapeHtml(shot.getStorageKey())).append("\" alt=\"Step ").append(shot.getStepIndex()).append(" Screenshot\" class=\"shot-img\" />\n");
                sb.append("        </a>\n");
                sb.append("      </div>\n");
            }
            sb.append("    </div>\n");
        }

        // Steps Table
        sb.append("    <div class=\"section-title\">Step Results</div>\n");
        sb.append("    <table class=\"steps-table\">\n");
        sb.append("      <thead>\n");
        sb.append("        <tr>\n");
        sb.append("          <th style=\"width:40px;\">#</th>\n");
        sb.append("          <th>Step Name</th>\n");
        sb.append("          <th>Action</th>\n");
        sb.append("          <th>Target Object</th>\n");
        sb.append("          <th>Matched Locator</th>\n");
        sb.append("          <th style=\"width:80px;\">Duration</th>\n");
        sb.append("          <th style=\"width:90px;\">Status</th>\n");
        sb.append("        </tr>\n");
        sb.append("      </thead>\n");
        sb.append("      <tbody>\n");

        for (StepExecutionResult step : steps) {
            String stepStatus = step.getStatus() != null ? step.getStatus().name() : "UNKNOWN";
            String badgeClass = switch (stepStatus) {
                case "PASSED" -> "badge-passed";
                case "FAILED", "ERROR" -> "badge-failed";
                case "SKIPPED" -> "badge-skipped";
                default -> "badge-default";
            };

            sb.append("        <tr class=\"").append(stepStatus.equals("FAILED") || stepStatus.equals("ERROR") ? "tr-failed" : "").append("\">\n");
            sb.append("          <td class=\"text-center font-mono\">").append(step.getStepIndex()).append("</td>\n");
            sb.append("          <td><strong>").append(escapeHtml(step.getStepName())).append("</strong>\n");
            if (step.getErrorMessage() != null && !step.getErrorMessage().isBlank()) {
                sb.append("            <div class=\"step-err-text\">").append(escapeHtml(maskSensitive(step.getErrorMessage()))).append("</div>\n");
            }
            sb.append("          </td>\n");
            sb.append("          <td><code>").append(escapeHtml(String.valueOf(step.getAction()))).append("</code></td>\n");
            sb.append("          <td>").append(step.getResolvedObjectName() != null ? escapeHtml(step.getResolvedObjectName()) : "<span class=\"text-dim\">-</span>").append("</td>\n");
            sb.append("          <td>\n");
            if (step.getMatchedLocatorStrategy() != null && step.getMatchedLocatorValue() != null) {
                sb.append("            <span class=\"badge-strat\">").append(escapeHtml(String.valueOf(step.getMatchedLocatorStrategy()))).append("</span>\n");
                sb.append("            <code class=\"font-mono\">").append(escapeHtml(step.getMatchedLocatorValue())).append("</code>\n");
            } else {
                sb.append("            <span class=\"text-dim\">-</span>\n");
            }
            sb.append("          </td>\n");
            sb.append("          <td class=\"font-mono\">").append(step.getDurationMs()).append(" ms</td>\n");
            sb.append("          <td><span class=\"badge ").append(badgeClass).append("\">").append(escapeHtml(stepStatus)).append("</span></td>\n");
            sb.append("        </tr>\n");
        }

        sb.append("      </tbody>\n");
        sb.append("    </table>\n");

        // Footer
        sb.append("    <footer class=\"footer\">\n");
        sb.append("      Generated by OpenAutomate &bull; Playwright Engine &bull; Standalone Execution Artifact\n");
        sb.append("    </footer>\n");

        sb.append("  </div>\n");
        sb.append("</body>\n");
        sb.append("</html>\n");

        return sb.toString();
    }

    /**
     * Generates a self-contained, beautifully styled HTML report for a suite execution.
     */
    public String exportSuiteToHtml(SuiteExecutionResult result) {
        StringBuilder sb = new StringBuilder();

        String status = result.getStatus() != null ? result.getStatus().name() : "UNKNOWN";
        String statusColor = switch (status) {
            case "PASSED" -> "#10b981";
            case "FAILED", "ERROR" -> "#ef4444";
            case "STOPPED" -> "#f59e0b";
            default -> "#6b7280";
        };
        String statusBg = switch (status) {
            case "PASSED" -> "rgba(16, 185, 129, 0.15)";
            case "FAILED", "ERROR" -> "rgba(239, 68, 68, 0.15)";
            case "STOPPED" -> "rgba(245, 158, 11, 0.15)";
            default -> "rgba(107, 114, 128, 0.15)";
        };

        String startTimeStr = result.getStartTime() != null ? TIME_FORMATTER.format(result.getStartTime()) : "N/A";
        String durationStr = String.format("%.2f s", result.getDurationMs() / 1000.0);

        List<TestCaseExecutionSummary> tcSummaries = result.getTestCaseResults() != null ? result.getTestCaseResults() : List.of();

        sb.append("<!DOCTYPE html>\n");
        sb.append("<html lang=\"en\">\n");
        sb.append("<head>\n");
        sb.append("  <meta charset=\"UTF-8\" />\n");
        sb.append("  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />\n");
        sb.append("  <title>Suite Execution Report - ").append(escapeHtml(result.getSuiteName())).append("</title>\n");
        sb.append("  <style>\n");
        sb.append(getBaseCss());
        sb.append("  </style>\n");
        sb.append("</head>\n");
        sb.append("<body>\n");
        sb.append("  <div class=\"container\">\n");

        // Header
        sb.append("    <header class=\"header\">\n");
        sb.append("      <div class=\"brand\">OpenAutomate Suite Execution Report</div>\n");
        sb.append("      <div class=\"title-row\">\n");
        sb.append("        <h1>").append(escapeHtml(result.getSuiteName())).append("</h1>\n");
        sb.append("        <span class=\"badge\" style=\"background:").append(statusBg).append(";color:").append(statusColor).append(";border:1px solid ").append(statusColor).append(";\">")
                .append(escapeHtml(status)).append("</span>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"meta-row\">\n");
        sb.append("        <span><strong>Suite Execution ID:</strong> <code>").append(escapeHtml(result.getSuiteExecutionId())).append("</code></span>\n");
        sb.append("        <span><strong>Project ID:</strong> <code>").append(escapeHtml(result.getProjectId())).append("</code></span>\n");
        sb.append("        <span><strong>Suite ID:</strong> <code>").append(escapeHtml(result.getSuiteId())).append("</code></span>\n");
        sb.append("        <span><strong>Browser Mode:</strong> <code>").append(escapeHtml(String.valueOf(result.getBrowserMode()))).append("</code></span>\n");
        sb.append("        <span><strong>Failure Policy:</strong> <code>").append(escapeHtml(String.valueOf(result.getFailurePolicy()))).append("</code></span>\n");
        sb.append("      </div>\n");
        sb.append("    </header>\n");

        // Summary Metric Cards
        sb.append("    <div class=\"grid-metrics\">\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Suite Duration</div>\n");
        sb.append("        <div class=\"metric-value\">").append(durationStr).append("</div>\n");
        sb.append("        <div class=\"metric-sub\">Started: ").append(escapeHtml(startTimeStr)).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Test Cases Total</div>\n");
        sb.append("        <div class=\"metric-value\">").append(result.getTotalTestCases()).append("</div>\n");
        sb.append("        <div class=\"metric-sub\">Passed: ").append(result.getPassedCount()).append(" | Failed: ").append(result.getFailedCount()).append(" | Not Run: ").append(result.getNotRunCount()).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Pass Rate</div>\n");
        int total = result.getTotalTestCases() > 0 ? result.getTotalTestCases() : 1;
        int passRate = (int) Math.round(((double) result.getPassedCount() / total) * 100);
        sb.append("        <div class=\"metric-value\">").append(passRate).append("%</div>\n");
        sb.append("        <div class=\"metric-sub\">").append(result.getPassedCount()).append(" of ").append(result.getTotalTestCases()).append(" test cases</div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Effective Execution Settings
        sb.append("    <div class=\"section-title\">Effective Suite Execution Settings</div>\n");
        sb.append("    <div class=\"grid-metrics\" style=\"margin-bottom:28px;\">\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Trace Recording Mode</div>\n");
        String traceModeLabel = result.getTraceMode() != null ? result.getTraceMode().name() : "Unavailable (historical execution)";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(escapeHtml(traceModeLabel)).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Failure Screenshot</div>\n");
        String shotFail = result.getScreenshotOnFailure() != null ? (result.getScreenshotOnFailure() ? "Enabled" : "Disabled") : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(shotFail).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Step Screenshots</div>\n");
        String beforeStep = result.getScreenshotBeforeStep() != null ? (result.getScreenshotBeforeStep() ? "Before: Yes" : "Before: No") : "Before: N/A";
        String afterStep = result.getScreenshotAfterStep() != null ? (result.getScreenshotAfterStep() ? "After: Yes" : "After: No") : "After: N/A";
        sb.append("        <div class=\"metric-value\" style=\"font-size:14px;\">").append(beforeStep).append(" | ").append(afterStep).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Full Page Capture</div>\n");
        String fullPage = result.getFullPageScreenshot() != null ? (result.getFullPageScreenshot() ? "Enabled" : "Disabled") : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(fullPage).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Failure Summary
        if (result.getFailureSummary() != null && !result.getFailureSummary().isBlank()) {
            sb.append("    <div class=\"error-banner\">\n");
            sb.append("      <div class=\"error-title\">Suite Execution Summary Notice</div>\n");
            sb.append("      <div class=\"error-message\">").append(escapeHtml(maskSensitive(result.getFailureSummary()))).append("</div>\n");
            sb.append("    </div>\n");
        }

        // Test Cases Table
        sb.append("    <div class=\"section-title\">Sequential Test Case Executions</div>\n");
        sb.append("    <table class=\"steps-table\">\n");
        sb.append("      <thead>\n");
        sb.append("        <tr>\n");
        sb.append("          <th style=\"width:40px;\">Order</th>\n");
        sb.append("          <th>Test Case Name</th>\n");
        sb.append("          <th>Test Case ID</th>\n");
        sb.append("          <th>Execution Link</th>\n");
        sb.append("          <th style=\"width:80px;\">Duration</th>\n");
        sb.append("          <th style=\"width:90px;\">Status</th>\n");
        sb.append("        </tr>\n");
        sb.append("      </thead>\n");
        sb.append("      <tbody>\n");

        for (TestCaseExecutionSummary tc : tcSummaries) {
            String tcStatus = tc.getStatus() != null ? tc.getStatus().name() : "UNKNOWN";
            String badgeClass = switch (tcStatus) {
                case "PASSED" -> "badge-passed";
                case "FAILED", "ERROR" -> "badge-failed";
                case "NOT_RUN" -> "badge-skipped";
                default -> "badge-default";
            };

            sb.append("        <tr class=\"").append(tcStatus.equals("FAILED") || tcStatus.equals("ERROR") ? "tr-failed" : "").append("\">\n");
            sb.append("          <td class=\"text-center font-mono\">").append(tc.getOrder()).append("</td>\n");
            sb.append("          <td><strong>").append(escapeHtml(tc.getTestCaseName())).append("</strong>\n");
            if (tc.getErrorMessage() != null && !tc.getErrorMessage().isBlank()) {
                sb.append("            <div class=\"step-err-text\">").append(escapeHtml(maskSensitive(tc.getErrorMessage()))).append("</div>\n");
            }
            sb.append("          </td>\n");
            sb.append("          <td><code>").append(escapeHtml(tc.getTestCaseId())).append("</code></td>\n");
            sb.append("          <td>\n");
            if (tc.getExecutionId() != null) {
                sb.append("            <a href=\"/api/v1/projects/").append(escapeHtml(result.getProjectId()))
                        .append("/executions/").append(escapeHtml(tc.getExecutionId())).append("/report.html\" target=\"_blank\">View Execution Report (")
                        .append(escapeHtml(tc.getExecutionId().substring(0, Math.min(8, tc.getExecutionId().length())))).append("...)</a>\n");
            } else {
                sb.append("            <span class=\"text-dim\">-</span>\n");
            }
            sb.append("          </td>\n");
            sb.append("          <td class=\"font-mono\">").append(tc.getDurationMs()).append(" ms</td>\n");
            sb.append("          <td><span class=\"badge ").append(badgeClass).append("\">").append(escapeHtml(tcStatus)).append("</span></td>\n");
            sb.append("        </tr>\n");
        }

        sb.append("      </tbody>\n");
        sb.append("    </table>\n");

        // Footer
        sb.append("    <footer class=\"footer\">\n");
        sb.append("      Generated by OpenAutomate &bull; Test Suite Sequential Execution &bull; Standalone Suite Artifact\n");
        sb.append("    </footer>\n");

        sb.append("  </div>\n");
        sb.append("</body>\n");
        sb.append("</html>\n");

        return sb.toString();
    }

    private String getBaseCss() {
        return """
            :root {
              --bg: #0f172a;
              --card: #1e293b;
              --border: #334155;
              --text: #f8fafc;
              --text-muted: #94a3b8;
              --font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, "Helvetica Neue", Arial, sans-serif;
            }
            * { box-sizing: border-box; margin: 0; padding: 0; }
            body { background: var(--bg); color: var(--text); font-family: var(--font-family); font-size: 14px; line-height: 1.5; padding: 32px 16px; }
            .container { max-width: 1100px; margin: 0 auto; }
            .header { padding-bottom: 24px; border-bottom: 1px solid var(--border); margin-bottom: 24px; }
            .brand { font-size: 11px; text-transform: uppercase; font-weight: 700; letter-spacing: 0.1em; color: #38bdf8; margin-bottom: 6px; }
            .title-row { display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 12px; }
            h1 { font-size: 24px; font-weight: 700; color: #fff; }
            .meta-row { display: flex; flex-wrap: wrap; gap: 16px; margin-top: 12px; font-size: 12px; color: var(--text-muted); }
            code { font-family: "SFMono-Regular", Consolas, "Liberation Mono", Menlo, monospace; font-size: 12px; background: #0f172a; padding: 2px 6px; border-radius: 4px; border: 1px solid var(--border); color: #38bdf8; }
            .grid-metrics { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 16px; margin-bottom: 28px; }
            .metric-card { background: var(--card); border: 1px solid var(--border); border-radius: 12px; padding: 16px 20px; }
            .metric-label { font-size: 11px; text-transform: uppercase; letter-spacing: 0.05em; color: var(--text-muted); font-weight: 600; margin-bottom: 4px; }
            .metric-value { font-size: 22px; font-weight: 700; color: #fff; }
            .metric-sub { font-size: 11px; color: var(--text-muted); margin-top: 4px; }
            .metric-sub a { color: #38bdf8; text-decoration: none; font-weight: 600; }
            .metric-sub a:hover { text-decoration: underline; }
            .badge { display: inline-flex; align-items: center; padding: 4px 10px; border-radius: 9999px; font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: 0.05em; }
            .badge-passed { background: rgba(16, 185, 129, 0.2); color: #34d399; border: 1px solid rgba(16, 185, 129, 0.4); }
            .badge-failed { background: rgba(239, 68, 68, 0.2); color: #f87171; border: 1px solid rgba(239, 68, 68, 0.4); }
            .badge-skipped { background: rgba(148, 163, 184, 0.2); color: #cbd5e1; border: 1px solid rgba(148, 163, 184, 0.4); }
            .badge-default { background: var(--border); color: var(--text-muted); }
            .badge-strat { font-size: 10px; font-weight: 700; background: #0f172a; border: 1px solid var(--border); padding: 1px 5px; border-radius: 4px; color: #a78bfa; margin-right: 4px; }
            .error-banner { background: rgba(239, 68, 68, 0.08); border: 1px solid rgba(239, 68, 68, 0.3); border-radius: 12px; padding: 18px 20px; margin-bottom: 28px; }
            .error-title { color: #f87171; font-weight: 700; font-size: 13px; margin-bottom: 6px; }
            .error-message { color: #fca5a5; font-family: monospace; font-size: 12px; white-space: pre-wrap; word-break: break-word; }
            .diagnostics-title { color: #fed7aa; font-weight: 600; font-size: 12px; margin-top: 14px; margin-bottom: 6px; }
            .diagnostics-list { background: rgba(15, 23, 42, 0.8); border: 1px solid var(--border); border-radius: 8px; padding: 10px 14px; font-size: 12px; }
            .diag-item { margin-bottom: 4px; font-family: monospace; }
            .diag-priority { color: #94a3b8; font-weight: bold; }
            .diag-strategy { color: #38bdf8; font-weight: bold; }
            .diag-val { color: #cbd5e1; }
            .diag-msg { color: #fbbf24; }
            .section-title { font-size: 16px; font-weight: 700; color: #fff; margin-bottom: 12px; }
            .steps-table { width: 100%; border-collapse: separate; border-spacing: 0; background: var(--card); border: 1px solid var(--border); border-radius: 12px; overflow: hidden; margin-bottom: 32px; }
            .steps-table th { background: #0f172a; text-align: left; padding: 10px 14px; font-size: 11px; text-transform: uppercase; letter-spacing: 0.05em; color: var(--text-muted); border-bottom: 1px solid var(--border); }
            .steps-table td { padding: 12px 14px; border-bottom: 1px solid var(--border); font-size: 13px; vertical-align: top; }
            .steps-table tr:last-child td { border-bottom: none; }
            .tr-failed { background: rgba(239, 68, 68, 0.05); }
            .step-err-text { color: #f87171; font-family: monospace; font-size: 11px; margin-top: 4px; word-break: break-word; }
            .text-center { text-align: center; }
            .font-mono { font-family: monospace; }
            .text-dim { color: var(--text-muted); }
            .screenshots-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 16px; margin-bottom: 32px; }
            .screenshot-card { background: var(--card); border: 1px solid var(--border); border-radius: 10px; overflow: hidden; }
            .shot-header { display: flex; justify-content: space-between; align-items: center; padding: 8px 12px; font-size: 11px; font-weight: 600; color: var(--text-muted); background: #0f172a; border-bottom: 1px solid var(--border); }
            .shot-header a { color: #38bdf8; text-decoration: none; }
            .shot-img { width: 100%; display: block; object-fit: cover; aspect-ratio: 16 / 9; background: #000; }
            .footer { text-align: center; font-size: 11px; color: var(--text-muted); padding: 24px 0; border-top: 1px solid var(--border); }
            """;
    }

    public static String escapeHtml(String text) {
        if (text == null) return "";
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    public static String maskSensitive(String text) {
        if (text == null) return "";
        return PASSWORD_PATTERN.matcher(text).replaceAll("$1$2[PROTECTED]$4");
    }
}
