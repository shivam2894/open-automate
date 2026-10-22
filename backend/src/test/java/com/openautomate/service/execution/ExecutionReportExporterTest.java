package com.openautomate.service.execution;

import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.*;
import com.openautomate.model.suite.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ExecutionReportExporterTest {

    private ExecutionReportExporter exporter;

    @BeforeEach
    void setUp() {
        exporter = new ExecutionReportExporter();
    }

    @Test
    @DisplayName("Exports JSON with password masking")
    void testJsonExportMasksPasswords() {
        ExecutionResult result = new ExecutionResult("exec-1", "p1", "tc-1", "Login Form Test");
        result.setStatus(ExecutionStatus.FAILED);
        result.setErrorMessage("Step 2 failed: Password 'superSecret123!' did not match criteria");

        String json = exporter.exportExecutionToJson(result);
        assertThat(json).contains("Login Form Test");
        assertThat(json).doesNotContain("superSecret123!");
        assertThat(json).contains("[PROTECTED]");
    }

    @Test
    @DisplayName("Exports HTML with escaped user content and visual badges")
    void testHtmlExportEscapesUntrustedInput() {
        ExecutionResult result = new ExecutionResult("exec-2", "p1", "tc-2", "<script>alert('xss')</script>");
        result.setStatus(ExecutionStatus.FAILED);
        result.setDurationMs(3400);
        result.setStartTime(Instant.now());
        result.setEndTime(Instant.now());
        result.setTotalSteps(1);

        StepExecutionResult step1 = new StepExecutionResult("s-1", 1, "<b>Click Bold</b>", ActionType.CLICK);
        step1.setStatus(StepExecutionStatus.FAILED);
        step1.setMatchedLocatorStrategy(LocatorStrategy.CSS);
        step1.setMatchedLocatorValue("<img src=x onerror=alert(1)>");
        step1.setErrorMessage("Element <div id='foo'> timed out");
        result.getStepResults().add(step1);

        String html = exporter.exportExecutionToHtml(result);

        // Raw executable tags must NOT be present
        assertThat(html).doesNotContain("<script>alert('xss')</script>");
        assertThat(html).doesNotContain("<img src=x onerror=alert(1)>");

        // Escaped versions must be present
        assertThat(html).contains("&lt;script&gt;alert(&#39;xss&#39;)&lt;/script&gt;");
        assertThat(html).contains("&lt;b&gt;Click Bold&lt;/b&gt;");
        assertThat(html).contains("&lt;img src=x onerror=alert(1)&gt;");

        // Structure check
        assertThat(html).contains("badge-failed");
        assertThat(html).contains("OpenAutomate Execution Report");
    }

    @Test
    @DisplayName("Exports Suite HTML report with test case summaries and metrics")
    void testSuiteHtmlExport() {
        SuiteExecutionResult suiteResult = new SuiteExecutionResult(
                "sexec-1",
                "p1",
                "suite-smoke",
                "Smoke Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.SHARED_SESSION
        );
        suiteResult.setStatus(SuiteExecutionStatus.PASSED);
        suiteResult.setDurationMs(5000);
        suiteResult.setStartTime(Instant.now());
        suiteResult.setPassedCount(2);
        suiteResult.setFailedCount(0);
        suiteResult.setTotalTestCases(2);

        TestCaseExecutionSummary tc1 = new TestCaseExecutionSummary(1, "tc-1", "Login");
        tc1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc1.setDurationMs(2000);
        tc1.setExecutionId("exec-tc-1");

        TestCaseExecutionSummary tc2 = new TestCaseExecutionSummary(2, "tc-2", "Checkout");
        tc2.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc2.setDurationMs(3000);
        tc2.setExecutionId("exec-tc-2");

        suiteResult.setTestCaseResults(List.of(tc1, tc2));

        String html = exporter.exportSuiteToHtml(suiteResult);
        assertThat(html).contains("Smoke Suite");
        assertThat(html).contains("SHARED_SESSION");
        assertThat(html).contains("Login");
        assertThat(html).contains("Checkout");
        assertThat(html).contains("100%");
    }
}
