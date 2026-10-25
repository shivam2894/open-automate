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
        assertThat(html).contains("donut-chart-container");
        assertThat(html).contains("<svg");
        assertThat(html).doesNotContain("<script src=");
    }

    @Test
    @DisplayName("Exports Data-Driven Suite HTML with grouped test cases and expandable iterations")
    void testSuiteHtmlExportDataDrivenGroupedSummary() {
        SuiteExecutionResult suiteResult = new SuiteExecutionResult(
                "sexec-dd",
                "p1",
                "suite-data",
                "Data Driven Search Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        suiteResult.setStatus(SuiteExecutionStatus.FAILED);
        suiteResult.setDurationMs(8000);
        suiteResult.setStartTime(Instant.now());
        suiteResult.setDataDriven(true);
        suiteResult.setDatasetPath("datasets/search.csv");

        TestCaseExecutionSummary iter1 = new TestCaseExecutionSummary(1, "tc-search", "Search [1/3]");
        iter1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        iter1.setDurationMs(1200);
        iter1.setIterationIndex(1);
        iter1.setTotalIterations(3);
        iter1.setIterationDataSummary("query='laptop'");

        TestCaseExecutionSummary iter2 = new TestCaseExecutionSummary(2, "tc-search", "Search [2/3]");
        iter2.setStatus(TestCaseExecutionSummaryStatus.FAILED);
        iter2.setDurationMs(1500);
        iter2.setIterationIndex(2);
        iter2.setTotalIterations(3);
        iter2.setErrorMessage("Element timed out");
        iter2.setIterationDataSummary("query='phone'");

        TestCaseExecutionSummary iter3 = new TestCaseExecutionSummary(3, "tc-search", "Search [3/3]");
        iter3.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        iter3.setDurationMs(1100);
        iter3.setIterationIndex(3);
        iter3.setTotalIterations(3);
        iter3.setIterationDataSummary("query='tablet'");

        suiteResult.setTestCaseResults(List.of(iter1, iter2, iter3));

        String html = exporter.exportSuiteToHtml(suiteResult);

        assertThat(html).contains("Data-Driven Test Case Groups");
        assertThat(html).contains("Search");
        assertThat(html).contains("details class=\"group-accordion\"");
        assertThat(html).contains("query=&#39;phone&#39;");
        assertThat(html).contains("Element timed out");
        assertThat(html).contains("67%"); // 2 of 3 passed = 67%
        assertThat(html).contains("donut-chart-container");
        assertThat(html).doesNotContain("<script src=");
        assertThat(html).doesNotContain("cdn.jsdelivr");
    }

    @Test
    @DisplayName("Exports individual test execution HTML with slowest steps ranking and SVG donut")
    void testExecutionHtmlExportSlowestStepsAndChart() {
        ExecutionResult result = new ExecutionResult("exec-slow", "p1", "tc-flow", "Checkout Flow Test");
        result.setStatus(ExecutionStatus.PASSED);
        result.setDurationMs(5000);
        result.setStartTime(Instant.now());
        result.setEndTime(Instant.now());
        result.setTotalSteps(3);

        StepExecutionResult step1 = new StepExecutionResult("s-1", 1, "Open Home Page", ActionType.OPEN_URL);
        step1.setStatus(StepExecutionStatus.PASSED);
        step1.setDurationMs(800);

        StepExecutionResult step2 = new StepExecutionResult("s-2", 2, "Load Catalog Products", ActionType.VERIFY_ELEMENT_VISIBLE);
        step2.setStatus(StepExecutionStatus.PASSED);
        step2.setDurationMs(3200); // Slowest step

        StepExecutionResult step3 = new StepExecutionResult("s-3", 3, "Click Add to Cart", ActionType.CLICK);
        step3.setStatus(StepExecutionStatus.PASSED);
        step3.setDurationMs(500);

        result.setStepResults(List.of(step1, step2, step3));

        String html = exporter.exportExecutionToHtml(result);

        assertThat(html).contains("Slowest Steps Performance Ranking");
        assertThat(html).contains("Load Catalog Products");
        assertThat(html).contains("3200 ms");
        assertThat(html).contains("donut-chart-container");
        assertThat(html).contains("100%");
        assertThat(html).doesNotContain("<script src=");
    }

    @Test
    @DisplayName("Empty execution without terminal steps renders em dash instead of invented percentage")
    void testExecutionHtmlEmptyTerminalStepsRendersEmDash() {
        ExecutionResult result = new ExecutionResult("exec-empty", "p1", "tc-empty", "Empty Steps Test");
        result.setStatus(ExecutionStatus.RUNNING);
        result.setDurationMs(0);
        result.setStartTime(Instant.now());
        result.setTotalSteps(0);

        String html = exporter.exportExecutionToHtml(result);

        assertThat(html).contains("(—)");
        assertThat(html).contains(">—</text>");
        assertThat(html).doesNotContain("RUNNING <span style=\"font-size:16px;color:#fff;\">(0%)</span>");
    }

    @Test
    @DisplayName("Suite execution report accounts for CANCELLED test cases in terminal denominator and chart")
    void testSuiteHtmlExportWithCancelledTestCases() {
        SuiteExecutionResult suiteResult = new SuiteExecutionResult(
                "sexec-canc",
                "p1",
                "suite-canc",
                "Cancelled Mixed Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        suiteResult.setStatus(SuiteExecutionStatus.CANCELLED);
        suiteResult.setDurationMs(3000);
        suiteResult.setStartTime(Instant.now());
        suiteResult.setTotalTestCases(2);

        TestCaseExecutionSummary tc1 = new TestCaseExecutionSummary(1, "tc-1", "Step 1 Passed");
        tc1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc1.setDurationMs(1500);

        TestCaseExecutionSummary tc2 = new TestCaseExecutionSummary(2, "tc-2", "Step 2 Cancelled");
        tc2.setStatus(TestCaseExecutionSummaryStatus.CANCELLED);
        tc2.setDurationMs(500);

        suiteResult.setTestCaseResults(List.of(tc1, tc2));

        String html = exporter.exportSuiteToHtml(suiteResult);

        // 1 passed / (1 passed + 1 cancelled) = 50%
        assertThat(html).contains("(50%)");
        assertThat(html).contains("Cancelled: 1");
        assertThat(html).contains("Cancelled Mixed Suite");
    }

    @Test
    @DisplayName("Hostile test names and SVG injection payloads are safely HTML-entity escaped")
    void testHostilePayloadsInSvgAndHtmlAreEscaped() {
        ExecutionResult result = new ExecutionResult(
                "exec-hostile",
                "p1",
                "tc-xss",
                "\" onmouseover=\"alert('xss')\" <svg onload=alert(1)>"
        );
        result.setStatus(ExecutionStatus.FAILED);
        result.setDurationMs(1000);
        result.setStartTime(Instant.now());
        result.setErrorMessage("Secret token: token='ghp_SECRET_TOKEN_12345' leaked");

        StepExecutionResult step = new StepExecutionResult(
                "s-1",
                1,
                "<script>evil()</script>",
                ActionType.CLICK
        );
        step.setStatus(StepExecutionStatus.FAILED);
        step.setErrorMessage("Error with password='superSecretPassword!' inside");
        result.setStepResults(List.of(step));

        String html = exporter.exportExecutionToHtml(result);

        // Raw hostile payloads must NOT exist
        assertThat(html).doesNotContain("<svg onload=alert(1)>");
        assertThat(html).doesNotContain("<script>evil()</script>");
        assertThat(html).doesNotContain("ghp_SECRET_TOKEN_12345");
        assertThat(html).doesNotContain("superSecretPassword!");

        // Protected masks and escaped entities must exist
        assertThat(html).contains("[PROTECTED]");
        assertThat(html).contains("&lt;script&gt;evil()&lt;/script&gt;");
        assertThat(html).contains("&quot; onmouseover=&quot;alert(&#39;xss&#39;)&quot; &lt;svg onload=alert(1)&gt;");
    }

    @Test
    @DisplayName("renderViewDatasetButton generates compact action with masked data and safe attributes")
    void testRenderViewDatasetButton() {
        String rawDataset = "{\"username\":\"standard_user\",\"password\":\"superSecret!\"}";
        String btnHtml = ExecutionReportExporter.renderViewDatasetButton(3, "Login Test", rawDataset);

        assertThat(btnHtml).contains("class=\"btn-view-dataset\"");
        assertThat(btnHtml).contains("data-iter=\"#3\"");
        assertThat(btnHtml).contains("data-tc=\"Login Test\"");
        assertThat(btnHtml).contains("View Dataset");
        assertThat(btnHtml).doesNotContain("superSecret!");
        assertThat(btnHtml).contains("[PROTECTED]");
        assertThat(btnHtml).contains("&quot;password&quot;:&quot;[PROTECTED]&quot;");

        // Empty/null summary returns empty string
        assertThat(ExecutionReportExporter.renderViewDatasetButton(1, "Test", null)).isEmpty();
        assertThat(ExecutionReportExporter.renderViewDatasetButton(1, "Test", "   ")).isEmpty();
    }

    @Test
    @DisplayName("renderExpandableErrorMessage truncates long messages and preserves short ones")
    void testRenderExpandableErrorMessage() {
        // Short message (< 120 chars)
        String shortMsg = "Step 2 failed: Element timed out after 5000ms";
        String shortHtml = ExecutionReportExporter.renderExpandableErrorMessage(shortMsg, "Context");
        assertThat(shortHtml).contains("class=\"step-err-text\"");
        assertThat(shortHtml).contains(shortMsg);
        assertThat(shortHtml).doesNotContain("err-more-chip");
        assertThat(shortHtml).doesNotContain("...");

        // Long message (> 120 chars)
        String longMsg = "Step 10 (Click btn_remove_sauce_labs_bolt_t_shirt) failed: The target element 'btn_remove_sauce_labs_bolt_t_shirt' could not be located on the page after cascading 8 priority locator strategies.";
        String longHtml = ExecutionReportExporter.renderExpandableErrorMessage(longMsg, "Test-2 (Iter #3)");
        assertThat(longHtml).contains("class=\"expandable-error-container\"");
        assertThat(longHtml).contains("class=\"expandable-error-preview\"");
        assertThat(longHtml).contains("class=\"err-text-preview\"");
        assertThat(longHtml).contains("class=\"err-more-chip\"");
        assertThat(longHtml).contains("View Full");
        assertThat(longHtml).contains("...");
        assertThat(longHtml).contains("class=\"err-hover-tooltip\"");
        assertThat(longHtml).contains("data-title=\"Test-2 (Iter #3)\"");
        assertThat(longHtml).contains("data-full-error=");

        // Sensitive password in error is masked
        String secretError = "Validation failed: password='superSecretPassword!' is invalid and exceeded length limit of 120 characters in system diagnostic log trace!";
        String secretHtml = ExecutionReportExporter.renderExpandableErrorMessage(secretError, "Security Test");
        assertThat(secretHtml).doesNotContain("superSecretPassword!");
        assertThat(secretHtml).contains("[PROTECTED]");

        // Empty/null returns empty string
        assertThat(ExecutionReportExporter.renderExpandableErrorMessage(null, null)).isEmpty();
        assertThat(ExecutionReportExporter.renderExpandableErrorMessage("   ", null)).isEmpty();
    }

    @Test
    @DisplayName("Standalone suite HTML report embeds dataset and error modal overlays and offline script")
    void testStandaloneSuiteHtmlReportEmbedsModalsAndScript() {
        SuiteExecutionResult suiteResult = new SuiteExecutionResult(
                "sexec-modal-check",
                "p1",
                "suite-1",
                "Modal Check Suite",
                FailurePolicy.CONTINUE_ON_FAILURE,
                SuiteBrowserMode.ISOLATED
        );
        suiteResult.setStatus(SuiteExecutionStatus.FAILED);
        suiteResult.setDataDriven(true);

        TestCaseExecutionSummary iter = new TestCaseExecutionSummary(1, "tc-1", "Data Iteration [1/1]");
        iter.setStatus(TestCaseExecutionSummaryStatus.FAILED);
        iter.setIterationIndex(1);
        iter.setIterationDataSummary("{\"user\":\"test_user\",\"password\":\"secret123\"}");
        iter.setErrorMessage("Step 5 failed: Long diagnostic error message explaining that element could not be found anywhere on current document DOM hierarchy after timeout");
        suiteResult.setTestCaseResults(List.of(iter));

        String html = exporter.exportSuiteToHtml(suiteResult);

        // Contains View Dataset button and NOT inline data summary
        assertThat(html).contains("class=\"btn-view-dataset\"");
        assertThat(html).contains("class=\"iter-name-stack\"");
        assertThat(html).contains("data-dataset=");
        assertThat(html).doesNotContain("{\"user\":\"test_user\""); // Not displayed inline in cell text

        // Contains expandable error message with preview
        assertThat(html).contains("class=\"expandable-error-container\"");
        assertThat(html).contains("View Full");

        // Contains offline modals and script
        assertThat(html).contains("id=\"datasetModalOverlay\"");
        assertThat(html).contains("id=\"errorModalOverlay\"");
        assertThat(html).contains("function openDatasetModal(");
        assertThat(html).contains("function openErrorModal(");
        assertThat(html).contains("e.key === 'Escape'");
    }
}

