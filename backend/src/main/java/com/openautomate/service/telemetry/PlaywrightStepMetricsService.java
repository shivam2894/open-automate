package com.openautomate.service.telemetry;

import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.repository.StepExecutionResultJpaRepository;
import com.openautomate.repository.entity.StepExecutionResultEntity;
import com.openautomate.repository.entity.StepLocatorAttemptEntity;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Service that records Playwright step execution metrics and smart locator cascade attempts
 * to Micrometer / Prometheus backing the Playwright Automation Step Diagnostics dashboard:
 * - openautomate_step_duration_seconds (Timer with histogram percentiles and SLA buckets)
 * - openautomate_locator_strategy_attempts_total (Counter by strategy and resolution outcome)
 * - openautomate_step_executions_total (Counter by action and status)
 */
@Service
public class PlaywrightStepMetricsService {

    private static final Logger log = LoggerFactory.getLogger(PlaywrightStepMetricsService.class);

    private final MeterRegistry meterRegistry;
    private final StepExecutionResultJpaRepository stepResultRepository;

    private final Map<String, Timer> stepDurationTimers = new ConcurrentHashMap<>();
    private final Map<String, Counter> locatorStrategyCounters = new ConcurrentHashMap<>();
    private final Map<String, Counter> stepExecutionCounters = new ConcurrentHashMap<>();

    private final AtomicBoolean prePopulated = new AtomicBoolean(false);

    @Autowired
    public PlaywrightStepMetricsService(@Autowired(required = false) MeterRegistry meterRegistry,
                                        @Autowired(required = false) StepExecutionResultJpaRepository stepResultRepository) {
        this.meterRegistry = meterRegistry;
        this.stepResultRepository = stepResultRepository;
    }

    @PostConstruct
    public void initialize() {
        if (meterRegistry == null) {
            log.warn("MeterRegistry is null; PlaywrightStepMetricsService cannot publish metrics.");
            return;
        }

        // Pre-register standard ActionType and Status meters so Prometheus discovers the series immediately
        for (ActionType action : ActionType.values()) {
            for (StepExecutionStatus status : List.of(StepExecutionStatus.PASSED, StepExecutionStatus.FAILED, StepExecutionStatus.ERROR)) {
                getOrCreateTimer(action.name(), status.name());
                getOrCreateStepCounter(action.name(), status.name());
            }
        }

        for (LocatorStrategy strategy : LocatorStrategy.values()) {
            for (String outcome : List.of("MATCHED", "FALLBACK_MATCHED", "FAILED", "TIMEOUT", "ERROR")) {
                getOrCreateLocatorCounter(strategy.name(), outcome);
            }
        }

        // Pre-populate with historical results from the database so that existing executions light up immediately
        if (prePopulated.compareAndSet(false, true) && stepResultRepository != null) {
            try {
                List<StepExecutionResultEntity> allResults = stepResultRepository.findAll();
                log.info("Pre-populating Playwright step metrics from {} historical step execution records...", allResults.size());
                for (StepExecutionResultEntity entity : allResults) {
                    String action = entity.getAction() != null ? entity.getAction().name() : "CLICK";
                    String status = entity.getStatus() != null ? entity.getStatus().name() : "PASSED";
                    long durMs = Math.max(1L, entity.getDurationMs());
                    recordStep(action, status, durMs, entity.getMatchedLocatorStrategy() != null ? entity.getMatchedLocatorStrategy().name() : null);

                    if (entity.getLocatorAttempts() != null && !entity.getLocatorAttempts().isEmpty()) {
                        for (StepLocatorAttemptEntity attempt : entity.getLocatorAttempts()) {
                            String strat = attempt.getStrategy() != null ? attempt.getStrategy() : "UNKNOWN";
                            String outcome = "MATCHED".equalsIgnoreCase(attempt.getStatus())
                                    ? (attempt.getPriority() > 1 ? "FALLBACK_MATCHED" : "MATCHED")
                                    : (attempt.getStatus() != null ? attempt.getStatus() : "FAILED");
                            recordLocatorAttempt(strat, outcome);
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Could not pre-populate historical Playwright step metrics: {}", ex.getMessage());
            }
        }
    }

    /**
     * Records an individual step execution duration, status, and matched strategy.
     */
    public void recordStep(String actionName, String statusName, long durationMs, String matchedStrategy) {
        if (meterRegistry == null) return;

        String action = actionName != null ? actionName : "UNKNOWN";
        String status = statusName != null ? statusName : "UNKNOWN";

        Timer timer = getOrCreateTimer(action, status);
        timer.record(Duration.ofMillis(Math.max(1L, durationMs)));

        Counter counter = getOrCreateStepCounter(action, status);
        counter.increment();

        if (matchedStrategy != null && !matchedStrategy.isBlank()) {
            recordLocatorAttempt(matchedStrategy, "MATCHED");
        }
    }

    /**
     * Records a smart locator strategy evaluation attempt and outcome.
     */
    public void recordLocatorAttempt(String strategyName, String outcomeName) {
        if (meterRegistry == null) return;

        String strategy = strategyName != null ? strategyName : "UNKNOWN";
        String outcome = outcomeName != null ? outcomeName : "UNKNOWN";

        Counter counter = getOrCreateLocatorCounter(strategy, outcome);
        counter.increment();
    }

    private Timer getOrCreateTimer(String action, String status) {
        String key = action + ":" + status;
        return stepDurationTimers.computeIfAbsent(key, k ->
                Timer.builder("openautomate_step_duration_seconds")
                        .description("Execution duration of individual Playwright steps")
                        .tag("action", action)
                        .tag("status", status)
                        .publishPercentileHistogram(true)
                        .serviceLevelObjectives(
                                Duration.ofMillis(50),
                                Duration.ofMillis(100),
                                Duration.ofMillis(250),
                                Duration.ofMillis(500),
                                Duration.ofSeconds(1),
                                Duration.ofMillis(2500),
                                Duration.ofSeconds(5),
                                Duration.ofSeconds(10),
                                Duration.ofSeconds(30)
                        )
                        .register(meterRegistry)
        );
    }

    private Counter getOrCreateStepCounter(String action, String status) {
        String key = action + ":" + status;
        return stepExecutionCounters.computeIfAbsent(key, k ->
                Counter.builder("openautomate_step_executions_total")
                        .description("Cumulative count of Playwright steps executed")
                        .tag("action", action)
                        .tag("status", status)
                        .register(meterRegistry)
        );
    }

    private Counter getOrCreateLocatorCounter(String strategy, String outcome) {
        String key = strategy + ":" + outcome;
        return locatorStrategyCounters.computeIfAbsent(key, k ->
                Counter.builder("openautomate_locator_strategy_attempts_total")
                        .description("Cumulative locator cascade evaluation attempts partitioned by strategy and resolution outcome")
                        .tag("strategy", strategy)
                        .tag("outcome", outcome)
                        .register(meterRegistry)
        );
    }
}
