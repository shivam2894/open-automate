package com.openautomate.dto.suite;

import com.openautomate.model.suite.TestCaseExecutionSummary;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SuiteTestCaseGroupingTest {

    @Test
    @DisplayName("Empty summaries return empty groups")
    void buildTestCaseGroups_empty() {
        List<SuiteTestCaseGroupResponse> groups = SuiteExecutionResponse.buildTestCaseGroups(Collections.emptyList());
        assertThat(groups).isEmpty();

        List<SuiteTestCaseGroupResponse> nullGroups = SuiteExecutionResponse.buildTestCaseGroups(null);
        assertThat(nullGroups).isEmpty();
    }

    @Test
    @DisplayName("Non-data-driven test cases form single execution unit groups")
    void buildTestCaseGroups_nonDataDriven() {
        TestCaseExecutionSummary tc1 = new TestCaseExecutionSummary(1, "tc-1", "Standard Login");
        tc1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        tc1.setDurationMs(1200);
        tc1.setExecutionId("exec-1");

        List<SuiteTestCaseGroupResponse> groups = SuiteExecutionResponse.buildTestCaseGroups(List.of(tc1));

        assertThat(groups).hasSize(1);
        SuiteTestCaseGroupResponse g1 = groups.get(0);
        assertThat(g1.getTestCaseId()).isEqualTo("tc-1");
        assertThat(g1.getTestCaseName()).isEqualTo("Standard Login");
        assertThat(g1.isDataDriven()).isFalse();
        assertThat(g1.getTotalIterations()).isEqualTo(1);
        assertThat(g1.getCompletedIterations()).isEqualTo(1);
        assertThat(g1.getPassedCount()).isEqualTo(1);
        assertThat(g1.getFailedCount()).isEqualTo(0);
        assertThat(g1.getRunningCount()).isEqualTo(0);
        assertThat(g1.getPendingCount()).isEqualTo(0);
        assertThat(g1.getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);
        assertThat(g1.getExecutionId()).isEqualTo("exec-1");
        assertThat(g1.getDurationMs()).isEqualTo(1200);
    }

    @Test
    @DisplayName("Data-driven test cases group multiple iterations and exclude running from completed count")
    void buildTestCaseGroups_dataDriven_runningExcludedFromCompleted() {
        List<TestCaseExecutionSummary> summaries = new ArrayList<>();

        // 4 iterations: 1 PASSED, 1 FAILED, 1 RUNNING, 1 QUEUED
        TestCaseExecutionSummary iter1 = new TestCaseExecutionSummary(1, "tc-dd", "User Search [1/4]", 1, 4, "{query: 'test'}");
        iter1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        iter1.setDurationMs(500);

        TestCaseExecutionSummary iter2 = new TestCaseExecutionSummary(2, "tc-dd", "User Search [2/4]", 2, 4, "{query: 'error'}");
        iter2.setStatus(TestCaseExecutionSummaryStatus.FAILED);
        iter2.setErrorMessage("Element not found");
        iter2.setDurationMs(800);

        TestCaseExecutionSummary iter3 = new TestCaseExecutionSummary(3, "tc-dd", "User Search [3/4]", 3, 4, "{query: 'active'}");
        iter3.setStatus(TestCaseExecutionSummaryStatus.RUNNING);
        iter3.setDurationMs(200);

        TestCaseExecutionSummary iter4 = new TestCaseExecutionSummary(4, "tc-dd", "User Search [4/4]", 4, 4, "{query: 'pending'}");
        iter4.setStatus(TestCaseExecutionSummaryStatus.QUEUED);
        iter4.setDurationMs(0);

        summaries.add(iter1);
        summaries.add(iter2);
        summaries.add(iter3);
        summaries.add(iter4);

        List<SuiteTestCaseGroupResponse> groups = SuiteExecutionResponse.buildTestCaseGroups(summaries);

        assertThat(groups).hasSize(1);
        SuiteTestCaseGroupResponse g = groups.get(0);
        assertThat(g.getTestCaseId()).isEqualTo("tc-dd");
        assertThat(g.getTestCaseName()).isEqualTo("User Search");
        assertThat(g.isDataDriven()).isTrue();
        assertThat(g.getTotalIterations()).isEqualTo(4);

        // Core Requirement: Running iterations are not completed!
        // Completed = 1 Passed + 1 Failed = 2
        assertThat(g.getCompletedIterations()).isEqualTo(2);
        assertThat(g.getPassedCount()).isEqualTo(1);
        assertThat(g.getFailedCount()).isEqualTo(1);
        assertThat(g.getRunningCount()).isEqualTo(1);
        assertThat(g.getPendingCount()).isEqualTo(1);
        assertThat(g.getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.RUNNING);
        assertThat(g.getDurationMs()).isEqualTo(1500);
        assertThat(g.getErrorMessage()).isEqualTo("Element not found");
        assertThat(g.getIterations()).hasSize(4);
    }

    @Test
    @DisplayName("Mixed suite groups data-driven and non-data-driven test cases independently")
    void buildTestCaseGroups_mixedSuite() {
        List<TestCaseExecutionSummary> summaries = new ArrayList<>();

        // Test Case 1: Data-driven (2 iterations)
        TestCaseExecutionSummary dd1 = new TestCaseExecutionSummary(1, "tc-1", "Checkout Flow [1/2]", 1, 2, "{item: 'A'}");
        dd1.setStatus(TestCaseExecutionSummaryStatus.PASSED);
        TestCaseExecutionSummary dd2 = new TestCaseExecutionSummary(2, "tc-1", "Checkout Flow [2/2]", 2, 2, "{item: 'B'}");
        dd2.setStatus(TestCaseExecutionSummaryStatus.PASSED);

        // Test Case 2: Non-data-driven (1 unit)
        TestCaseExecutionSummary single = new TestCaseExecutionSummary(3, "tc-2", "Logout Verification");
        single.setStatus(TestCaseExecutionSummaryStatus.QUEUED);

        summaries.add(dd1);
        summaries.add(dd2);
        summaries.add(single);

        List<SuiteTestCaseGroupResponse> groups = SuiteExecutionResponse.buildTestCaseGroups(summaries);

        assertThat(groups).hasSize(2);

        SuiteTestCaseGroupResponse g1 = groups.get(0);
        assertThat(g1.getTestCaseId()).isEqualTo("tc-1");
        assertThat(g1.isDataDriven()).isTrue();
        assertThat(g1.getTotalIterations()).isEqualTo(2);
        assertThat(g1.getCompletedIterations()).isEqualTo(2);
        assertThat(g1.getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.PASSED);

        SuiteTestCaseGroupResponse g2 = groups.get(1);
        assertThat(g2.getTestCaseId()).isEqualTo("tc-2");
        assertThat(g2.isDataDriven()).isFalse();
        assertThat(g2.getTotalIterations()).isEqualTo(1);
        assertThat(g2.getCompletedIterations()).isEqualTo(0);
        assertThat(g2.getPendingCount()).isEqualTo(1);
        assertThat(g2.getStatus()).isEqualTo(TestCaseExecutionSummaryStatus.QUEUED);
    }
}
