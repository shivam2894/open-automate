package com.openautomate.service.execution;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.DateTimeFeature;
import tools.jackson.databind.json.JsonMapper;
import com.openautomate.model.execution.*;
import com.openautomate.model.suite.*;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Generates standalone, downloadable JSON and HTML reports for individual
 * executions and test suites.
 * Ensures strict HTML entity escaping and sensitive credential masking.
 */
@Component
public class ExecutionReportExporter {

    private final ObjectMapper jsonMapper;
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z")
            .withZone(ZoneId.systemDefault());

    private static final Pattern PASSWORD_PATTERN = Pattern.compile(
            "(?i)(['\"]?(?:password|passwd|pwd|secret|token|promptText)['\"]?\\s*[:=]?\\s*['\"])([^'\"]+)(['\"])");

    public ExecutionReportExporter() {
        this.jsonMapper = JsonMapper.builder()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .disable(DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();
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

    public record ChartSegment(String label, int value, String color) {
    }

    /**
     * Renders a compact View Dataset button for an execution iteration.
     */
    public static String renderViewDatasetButton(int iterationNum, String testCaseName, String datasetSummary) {
        if (datasetSummary == null || datasetSummary.isBlank())
            return "";
        String sanitized = maskSensitive(datasetSummary);
        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"dataset-btn-wrapper\">\n");
        sb.append("  <button type=\"button\" class=\"btn-view-dataset\" onclick=\"openDatasetModal(this)\" ")
                .append("data-iter=\"#").append(iterationNum).append("\" ")
                .append("data-tc=\"").append(escapeHtml(testCaseName)).append("\" ")
                .append("data-dataset=\"").append(escapeHtml(sanitized)).append("\">\n");
        sb.append(
                "    <svg width=\"12\" height=\"12\" viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><ellipse cx=\"12\" cy=\"5\" rx=\"9\" ry=\"3\"/><path d=\"M3 5V19A9 3 0 0 0 21 19V5\"/><path d=\"M3 12A9 3 0 0 0 21 12\"/></svg>\n");
        sb.append("    <span>View Dataset</span>\n");
        sb.append("  </button>\n");
        sb.append("</div>\n");
        return sb.toString();
    }

    /**
     * Renders a failure message with truncation at 120 characters, hover tooltip,
     * and clickable modal trigger.
     */
    public static String renderExpandableErrorMessage(String rawMessage, String contextTitle) {
        if (rawMessage == null || rawMessage.isBlank())
            return "";
        String sanitized = maskSensitive(rawMessage);
        int maxLen = 48;
        if (sanitized.length() <= maxLen) {
            return "<div class=\"step-err-text\">" + escapeHtml(sanitized) + "</div>";
        }

        String preview = sanitized.substring(0, 45).trim() + "...";
        StringBuilder sb = new StringBuilder();
        sb.append("<div class=\"expandable-error-container\">\n");
        sb.append(
                "  <div class=\"expandable-error-preview\" tabindex=\"0\" role=\"button\" aria-label=\"Inspect full failure message\" ")
                .append("onclick=\"openErrorModal(this)\" ")
                .append("onkeydown=\"if(event.key==='Enter'||event.key===' '){event.preventDefault();openErrorModal(this);}\" ")
                .append("data-title=\"").append(escapeHtml(contextTitle != null ? contextTitle : "Failure Diagnostics"))
                .append("\" ")
                .append("data-full-error=\"").append(escapeHtml(sanitized)).append("\">\n");
        sb.append("    <span class=\"err-text-preview\">").append(escapeHtml(preview)).append("</span>\n");
        sb.append("    <span class=\"err-more-chip\">View Full</span>\n");
        sb.append("    <div class=\"err-hover-tooltip\">").append(escapeHtml(sanitized)).append("</div>\n");
        sb.append("  </div>\n");
        sb.append("</div>\n");
        return sb.toString();
    }

    /**
     * Generates a self-contained, offline-compatible SVG donut chart with legend
     * and center summary.
     */
    public static String renderStaticSvgDonut(int total, List<ChartSegment> segments, String centerTitle,
            String centerSubtitle) {
        StringBuilder sb = new StringBuilder();
        int size = 260;
        int strokeWidth = 26;
        int radius = (size - strokeWidth) / 2; // 117
        int center = size / 2; // 130
        double circumference = 2 * Math.PI * radius; // approx 735.13

        sb.append("<div class=\"donut-chart-container\">\n");
        sb.append("  <div class=\"donut-svg-wrapper\">\n");
        sb.append("    <svg width=\"").append(size).append("\" height=\"").append(size).append("\" viewBox=\"0 0 ")
                .append(size).append(" ").append(size).append("\">\n");

        // Background track circle
        sb.append("      <circle cx=\"").append(center).append("\" cy=\"").append(center).append("\" r=\"")
                .append(radius)
                .append("\" fill=\"none\" stroke=\"#1e293b\" stroke-width=\"").append(strokeWidth).append("\" />\n");

        if (total > 0) {
            double accumulated = 0.0;
            for (ChartSegment seg : segments) {
                if (seg.value() <= 0)
                    continue;
                double fraction = (double) seg.value() / total;
                double strokeLength = fraction * circumference;
                double strokeOffset = -accumulated * circumference;
                accumulated += fraction;

                sb.append("      <circle cx=\"").append(center).append("\" cy=\"").append(center).append("\" r=\"")
                        .append(radius)
                        .append("\" fill=\"none\" stroke=\"").append(seg.color()).append("\" stroke-width=\"")
                        .append(strokeWidth)
                        .append("\" stroke-dasharray=\"")
                        .append(String.format(java.util.Locale.US, "%.2f %.2f", strokeLength, circumference))
                        .append("\" stroke-dashoffset=\"")
                        .append(String.format(java.util.Locale.US, "%.2f", strokeOffset))
                        .append("\" transform=\"rotate(-90 ").append(center).append(" ").append(center)
                        .append(")\" />\n");
            }
        }

        // Center text
        sb.append("      <text x=\"").append(center).append("\" y=\"").append(center - 5)
                .append("\" text-anchor=\"middle\" dominant-baseline=\"central\" fill=\"#ffffff\" font-size=\"34\" font-weight=\"800\" font-family=\"sans-serif\">")
                .append(escapeHtml(centerTitle)).append("</text>\n");
        if (centerSubtitle != null && !centerSubtitle.isBlank()) {
            sb.append("      <text x=\"").append(center).append("\" y=\"").append(center + 24)
                    .append("\" text-anchor=\"middle\" fill=\"#94a3b8\" font-size=\"12\" font-weight=\"700\" font-family=\"sans-serif\" letter-spacing=\"0.08em\">")
                    .append(escapeHtml(centerSubtitle)).append("</text>\n");
        }

        sb.append("    </svg>\n");
        sb.append("  </div>\n");

        // Structured Legend Pills
        sb.append("  <div class=\"donut-legend\">\n");
        for (ChartSegment seg : segments) {
            int pct = total > 0 ? (int) Math.round(((double) seg.value() / total) * 100) : 0;
            sb.append("    <div class=\"legend-pill\">\n");
            sb.append("      <span class=\"legend-dot\" style=\"background-color:").append(seg.color())
                    .append(";\"></span>\n");
            sb.append("      <span class=\"legend-label\">").append(escapeHtml(seg.label())).append("</span>\n");
            sb.append("      <span class=\"legend-val\">").append(seg.value()).append(" <span class=\"text-dim\">(")
                    .append(pct).append("%)</span></span>\n");
            sb.append("    </div>\n");
        }
        sb.append("  </div>\n");
        sb.append("</div>\n");

        return sb.toString();
    }

    /**
     * Generates a self-contained, beautifully styled HTML report for an individual
     * test execution.
     */
    public String exportExecutionToHtml(ExecutionResult result) {
        return exportExecutionToHtml(result, List.of());
    }

    public String exportExecutionToHtml(ExecutionResult result, List<com.openautomate.dto.browser.ConsoleMessageDto> consoleMessages) {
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

        boolean isDataDrivenParent = result.getTotalIterations() != null && result.getTotalIterations() > 0
                && result.getDataIterationIndex() == null;

        List<ExecutionResult> iterations = isDataDrivenParent && result.getChildIterations() != null
                ? result.getChildIterations()
                : List.of();
        int totalIterations = result.getTotalIterations() != null ? result.getTotalIterations() : iterations.size();
        long iterPassed = iterations.stream().filter(it -> it.getStatus() == ExecutionStatus.PASSED).count();
        long iterFailed = iterations.stream().filter(it -> it.getStatus() == ExecutionStatus.FAILED).count();
        long iterError = iterations.stream().filter(it -> it.getStatus() == ExecutionStatus.ERROR).count();
        long iterSkipped = iterations.stream()
                .filter(it -> it.getStatus() == ExecutionStatus.SKIPPED || it.getStatus() == ExecutionStatus.CANCELLED)
                .count();
        long iterTerminal = iterPassed + iterFailed + iterError;
        int iterPassRate = iterTerminal > 0 ? (int) Math.round(((double) iterPassed / iterTerminal) * 100) : 0;

        List<StepExecutionResult> steps = result.getStepResults() != null ? result.getStepResults() : List.of();
        int totalSteps = result.getTotalSteps() > 0 ? result.getTotalSteps() : steps.size();
        long passedCount = steps.stream().filter(s -> s.getStatus() == StepExecutionStatus.PASSED).count();
        long failedCount = steps.stream().filter(s -> s.getStatus() == StepExecutionStatus.FAILED).count();
        long errorCount = steps.stream().filter(s -> s.getStatus() == StepExecutionStatus.ERROR).count();
        long skippedCount = steps.stream().filter(
                s -> s.getStatus() == StepExecutionStatus.SKIPPED || s.getStatus() == StepExecutionStatus.CANCELLED)
                .count();
        long notRunCount = Math.max(0, totalSteps - (passedCount + failedCount + errorCount + skippedCount));
        long terminalStepCount = passedCount + failedCount + errorCount;
        int stepPassRate = terminalStepCount > 0 ? (int) Math.round(((double) passedCount / terminalStepCount) * 100)
                : 0;

        List<ChartSegment> segments = isDataDrivenParent
                ? List.of(
                        new ChartSegment("Passed", (int) iterPassed, "#10b981"),
                        new ChartSegment("Failed", (int) iterFailed, "#ef4444"),
                        new ChartSegment("Error", (int) iterError, "#f59e0b"),
                        new ChartSegment("Skipped", (int) iterSkipped, "#64748b"))
                : List.of(
                        new ChartSegment("Passed", (int) passedCount, "#10b981"),
                        new ChartSegment("Failed", (int) failedCount, "#ef4444"),
                        new ChartSegment("Error", (int) errorCount, "#f59e0b"),
                        new ChartSegment("Skipped", (int) (skippedCount + notRunCount), "#64748b"));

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
        sb.append("        <span class=\"badge\" style=\"background:").append(statusBg).append(";color:")
                .append(statusColor).append(";border:1px solid ").append(statusColor).append(";\">")
                .append(escapeHtml(status)).append("</span>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"meta-row\">\n");
        sb.append("        <span><strong>Execution ID:</strong> <code>").append(escapeHtml(result.getExecutionId()))
                .append("</code></span>\n");
        sb.append("        <span><strong>Project ID:</strong> <code>").append(escapeHtml(result.getProjectId()))
                .append("</code></span>\n");
        sb.append("        <span><strong>Test Case ID:</strong> <code>").append(escapeHtml(result.getTestCaseId()))
                .append("</code></span>\n");
        if (result.getBrowser() != null) {
            sb.append("        <span><strong>Browser:</strong> <code>")
                    .append(escapeHtml(String.valueOf(result.getBrowser()))).append("</code></span>\n");
        }
        if (isDataDrivenParent) {
            sb.append(
                    "        <span><strong>Type:</strong> <span class=\"badge-strat\">DATA-DRIVEN EXECUTION</span></span>\n");
            if (result.getDatasetPath() != null) {
                sb.append("        <span><strong>Dataset:</strong> <code>").append(escapeHtml(result.getDatasetPath()))
                        .append("</code></span>\n");
            }
            sb.append("        <span><strong>Iterations:</strong> <code>").append(totalIterations)
                    .append("</code></span>\n");
        } else if (result.getDataIterationIndex() != null) {
            sb.append("        <span><strong>Iteration:</strong> <code>").append(result.getDataIterationIndex())
                    .append(result.getTotalIterations() != null ? " / " + result.getTotalIterations() : "")
                    .append("</code></span>\n");
            if (result.getIterationDataSummary() != null && !result.getIterationDataSummary().isBlank()) {
                sb.append("        <span>").append(renderViewDatasetButton(result.getDataIterationIndex(),
                        result.getTestCaseName(), result.getIterationDataSummary())).append("</span>\n");
            }
        }
        sb.append("      </div>\n");
        sb.append("    </header>\n");

        // Redesigned Executive Hero Section
        sb.append("    <div class=\"analytics-hero-panel\">\n");
        sb.append("      <div class=\"hero-chart-card\">\n");
        sb.append("        <div class=\"card-title-bar\"><span class=\"card-title-text\">")
                .append(isDataDrivenParent ? "DATA-DRIVEN EXECUTION OUTCOME" : "TEST RUN OUTCOME")
                .append("</span></div>\n");
        sb.append(renderStaticSvgDonut(
                isDataDrivenParent ? totalIterations : totalSteps,
                segments,
                isDataDrivenParent ? (iterTerminal > 0 ? (iterPassRate + "%") : "—")
                        : (terminalStepCount > 0 ? (stepPassRate + "%") : "—"),
                "PASS RATE"));
        sb.append("      </div>\n");

        sb.append("      <div class=\"hero-kpi-grid\">\n");
        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">OVERALL RESULT</div>\n");
        sb.append("          <div class=\"kpi-value-row\">\n");
        sb.append("            <span class=\"kpi-status-text\" style=\"color:").append(statusColor).append(";\">")
                .append(escapeHtml(status)).append("</span>\n");
        if (isDataDrivenParent) {
            if (iterTerminal > 0) {
                sb.append("            <span class=\"kpi-rate-badge\" style=\"border-color:").append(statusColor)
                        .append(";color:").append(statusColor).append(";\">(").append(iterPassRate)
                        .append("%)</span>\n");
            } else {
                sb.append(
                        "            <span class=\"kpi-rate-badge\" style=\"border-color:var(--border);color:var(--text-muted);\">(")
                        .append("—").append(")</span>\n");
            }
            sb.append("          </div>\n");
            sb.append("          <div class=\"kpi-subtext\">").append(iterPassed).append(" of ").append(totalIterations)
                    .append(" iterations passed</div>\n");
        } else {
            if (terminalStepCount > 0) {
                sb.append("            <span class=\"kpi-rate-badge\" style=\"border-color:").append(statusColor)
                        .append(";color:").append(statusColor).append(";\">(").append(stepPassRate)
                        .append("%)</span>\n");
            } else {
                sb.append(
                        "            <span class=\"kpi-rate-badge\" style=\"border-color:var(--border);color:var(--text-muted);\">(")
                        .append("—").append(")</span>\n");
            }
            sb.append("          </div>\n");
            sb.append("          <div class=\"kpi-subtext\">").append(passedCount).append(" of ").append(totalSteps)
                    .append(" steps passed</div>\n");
        }
        sb.append("        </div>\n");

        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">EXECUTION DURATION</div>\n");
        sb.append("          <div class=\"kpi-value\">").append(durationStr).append("</div>\n");
        sb.append("          <div class=\"kpi-subtext\">Total elapsed execution runtime</div>\n");
        sb.append("        </div>\n");

