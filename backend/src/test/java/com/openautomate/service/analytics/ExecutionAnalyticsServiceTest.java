package com.openautomate.service.analytics;

import com.openautomate.dto.analytics.ProjectExecutionAnalyticsResponse;
import com.openautomate.dto.analytics.EntityHistoricalAnalyticsResponse;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.exception.TestSuiteNotFoundException;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.suite.TestSuiteService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ExecutionAnalyticsServiceTest {

    @Mock
    private ExecutionJpaRepository executionRepository;

    @Mock
    private SuiteExecutionJpaRepository suiteExecutionRepository;

    @Mock
    private ProjectJpaRepository projectRepository;

    @Mock
    private TestCaseService testCaseService;

    @Mock
    private TestSuiteService testSuiteService;

    private ExecutionAnalyticsService analyticsService;

    @BeforeEach
    void setUp() {
        analyticsService = new ExecutionAnalyticsService(executionRepository, suiteExecutionRepository, projectRepository, testCaseService, testSuiteService);
    }

    @Test
    @DisplayName("Empty project returns zeroes and null pass rate without crashing")
    void testEmptyProject() {
        when(executionRepository.findByProjectIdAndStartTimeBetween(eq("p1"), any(), any()))
                .thenReturn(List.of());
        when(suiteExecutionRepository.findByProjectIdAndStartTimeBetween(eq("p1"), any(), any()))
                .thenReturn(List.of());

        ProjectExecutionAnalyticsResponse resp = analyticsService.getProjectExecutionAnalytics("p1", "7d", null, null);

        assertThat(resp.getProjectId()).isEqualTo("p1");
        assertThat(resp.getTotalExecutions()).isZero();
        assertThat(resp.getPassedExecutions()).isZero();
        assertThat(resp.getFailedExecutions()).isZero();
        assertThat(resp.getPassRate()).isNull();
        assertThat(resp.getAverageDurationMs()).isZero();
        assertThat(resp.getOutcomeDistribution()).isEmpty();
        assertThat(resp.getSlowestTestCases()).isEmpty();
        assertThat(resp.getFailureProneTestCases()).isEmpty();
        assertThat(resp.getRecentExecutions()).isEmpty();
        assertThat(resp.getPeriodComparison().isHasPreviousPeriod()).isFalse();
    }

    @Test
    @DisplayName("Calculates pass rate, duration metrics, and outcome distribution accurately")
    void testAnalyticsCalculationWithExecutions() {
        Instant now = Instant.now();
        List<ExecutionEntity> current = new ArrayList<>();

        // 3 passed (1000ms, 2000ms, 3000ms)
        for (int i = 1; i <= 3; i++) {
            ExecutionEntity e = new ExecutionEntity();
            e.setId("e-pass-" + i);
            e.setTestCaseId("tc-1");
            e.setTestCaseName("Login Test");
            e.setStatus(ExecutionStatus.PASSED);
            e.setStartTime(now.minus(i, ChronoUnit.HOURS));
            e.setDurationMs(i * 1000L);
            current.add(e);
        }

        // 1 failed (5000ms)
        ExecutionEntity fail = new ExecutionEntity();
        fail.setId("e-fail-1");
        fail.setTestCaseId("tc-2");
        fail.setTestCaseName("Checkout Test");
        fail.setStatus(ExecutionStatus.FAILED);
        fail.setStartTime(now.minus(4, ChronoUnit.HOURS));
        fail.setDurationMs(5000L);
        current.add(fail);

        // 1 error (2000ms)
        ExecutionEntity err = new ExecutionEntity();
        err.setId("e-err-1");
        err.setTestCaseId("tc-2");
        err.setTestCaseName("Checkout Test");
        err.setStatus(ExecutionStatus.ERROR);
        err.setStartTime(now.minus(5, ChronoUnit.HOURS));
        err.setDurationMs(2000L);
        current.add(err);

        // 1 cancelled
        ExecutionEntity canc = new ExecutionEntity();
        canc.setId("e-canc-1");
        canc.setTestCaseId("tc-3");
        canc.setTestCaseName("Search Test");
        canc.setStatus(ExecutionStatus.CANCELLED);
        canc.setStartTime(now.minus(6, ChronoUnit.HOURS));
        canc.setDurationMs(500L);
        current.add(canc);

        // 1 running (non-terminal)
        ExecutionEntity run = new ExecutionEntity();
        run.setId("e-run-1");
        run.setTestCaseId("tc-3");
        run.setTestCaseName("Search Test");
        run.setStatus(ExecutionStatus.RUNNING);
        run.setStartTime(now.minus(10, ChronoUnit.MINUTES));
        run.setDurationMs(0L);
        current.add(run);

        // Previous period executions for comparison: 2 executions (1 passed, 1 failed)
        List<ExecutionEntity> prev = new ArrayList<>();
        ExecutionEntity prevPass = new ExecutionEntity();
        prevPass.setId("prev-1");
        prevPass.setStatus(ExecutionStatus.PASSED);
        prevPass.setStartTime(now.minus(10, ChronoUnit.DAYS));
        prevPass.setDurationMs(2000L);
        prev.add(prevPass);

        ExecutionEntity prevFail = new ExecutionEntity();
        prevFail.setId("prev-2");
        prevFail.setStatus(ExecutionStatus.FAILED);
        prevFail.setStartTime(now.minus(11, ChronoUnit.DAYS));
        prevFail.setDurationMs(4000L);
        prev.add(prevFail);

        when(executionRepository.findByProjectIdAndStartTimeBetween(eq("proj-1"), any(), any()))
                .thenAnswer(inv -> {
                    Instant since = inv.getArgument(1);
                    if (since.isBefore(now.minus(8, ChronoUnit.DAYS))) {
                        return prev;
                    }
                    return current;
                });

        // 1 Suite execution
        SuiteExecutionEntity suite = new SuiteExecutionEntity();
        suite.setId("suite-1");
        suite.setSuiteId("s-1");
        suite.setSuiteName("Regression Suite");
        suite.setStatus(SuiteExecutionStatus.PASSED);
        suite.setStartTime(now.minus(2, ChronoUnit.HOURS));
        suite.setDurationMs(12000L);
        when(suiteExecutionRepository.findByProjectIdAndStartTimeBetween(eq("proj-1"), any(), any()))
                .thenReturn(List.of(suite));

        ProjectExecutionAnalyticsResponse resp = analyticsService.getProjectExecutionAnalytics("proj-1", "7d", null, null);

        // Assertions
        assertThat(resp.getTotalExecutions()).isEqualTo(7);
        assertThat(resp.getPassedExecutions()).isEqualTo(3);
        assertThat(resp.getFailedExecutions()).isEqualTo(1);
        assertThat(resp.getErrorExecutions()).isEqualTo(1);
        assertThat(resp.getCancelledExecutions()).isEqualTo(1);
        assertThat(resp.getActiveExecutions()).isEqualTo(1);

        // Terminal units = 3 passed + 1 failed + 1 error + 1 cancelled = 6
        // Pass rate = 3 / 6 * 100 = 50.0%
        assertThat(resp.getPassRate()).isEqualTo(50.0);

        // Distinct test cases = tc-1, tc-2, tc-3 = 3
        assertThat(resp.getTotalDistinctTestCases()).isEqualTo(3);

        // Suite KPIs
        assertThat(resp.getTotalSuiteExecutions()).isEqualTo(1);
        assertThat(resp.getPassedSuiteExecutions()).isEqualTo(1);
        assertThat(resp.getSuitePassRate()).isEqualTo(100.0);

        // Period comparison: prev had 1 pass, 1 fail -> 50.0% pass rate. Delta should be 0.0
        assertThat(resp.getPeriodComparison().isHasPreviousPeriod()).isTrue();
        assertThat(resp.getPeriodComparison().getPassRateDelta()).isEqualTo(0.0);

        // Outcome distribution has 4 items (PASSED, FAILED, ERROR, CANCELLED)
        assertThat(resp.getOutcomeDistribution()).hasSize(4);
        assertThat(resp.getOutcomeDistribution().stream().filter(o -> o.getStatus().equals("PASSED")).findFirst().get().getCount()).isEqualTo(3);

        // Slowest test cases: Checkout Test (avg (5000+2000)/2 = 3500ms) > Login Test (avg 2000ms)
        assertThat(resp.getSlowestTestCases()).isNotEmpty();
        assertThat(resp.getSlowestTestCases().get(0).getTestCaseName()).isEqualTo("Checkout Test");

        // Most failure-prone: Checkout Test (2 failures out of 2 executions = 100% failure rate)
        assertThat(resp.getFailureProneTestCases()).isNotEmpty();
        assertThat(resp.getFailureProneTestCases().get(0).getTestCaseName()).isEqualTo("Checkout Test");
        assertThat(resp.getFailureProneTestCases().get(0).getFailureCount()).isEqualTo(2);
        assertThat(resp.getFailureProneTestCases().get(0).getFailureRate()).isEqualTo(100.0);
    }

    @Test
    @DisplayName("Historical test case analytics returns accurate statistics")
    void testTestCaseHistory() {
        Instant now = Instant.now();
        List<ExecutionEntity> list = new ArrayList<>();
        ExecutionEntity e1 = new ExecutionEntity();
        e1.setId("e1");
        e1.setTestCaseId("tc-1");
        e1.setTestCaseName("My Test");
        e1.setStatus(ExecutionStatus.PASSED);
        e1.setStartTime(now.minus(1, ChronoUnit.HOURS));
        e1.setDurationMs(1500L);
        list.add(e1);

        ExecutionEntity e2 = new ExecutionEntity();
        e2.setId("e2");
        e2.setTestCaseId("tc-1");
        e2.setTestCaseName("My Test");
        e2.setStatus(ExecutionStatus.FAILED);
        e2.setStartTime(now.minus(2, ChronoUnit.HOURS));
        e2.setDurationMs(2500L);
        list.add(e2);

        when(executionRepository.findByProjectIdAndTestCaseIdAndStartTimeBetween(eq("p1"), eq("tc-1"), any(), any()))
                .thenReturn(list);

        EntityHistoricalAnalyticsResponse resp = analyticsService.getTestCaseHistory("p1", "tc-1", "7d", null, null);

        assertThat(resp.getEntityId()).isEqualTo("tc-1");
        assertThat(resp.getEntityName()).isEqualTo("My Test");
        assertThat(resp.getTotalExecutions()).isEqualTo(2);
        assertThat(resp.getPassedCount()).isEqualTo(1);
        assertThat(resp.getFailedCount()).isEqualTo(1);
        assertThat(resp.getPassRate()).isEqualTo(50.0);
        assertThat(resp.getAverageDurationMs()).isEqualTo(2000L);
        assertThat(resp.getMostRecentResult()).isEqualTo("PASSED");
    }

    @Test
    @DisplayName("Historical test case analytics includes CANCELLED in terminal denominator")
    void testTestCaseHistoryIncludesCancelled() {
        Instant now = Instant.now();
        List<ExecutionEntity> list = new ArrayList<>();
        ExecutionEntity e1 = new ExecutionEntity();
        e1.setId("e1");
        e1.setTestCaseId("tc-1");
        e1.setTestCaseName("My Test");
        e1.setStatus(ExecutionStatus.PASSED);
        e1.setStartTime(now.minus(1, ChronoUnit.HOURS));
        e1.setDurationMs(1000L);
        list.add(e1);

        ExecutionEntity e2 = new ExecutionEntity();
        e2.setId("e2");
        e2.setTestCaseId("tc-1");
        e2.setTestCaseName("My Test");
        e2.setStatus(ExecutionStatus.CANCELLED);
        e2.setStartTime(now.minus(2, ChronoUnit.HOURS));
        e2.setDurationMs(500L);
        list.add(e2);

        when(executionRepository.findByProjectIdAndTestCaseIdAndStartTimeBetween(eq("p1"), eq("tc-1"), any(), any()))
                .thenReturn(list);

        EntityHistoricalAnalyticsResponse resp = analyticsService.getTestCaseHistory("p1", "tc-1", "7d", null, null);

        assertThat(resp.getTotalExecutions()).isEqualTo(2);
        assertThat(resp.getPassedCount()).isEqualTo(1);
        assertThat(resp.getCancelledCount()).isEqualTo(1);
        // 1 passed / (1 passed + 1 cancelled) = 50.0%
        assertThat(resp.getPassRate()).isEqualTo(50.0);
    }

    @Test
    @DisplayName("Historical suite analytics includes CANCELLED in terminal denominator")
    void testSuiteHistoryIncludesCancelled() {
        Instant now = Instant.now();
        List<SuiteExecutionEntity> list = new ArrayList<>();
        SuiteExecutionEntity s1 = new SuiteExecutionEntity();
        s1.setId("s1");
        s1.setSuiteId("suite-1");
        s1.setSuiteName("Regression Suite");
        s1.setStatus(SuiteExecutionStatus.PASSED);
        s1.setStartTime(now.minus(1, ChronoUnit.HOURS));
        s1.setDurationMs(5000L);
        list.add(s1);

        SuiteExecutionEntity s2 = new SuiteExecutionEntity();
        s2.setId("s2");
        s2.setSuiteId("suite-1");
        s2.setSuiteName("Regression Suite");
        s2.setStatus(SuiteExecutionStatus.CANCELLED);
        s2.setStartTime(now.minus(2, ChronoUnit.HOURS));
        s2.setDurationMs(2000L);
        list.add(s2);

        when(suiteExecutionRepository.findByProjectIdAndSuiteIdAndStartTimeBetween(eq("p1"), eq("suite-1"), any(), any()))
                .thenReturn(list);

        EntityHistoricalAnalyticsResponse resp = analyticsService.getSuiteHistory("p1", "suite-1", "7d", null, null);

        assertThat(resp.getTotalExecutions()).isEqualTo(2);
        assertThat(resp.getPassedCount()).isEqualTo(1);
        assertThat(resp.getCancelledCount()).isEqualTo(1);
        // 1 passed / (1 passed + 1 cancelled) = 50.0%
        assertThat(resp.getPassRate()).isEqualTo(50.0);
    }

    @Test
    @DisplayName("Custom date range with valid timestamps returns expected window")
    void testCustomDateRangeValid() {
        Instant from = Instant.now().minus(5, ChronoUnit.DAYS);
        Instant to = Instant.now().minus(1, ChronoUnit.DAYS);

        when(executionRepository.findByProjectIdAndStartTimeBetween(eq("p1"), eq(from), eq(to)))
                .thenReturn(List.of());
        when(suiteExecutionRepository.findByProjectIdAndStartTimeBetween(eq("p1"), eq(from), eq(to)))
                .thenReturn(List.of());

        ProjectExecutionAnalyticsResponse resp = analyticsService.getProjectExecutionAnalytics("p1", "custom", from, to);

        assertThat(resp.getTimeRange()).isEqualTo("custom");
        assertThat(resp.getPeriodStart()).isEqualTo(from);
        assertThat(resp.getPeriodEnd()).isEqualTo(to);
    }

    @Test
    @DisplayName("Custom date range without both from and to throws IllegalArgumentException")
    void testCustomDateRangeMissingParams() {
        Instant from = Instant.now().minus(5, ChronoUnit.DAYS);

        assertThatThrownBy(() -> analyticsService.getProjectExecutionAnalytics("p1", "custom", from, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("requires both 'from' and 'to'");
    }

    @Test
    @DisplayName("Custom date range with reversed timestamps throws IllegalArgumentException")
    void testCustomDateRangeReversed() {
        Instant from = Instant.now().minus(1, ChronoUnit.DAYS);
        Instant to = Instant.now().minus(5, ChronoUnit.DAYS);

        assertThatThrownBy(() -> analyticsService.getProjectExecutionAnalytics("p1", "custom", from, to))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("strictly before");
    }

    @Test
    @DisplayName("Custom date range in the future throws IllegalArgumentException")
    void testCustomDateRangeFuture() {
        Instant from = Instant.now().plus(1, ChronoUnit.DAYS);
        Instant to = Instant.now().plus(5, ChronoUnit.DAYS);

        assertThatThrownBy(() -> analyticsService.getProjectExecutionAnalytics("p1", "custom", from, to))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("future");
    }

    @Test
    @DisplayName("Cross-project test case query throws TestCaseNotFoundException when not in project")
    void testTestCaseHistoryCrossProjectThrows() {
        when(executionRepository.findByProjectIdAndTestCaseIdAndStartTimeBetween(eq("p1"), eq("tc-foreign"), any(), any()))
                .thenReturn(List.of());
        when(testCaseService.getTestCaseEntity(eq("p1"), eq("tc-foreign")))
                .thenThrow(new TestCaseNotFoundException("p1", "tc-foreign"));

        assertThatThrownBy(() -> analyticsService.getTestCaseHistory("p1", "tc-foreign", "7d", null, null))
                .isInstanceOf(TestCaseNotFoundException.class)
                .hasMessageContaining("tc-foreign");
    }

    @Test
    @DisplayName("Cross-project suite query throws TestSuiteNotFoundException when not in project")
    void testSuiteHistoryCrossProjectThrows() {
        when(suiteExecutionRepository.findByProjectIdAndSuiteIdAndStartTimeBetween(eq("p1"), eq("s-foreign"), any(), any()))
                .thenReturn(List.of());
        when(testSuiteService.getTestSuiteEntity(eq("p1"), eq("s-foreign")))
                .thenThrow(new TestSuiteNotFoundException("p1", "s-foreign"));

        assertThatThrownBy(() -> analyticsService.getSuiteHistory("p1", "s-foreign", "7d", null, null))
                .isInstanceOf(TestSuiteNotFoundException.class)
                .hasMessageContaining("s-foreign");
    }

    @Test
    @DisplayName("Preset timeRange combined with custom bounds throws IllegalArgumentException")
    void testPresetTimeRangeWithCustomBoundsThrows() {
        Instant from = Instant.now().minus(2, ChronoUnit.DAYS);
        Instant to = Instant.now().minus(1, ChronoUnit.DAYS);

        assertThatThrownBy(() -> analyticsService.getProjectExecutionAnalytics("p1", "24h", from, to))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot be combined");
    }

    @Test
    @DisplayName("Unsupported timeRange string throws IllegalArgumentException")
    void testUnsupportedTimeRangeThrows() {
        assertThatThrownBy(() -> analyticsService.getProjectExecutionAnalytics("p1", "invalid-range", null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported timeRange");
    }
}
