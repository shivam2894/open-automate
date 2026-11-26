package com.openautomate.service.telemetry;

import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.flow.NodeType;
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
    private final Map<String, Counter> invocationExecutionCounters = new ConcurrentHashMap<>();
    private final Map<String, Timer> invocationDurationTimers = new ConcurrentHashMap<>();
    private final Map<String, Counter> conditionEvaluationCounters = new ConcurrentHashMap<>();
    private final Map<String, Counter> retryOutcomeCounters = new ConcurrentHashMap<>();
    private final Map<String, Counter> loopOutcomeCounters = new ConcurrentHashMap<>();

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

        // Pre-register bounded Phase 9 invocation-centric series
        for (NodeType nt : NodeType.values()) {
            String aon = nt.name();
            for (StepExecutionStatus st : List.of(StepExecutionStatus.PASSED, StepExecutionStatus.FAILED, StepExecutionStatus.ERROR, StepExecutionStatus.SKIPPED)) {
                getOrCreateInvocationCounter(nt.name(), aon, st.name(), "NONE");
                getOrCreateInvocationTimer(nt.name(), aon, st.name());
            }
        }
        for (String outcome : List.of("TRUE", "FALSE", "EVALUATION_ERROR")) {
            getOrCreateConditionCounter(outcome);
        }
        for (String st : List.of("PASSED", "FAILED", "ERROR")) {
            for (String bucket : List.of("1", "2", "3_PLUS")) {
                getOrCreateRetryCounter(st, bucket);
            }
            for (String bucket : List.of("0", "1_5", "6_20", "21_PLUS")) {
                getOrCreateLoopCounter(st, bucket);
            }
        }

        // Pre-populate with historical results from the database so that existing executions light up immediately
        if (prePopulated.compareAndSet(false, true) && stepResultRepository != null) {
            try {
                List<StepExecutionResultEntity> allResults = stepResultRepository.findAll();
                log.info("Pre-populating Playwright step metrics from {} historical invocation records...", allResults.size());
                for (StepExecutionResultEntity entity : allResults) {
                    recordInvocation(
                            entity.getNodeType(),
                            entity.getAction(),
                            entity.getStatus(),
                            Math.max(1L, entity.getDurationMs()),
                            entity.getMatchedLocatorStrategy() != null ? entity.getMatchedLocatorStrategy().name() : null,
                            entity.getSkipReason(),
                            entity.getConditionOutcome(),
                            entity.getAttemptNumber(),
                            entity.getLoopIteration()
                    );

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
     * Records an invocation-centric execution metric set (Phase 9) alongside legacy step metrics.
     */
    public void recordInvocation(StepExecutionResult result) {
        if (result == null || meterRegistry == null) return;
        if (result.getStatus() == null || !result.getStatus().isTerminal()) return;
        recordInvocation(
                result.getNodeType(),
                result.getAction(),
                result.getStatus(),
                result.getDurationMs(),
                result.getMatchedLocatorStrategy() != null ? result.getMatchedLocatorStrategy().name() : null,
                result.getSkipReason(),
                result.getConditionOutcome(),
                result.getAttemptNumber(),
                result.getLoopIteration()
        );
    }

    /**
     * Records an invocation-centric execution metric set with strictly bounded tags.
     */
    public void recordInvocation(NodeType nodeType,
                                 ActionType action,
                                 StepExecutionStatus status,
                                 long durationMs,
                                 String matchedStrategy,
                                 String skipReason,
                                 Boolean conditionOutcome,
                                 Integer attemptNumber,
                                 Integer loopIteration) {
        if (meterRegistry == null) return;

        NodeType resolvedNodeType = nodeType != null ? nodeType : (action != null ? NodeType.ACTION : NodeType.ACTION);
        String nodeTypeTag = resolvedNodeType.name();
        String actionOrNodeTag = (resolvedNodeType == NodeType.ACTION && action != null)
                ? action.name()
                : nodeTypeTag;
        String statusTag = status != null ? status.name() : "UNKNOWN";
        String skipReasonTag = normalizeSkipReason(skipReason, statusTag);
        long safeDurationMs = Math.max(1L, durationMs);

        // Emit invocation-centric counters and timers
        getOrCreateInvocationCounter(nodeTypeTag, actionOrNodeTag, statusTag, skipReasonTag).increment();
        getOrCreateInvocationTimer(nodeTypeTag, actionOrNodeTag, statusTag)
                .record(Duration.ofMillis(safeDurationMs));

        // Emit conditional evaluation metrics
        if (resolvedNodeType == NodeType.CONDITIONAL) {
            String condOutcomeTag;
            if (status == StepExecutionStatus.ERROR || "CONDITION_ERROR".equals(skipReasonTag)) {
                condOutcomeTag = "EVALUATION_ERROR";
            } else if (Boolean.TRUE.equals(conditionOutcome)) {
                condOutcomeTag = "TRUE";
            } else if (Boolean.FALSE.equals(conditionOutcome)) {
                condOutcomeTag = "FALSE";
            } else {
                condOutcomeTag = "UNKNOWN";
            }
            getOrCreateConditionCounter(condOutcomeTag).increment();
        }

        // Emit retry outcome metrics
        if (resolvedNodeType == NodeType.RETRY || (attemptNumber != null && attemptNumber > 1)) {
            getOrCreateRetryCounter(statusTag, normalizeAttemptBucket(attemptNumber)).increment();
        }

        // Emit loop outcome metrics
        if (resolvedNodeType == NodeType.LOOP) {
            getOrCreateLoopCounter(statusTag, normalizeIterationBucket(loopIteration)).increment();
        }

        // Preserve legacy step metrics cleanly (never fabricate ActionType for container nodes)
        recordStep(actionOrNodeTag, statusTag, safeDurationMs, matchedStrategy);
    }

    /**
     * Records an individual step execution duration, status, and matched strategy.
     */
    public void recordStep(String actionName, String statusName, long durationMs, String matchedStrategy) {
        if (meterRegistry == null) return;

        String action = actionName != null ? actionName : "CONTROL_NODE";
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

    private Counter getOrCreateInvocationCounter(String nodeType, String actionOrNode, String status, String skipReason) {
        String key = nodeType + ":" + actionOrNode + ":" + status + ":" + skipReason;
        return invocationExecutionCounters.computeIfAbsent(key, k ->
                Counter.builder("openautomate_invocation_executions_total")
                        .description("Cumulative count of invocation nodes executed partitioned by node_type, action_or_node, status, and skip_reason")
                        .tag("node_type", nodeType)
                        .tag("action_or_node", actionOrNode)
                        .tag("status", status)
                        .tag("skip_reason", skipReason)
                        .register(meterRegistry)
        );
    }

    private Timer getOrCreateInvocationTimer(String nodeType, String actionOrNode, String status) {
        String key = nodeType + ":" + actionOrNode + ":" + status;
        return invocationDurationTimers.computeIfAbsent(key, k ->
                Timer.builder("openautomate_invocation_duration_seconds")
                        .description("Execution duration of individual invocation nodes")
                        .tag("node_type", nodeType)
                        .tag("action_or_node", actionOrNode)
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

    private Counter getOrCreateConditionCounter(String outcome) {
        return conditionEvaluationCounters.computeIfAbsent(outcome, k ->
                Counter.builder("openautomate_condition_evaluations_total")
                        .description("Cumulative conditional node evaluations partitioned by outcome (TRUE, FALSE, EVALUATION_ERROR)")
                        .tag("outcome", outcome)
                        .register(meterRegistry)
        );
    }

    private Counter getOrCreateRetryCounter(String status, String attemptBucket) {
        String key = status + ":" + attemptBucket;
        return retryOutcomeCounters.computeIfAbsent(key, k ->
                Counter.builder("openautomate_retry_outcomes_total")
                        .description("Cumulative retry block outcomes partitioned by status and attempt_bucket")
                        .tag("status", status)
                        .tag("attempt_bucket", attemptBucket)
                        .register(meterRegistry)
        );
    }

    private Counter getOrCreateLoopCounter(String status, String iterationBucket) {
        String key = status + ":" + iterationBucket;
        return loopOutcomeCounters.computeIfAbsent(key, k ->
                Counter.builder("openautomate_loop_outcomes_total")
                        .description("Cumulative loop block outcomes partitioned by status and iteration_bucket")
                        .tag("status", status)
                        .tag("iteration_bucket", iterationBucket)
                        .register(meterRegistry)
        );
    }

    private static String normalizeSkipReason(String raw, String statusTag) {
        if (raw == null || raw.isBlank()) {
            return "SKIPPED".equals(statusTag) ? "OTHER" : "NONE";
        }
        String upper = raw.trim().toUpperCase();
        return switch (upper) {
            case "BRANCH_NOT_TAKEN", "CONDITION_ERROR", "CANCELLED", "LOOP_BREAK", "NONE" -> upper;
            default -> "OTHER";
        };
    }

    private static String normalizeAttemptBucket(Integer attemptNumber) {
        if (attemptNumber == null || attemptNumber <= 1) return "1";
        if (attemptNumber == 2) return "2";
        return "3_PLUS";
    }

    private static String normalizeIterationBucket(Integer loopIteration) {
        if (loopIteration == null || loopIteration <= 0) return "0";
        if (loopIteration <= 5) return "1_5";
        if (loopIteration <= 20) return "6_20";
        return "21_PLUS";
    }
}
