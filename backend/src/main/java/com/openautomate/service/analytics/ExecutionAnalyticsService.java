package com.openautomate.service.analytics;

import com.openautomate.dto.analytics.*;
import com.openautomate.model.execution.ExecutionStatus;
import com.openautomate.model.suite.SuiteExecutionStatus;
import com.openautomate.repository.ExecutionJpaRepository;
import com.openautomate.repository.ProjectJpaRepository;
import com.openautomate.repository.SuiteExecutionJpaRepository;
import com.openautomate.repository.entity.ExecutionEntity;
import com.openautomate.repository.entity.SuiteExecutionEntity;
import com.openautomate.exception.TestCaseNotFoundException;
import com.openautomate.exception.TestSuiteNotFoundException;
import com.openautomate.service.TestCaseService;
import com.openautomate.service.suite.TestSuiteService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class ExecutionAnalyticsService {

    private static final Logger log = LoggerFactory.getLogger(ExecutionAnalyticsService.class);

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("MMM dd").withZone(ZoneOffset.UTC);

    private final ExecutionJpaRepository executionRepository;
    private final SuiteExecutionJpaRepository suiteExecutionRepository;
    private final ProjectJpaRepository projectRepository;
    private final TestCaseService testCaseService;
    private final TestSuiteService testSuiteService;

    @Autowired
    public ExecutionAnalyticsService(ExecutionJpaRepository executionRepository,
                                     SuiteExecutionJpaRepository suiteExecutionRepository,
                                     ProjectJpaRepository projectRepository,
                                     TestCaseService testCaseService,
                                     TestSuiteService testSuiteService) {
        this.executionRepository = executionRepository;
        this.suiteExecutionRepository = suiteExecutionRepository;
        this.projectRepository = projectRepository;
        this.testCaseService = testCaseService;
        this.testSuiteService = testSuiteService;
    }

    /**
     * Computes project-level execution analytics for the specified time range.
     */
    public ProjectExecutionAnalyticsResponse getProjectExecutionAnalytics(String projectId,
                                                                         String timeRange,
                                                                         Instant customFrom,
                                                                         Instant customTo) {
        TimeWindow currentWindow = resolveTimeWindow(timeRange, customFrom, customTo);
        Instant since = currentWindow.start;
        Instant until = currentWindow.end;

        ProjectExecutionAnalyticsResponse response = new ProjectExecutionAnalyticsResponse();
        response.setProjectId(projectId);
        response.setTimeRange(timeRange != null ? timeRange : "7d");
        response.setPeriodStart(since);
        response.setPeriodEnd(until);

        if (executionRepository == null) {
            return response;
        }

        // Fetch executions in current period
        List<ExecutionEntity> currentExecutions = executionRepository.findByProjectIdAndStartTimeBetween(projectId, since, until);
        if (currentExecutions == null) {
            currentExecutions = Collections.emptyList();
        }

        // Fetch suite executions in current period
        List<SuiteExecutionEntity> currentSuites = Collections.emptyList();
        if (suiteExecutionRepository != null) {
            currentSuites = suiteExecutionRepository.findByProjectIdAndStartTimeBetween(projectId, since, until);
            if (currentSuites == null) {
                currentSuites = Collections.emptyList();
            }
        }

        // Fetch previous period for comparison
        Duration periodDuration = Duration.between(since, until);
        Instant prevSince = since.minus(periodDuration);
        Instant prevUntil = since;
        List<ExecutionEntity> prevExecutions = executionRepository.findByProjectIdAndStartTimeBetween(projectId, prevSince, prevUntil);
        if (prevExecutions == null) {
            prevExecutions = Collections.emptyList();
        }

        // Compute test execution KPIs
        long passed = 0;
        long failed = 0;
        long error = 0;
        long cancelled = 0;
        long active = 0;
        long totalIterations = 0;
        Set<String> distinctTestCases = new HashSet<>();
        List<Long> durations = new ArrayList<>();

        for (ExecutionEntity exec : currentExecutions) {
            if (exec.getTestCaseId() != null) {
                distinctTestCases.add(exec.getTestCaseId());
            }
            if (exec.getTotalIterations() != null && exec.getTotalIterations() > 1) {
                totalIterations++;
            }

            ExecutionStatus status = exec.getStatus();
            if (status == ExecutionStatus.PASSED) {
                passed++;
            } else if (status == ExecutionStatus.FAILED) {
                failed++;
            } else if (status == ExecutionStatus.ERROR) {
                error++;
            } else if (status == ExecutionStatus.CANCELLED) {
                cancelled++;
            } else if (status == ExecutionStatus.RUNNING || status == ExecutionStatus.CANCEL_PENDING) {
                active++;
            }

            if (status != null && status.isTerminal() && exec.getDurationMs() > 0) {
                durations.add(exec.getDurationMs());
            }
        }

        long terminalCount = passed + failed + error + cancelled;
        Double passRate = terminalCount > 0 ? roundOneDecimal((passed * 100.0) / terminalCount) : null;
        long avgDuration = durations.isEmpty() ? 0 : (long) durations.stream().mapToLong(Long::longValue).average().orElse(0.0);

        response.setTotalExecutions(currentExecutions.size());
        response.setPassedExecutions(passed);
        response.setFailedExecutions(failed);
        response.setErrorExecutions(error);
        response.setCancelledExecutions(cancelled);
        response.setActiveExecutions(active);
        response.setPassRate(passRate);
        response.setTotalDistinctTestCases(distinctTestCases.size());
        response.setTotalIterationsExecuted(totalIterations);
        response.setAverageDurationMs(avgDuration);

        // Compute suite KPIs
        long suitePassed = 0;
        long suiteFailed = 0;
        long suiteError = 0;
        long suiteCancelled = 0;
        List<Long> suiteDurations = new ArrayList<>();
        for (SuiteExecutionEntity suite : currentSuites) {
            SuiteExecutionStatus st = suite.getStatus();
            if (st == SuiteExecutionStatus.PASSED) suitePassed++;
            else if (st == SuiteExecutionStatus.FAILED) suiteFailed++;
            else if (st == SuiteExecutionStatus.ERROR) suiteError++;
            else if (st == SuiteExecutionStatus.CANCELLED) suiteCancelled++;

            if (st != null && st.isTerminal() && suite.getDurationMs() > 0) {
                suiteDurations.add(suite.getDurationMs());
            }
        }
        long suiteTerminal = suitePassed + suiteFailed + suiteError + suiteCancelled;
        Double suitePassRate = suiteTerminal > 0 ? roundOneDecimal((suitePassed * 100.0) / suiteTerminal) : null;
        long avgSuiteDuration = suiteDurations.isEmpty() ? 0 : (long) suiteDurations.stream().mapToLong(Long::longValue).average().orElse(0.0);

        response.setTotalSuiteExecutions(currentSuites.size());
        response.setPassedSuiteExecutions(suitePassed);
        response.setFailedSuiteExecutions(suiteFailed + suiteError);
        response.setSuitePassRate(suitePassRate);
        response.setAverageSuiteDurationMs(avgSuiteDuration);

        // Period Comparison
        response.setPeriodComparison(computePeriodComparison(currentExecutions, prevExecutions, passRate, avgDuration, failed + error));

        // Outcome Distribution
        response.setOutcomeDistribution(computeOutcomeDistribution(passed, failed, error, cancelled, terminalCount));

        // Time Series
        response.setTimeSeries(computeTimeSeries(currentExecutions, currentWindow));

        // Duration Metrics
        response.setDurationMetrics(computeDurationMetrics(durations));

        // Slowest & Most Failure-Prone Test Cases
        response.setSlowestTestCases(computeSlowestTestCases(currentExecutions));
        response.setFailureProneTestCases(computeFailureProneTestCases(currentExecutions));

        // Recent Executions
        response.setRecentExecutions(computeRecentExecutions(currentExecutions));

        return response;
    }


    /**
     * Historical analytics for an individual test case with optional custom time window.
     */
    public EntityHistoricalAnalyticsResponse getTestCaseHistory(String projectId, String testCaseId, String timeRange, Instant customFrom, Instant customTo) {
        TimeWindow window = resolveTimeWindow(timeRange, customFrom, customTo);
        EntityHistoricalAnalyticsResponse resp = new EntityHistoricalAnalyticsResponse();
        resp.setEntityId(testCaseId);
        resp.setEntityType("TEST_CASE");
        resp.setTimeRange(timeRange != null ? timeRange : "7d");
        resp.setPeriodStart(window.start);
        resp.setPeriodEnd(window.end);

        if (executionRepository == null) {
            return resp;
        }

        List<ExecutionEntity> list = executionRepository.findByProjectIdAndTestCaseIdAndStartTimeBetween(projectId, testCaseId, window.start, window.end);
        if (list == null || list.isEmpty()) {
            if (testCaseService != null) {
                // Verify entity belongs to this project (throws TestCaseNotFoundException if not in project)
                com.openautomate.model.TestCase tc = testCaseService.getTestCaseEntity(projectId, testCaseId);
                if (tc != null) {
                    resp.setEntityName(tc.getName());
                }
            }
            return resp;
        }

        resp.setEntityName(list.get(0).getTestCaseName());
        resp.setTotalExecutions(list.size());

        long passed = 0;
        long failed = 0;
        long error = 0;
        long cancelled = 0;
        List<Long> durations = new ArrayList<>();
        Instant lastSuccess = null;
        Instant mostRecentFailure = null;

        for (ExecutionEntity e : list) {
            if (e.getStatus() == ExecutionStatus.PASSED) {
                passed++;
                if (lastSuccess == null && e.getStartTime() != null) {
                    lastSuccess = e.getStartTime();
                }
            } else if (e.getStatus() == ExecutionStatus.FAILED) {
                failed++;
                if (mostRecentFailure == null && e.getStartTime() != null) {
                    mostRecentFailure = e.getStartTime();
                }
            } else if (e.getStatus() == ExecutionStatus.ERROR) {
                error++;
                if (mostRecentFailure == null && e.getStartTime() != null) {
                    mostRecentFailure = e.getStartTime();
                }
            } else if (e.getStatus() == ExecutionStatus.CANCELLED) {
                cancelled++;
            }

            if (e.getStatus() != null && e.getStatus().isTerminal() && e.getDurationMs() > 0) {
                durations.add(e.getDurationMs());
            }
        }

        long terminal = passed + failed + error + cancelled;
        resp.setPassedCount(passed);
        resp.setFailedCount(failed);
        resp.setErrorCount(error);
        resp.setCancelledCount(cancelled);
        resp.setPassRate(terminal > 0 ? roundOneDecimal((passed * 100.0) / terminal) : null);
        resp.setAverageDurationMs(durations.isEmpty() ? 0 : (long) durations.stream().mapToLong(Long::longValue).average().orElse(0.0));
        resp.setMostRecentResult(list.get(0).getStatus() != null ? list.get(0).getStatus().name() : null);
        resp.setLastSuccessfulExecutionAt(lastSuccess);
        resp.setMostRecentFailureAt(mostRecentFailure);
        resp.setTimeSeries(computeTimeSeries(list, window));
        resp.setRecentExecutions(computeRecentExecutions(list));

        return resp;
    }


    /**
     * Historical analytics for an individual test suite with optional custom time window.
     */
    public EntityHistoricalAnalyticsResponse getSuiteHistory(String projectId, String suiteId, String timeRange, Instant customFrom, Instant customTo) {
        TimeWindow window = resolveTimeWindow(timeRange, customFrom, customTo);
        EntityHistoricalAnalyticsResponse resp = new EntityHistoricalAnalyticsResponse();
        resp.setEntityId(suiteId);
        resp.setEntityType("TEST_SUITE");
        resp.setTimeRange(timeRange != null ? timeRange : "7d");
        resp.setPeriodStart(window.start);
        resp.setPeriodEnd(window.end);

        if (suiteExecutionRepository == null) {
            return resp;
        }

        List<SuiteExecutionEntity> list = suiteExecutionRepository.findByProjectIdAndSuiteIdAndStartTimeBetween(projectId, suiteId, window.start, window.end);
        if (list == null || list.isEmpty()) {
            if (testSuiteService != null) {
                // Verify entity belongs to this project (throws TestSuiteNotFoundException if not in project)
                com.openautomate.model.suite.TestSuite suite = testSuiteService.getTestSuiteEntity(projectId, suiteId);
                if (suite != null) {
                    resp.setEntityName(suite.getName());
                }
            }
            return resp;
        }

        resp.setEntityName(list.get(0).getSuiteName());
        resp.setTotalExecutions(list.size());

        long passed = 0;
        long failed = 0;
        long error = 0;
        long cancelled = 0;
        List<Long> durations = new ArrayList<>();
        Instant lastSuccess = null;
        Instant mostRecentFailure = null;

        for (SuiteExecutionEntity s : list) {
            if (s.getStatus() == SuiteExecutionStatus.PASSED) {
                passed++;
                if (lastSuccess == null && s.getStartTime() != null) {
                    lastSuccess = s.getStartTime();
                }
            } else if (s.getStatus() == SuiteExecutionStatus.FAILED) {
                failed++;
                if (mostRecentFailure == null && s.getStartTime() != null) {
                    mostRecentFailure = s.getStartTime();
                }
            } else if (s.getStatus() == SuiteExecutionStatus.ERROR) {
                error++;
                if (mostRecentFailure == null && s.getStartTime() != null) {
                    mostRecentFailure = s.getStartTime();
                }
            } else if (s.getStatus() == SuiteExecutionStatus.CANCELLED) {
                cancelled++;
            }

            if (s.getStatus() != null && s.getStatus().isTerminal() && s.getDurationMs() > 0) {
                durations.add(s.getDurationMs());
            }
        }

        long terminal = passed + failed + error + cancelled;
        resp.setPassedCount(passed);
        resp.setFailedCount(failed);
        resp.setErrorCount(error);
        resp.setCancelledCount(cancelled);
        resp.setPassRate(terminal > 0 ? roundOneDecimal((passed * 100.0) / terminal) : null);
        resp.setAverageDurationMs(durations.isEmpty() ? 0 : (long) durations.stream().mapToLong(Long::longValue).average().orElse(0.0));
        resp.setMostRecentResult(list.get(0).getStatus() != null ? list.get(0).getStatus().name() : null);
        resp.setLastSuccessfulExecutionAt(lastSuccess);
        resp.setMostRecentFailureAt(mostRecentFailure);

        return resp;
    }

    private PeriodComparison computePeriodComparison(List<ExecutionEntity> current,
                                                     List<ExecutionEntity> prev,
                                                     Double currPassRate,
                                                     long currAvgDuration,
                                                     long currFailures) {
        PeriodComparison comp = new PeriodComparison();
        if (prev == null || prev.isEmpty()) {
            comp.setHasPreviousPeriod(false);
            return comp;
        }

        comp.setHasPreviousPeriod(true);

        long prevPassed = 0;
        long prevFailures = 0;
        long prevCancelled = 0;
        List<Long> prevDurations = new ArrayList<>();

        for (ExecutionEntity e : prev) {
            if (e.getStatus() == ExecutionStatus.PASSED) {
                prevPassed++;
            } else if (e.getStatus() == ExecutionStatus.FAILED || e.getStatus() == ExecutionStatus.ERROR) {
                prevFailures++;
            } else if (e.getStatus() == ExecutionStatus.CANCELLED) {
                prevCancelled++;
            }
            if (e.getStatus() != null && e.getStatus().isTerminal() && e.getDurationMs() > 0) {
                prevDurations.add(e.getDurationMs());
            }
        }

        long prevTerminal = prevPassed + prevFailures + prevCancelled;
        Double prevPassRate = prevTerminal > 0 ? (prevPassed * 100.0) / prevTerminal : null;
        long prevAvgDuration = prevDurations.isEmpty() ? 0 : (long) prevDurations.stream().mapToLong(Long::longValue).average().orElse(0.0);

        // Pass rate delta (percentage points)
        if (currPassRate != null && prevPassRate != null) {
            comp.setPassRateDelta(roundOneDecimal(currPassRate - prevPassRate));
        }

        // Failed executions relative percent change
        if (prevFailures > 0) {
            comp.setFailedExecutionsDeltaPercent(roundOneDecimal(((currFailures - prevFailures) * 100.0) / prevFailures));
        } else if (currFailures > 0) {
            comp.setFailedExecutionsDeltaPercent(100.0);
        } else {
            comp.setFailedExecutionsDeltaPercent(0.0);
        }

        // Average duration relative percent change
        if (prevAvgDuration > 0) {
            comp.setAverageDurationDeltaPercent(roundOneDecimal(((currAvgDuration - prevAvgDuration) * 100.0) / prevAvgDuration));
        }

        // Total executions relative percent change
        long prevTotal = prev.size();
        long currTotal = current.size();
        if (prevTotal > 0) {
            comp.setTotalExecutionsDeltaPercent(roundOneDecimal(((currTotal - prevTotal) * 100.0) / prevTotal));
        }

        return comp;
    }

    private List<OutcomeDistributionItem> computeOutcomeDistribution(long passed, long failed, long error, long cancelled, long terminalCount) {
        List<OutcomeDistributionItem> items = new ArrayList<>();
        if (terminalCount == 0) {
            return items;
        }

        items.add(new OutcomeDistributionItem("PASSED", passed, roundOneDecimal((passed * 100.0) / terminalCount)));
        items.add(new OutcomeDistributionItem("FAILED", failed, roundOneDecimal((failed * 100.0) / terminalCount)));
        if (error > 0) {
            items.add(new OutcomeDistributionItem("ERROR", error, roundOneDecimal((error * 100.0) / terminalCount)));
        }
        if (cancelled > 0) {
            items.add(new OutcomeDistributionItem("CANCELLED", cancelled, roundOneDecimal((cancelled * 100.0) / terminalCount)));
        }
        return items;
    }

    private List<TimeSeriesBucket> computeTimeSeries(List<ExecutionEntity> executions, TimeWindow window) {
        List<TimeSeriesBucket> buckets = new ArrayList<>();
        long totalSeconds = Duration.between(window.start, window.end).getSeconds();
        int bucketCount = window.bucketCount;
        long bucketStepSeconds = Math.max(1, totalSeconds / bucketCount);

        for (int i = 0; i < bucketCount; i++) {
            Instant bucketStart = window.start.plusSeconds(i * bucketStepSeconds);
            String label = window.formatLabel(bucketStart);
            buckets.add(new TimeSeriesBucket(bucketStart, label));
        }

        for (ExecutionEntity exec : executions) {
            Instant t = exec.getStartTime();
            if (t == null || t.isBefore(window.start) || t.isAfter(window.end)) {
                continue;
            }

            long offset = Duration.between(window.start, t).getSeconds();
            int bucketIdx = (int) (offset / bucketStepSeconds);
            if (bucketIdx >= buckets.size()) {
                bucketIdx = buckets.size() - 1;
            }
            if (bucketIdx < 0) {
                bucketIdx = 0;
            }

            TimeSeriesBucket b = buckets.get(bucketIdx);
            ExecutionStatus status = exec.getStatus();
            if (status != null && status.isTerminal()) {
                b.setTotal(b.getTotal() + 1);
                if (status == ExecutionStatus.PASSED) {
                    b.setPassed(b.getPassed() + 1);
                } else if (status == ExecutionStatus.FAILED) {
                    b.setFailed(b.getFailed() + 1);
                } else if (status == ExecutionStatus.ERROR) {
                    b.setError(b.getError() + 1);
                } else if (status == ExecutionStatus.CANCELLED) {
                    b.setCancelled(b.getCancelled() + 1);
                }
            }
        }

        // Compute pass rates for each bucket
        for (TimeSeriesBucket b : buckets) {
            long term = b.getPassed() + b.getFailed() + b.getError() + b.getCancelled();
            if (term > 0) {
                b.setPassRate(roundOneDecimal((b.getPassed() * 100.0) / term));
            }
        }

        return buckets;
    }

    private DurationMetrics computeDurationMetrics(List<Long> durations) {
        DurationMetrics m = new DurationMetrics();
        if (durations == null || durations.isEmpty()) {
            return m;
        }

        List<Long> sorted = new ArrayList<>(durations);
        Collections.sort(sorted);

        int n = sorted.size();
        m.setSampleCount(n);
        m.setMinDurationMs(sorted.get(0));
        m.setMaxDurationMs(sorted.get(n - 1));

        long sum = 0;
        for (Long d : sorted) sum += d;
        m.setAverageDurationMs(sum / n);

        m.setMedianDurationMs(sorted.get(n / 2));

        int p90Idx = Math.min(n - 1, (int) Math.ceil(0.9 * n) - 1);
        m.setP90DurationMs(sorted.get(Math.max(0, p90Idx)));

        return m;
    }

    private List<SlowestTestCaseItem> computeSlowestTestCases(List<ExecutionEntity> executions) {
        Map<String, List<ExecutionEntity>> byTestCase = executions.stream()
                .filter(e -> e.getTestCaseId() != null)
                .collect(Collectors.groupingBy(ExecutionEntity::getTestCaseId));

        List<SlowestTestCaseItem> result = new ArrayList<>();
        for (Map.Entry<String, List<ExecutionEntity>> entry : byTestCase.entrySet()) {
            List<ExecutionEntity> list = entry.getValue();
            SlowestTestCaseItem item = new SlowestTestCaseItem();
            item.setTestCaseId(entry.getKey());
            item.setTestCaseName(list.get(0).getTestCaseName());
            item.setExecutionCount(list.size());

            long maxD = 0;
            long sumD = 0;
            int countValid = 0;
            for (ExecutionEntity e : list) {
                long d = e.getDurationMs();
                if (d > 0) {
                    sumD += d;
                    countValid++;
                    if (d > maxD) maxD = d;
                }
            }

            item.setAverageDurationMs(countValid > 0 ? (sumD / countValid) : 0);
            item.setMaxDurationMs(maxD);
            item.setMostRecentStatus(list.get(0).getStatus() != null ? list.get(0).getStatus().name() : null);

            result.add(item);
        }

        result.sort((a, b) -> Long.compare(b.getAverageDurationMs(), a.getAverageDurationMs()));
        if (result.size() > 5) {
            return result.subList(0, 5);
        }
        return result;
    }

    private List<FailureProneTestCaseItem> computeFailureProneTestCases(List<ExecutionEntity> executions) {
        Map<String, List<ExecutionEntity>> byTestCase = executions.stream()
                .filter(e -> e.getTestCaseId() != null)
                .collect(Collectors.groupingBy(ExecutionEntity::getTestCaseId));

        List<FailureProneTestCaseItem> result = new ArrayList<>();
        for (Map.Entry<String, List<ExecutionEntity>> entry : byTestCase.entrySet()) {
            List<ExecutionEntity> list = entry.getValue();
            long failures = 0;
            Instant latestFailure = null;

            for (ExecutionEntity e : list) {
                if (e.getStatus() == ExecutionStatus.FAILED || e.getStatus() == ExecutionStatus.ERROR) {
                    failures++;
                    if (latestFailure == null && e.getStartTime() != null) {
                        latestFailure = e.getStartTime();
                    }
                }
            }

            if (failures > 0) {
                FailureProneTestCaseItem item = new FailureProneTestCaseItem();
                item.setTestCaseId(entry.getKey());
                item.setTestCaseName(list.get(0).getTestCaseName());
                item.setFailureCount(failures);
                item.setExecutionCount(list.size());
                item.setFailureRate(roundOneDecimal((failures * 100.0) / list.size()));
                item.setMostRecentFailureAt(latestFailure);
                item.setLowSample(list.size() < 3);
                result.add(item);
            }
        }

        result.sort((a, b) -> {
            int cmp = Double.compare(b.getFailureRate(), a.getFailureRate());
            if (cmp != 0) return cmp;
            return Long.compare(b.getFailureCount(), a.getFailureCount());
        });

        if (result.size() > 5) {
            return result.subList(0, 5);
        }
        return result;
    }

    private List<RecentExecutionItem> computeRecentExecutions(List<ExecutionEntity> executions) {
        List<RecentExecutionItem> result = new ArrayList<>();
        int limit = Math.min(10, executions.size());
        for (int i = 0; i < limit; i++) {
            ExecutionEntity e = executions.get(i);
            RecentExecutionItem item = new RecentExecutionItem();
            item.setExecutionId(e.getId());
            item.setTestCaseId(e.getTestCaseId());
            item.setTestCaseName(e.getTestCaseName());
            item.setStatus(e.getStatus() != null ? e.getStatus().name() : null);
            item.setStartTime(e.getStartTime());
            item.setDurationMs(e.getDurationMs());
            item.setBrowser("Chromium"); // Default browser engine for local executions
            boolean isDataDriven = e.getTotalIterations() != null && e.getTotalIterations() > 1;
            item.setDataDriven(isDataDriven);
            item.setIterationIndex(e.getDataIterationIndex());
            item.setTotalIterations(e.getTotalIterations());
            result.add(item);
        }
        return result;
    }

    private static double roundOneDecimal(double val) {
        return Math.round(val * 10.0) / 10.0;
    }

    private TimeWindow resolveTimeWindow(String timeRange, Instant customFrom, Instant customTo) {
        Instant now = Instant.now();
        boolean hasCustomBounds = customFrom != null || customTo != null;
        boolean isExplicitCustom = "custom".equalsIgnoreCase(timeRange);

        if (hasCustomBounds && !isExplicitCustom && timeRange != null && !timeRange.isBlank()) {
            throw new IllegalArgumentException("Preset timeRange '" + timeRange + "' cannot be combined with 'from' or 'to' parameters. Use timeRange=custom.");
        }

        if (isExplicitCustom || hasCustomBounds) {
            if (customFrom == null || customTo == null) {
                throw new IllegalArgumentException("Custom date range requires both 'from' and 'to' parameters.");
            }
            if (!customFrom.isBefore(customTo)) {
                throw new IllegalArgumentException("Start date ('from') must be strictly before end date ('to').");
            }
            if (customFrom.isAfter(now)) {
                throw new IllegalArgumentException("Start date cannot be in the future.");
            }
            long hours = Duration.between(customFrom, customTo).toHours();
            int buckets = (int) Math.min(30, Math.max(7, hours > 48 ? (hours / 24) : Math.max(1, hours)));
            return new TimeWindow(customFrom, customTo, buckets, DATE_FORMATTER);
        }

        if ("24h".equalsIgnoreCase(timeRange)) {
            return new TimeWindow(now.minus(24, ChronoUnit.HOURS), now, 24, TIME_FORMATTER);
        } else if ("30d".equalsIgnoreCase(timeRange)) {
            return new TimeWindow(now.minus(30, ChronoUnit.DAYS), now, 30, DATE_FORMATTER);
        } else if ("90d".equalsIgnoreCase(timeRange)) {
            return new TimeWindow(now.minus(90, ChronoUnit.DAYS), now, 13, DATE_FORMATTER);
        } else if (timeRange == null || timeRange.isBlank() || "7d".equalsIgnoreCase(timeRange)) {
            return new TimeWindow(now.minus(7, ChronoUnit.DAYS), now, 7, DATE_FORMATTER);
        } else {
            throw new IllegalArgumentException("Unsupported timeRange: '" + timeRange + "'. Valid options: 24h, 7d, 30d, 90d, custom.");
        }
    }

    private static class TimeWindow {
        final Instant start;
        final Instant end;
        final int bucketCount;
        final DateTimeFormatter formatter;

        TimeWindow(Instant start, Instant end, int bucketCount, DateTimeFormatter formatter) {
            this.start = start;
            this.end = end;
            this.bucketCount = bucketCount;
            this.formatter = formatter;
        }

        String formatLabel(Instant t) {
            return formatter.format(t);
        }
    }
}