        sb.append("        <div class=\"kpi-card\">\n");
        if (isDataDrivenParent) {
            sb.append("          <div class=\"kpi-label\">ITERATIONS BREAKDOWN</div>\n");
            sb.append("          <div class=\"kpi-value\">").append(totalIterations)
                    .append(" <span class=\"kpi-unit-type\">Iterations</span></div>\n");
            sb.append("          <div class=\"kpi-subtext\">Passed: ").append(iterPassed).append(" | Failed: ")
                    .append(iterFailed + iterError).append(" | Skipped: ").append(iterSkipped).append("</div>\n");
        } else {
            sb.append("          <div class=\"kpi-label\">STEPS BREAKDOWN</div>\n");
            sb.append("          <div class=\"kpi-value\">").append(totalSteps)
                    .append(" <span class=\"kpi-unit-type\">Steps</span></div>\n");
            sb.append("          <div class=\"kpi-subtext\">Passed: ").append(passedCount).append(" | Failed: ")
                    .append(failedCount + errorCount).append(" | Skipped: ").append(skippedCount + notRunCount)
                    .append("</div>\n");
        }
        sb.append("        </div>\n");

        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">EXECUTION TIMELINE</div>\n");
        sb.append("          <div class=\"kpi-time-item\"><span class=\"time-tag\">Start</span> <code>")
                .append(escapeHtml(startTimeStr)).append("</code></div>\n");
        sb.append("          <div class=\"kpi-time-item\"><span class=\"time-tag\">End</span> <code>")
                .append(escapeHtml(endTimeStr)).append("</code></div>\n");
        sb.append("        </div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Effective Execution Settings
        sb.append("    <div class=\"section-title\">Effective Execution Settings</div>\n");
        sb.append("    <div class=\"grid-metrics\" style=\"margin-bottom:28px;\">\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Trace Recording Mode</div>\n");
        String traceModeLabel = result.getTraceMode() != null ? result.getTraceMode().name() : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(escapeHtml(traceModeLabel))
                .append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Failure Screenshot</div>\n");
        String shotFail = result.getScreenshotOnFailure() != null
                ? (result.getScreenshotOnFailure() ? "Enabled" : "Disabled")
                : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(shotFail).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Step Screenshots</div>\n");
        String beforeStep = result.getScreenshotBeforeStep() != null
                ? (result.getScreenshotBeforeStep() ? "Before: Yes" : "Before: No")
                : "Before: N/A";
        String afterStep = result.getScreenshotAfterStep() != null
                ? (result.getScreenshotAfterStep() ? "After: Yes" : "After: No")
                : "After: N/A";
        sb.append("        <div class=\"metric-value\" style=\"font-size:14px;\">").append(beforeStep).append(" | ")
                .append(afterStep).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Full Page Capture</div>\n");
        String fullPage = result.getFullPageScreenshot() != null
                ? (result.getFullPageScreenshot() ? "Enabled" : "Disabled")
                : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(fullPage).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Error Banner if failed
        if (result.getErrorMessage() != null && !result.getErrorMessage().isBlank()) {
            sb.append("    <div class=\"error-banner\">\n");
            sb.append("      <div class=\"error-title\">Execution Error</div>\n");
            sb.append("      <div class=\"error-message\">").append(escapeHtml(maskSensitive(result.getErrorMessage())))
                    .append("</div>\n");

            if (result.getFailureDetails() != null) {
                StepFailureDetails fd = result.getFailureDetails();
                if (fd.getDiagnosticCode() != null || fd.getExpectedValue() != null || fd.getActualValue() != null) {
                    sb.append(
                            "      <div class=\"diagnostics-title\" style=\"margin-top:10px;\">Assertion Diagnostics:</div>\n");
                    sb.append("      <div class=\"diagnostics-list\">\n");
                    if (fd.getDiagnosticCode() != null) {
                        sb.append(
                                "        <div class=\"diag-item\"><span class=\"diag-priority\">[Code]</span> <code class=\"diag-val\">")
                                .append(escapeHtml(fd.getDiagnosticCode())).append("</code></div>\n");
                    }
                    if (fd.getComparisonMode() != null) {
                        sb.append(
                                "        <div class=\"diag-item\"><span class=\"diag-priority\">[Mode]</span> <code class=\"diag-val\">")
                                .append(escapeHtml(fd.getComparisonMode())).append("</code></div>\n");
                    }
                    if (fd.getExpectedValue() != null) {
                        sb.append(
                                "        <div class=\"diag-item\"><span class=\"diag-priority\">[Expected]</span> <code class=\"diag-val\">")
                                .append(escapeHtml(maskSensitive(fd.getExpectedValue()))).append("</code></div>\n");
                    }
                    if (fd.getActualValue() != null) {
                        sb.append(
                                "        <div class=\"diag-item\"><span class=\"diag-priority\">[Actual]</span> <code class=\"diag-val\">")
                                .append(escapeHtml(maskSensitive(fd.getActualValue()))).append("</code></div>\n");
                    }
                    sb.append("      </div>\n");
                }
            }

            if (result.getFailureDetails() != null && result.getFailureDetails().getLocatorAttempts() != null
                    && !result.getFailureDetails().getLocatorAttempts().isEmpty()) {
                sb.append("      <div class=\"diagnostics-title\">Smart Locator Cascade Diagnostics:</div>\n");
                sb.append("      <div class=\"diagnostics-list\">\n");
                for (LocatorAttempt att : result.getFailureDetails().getLocatorAttempts()) {
                    sb.append("        <div class=\"diag-item\">\n");
                    sb.append("          <span class=\"diag-priority\">[Priority ").append(att.getPriority())
                            .append("]</span>\n");
                    sb.append("          <span class=\"diag-strategy\">")
                            .append(escapeHtml(String.valueOf(att.getStrategy()))).append(":</span>\n");
                    sb.append("          <code class=\"diag-val\">\"").append(escapeHtml(att.getLocatorValue()))
                            .append("\"</code> &rarr;\n");
                    sb.append("          <span class=\"diag-msg\">").append(escapeHtml(att.getMessage()))
                            .append("</span>\n");
                    sb.append("        </div>\n");
                }
                sb.append("      </div>\n");
            }
            sb.append("    </div>\n");
        }

        // Screenshots Gallery (if any)
        if (result.getScreenshots() != null && !result.getScreenshots().isEmpty()) {
            sb.append("    <div class=\"section-title\">Execution Evidence Screenshots (")
                    .append(result.getScreenshots().size()).append(")</div>\n");
            sb.append("    <div class=\"screenshots-grid\">\n");
            for (ScreenshotArtifact shot : result.getScreenshots()) {
                sb.append("      <div class=\"screenshot-card\">\n");
                sb.append("        <div class=\"shot-header\">\n");
                sb.append("          <span>Step #").append(shot.getStepIndex()).append(" (")
                        .append(escapeHtml(String.valueOf(shot.getPhase()))).append(")</span>\n");
                sb.append("          <a href=\"").append(escapeHtml(shot.getStorageKey()))
                        .append("\" target=\"_blank\">View Full</a>\n");
                sb.append("        </div>\n");
                sb.append("        <a href=\"").append(escapeHtml(shot.getStorageKey()))
                        .append("\" target=\"_blank\">\n");
                sb.append("          <img src=\"").append(escapeHtml(shot.getStorageKey())).append("\" alt=\"Step ")
                        .append(shot.getStepIndex()).append(" Screenshot\" class=\"shot-img\" />\n");
                sb.append("        </a>\n");
                sb.append("      </div>\n");
            }
            sb.append("    </div>\n");
        }

        // Slowest Steps / Iterations Duration Analysis
        if (isDataDrivenParent) {
            if (!iterations.isEmpty()) {
                List<ExecutionResult> slowestIters = iterations.stream()
                        .filter(it -> it.getDurationMs() > 0)
                        .sorted((a, b) -> Long.compare(b.getDurationMs(), a.getDurationMs()))
                        .limit(5)
                        .toList();

                if (!slowestIters.isEmpty()) {
                    long maxDuration = slowestIters.get(0).getDurationMs();
                    sb.append("    <div class=\"section-title\">Slowest Iterations Performance Ranking</div>\n");
                    sb.append("    <div class=\"metric-card\" style=\"margin-bottom:28px;\">\n");
                    for (ExecutionResult slow : slowestIters) {
                        double pct = maxDuration > 0 ? ((double) slow.getDurationMs() / maxDuration) * 100 : 0;
                        String barColor = slow.getStatus() == ExecutionStatus.PASSED ? "#10b981" : "#ef4444";
                        int iterIdx = slow.getDataIterationIndex() != null ? slow.getDataIterationIndex() : 1;
                        sb.append("      <div style=\"margin-bottom:10px;\">\n");
                        sb.append(
                                "        <div style=\"display:flex;justify-content:space-between;font-size:12px;margin-bottom:3px;\">\n");
                        sb.append("          <span><strong>Iteration #").append(iterIdx).append("</strong></span>\n");
                        sb.append("          <span class=\"font-mono\">")
                                .append(String.format("%.2f s", slow.getDurationMs() / 1000.0)).append("</span>\n");
                        sb.append("        </div>\n");
                        sb.append("        <div class=\"bar-container\"><div class=\"bar-fill\" style=\"width:")
                                .append(String.format(java.util.Locale.US, "%.1f", pct))
                                .append("%;background:").append(barColor).append(";\"></div></div>\n");
                        sb.append("      </div>\n");
                    }
                    sb.append("    </div>\n");
                }
            }
        } else if (!steps.isEmpty()) {
            List<StepExecutionResult> slowestSteps = steps.stream()
                    .filter(s -> s.getDurationMs() > 0)
                    .sorted((a, b) -> Long.compare(b.getDurationMs(), a.getDurationMs()))
                    .limit(5)
                    .toList();

            if (!slowestSteps.isEmpty()) {
                long maxDuration = slowestSteps.get(0).getDurationMs();
                sb.append("    <div class=\"section-title\">Slowest Steps Performance Ranking</div>\n");
                sb.append("    <div class=\"metric-card\" style=\"margin-bottom:28px;\">\n");
                for (StepExecutionResult slow : slowestSteps) {
                    double pct = maxDuration > 0 ? ((double) slow.getDurationMs() / maxDuration) * 100 : 0;
                    String barColor = slow.getStatus() == StepExecutionStatus.PASSED ? "#10b981" : "#ef4444";
                    sb.append("      <div style=\"margin-bottom:10px;\">\n");
                    sb.append(
                            "        <div style=\"display:flex;justify-content:space-between;font-size:12px;margin-bottom:3px;\">\n");
                    String actionLabel = slow.getAction() != null ? slow.getAction().name()
                            : (slow.getNodeType() != null ? slow.getNodeType().name() : "NODE");
                    sb.append("          <span><strong>Step ").append(slow.getStepIndex()).append(":</strong> ")
                            .append(escapeHtml(slow.getStepName())).append(" <span class=\"text-dim\">(")
                            .append(escapeHtml(actionLabel)).append(")</span></span>\n");
                    sb.append("          <span class=\"font-mono\">").append(slow.getDurationMs())
                            .append(" ms</span>\n");
                    sb.append("        </div>\n");
                    sb.append("        <div class=\"bar-container\"><div class=\"bar-fill\" style=\"width:")
                            .append(String.format(java.util.Locale.US, "%.1f", pct))
                            .append("%;background:").append(barColor).append(";\"></div></div>\n");
                    sb.append("      </div>\n");
                }
                sb.append("    </div>\n");
            }
        }

        // Steps or Iterations Table
        if (isDataDrivenParent) {
            sb.append("    <div class=\"section-title\">Data-Driven Iterations Breakdown (").append(totalIterations)
                    .append(" Iterations)</div>\n");
            sb.append("    <table class=\"steps-table\">\n");
            sb.append("      <thead>\n");
            sb.append("        <tr>\n");
            sb.append("          <th style=\"width:45px;\">#</th>\n");
            sb.append("          <th>Dataset Input Variables</th>\n");
            sb.append("          <th style=\"width:140px;\">Steps Progress</th>\n");
            sb.append("          <th style=\"width:90px;\">Duration</th>\n");
            sb.append("          <th style=\"width:90px;\">Status</th>\n");
            sb.append("          <th>Diagnostics / Failure Message</th>\n");
            sb.append("          <th style=\"width:190px;\">Evidence & Reports</th>\n");
            sb.append("        </tr>\n");
            sb.append("      </thead>\n");
            sb.append("      <tbody>\n");

            for (ExecutionResult iter : iterations) {
                String iterStatus = iter.getStatus() != null ? iter.getStatus().name() : "UNKNOWN";
                String badgeClass = switch (iterStatus) {
                    case "PASSED" -> "badge-passed";
                    case "FAILED", "ERROR" -> "badge-failed";
                    case "SKIPPED", "CANCELLED" -> "badge-skipped";
                    default -> "badge-default";
                };

                int iterIdx = iter.getDataIterationIndex() != null ? iter.getDataIterationIndex() : 1;
                List<StepExecutionResult> iterSteps = iter.getStepResults() != null ? iter.getStepResults() : List.of();
                long iterPassedSteps = iterSteps.stream().filter(s -> s.getStatus() == StepExecutionStatus.PASSED)
                        .count();
                int iterTotalSteps = iter.getTotalSteps() > 0 ? iter.getTotalSteps() : iterSteps.size();

                sb.append("        <tr class=\"")
                        .append(iterStatus.equals("FAILED") || iterStatus.equals("ERROR") ? "tr-failed" : "")
                        .append("\">\n");
                sb.append("          <td class=\"text-center font-mono\">#").append(iterIdx).append("</td>\n");
                sb.append("          <td>\n");
                if (iter.getIterationDataSummary() != null && !iter.getIterationDataSummary().isBlank()) {
                    sb.append(renderViewDatasetButton(iterIdx,
                            result.getTestCaseName() != null ? result.getTestCaseName() : "Iteration " + iterIdx,
                            iter.getIterationDataSummary()));
                } else {
                    sb.append("            <span class=\"text-dim\">-</span>\n");
                }
                sb.append("          </td>\n");
                sb.append("          <td>");
                if (iterTotalSteps > 0) {
                    sb.append("<span class=\"font-mono\">").append(iterPassedSteps).append(" / ").append(iterTotalSteps)
                            .append(" passed</span>");
                } else {
                    sb.append("<span class=\"text-dim\">-</span>");
                }
                sb.append("</td>\n");
                sb.append("          <td class=\"font-mono\">")
                        .append(String.format("%.2f s", iter.getDurationMs() / 1000.0)).append("</td>\n");
                sb.append("          <td><span class=\"badge ").append(badgeClass).append("\">")
                        .append(escapeHtml(iterStatus)).append("</span></td>\n");
                sb.append("          <td>\n");
                if (iter.getErrorMessage() != null && !iter.getErrorMessage().isBlank()) {
                    sb.append(
                            renderExpandableErrorMessage(iter.getErrorMessage(), "Iteration #" + iterIdx + " Failure"));
                } else if ("PASSED".equals(iterStatus)) {
                    sb.append(
                            "            <span style=\"color:#10b981;font-size:12px;font-weight:500;\">&#10003; All steps passed</span>\n");
                } else {
                    sb.append("            <span class=\"text-dim\">-</span>\n");
                }
                sb.append("          </td>\n");
                sb.append("          <td>\n");
                sb.append("            <div style=\"display:flex;align-items:center;gap:8px;flex-wrap:wrap;\">\n");
                if (iter.getExecutionId() != null) {
                    sb.append("              <a href=\"/api/v1/projects/").append(escapeHtml(result.getProjectId()))
                            .append("/executions/").append(escapeHtml(iter.getExecutionId()))
                            .append("/report.html\" class=\"report-link\" target=\"_blank\">")
                            .append("<span>HTML Report</span> <span class=\"link-arrow\">&nearr;</span></a>\n");
                }
                boolean hasTrace = (iter.getTraceArtifact() != null
                        && iter.getTraceArtifact().getStatus() == TraceCaptureStatus.RECORDED)
                        || (result.getTraceMode() != null && result.getTraceMode() != TraceRecordingMode.OFF
                                && ("FAILED".equals(iterStatus) || "ERROR".equals(iterStatus)
                                        || result.getTraceMode() == TraceRecordingMode.ALL));
                if (hasTrace && iter.getExecutionId() != null) {
                    sb.append("              <a href=\"/api/v1/projects/").append(escapeHtml(result.getProjectId()))
                            .append("/executions/").append(escapeHtml(iter.getExecutionId()))
                            .append("/traces\" class=\"report-link\" target=\"_blank\" style=\"border-color:rgba(56,189,248,0.4);color:#38bdf8;\">")
                            .append("<span>Trace</span> <span class=\"link-arrow\">&darr;</span></a>\n");
                }
                sb.append("            </div>\n");
                sb.append("          </td>\n");
                sb.append("        </tr>\n");
            }

            sb.append("      </tbody>\n");
            sb.append("    </table>\n");
        } else {
            // Compute invocation depth map for hierarchical tree indentation
            java.util.Map<String, Integer> depthByInvId = new java.util.HashMap<>();
            for (StepExecutionResult s : steps) {
                if (s.getInvocationId() != null) {
                    int d = 0;
                    if (s.getParentInvocationId() != null && depthByInvId.containsKey(s.getParentInvocationId())) {
                        d = depthByInvId.get(s.getParentInvocationId()) + 1;
                    }
                    depthByInvId.put(s.getInvocationId(), d);
                }
            }

            List<ScreenshotArtifact> shots = result.getScreenshots() != null ? result.getScreenshots() : List.of();
            List<com.openautomate.dto.browser.ConsoleMessageDto> consoleMsgs = consoleMessages != null
                    ? consoleMessages
                    : List.of();

            // Evidence Summary (Trace / Video) if present
            if ((result.getTraceArtifact() != null && result.getTraceArtifact().getStatus() == TraceCaptureStatus.RECORDED)
                    || (result.getVideoArtifacts() != null && !result.getVideoArtifacts().isEmpty())) {
                sb.append("    <div class=\"section-title\">Execution Evidence</div>\n");
                sb.append("    <div class=\"grid-metrics\" style=\"margin-bottom:24px;\">\n");
                if (result.getTraceArtifact() != null && result.getTraceArtifact().getStatus() == TraceCaptureStatus.RECORDED) {
                    sb.append("      <div class=\"metric-card\">\n");
                    sb.append("        <div class=\"metric-label\">Playwright Trace</div>\n");
                    sb.append("        <div class=\"metric-sub\" style=\"margin-top:6px;\"><a href=\"/api/v1/projects/")
                            .append(escapeHtml(result.getProjectId())).append("/executions/")
                            .append(escapeHtml(result.getExecutionId())).append("/traces\" target=\"_blank\">")
                            .append(escapeHtml(result.getTraceArtifact().getFilename() != null
                                    ? result.getTraceArtifact().getFilename()
                                    : "trace.zip"))
                            .append("</a> (").append(result.getTraceArtifact().getFileSizeBytes()).append(" bytes)</div>\n");
                    sb.append("      </div>\n");
                }
                if (result.getVideoArtifacts() != null && !result.getVideoArtifacts().isEmpty()) {
                    sb.append("      <div class=\"metric-card\">\n");
                    sb.append("        <div class=\"metric-label\">Recorded Videos</div>\n");
                    for (VideoArtifact v : result.getVideoArtifacts()) {
                        sb.append("        <div class=\"metric-sub\" style=\"margin-top:4px;\"><code>")
                                .append(escapeHtml(v.getFilename() != null ? v.getFilename() : "video.webm"))
                                .append("</code></div>\n");
                    }
                    sb.append("      </div>\n");
                }
                sb.append("    </div>\n");
            }

            // Hierarchical Steps Table with Phase 8 filter toolbar
            sb.append("    <div style=\"display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:12px;margin-bottom:12px;\">\n");
            sb.append("      <div class=\"section-title\" style=\"margin-bottom:0;\">Hierarchical Execution Tree &amp; Step Results</div>\n");
            sb.append("      <div style=\"display:flex;align-items:center;gap:14px;font-size:12px;color:var(--text-muted);\">\n");
            sb.append("        <label style=\"display:inline-flex;align-items:center;gap:6px;cursor:pointer;\"><input type=\"checkbox\" id=\"filter-hide-bnt\" onchange=\"applyStepFilters()\" /> Hide BRANCH_NOT_TAKEN</label>\n");
            sb.append("        <label style=\"display:inline-flex;align-items:center;gap:6px;cursor:pointer;\"><input type=\"checkbox\" id=\"filter-failure-only\" onchange=\"applyStepFilters()\" /> Show Failure Path Only</label>\n");
            sb.append("      </div>\n");
            sb.append("    </div>\n");
            sb.append("    <table class=\"steps-table\">\n");
            sb.append("      <thead>\n");
            sb.append("        <tr>\n");
            sb.append("          <th style=\"width:52px;\">Seq</th>\n");
            sb.append("          <th>Invocation / Node</th>\n");
            sb.append("          <th>Type / Action</th>\n");
            sb.append("          <th>Target Object</th>\n");
            sb.append("          <th>Evidence &amp; Context</th>\n");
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
                int seq = step.getExecutionSeq() > 0 ? step.getExecutionSeq() : step.getStepIndex();
                int depth = step.getInvocationId() != null ? depthByInvId.getOrDefault(step.getInvocationId(), 0) : 0;
                String skipReason = step.getSkipReason() != null ? step.getSkipReason() : "";
                boolean isFailedRow = "FAILED".equals(stepStatus) || "ERROR".equals(stepStatus);

                // Correlated screenshots by invocationId first, then stepIndex
                List<ScreenshotArtifact> matchedShots = shots.stream()
                        .filter(sc -> (step.getInvocationId() != null && step.getInvocationId().equals(sc.getInvocationId()))
                                || (sc.getInvocationId() == null && sc.getStepIndex() == step.getStepIndex()))
                        .toList();
                // Correlated console errors by invocationId first, then stepIndex
                List<com.openautomate.dto.browser.ConsoleMessageDto> matchedConsoleErrors = consoleMsgs.stream()
                        .filter(cm -> "ERROR".equalsIgnoreCase(cm.getLevel()))
                        .filter(cm -> (step.getInvocationId() != null && step.getInvocationId().equals(cm.getInvocationId()))
                                || (cm.getInvocationId() == null && cm.getStepIndex() != null && cm.getStepIndex() == step.getStepIndex()))
                        .toList();

                sb.append("        <tr class=\"step-row ")
                        .append(isFailedRow ? "tr-failed" : "")
                        .append("\" data-status=\"").append(escapeHtml(stepStatus))
                        .append("\" data-skip-reason=\"").append(escapeHtml(skipReason))
                        .append("\" data-invocation-id=\"").append(escapeHtml(step.getInvocationId() != null ? step.getInvocationId() : ""))
                        .append("\">\n");
                sb.append("          <td class=\"text-center font-mono\">#").append(seq).append("</td>\n");
                sb.append("          <td style=\"padding-left:").append(14 + depth * 18).append("px;\">");
                if (depth > 0) {
                    sb.append("<span class=\"text-dim\" style=\"margin-right:6px;\">&#8627;</span>");
                }
                sb.append("<strong>").append(escapeHtml(step.getStepName())).append("</strong>\n");
                if (step.getExecutionPath() != null && !step.getExecutionPath().isBlank()) {
                    sb.append("            <div class=\"text-dim font-mono\" style=\"font-size:10px;margin-top:2px;\">")
                            .append(escapeHtml(step.getExecutionPath())).append("</div>\n");
                }
                if (step.getErrorMessage() != null && !step.getErrorMessage().isBlank()) {
                    sb.append(renderExpandableErrorMessage(step.getErrorMessage(),
                            "Invocation #" + seq + ": " + step.getStepName()));
                }
                sb.append("          </td>\n");
                String actionCell = step.getAction() != null ? step.getAction().name()
                        : (step.getNodeType() != null ? step.getNodeType().name() : "-");
                sb.append("          <td><code>").append(escapeHtml(actionCell)).append("</code>");
                if (step.getNodeType() != null && step.getAction() != null) {
                    sb.append(" <span class=\"badge-strat\">").append(escapeHtml(step.getNodeType().name())).append("</span>");
                }
                if (step.getBranchKey() != null) {
                    sb.append(" <span class=\"badge-strat\">branch:").append(escapeHtml(step.getBranchKey())).append("</span>");
                }
                if (step.getLoopIteration() != null) {
                    sb.append(" <span class=\"badge-strat\">iter#").append(step.getLoopIteration()).append("</span>");
                }
                if (step.getAttemptNumber() != null && step.getAttemptNumber() > 1) {
                    sb.append(" <span class=\"badge-strat\">attempt#").append(step.getAttemptNumber()).append("</span>");
                }
                if (!skipReason.isBlank()) {
                    sb.append(" <span class=\"badge-strat\">").append(escapeHtml(skipReason)).append("</span>");
                }
                sb.append("</td>\n");
                sb.append("          <td>")
                        .append(step.getResolvedObjectName() != null ? escapeHtml(step.getResolvedObjectName())
                                : "<span class=\"text-dim\">-</span>")
                        .append("</td>\n");
                sb.append("          <td>\n");
                boolean hasEvidence = false;
                if (!matchedShots.isEmpty()) {
                    hasEvidence = true;
                    for (ScreenshotArtifact sc : matchedShots) {
                        sb.append("            <div class=\"font-mono\" style=\"font-size:11px;color:#38bdf8;\">&#128247; ")
                                .append(escapeHtml(sc.getFilename() != null ? sc.getFilename() : "screenshot.png"))
                                .append("</div>\n");
                    }
                }
                if (!matchedConsoleErrors.isEmpty()) {
                    hasEvidence = true;
                    sb.append("            <div class=\"font-mono\" style=\"font-size:11px;color:#f87171;\">&#9888; ")
                            .append(matchedConsoleErrors.size()).append(" console error(s)</div>\n");
                }
                if (step.getMatchedLocatorStrategy() != null && step.getMatchedLocatorValue() != null) {
                    hasEvidence = true;
                    sb.append("            <span class=\"badge-strat\">")
                            .append(escapeHtml(String.valueOf(step.getMatchedLocatorStrategy()))).append("</span>\n");
                    sb.append("            <code class=\"font-mono\">")
                            .append(escapeHtml(step.getMatchedLocatorValue())).append("</code>\n");
                }
                if (!hasEvidence) {
                    sb.append("            <span class=\"text-dim\">-</span>\n");
                }
                sb.append("          </td>\n");
                sb.append("          <td class=\"font-mono\">").append(step.getDurationMs()).append(" ms</td>\n");
                sb.append("          <td><span class=\"badge ").append(badgeClass).append("\">")
                        .append(escapeHtml(stepStatus)).append("</span></td>\n");
                sb.append("        </tr>\n");
            }

            sb.append("      </tbody>\n");
            sb.append("    </table>\n");
        }

        // Footer
        sb.append("    <footer class=\"footer\">\n");
        sb.append("      Generated by OpenAutomate &bull; Playwright Engine &bull; Standalone Execution Artifact\n");
        sb.append("    </footer>\n");

        sb.append("  </div>\n");
        sb.append(renderReportModalsAndScript());
        sb.append("</body>\n");
        sb.append("</html>\n");

        return sb.toString();
    }

    /**
     * Generates a self-contained, beautifully styled HTML report for a suite
     * execution.
     */
    public String exportSuiteToHtml(SuiteExecutionResult result) {
        StringBuilder sb = new StringBuilder();

        String status = result.getStatus() != null ? result.getStatus().name() : "UNKNOWN";
        String statusColor = switch (status) {
            case "PASSED" -> "#10b981";
            case "FAILED", "ERROR" -> "#ef4444";
            case "STOPPED", "CANCELLED" -> "#f59e0b";
            default -> "#6b7280";
        };
        String statusBg = switch (status) {
            case "PASSED" -> "rgba(16, 185, 129, 0.15)";
            case "FAILED", "ERROR" -> "rgba(239, 68, 68, 0.15)";
            case "STOPPED", "CANCELLED" -> "rgba(245, 158, 11, 0.15)";
            default -> "rgba(107, 114, 128, 0.15)";
        };

        String startTimeStr = result.getStartTime() != null ? TIME_FORMATTER.format(result.getStartTime()) : "N/A";
        String endTimeStr = result.getEndTime() != null ? TIME_FORMATTER.format(result.getEndTime()) : "N/A";
        String durationStr = String.format("%.2f s", result.getDurationMs() / 1000.0);

        List<TestCaseExecutionSummary> tcSummaries = result.getTestCaseResults() != null ? result.getTestCaseResults()
                : List.of();

        // Check if data-driven
        boolean isDataDriven = Boolean.TRUE.equals(result.getDataDriven()) ||
                (result.getDatasetPath() != null && !result.getDatasetPath().isBlank()) ||
                tcSummaries.stream().anyMatch(tc -> (tc.getTotalIterations() != null && tc.getTotalIterations() > 1)
                        || (tc.getIterationIndex() != null && tc.getIterationIndex() > 1));

        // Group test cases if data-driven
        java.util.Map<String, java.util.List<TestCaseExecutionSummary>> groupedByTestCase = new java.util.LinkedHashMap<>();
        for (TestCaseExecutionSummary tc : tcSummaries) {
            String key = tc.getTestCaseId() != null ? tc.getTestCaseId() : tc.getTestCaseName();
            groupedByTestCase.computeIfAbsent(key, k -> new java.util.ArrayList<>()).add(tc);
        }

        int totalPlannedUnits = isDataDriven ? tcSummaries.size()
                : (result.getTotalTestCases() > 0 ? result.getTotalTestCases() : tcSummaries.size());
        long passedCount = tcSummaries.stream().filter(tc -> tc.getStatus() == TestCaseExecutionSummaryStatus.PASSED)
                .count();
        long failedCount = tcSummaries.stream().filter(tc -> tc.getStatus() == TestCaseExecutionSummaryStatus.FAILED)
                .count();
        long errorCount = tcSummaries.stream().filter(tc -> tc.getStatus() == TestCaseExecutionSummaryStatus.ERROR)
                .count();
        long cancelledCount = tcSummaries.stream()
                .filter(tc -> tc.getStatus() == TestCaseExecutionSummaryStatus.CANCELLED).count();
        long skippedCount = tcSummaries.stream().filter(tc -> tc.getStatus() == TestCaseExecutionSummaryStatus.NOT_RUN)
                .count();
        long terminalUnits = passedCount + failedCount + errorCount + cancelledCount;
        int passRate = terminalUnits > 0 ? (int) Math.round(((double) passedCount / terminalUnits) * 100) : 0;

        List<ChartSegment> segments = List.of(
                new ChartSegment("Passed", (int) passedCount, "#10b981"),
                new ChartSegment("Failed", (int) failedCount, "#ef4444"),
                new ChartSegment("Error", (int) errorCount, "#f59e0b"),
                new ChartSegment("Cancelled", (int) cancelledCount, "#94a3b8"),
                new ChartSegment("Not Run", (int) skippedCount, "#64748b"));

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
        sb.append("        <span class=\"badge\" style=\"background:").append(statusBg).append(";color:")
                .append(statusColor).append(";border:1px solid ").append(statusColor).append(";\">")
                .append(escapeHtml(status)).append("</span>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"meta-row\">\n");
        sb.append("        <span><strong>Suite Execution ID:</strong> <code>")
                .append(escapeHtml(result.getSuiteExecutionId())).append("</code></span>\n");
        sb.append("        <span><strong>Project ID:</strong> <code>").append(escapeHtml(result.getProjectId()))
                .append("</code></span>\n");
        sb.append("        <span><strong>Suite ID:</strong> <code>").append(escapeHtml(result.getSuiteId()))
                .append("</code></span>\n");
        sb.append("        <span><strong>Browser Mode:</strong> <code>")
                .append(escapeHtml(String.valueOf(result.getBrowserMode()))).append("</code></span>\n");
        sb.append("        <span><strong>Failure Policy:</strong> <code>")
                .append(escapeHtml(String.valueOf(result.getFailurePolicy()))).append("</code></span>\n");
        if (isDataDriven) {
            sb.append("        <span class=\"badge-strat\">DATA-DRIVEN SUITE</span>\n");
        }
        sb.append("      </div>\n");
        sb.append("    </header>\n");

        // Redesigned Executive Hero Section
        sb.append("    <div class=\"analytics-hero-panel\">\n");
        sb.append("      <div class=\"hero-chart-card\">\n");
        sb.append(
                "        <div class=\"card-title-bar\"><span class=\"card-title-text\">TEST SUITE EXECUTION OUTCOME</span></div>\n");
        sb.append(renderStaticSvgDonut(totalPlannedUnits, segments, terminalUnits > 0 ? (passRate + "%") : "—",
                "PASS RATE"));
        sb.append("      </div>\n");

        sb.append("      <div class=\"hero-kpi-grid\">\n");
        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">OVERALL RESULT</div>\n");
        sb.append("          <div class=\"kpi-value-row\">\n");
        sb.append("            <span class=\"kpi-status-text\" style=\"color:").append(statusColor).append(";\">")
                .append(escapeHtml(status)).append("</span>\n");
        if (terminalUnits > 0) {
            sb.append("            <span class=\"kpi-rate-badge\" style=\"border-color:").append(statusColor)
                    .append(";color:").append(statusColor).append(";\">(").append(passRate).append("%)</span>\n");
        } else {
            sb.append(
                    "            <span class=\"kpi-rate-badge\" style=\"border-color:var(--border);color:var(--text-muted);\">(")
                    .append("—").append(")</span>\n");
        }
        sb.append("          </div>\n");
        sb.append("          <div class=\"kpi-subtext\">").append(passedCount).append(" of ").append(totalPlannedUnits)
                .append(" ").append(isDataDriven ? "iterations" : "test cases").append(" passed</div>\n");
        sb.append("        </div>\n");

        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">SUITE DURATION</div>\n");
        sb.append("          <div class=\"kpi-value\">").append(durationStr).append("</div>\n");
        sb.append("          <div class=\"kpi-subtext\">Total elapsed execution runtime</div>\n");
        sb.append("        </div>\n");

        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">PLANNED EXECUTION UNITS</div>\n");
        sb.append("          <div class=\"kpi-value\">").append(totalPlannedUnits)
                .append(" <span class=\"kpi-unit-type\">").append(isDataDriven ? "Iterations" : "Test Cases")
                .append("</span></div>\n");
        sb.append("          <div class=\"kpi-subtext\">Passed: ").append(passedCount).append(" | Failed: ")
                .append(failedCount + errorCount).append(" | Cancelled: ").append(cancelledCount).append(" | Not Run: ")
                .append(skippedCount).append("</div>\n");
        sb.append("        </div>\n");

        sb.append("        <div class=\"kpi-card\">\n");
        sb.append("          <div class=\"kpi-label\">EXECUTION TIMELINE</div>\n");
        sb.append("          <div class=\"kpi-time-item\"><span class=\"time-tag\">Start</span> <code>")
                .append(escapeHtml(startTimeStr)).append("</code></div>\n");
        sb.append("          <div class=\"kpi-time-item\"><span class=\"time-tag\">End</span> <code>")
                .append(escapeHtml(endTimeStr)).append("</code></div>\n");
        sb.append("        </div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Effective Execution Settings
        sb.append("    <div class=\"section-title\">Effective Suite Execution Settings</div>\n");
        sb.append("    <div class=\"grid-metrics\" style=\"margin-bottom:28px;\">\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Trace Recording Mode</div>\n");
        String traceModeLabel = result.getTraceMode() != null ? result.getTraceMode().name() : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(escapeHtml(traceModeLabel))
                .append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Failure Screenshot</div>\n");
        String shotFail = result.getScreenshotOnFailure() != null
                ? (result.getScreenshotOnFailure() ? "Enabled" : "Disabled")
                : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(shotFail).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Step Screenshots</div>\n");
        String beforeStep = result.getScreenshotBeforeStep() != null
                ? (result.getScreenshotBeforeStep() ? "Before: Yes" : "Before: No")
                : "Before: N/A";
        String afterStep = result.getScreenshotAfterStep() != null
                ? (result.getScreenshotAfterStep() ? "After: Yes" : "After: No")
                : "After: N/A";
        sb.append("        <div class=\"metric-value\" style=\"font-size:14px;\">").append(beforeStep).append(" | ")
                .append(afterStep).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("      <div class=\"metric-card\">\n");
        sb.append("        <div class=\"metric-label\">Full Page Capture</div>\n");
        String fullPage = result.getFullPageScreenshot() != null
                ? (result.getFullPageScreenshot() ? "Enabled" : "Disabled")
                : "Unavailable";
        sb.append("        <div class=\"metric-value\" style=\"font-size:16px;\">").append(fullPage).append("</div>\n");
        sb.append("      </div>\n");
        sb.append("    </div>\n");

        // Failure Summary
        if (result.getFailureSummary() != null && !result.getFailureSummary().isBlank()) {
            sb.append("    <div class=\"error-banner\">\n");
            sb.append("      <div class=\"error-title\">Suite Execution Summary Notice</div>\n");
            sb.append("      <div class=\"error-message\">")
                    .append(escapeHtml(maskSensitive(result.getFailureSummary()))).append("</div>\n");
            sb.append("    </div>\n");
        }

        // Slowest Test Cases Ranking
        List<TestCaseExecutionSummary> slowestCases = tcSummaries.stream()
                .filter(tc -> tc.getDurationMs() > 0)
                .sorted((a, b) -> Long.compare(b.getDurationMs(), a.getDurationMs()))
                .limit(5)
                .toList();

        if (!slowestCases.isEmpty()) {
            long maxCaseDuration = slowestCases.get(0).getDurationMs();
            sb.append("    <div class=\"section-title\">Slowest Execution Units Ranking</div>\n");
            sb.append("    <div class=\"metric-card\" style=\"margin-bottom:28px;\">\n");
            for (TestCaseExecutionSummary slowTc : slowestCases) {
                double pct = maxCaseDuration > 0 ? ((double) slowTc.getDurationMs() / maxCaseDuration) * 100 : 0;
                String barColor = slowTc.getStatus() == TestCaseExecutionSummaryStatus.PASSED ? "#10b981" : "#ef4444";
                sb.append("      <div style=\"margin-bottom:10px;\">\n");
                sb.append(
                        "        <div style=\"display:flex;justify-content:space-between;font-size:12px;margin-bottom:3px;\">\n");
                sb.append("          <span><strong>").append(escapeHtml(slowTc.getTestCaseName()))
                        .append("</strong> <code>")
                        .append(escapeHtml(slowTc.getTestCaseId())).append("</code></span>\n");
                sb.append("          <span class=\"font-mono\">").append(slowTc.getDurationMs()).append(" ms</span>\n");
                sb.append("        </div>\n");
                sb.append("        <div class=\"bar-container\"><div class=\"bar-fill\" style=\"width:")
                        .append(String.format(java.util.Locale.US, "%.1f", pct))
                        .append("%;background:").append(barColor).append(";\"></div></div>\n");
                sb.append("      </div>\n");
            }
            sb.append("    </div>\n");
        }

        // Data-Driven Hierarchical Summary or Sequential Table
        if (isDataDriven && groupedByTestCase.size() > 0) {
            sb.append("    <div class=\"section-title\">Data-Driven Test Case Groups (")
                    .append(groupedByTestCase.size()).append(" Configured Cases)</div>\n");
            sb.append("    <div style=\"margin-bottom:32px;\">\n");

            for (java.util.Map.Entry<String, java.util.List<TestCaseExecutionSummary>> entry : groupedByTestCase
                    .entrySet()) {
                java.util.List<TestCaseExecutionSummary> iters = entry.getValue();
                TestCaseExecutionSummary first = iters.get(0);
                String baseName = first.getTestCaseName().replaceFirst("\\s*\\[\\d+/\\d+\\]$", "");
                int totalIters = first.getTotalIterations() != null && first.getTotalIterations() > 0
                        ? first.getTotalIterations()
                        : iters.size();
                long groupPassed = iters.stream().filter(it -> it.getStatus() == TestCaseExecutionSummaryStatus.PASSED)
                        .count();
                long groupFailed = iters.stream().filter(it -> it.getStatus() == TestCaseExecutionSummaryStatus.FAILED
                        || it.getStatus() == TestCaseExecutionSummaryStatus.ERROR).count();
                long groupCompleted = groupPassed + groupFailed;
                int groupPassRate = groupCompleted > 0 ? (int) Math.round(((double) groupPassed / groupCompleted) * 100)
                        : 0;
                long groupDuration = iters.stream().mapToLong(TestCaseExecutionSummary::getDurationMs).sum();

                String groupStatusClass = groupFailed > 0 ? "badge-failed"
                        : (groupPassed == totalIters ? "badge-passed" : "badge-default");
                String groupStatusLabel = groupFailed > 0 ? "FAILED (" + groupFailed + ")"
                        : (groupPassed == totalIters ? "PASSED" : "PARTIAL");

                sb.append("      <details class=\"group-accordion\"").append(groupFailed > 0 ? " open" : "")
                        .append(">\n");
                sb.append("        <summary>\n");
                sb.append("          <div style=\"display:flex;align-items:center;gap:10px;flex-wrap:wrap;\">\n");
                sb.append("            <span class=\"badge ").append(groupStatusClass).append("\">")
                        .append(groupStatusLabel).append("</span>\n");
                sb.append("            <span style=\"font-size:14px;color:#fff;\">").append(escapeHtml(baseName))
                        .append("</span>\n");
                sb.append("            <code>").append(escapeHtml(entry.getKey())).append("</code>\n");
                if (first.getDatasetPath() != null) {
                    sb.append("            <span class=\"badge-strat\">").append(escapeHtml(first.getDatasetPath()))
                            .append("</span>\n");
                }
                sb.append("          </div>\n");
                sb.append(
                        "          <div style=\"display:flex;align-items:center;gap:14px;font-size:12px;color:#94a3b8;\">\n");
                sb.append("            <span><strong>").append(groupPassed).append("/").append(totalIters)
                        .append(" passed</strong> (").append(groupPassRate).append("%)</span>\n");
                sb.append("            <span class=\"font-mono\">")
                        .append(String.format("%.2f s", groupDuration / 1000.0)).append("</span>\n");
                sb.append("            <span style=\"color:#38bdf8;\">&#9662; Iterations</span>\n");
                sb.append("          </div>\n");
                sb.append("        </summary>\n");

                // Inner table for iterations
                sb.append("        <div style=\"padding:12px;\">\n");
                sb.append("          <table class=\"steps-table\" style=\"margin-bottom:0;\">\n");
                sb.append(
                        "            <thead><tr><th style=\"width:50px;\">Iter</th><th>Name / Data Summary</th><th>Execution Link</th><th style=\"width:80px;\">Duration</th><th style=\"width:80px;\">Status</th></tr></thead>\n");
                sb.append("            <tbody>\n");
                for (TestCaseExecutionSummary iter : iters) {
                    String iterStatus = iter.getStatus() != null ? iter.getStatus().name() : "UNKNOWN";
                    String iterBadgeClass = iterStatus.equals("PASSED") ? "badge-passed"
                            : (iterStatus.equals("FAILED") || iterStatus.equals("ERROR") ? "badge-failed"
                                    : "badge-skipped");
                    int iterIdx = iter.getIterationIndex() != null ? iter.getIterationIndex() : iter.getOrder();
                    sb.append("              <tr class=\"")
                            .append(iterStatus.equals("FAILED") || iterStatus.equals("ERROR") ? "tr-failed" : "")
                            .append("\">\n");
                    sb.append("                <td class=\"text-center font-mono\">#").append(iterIdx)
                            .append("</td>\n");
                    sb.append("                <td>\n");
                    sb.append("                  <div class=\"iter-name-stack\">\n");
                    sb.append("                    <div class=\"iter-test-name\"><strong>")
                            .append(escapeHtml(iter.getTestCaseName())).append("</strong></div>\n");
                    if (iter.getIterationDataSummary() != null && !iter.getIterationDataSummary().isBlank()) {
                        sb.append("                    <div class=\"iter-dataset-wrapper\">")
                                .append(renderViewDatasetButton(iterIdx, iter.getTestCaseName(),
                                        iter.getIterationDataSummary()))
                                .append("</div>\n");
                    }
                    if (iter.getErrorMessage() != null && !iter.getErrorMessage().isBlank()) {
                        sb.append(renderExpandableErrorMessage(iter.getErrorMessage(),
                                iter.getTestCaseName() + " (Iter #" + iterIdx + ")"));
                    }
                    sb.append("                  </div>\n");
                    sb.append("                </td>\n");
                    sb.append("                <td>");
                    if (iter.getExecutionId() != null) {
                        String shortExecId = iter.getExecutionId().substring(0,
                                Math.min(8, iter.getExecutionId().length()));
                        sb.append("<a href=\"/api/v1/projects/").append(escapeHtml(result.getProjectId()))
                                .append("/executions/").append(escapeHtml(iter.getExecutionId()))
                                .append("/report.html\" class=\"report-link\" target=\"_blank\">")
                                .append("<span>View</span> <code class=\"link-code\">(").append(escapeHtml(shortExecId))
                                .append("...)</code> <span class=\"link-arrow\">&nearr;</span></a>");
                    } else {
                        sb.append("<span class=\"text-dim\">-</span>");
                    }
                    sb.append("</td>\n");
                    sb.append("                <td class=\"font-mono\">").append(iter.getDurationMs())
                            .append(" ms</td>\n");
                    sb.append("                <td><span class=\"badge ").append(iterBadgeClass).append("\">")
                            .append(escapeHtml(iterStatus)).append("</span></td>\n");
                    sb.append("              </tr>\n");
                }
                sb.append("            </tbody>\n");
                sb.append("          </table>\n");
                sb.append("        </div>\n");
                sb.append("      </details>\n");
            }
            sb.append("    </div>\n");
        } else {
            // Standard Test Cases Table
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

                sb.append("        <tr class=\"")
                        .append(tcStatus.equals("FAILED") || tcStatus.equals("ERROR") ? "tr-failed" : "")
                        .append("\">\n");
                sb.append("          <td class=\"text-center font-mono\">").append(tc.getOrder()).append("</td>\n");
                sb.append("          <td><strong>").append(escapeHtml(tc.getTestCaseName())).append("</strong>\n");
                if (tc.getErrorMessage() != null && !tc.getErrorMessage().isBlank()) {
                    sb.append(renderExpandableErrorMessage(tc.getErrorMessage(),
                            tc.getTestCaseName() + " (Order #" + tc.getOrder() + ")"));
                }
                sb.append("          </td>\n");
                sb.append("          <td><code>").append(escapeHtml(tc.getTestCaseId())).append("</code></td>\n");
                sb.append("          <td>\n");
                if (tc.getExecutionId() != null) {
                    String shortExecId = tc.getExecutionId().substring(0, Math.min(8, tc.getExecutionId().length()));
                    sb.append("            <a href=\"/api/v1/projects/").append(escapeHtml(result.getProjectId()))
                            .append("/executions/").append(escapeHtml(tc.getExecutionId()))
                            .append("/report.html\" class=\"report-link\" target=\"_blank\">")
                            .append("<span>View Report</span> <code class=\"link-code\">(")
                            .append(escapeHtml(shortExecId))
                            .append("...)</code> <span class=\"link-arrow\">&nearr;</span></a>\n");
                } else {
                    sb.append("            <span class=\"text-dim\">-</span>\n");
                }
                sb.append("          </td>\n");
                sb.append("          <td class=\"font-mono\">").append(tc.getDurationMs()).append(" ms</td>\n");
                sb.append("          <td><span class=\"badge ").append(badgeClass).append("\">")
                        .append(escapeHtml(tcStatus)).append("</span></td>\n");
                sb.append("        </tr>\n");
            }

            sb.append("      </tbody>\n");
            sb.append("    </table>\n");
        }

        // Footer
        sb.append("    <footer class=\"footer\">\n");
        sb.append(
                "      Generated by OpenAutomate &bull; Test Suite Sequential Execution &bull; Standalone Suite Artifact\n");
        sb.append("    </footer>\n");

        sb.append("  </div>\n");
        sb.append(renderReportModalsAndScript());
        sb.append("</body>\n");
        sb.append("</html>\n");

        return sb.toString();
    }

    public static String renderReportModalsAndScript() {
        return """
                <!-- Standalone Offline Dataset Modal -->
                <div id="datasetModalOverlay" class="report-modal-backdrop" style="display:none;" onclick="if(event.target===this)closeDatasetModal()">
                  <div class="report-modal" role="dialog" aria-modal="true" aria-labelledby="datasetModalTitle">
                    <div class="report-modal-header">
                      <div class="modal-title-group">
                        <div class="modal-icon-badge dataset-badge-icon">
                          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><ellipse cx="12" cy="5" rx="9" ry="3"/><path d="M3 5V19A9 3 0 0 0 21 19V5"/><path d="M3 12A9 3 0 0 0 21 12"/></svg>
                        </div>
                        <div>
                          <h3 id="datasetModalTitle" class="modal-title">Iteration Dataset</h3>
                          <div id="datasetModalSubtitle" class="modal-subtitle">Variables applied to this iteration</div>
                        </div>
                      </div>
                      <button type="button" class="modal-close-btn" onclick="closeDatasetModal()" aria-label="Close dialog">&times;</button>
                    </div>
                    <div id="datasetModalBody" class="report-modal-body"></div>
                    <div class="report-modal-footer">
                      <button type="button" class="btn-modal-action" onclick="copyDatasetModalText(this)">Copy JSON</button>
                      <button type="button" class="btn-modal-primary" onclick="closeDatasetModal()">Close</button>
                    </div>
                  </div>
                </div>

                <!-- Standalone Offline Failure Message Modal -->
                <div id="errorModalOverlay" class="report-modal-backdrop" style="display:none;" onclick="if(event.target===this)closeErrorModal()">
                  <div class="report-modal" role="dialog" aria-modal="true" aria-labelledby="errorModalTitle">
                    <div class="report-modal-header">
                      <div class="modal-title-group">
                        <div class="modal-icon-badge error-badge-icon">
                          <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2"><circle cx="12" cy="12" r="10"/><line x1="12" y1="8" x2="12" y2="12"/><line x1="12" y1="16" x2="12.01" y2="16"/></svg>
                        </div>
                        <div>
                          <h3 id="errorModalTitle" class="modal-title">Failure Diagnostics</h3>
                          <div class="modal-subtitle">Complete un-truncated error message and execution trace</div>
                        </div>
                      </div>
                      <button type="button" class="modal-close-btn" onclick="closeErrorModal()" aria-label="Close dialog">&times;</button>
                    </div>
                    <div class="report-modal-body">
                      <pre id="errorModalBody" class="error-modal-pre"></pre>
                    </div>
                    <div class="report-modal-footer">
                      <button type="button" class="btn-modal-action" onclick="copyErrorModalText(this)">Copy Message</button>
                      <button type="button" class="btn-modal-primary" onclick="closeErrorModal()">Close</button>
                    </div>
                  </div>
                </div>

                <script>
                var lastDatasetJson = '';
                var lastErrorText = '';

                function openDatasetModal(btn) {
                  var iter = btn.getAttribute('data-iter') || '';
                  var tc = btn.getAttribute('data-tc') || '';
                  var raw = btn.getAttribute('data-dataset') || '';
                  lastDatasetJson = raw;

                  document.getElementById('datasetModalTitle').textContent = (tc ? tc + ' — ' : '') + 'Iteration ' + iter + ' Dataset';
                  document.getElementById('datasetModalSubtitle').textContent = 'Masked dataset variables applied to this execution';

                  var body = document.getElementById('datasetModalBody');
                  body.innerHTML = '';

                  var rows = [];
                  try {
                    var parsed = JSON.parse(raw);
                    if (parsed && typeof parsed === 'object') {
                      if (Array.isArray(parsed)) {
                        rows = parsed.map(function(item, idx) { return { key: '[' + idx + ']', val: typeof item === 'object' ? JSON.stringify(item, null, 2) : String(item) }; });
                      } else {
                        rows = Object.entries(parsed).map(function(e) { return { key: e[0], val: typeof e[1] === 'object' ? JSON.stringify(e[1], null, 2) : String(e[1]) }; });
                      }
                    }
                  } catch (e) {
                    if (raw.indexOf('=') !== -1 || raw.indexOf(':') !== -1) {
                      var parts = raw.split(/,(?=(?:[^"']*["'][^"']*["'])*[^"']*$)/);
                      rows = parts.map(function(p) {
                        var eqIdx = p.indexOf('=') !== -1 ? p.indexOf('=') : p.indexOf(':');
                        if (eqIdx !== -1) {
                          return { key: p.substring(0, eqIdx).trim(), val: p.substring(eqIdx + 1).trim() };
                        }
                        return { key: '-', val: p.trim() };
                      });
                    }
                  }

                  if (rows.length > 0) {
                    var table = document.createElement('table');
                    table.className = 'dataset-modal-table';
                    table.innerHTML = '<thead><tr><th style="width:35%;">Variable / Field</th><th>Applied Value</th></tr></thead><tbody></tbody>';
                    var tbody = table.querySelector('tbody');
                    rows.forEach(function(r) {
                      var tr = document.createElement('tr');
                      var tdKey = document.createElement('td');
                      tdKey.className = 'font-mono dataset-key-cell';
                      tdKey.textContent = r.key;
                      var tdVal = document.createElement('td');
                      tdVal.className = 'font-mono dataset-val-cell';
                      tdVal.textContent = r.val;
                      tr.appendChild(tdKey);
                      tr.appendChild(tdVal);
                      tbody.appendChild(tr);
                    });
                    body.appendChild(table);
                  } else if (raw.trim()) {
                    var pre = document.createElement('pre');
                    pre.className = 'dataset-modal-pre';
                    pre.textContent = raw;
                    body.appendChild(pre);
                  } else {
                    var empty = document.createElement('div');
                    empty.className = 'dataset-modal-empty';
                    empty.textContent = 'No variables recorded for this iteration.';
                    body.appendChild(empty);
                  }

                  document.getElementById('datasetModalOverlay').style.display = 'flex';
                  document.body.style.overflow = 'hidden';
                }

                function closeDatasetModal() {
                  document.getElementById('datasetModalOverlay').style.display = 'none';
                  document.body.style.overflow = '';
                }

                function copyDatasetModalText(btn) {
                  if (!lastDatasetJson) return;
                  if (navigator.clipboard) {
                    navigator.clipboard.writeText(lastDatasetJson).then(function() {
                      var orig = btn.textContent;
                      btn.textContent = 'Copied!';
                      setTimeout(function() { btn.textContent = orig; }, 1500);
                    });
                  }
                }

                function openErrorModal(el) {
                  var fullError = el.getAttribute('data-full-error') || '';
                  var title = el.getAttribute('data-title') || 'Failure Diagnostics';
                  lastErrorText = fullError;

                  document.getElementById('errorModalTitle').textContent = title;
                  document.getElementById('errorModalBody').textContent = fullError;

                  document.getElementById('errorModalOverlay').style.display = 'flex';
                  document.body.style.overflow = 'hidden';
                }

                function closeErrorModal() {
                  document.getElementById('errorModalOverlay').style.display = 'none';
                  document.body.style.overflow = '';
                }

                function copyErrorModalText(btn) {
                  if (!lastErrorText) return;
                  if (navigator.clipboard) {
                    navigator.clipboard.writeText(lastErrorText).then(function() {
                      var orig = btn.textContent;
                      btn.textContent = 'Copied!';
                      setTimeout(function() { btn.textContent = orig; }, 1500);
                    });
                  }
                }

                function applyStepFilters() {
                  var hideBnt = document.getElementById('filter-hide-bnt');
                  var failOnly = document.getElementById('filter-failure-only');
                  var rows = document.querySelectorAll('tr.step-row');
                  rows.forEach(function(row) {
                    var skipReason = row.getAttribute('data-skip-reason') || '';
                    var status = row.getAttribute('data-status') || '';
                    var show = true;
                    if (hideBnt && hideBnt.checked && skipReason === 'BRANCH_NOT_TAKEN') {
                      show = false;
                    }
                    if (failOnly && failOnly.checked && status !== 'FAILED' && status !== 'ERROR') {
                      show = false;
                    }
                    row.style.display = show ? '' : 'none';
                  });
                }

                document.addEventListener('keydown', function(e) {
                  if (e.key === 'Escape') {
                    closeDatasetModal();
                    closeErrorModal();
                  }
                });
                </script>
                """;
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
                a { color: #38bdf8; text-decoration: none; transition: color 0.15s ease; }
                a:hover { color: #7dd3fc; }
                .report-link { display: inline-flex; align-items: center; gap: 5px; padding: 3px 8px; background: rgba(56, 189, 248, 0.1); border: 1px solid rgba(56, 189, 248, 0.3); border-radius: 6px; color: #38bdf8; font-size: 11px; font-weight: 600; text-decoration: none; transition: all 0.15s ease; white-space: nowrap; }
                .report-link:hover { background: rgba(56, 189, 248, 0.22); border-color: #38bdf8; color: #ffffff; text-decoration: none; }
                .report-link .link-code { font-family: monospace; font-size: 10px; color: #7dd3fc; background: rgba(15, 23, 42, 0.6); padding: 1px 4px; border-radius: 3px; border: 1px solid rgba(56, 189, 248, 0.2); }
                .report-link .link-arrow { font-size: 11px; opacity: 0.85; }
                .btn-view-dataset { display: inline-flex; align-items: center; gap: 5px; padding: 2px 8px; font-size: 11px; font-weight: 600; color: #c084fc; background: rgba(168, 85, 247, 0.12); border: 1px solid rgba(168, 85, 247, 0.3); border-radius: 6px; cursor: pointer; transition: all 0.15s ease; white-space: nowrap; }
                .iter-name-stack { display: flex; flex-direction: column; align-items: flex-start; gap: 4px; }
                .iter-test-name { color: #f8fafc; font-size: 13px; line-height: 1.3; }
                .iter-dataset-wrapper { margin-top: 1px; }
                .expandable-error-container { position: relative; display: inline-block; max-width: 100%; margin-top: 4px; }
                .expandable-error-preview { display: inline-flex; align-items: center; gap: 6px; cursor: pointer; font-family: monospace; font-size: 11px; color: #f87171; background: rgba(239, 68, 68, 0.08); padding: 3px 8px; border-radius: 6px; border: 1px solid rgba(239, 68, 68, 0.25); max-width: 100%; transition: all 0.15s ease; outline: none; }
                .expandable-error-preview:hover, .expandable-error-preview:focus-visible { background: rgba(239, 68, 68, 0.18); border-color: #f87171; color: #fca5a5; }
                .err-text-preview { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 210px; }
                .err-more-chip { font-size: 10px; font-weight: 700; background: rgba(239, 68, 68, 0.22); border: 1px solid rgba(239, 68, 68, 0.4); color: #fca5a5; padding: 1px 6px; border-radius: 4px; flex-shrink: 0; }
                .err-hover-tooltip { display: none; position: absolute; z-index: 1000; bottom: calc(100% + 6px); left: 0; max-width: 520px; min-width: 260px; background: #020617; border: 1px solid #475569; border-radius: 8px; padding: 10px 14px; font-size: 11px; font-family: monospace; color: #fca5a5; white-space: pre-wrap; word-break: break-word; line-height: 1.5; box-shadow: 0 10px 25px -5px rgba(0,0,0,0.85); pointer-events: none; }
                .expandable-error-preview:hover .err-hover-tooltip, .expandable-error-preview:focus-visible .err-hover-tooltip { display: block; }
                .report-modal-backdrop { position: fixed; inset: 0; z-index: 9999; background: rgba(15, 23, 42, 0.85); backdrop-filter: blur(4px); display: flex; align-items: center; justify-content: center; padding: 16px; }
                .report-modal { background: #0f172a; border: 1px solid #334155; border-radius: 14px; width: 100%; max-width: 680px; max-height: 85vh; display: flex; flex-direction: column; box-shadow: 0 25px 50px -12px rgba(0,0,0,0.8); overflow: hidden; }
                .report-modal-header { display: flex; align-items: center; justify-content: space-between; padding: 16px 20px; border-bottom: 1px solid #1e293b; background: #090d16; }
                .modal-title-group { display: flex; align-items: center; gap: 10px; }
                .modal-icon-badge { width: 32px; height: 32px; border-radius: 8px; display: flex; align-items: center; justify-content: center; flex-shrink: 0; }
                .dataset-badge-icon { background: rgba(168, 85, 247, 0.15); border: 1px solid rgba(168, 85, 247, 0.3); color: #c084fc; }
                .error-badge-icon { background: rgba(239, 68, 68, 0.15); border: 1px solid rgba(239, 68, 68, 0.3); color: #f87171; }
                .modal-title { font-size: 14px; font-weight: 700; color: #f8fafc; }
                .modal-subtitle { font-size: 11px; color: #94a3b8; margin-top: 2px; }
                .modal-close-btn { background: transparent; border: none; font-size: 22px; line-height: 1; color: #94a3b8; cursor: pointer; padding: 4px 8px; border-radius: 6px; }
                .modal-close-btn:hover { color: #fff; background: #1e293b; }
                .report-modal-body { padding: 20px; overflow-y: auto; max-height: 60vh; font-size: 13px; }
                .report-modal-footer { display: flex; align-items: center; justify-content: flex-end; gap: 10px; padding: 14px 20px; border-top: 1px solid #1e293b; background: #090d16; }
                .btn-modal-action { background: #1e293b; border: 1px solid #334155; color: #cbd5e1; padding: 6px 14px; border-radius: 8px; font-size: 12px; font-weight: 600; cursor: pointer; transition: all 0.15s ease; }
                .btn-modal-action:hover { background: #334155; color: #fff; }
                .btn-modal-primary { background: #38bdf8; border: none; color: #0f172a; padding: 6px 16px; border-radius: 8px; font-size: 12px; font-weight: 700; cursor: pointer; transition: all 0.15s ease; }
                .btn-modal-primary:hover { background: #7dd3fc; }
                .dataset-modal-table { width: 100%; border-collapse: collapse; font-size: 12px; }
                .dataset-modal-table th { background: #1e293b; text-align: left; padding: 8px 12px; font-size: 11px; text-transform: uppercase; letter-spacing: 0.05em; color: #94a3b8; border-bottom: 1px solid #334155; }
                .dataset-modal-table td { padding: 9px 12px; border-bottom: 1px solid #1e293b; vertical-align: top; }
                .dataset-key-cell { color: #c084fc; font-weight: 600; }
                .dataset-val-cell { color: #f8fafc; word-break: break-all; }
                .dataset-modal-pre { background: #020617; border: 1px solid #1e293b; border-radius: 8px; padding: 14px; font-family: monospace; font-size: 12px; color: #c084fc; white-space: pre-wrap; word-break: break-word; }
                .dataset-modal-empty { color: #94a3b8; font-style: italic; text-align: center; padding: 24px; }
                .error-modal-pre { background: #020617; border: 1px solid rgba(239, 68, 68, 0.3); border-radius: 8px; padding: 16px; font-family: monospace; font-size: 12px; color: #fca5a5; white-space: pre-wrap; word-break: break-word; line-height: 1.6; max-height: 50vh; overflow-y: auto; }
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
                .step-err-text { color: #f87171; font-family: monospace; font-size: 11px; margin-top: 4px; max-width: 260px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
                .text-center { text-align: center; }
                .font-mono { font-family: monospace; }
                .text-dim { color: var(--text-muted); }
                .screenshots-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(280px, 1fr)); gap: 16px; margin-bottom: 32px; }
                .screenshot-card { background: var(--card); border: 1px solid var(--border); border-radius: 10px; overflow: hidden; }
                .shot-header { display: flex; justify-content: space-between; align-items: center; padding: 8px 12px; font-size: 11px; font-weight: 600; color: var(--text-muted); background: #0f172a; border-bottom: 1px solid var(--border); }
                .shot-header a { color: #38bdf8; text-decoration: none; }
                .shot-img { width: 100%; display: block; object-fit: cover; aspect-ratio: 16 / 9; background: #000; }
                .analytics-hero-panel { display: grid; grid-template-columns: 1fr; gap: 20px; margin-bottom: 28px; }
                @media (min-width: 960px) { .analytics-hero-panel { grid-template-columns: 360px 1fr; align-items: stretch; } }
                .hero-chart-card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 24px; display: flex; flex-direction: column; align-items: center; justify-content: center; }
                .card-title-bar { width: 100%; margin-bottom: 12px; text-align: center; }
                .card-title-text { font-size: 11px; text-transform: uppercase; font-weight: 700; letter-spacing: 0.08em; color: var(--text-muted); }
                .donut-chart-container { display: flex; flex-direction: column; align-items: center; width: 100%; }
                .donut-svg-wrapper { position: relative; width: 260px; height: 260px; margin: 0 auto; flex-shrink: 0; }
                .donut-svg-wrapper svg { width: 100%; height: 100%; display: block; }
                .donut-legend { display: flex; flex-wrap: wrap; justify-content: center; gap: 8px; width: 100%; margin-top: 18px; }
                .legend-pill { background: rgba(15, 23, 42, 0.6); border: 1px solid var(--border); border-radius: 8px; padding: 6px 10px; display: flex; align-items: center; gap: 8px; font-size: 12px; }
                .legend-dot { width: 10px; height: 10px; border-radius: 50%; display: inline-block; flex-shrink: 0; }
                .legend-label { color: var(--text-muted); }
                .legend-val { color: #fff; font-weight: 700; font-family: monospace; }
                .hero-kpi-grid { display: grid; grid-template-columns: 1fr; gap: 16px; }
                @media (min-width: 580px) { .hero-kpi-grid { grid-template-columns: 1fr 1fr; } }
                .kpi-card { background: var(--card); border: 1px solid var(--border); border-radius: 14px; padding: 20px 22px; display: flex; flex-direction: column; justify-content: center; }
                .kpi-label { font-size: 11px; text-transform: uppercase; letter-spacing: 0.06em; color: var(--text-muted); font-weight: 700; margin-bottom: 6px; }
                .kpi-value { font-size: 26px; font-weight: 800; color: #fff; letter-spacing: -0.02em; }
                .kpi-unit-type { font-size: 14px; font-weight: 600; color: var(--text-muted); }
                .kpi-value-row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
                .kpi-status-text { font-size: 26px; font-weight: 800; letter-spacing: -0.02em; }
                .kpi-rate-badge { font-size: 11px; font-weight: 700; padding: 2px 8px; border-radius: 9999px; border: 1px solid; background: rgba(15, 23, 42, 0.4); }
                .kpi-subtext { font-size: 12px; color: var(--text-muted); margin-top: 6px; }
                .kpi-time-item { display: flex; align-items: center; gap: 8px; margin-top: 6px; font-size: 12px; }
                .time-tag { font-size: 10px; font-weight: 700; text-transform: uppercase; color: var(--text-muted); width: 38px; flex-shrink: 0; }
                .bar-container { background: #0f172a; border-radius: 6px; height: 8px; width: 100%; overflow: hidden; margin-top: 4px; }
                .bar-fill { height: 100%; border-radius: 6px; }
                details.group-accordion { background: var(--card); border: 1px solid var(--border); border-radius: 10px; margin-bottom: 12px; overflow: hidden; }
                details.group-accordion summary { cursor: pointer; padding: 14px 18px; font-weight: 600; list-style: none; display: flex; align-items: center; justify-content: space-between; flex-wrap: wrap; gap: 10px; background: rgba(15, 23, 42, 0.4); }
                details.group-accordion summary::-webkit-details-marker { display: none; }
                details.group-accordion[open] summary { border-bottom: 1px solid var(--border); }
                .footer { text-align: center; font-size: 11px; color: var(--text-muted); padding: 24px 0; border-top: 1px solid var(--border); }
                """;
    }

    public static String escapeHtml(String text) {
        if (text == null)
            return "";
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
        if (text == null)
            return "";
        return PASSWORD_PATTERN.matcher(text).replaceAll("$1[PROTECTED]$3");
    }
}
