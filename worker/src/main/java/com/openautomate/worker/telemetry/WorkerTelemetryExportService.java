package com.openautomate.worker.telemetry;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.telemetry.W3cTraceContext;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Service managing asynchronous background export of completed execution trace batches
 * to Grafana Alloy (:4317).
 * Strictly decoupled from task execution: uses a dedicated, bounded single-thread daemon
 * executor with capacity 256 batches, custom rejection policy, and bounded 10s drain shutdown.
 */
@Service
public class WorkerTelemetryExportService {

    private static final Logger log = LoggerFactory.getLogger(WorkerTelemetryExportService.class);
    public static final int QUEUE_CAPACITY = 256;
    public static final long SHUTDOWN_DRAIN_TIMEOUT_SECONDS = 10;

    private final MeterRegistry meterRegistry;
    private final InstrumentedDiscardOldestPolicy rejectionPolicy;
    private final ArrayBlockingQueue<Runnable> workQueue;
    private final ThreadPoolExecutor executor;
    private final Counter shutdownDrainTimeoutDrops;
    private final Tracer tracer;

    public WorkerTelemetryExportService(MeterRegistry meterRegistry) {
        this(meterRegistry, null);
    }

    @Autowired
    public WorkerTelemetryExportService(@Autowired(required = false) MeterRegistry meterRegistry,
                                        @Autowired(required = false) Tracer tracer) {
        this.tracer = tracer;
        this.meterRegistry = meterRegistry != null ? meterRegistry : new SimpleMeterRegistry();
        this.rejectionPolicy = new InstrumentedDiscardOldestPolicy(this.meterRegistry);
        this.workQueue = new ArrayBlockingQueue<>(QUEUE_CAPACITY);
        this.shutdownDrainTimeoutDrops = Counter.builder("openautomate_worker_telemetry_drops_total")
                .tag("reason", "shutdown_drain_timeout")
                .description("Cumulative trace batches dropped by worker daemon on shutdown drain timeout")
                .register(this.meterRegistry);

        ThreadFactory threadFactory = new ThreadFactory() {
            private final AtomicInteger counter = new AtomicInteger(1);
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "worker-telemetry-export-" + counter.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        };

        this.executor = new ThreadPoolExecutor(
                1,
                1,
                0L,
                TimeUnit.MILLISECONDS,
                this.workQueue,
                threadFactory,
                this.rejectionPolicy
        );
    }

    /**
     * Submits a trace export batch asynchronously.
     * Telemetry export is strictly best-effort and decoupled from execution completion.
     */
    public void submitBatch(Runnable batchExportTask) {
        if (batchExportTask != null) {
            try {
                executor.execute(batchExportTask);
            } catch (Exception e) {
                log.warn("Telemetry batch submission failed: {}", e.getMessage());
            }
        }
    }

    /**
     * Emits asynchronous execution root and step spans to Grafana Alloy (/v1/traces).
     */
    public void exportExecutionTraceAsync(String executionId,
                                          String assignmentId,
                                          String workerId,
                                          String status,
                                          Instant startTime,
                                          Instant endTime,
                                          long durationMs,
                                          List<StepExecutionResult> stepResults) {
        exportExecutionTraceAsync(executionId, assignmentId, workerId, status, startTime, endTime, durationMs, stepResults, null);
    }

    /**
     * Emits asynchronous execution root and step spans linked to the Control Plane W3C traceparent when present.
     */
    public void exportExecutionTraceAsync(String executionId,
                                          String assignmentId,
                                          String workerId,
                                          String status,
                                          Instant startTime,
                                          Instant endTime,
                                          long durationMs,
                                          List<StepExecutionResult> stepResults,
                                          String traceparent) {
        if (tracer == null || executionId == null) {
            return;
        }
        List<StepExecutionResult> snapshot = stepResults != null ? new ArrayList<>(stepResults) : List.of();
        submitBatch(() -> {
            Instant effectiveStart = startTime != null ? startTime : Instant.now();
            Instant effectiveEnd = endTime != null ? endTime : Instant.now();
            boolean failed = "FAILED".equalsIgnoreCase(status) || "ERROR".equalsIgnoreCase(status);
            Context remoteParent = resolveParentContext(traceparent);

            Span rootSpan = tracer.spanBuilder("worker.execution")
                    .setParent(remoteParent)
                    .setSpanKind(SpanKind.CONSUMER)
                    .setStartTimestamp(effectiveStart)
                    .setAttribute("openautomate.execution_id", executionId)
                    .setAttribute("openautomate.assignment_id", assignmentId != null ? assignmentId : "")
                    .setAttribute("openautomate.worker_id", workerId != null ? workerId : "")
                    .setAttribute("execution.status", status != null ? status : "UNKNOWN")
                    .setAttribute("execution.failed", failed)
                    .setAttribute("execution.duration_ms", durationMs)
                    .setAttribute("openautomate.retain", true)
                    .startSpan();

            if (failed) {
                rootSpan.setStatus(StatusCode.ERROR, "Execution finished with status " + status);
            }

            Context parentCtx = remoteParent.with(rootSpan);
            Instant cursor = effectiveStart;
            for (StepExecutionResult step : snapshot) {
                Instant stepStart = cursor;
                long stepDur = Math.max(1L, step.getDurationMs());
                Instant stepEnd = stepStart.plusMillis(stepDur);
                cursor = stepEnd;

                Span stepSpan = tracer.spanBuilder("worker.step." + (step.getAction() != null ? step.getAction().name() : "STEP"))
                        .setParent(parentCtx)
                        .setStartTimestamp(stepStart)
                        .setAttribute("openautomate.execution_id", executionId)
                        .setAttribute("step.index", step.getStepIndex())
                        .setAttribute("step.name", step.getStepName() != null ? step.getStepName() : "")
                        .setAttribute("step.status", step.getStatus() != null ? step.getStatus().name() : "")
                        .startSpan();
                if (step.getStatus() == StepExecutionStatus.FAILED || step.getStatus() == StepExecutionStatus.ERROR) {
                    stepSpan.setStatus(StatusCode.ERROR, step.getErrorMessage() != null ? step.getErrorMessage() : "Step failed");
                }
                stepSpan.end(stepEnd);
            }

            rootSpan.end(effectiveEnd.isBefore(effectiveStart) ? effectiveStart.plusMillis(Math.max(1L, durationMs)) : effectiveEnd);
        });
    }

    /**
     * Graceful shutdown with bounded 10-second drain.
     * If the timeout elapses before all queued batches are exported, drops the remaining
     * batches, increments `shutdown_drain_timeout` drops counter, and terminates cleanly.
     */
    @PreDestroy
    public void shutdownAndDrain() {
        log.info("Initiating worker telemetry export drain (timeout: {}s)...", SHUTDOWN_DRAIN_TIMEOUT_SECONDS);
        executor.shutdown();
        try {
            boolean terminated = executor.awaitTermination(SHUTDOWN_DRAIN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!terminated) {
                List<Runnable> droppedBatches = executor.shutdownNow();
                shutdownDrainTimeoutDrops.increment(droppedBatches.size());
                log.warn("Worker telemetry drain timed out after {}s; dropped {} queued trace batches to ensure bounded process termination.",
                        SHUTDOWN_DRAIN_TIMEOUT_SECONDS, droppedBatches.size());
            } else {
                log.info("Worker telemetry export drained successfully.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            List<Runnable> droppedBatches = executor.shutdownNow();
            shutdownDrainTimeoutDrops.increment(droppedBatches.size());
            log.warn("Worker telemetry drain interrupted; dropped {} queued trace batches.", droppedBatches.size());
        }
    }

    public int getQueuedBatchCount() {
        return workQueue.size();
    }

    public ThreadPoolExecutor getExecutor() {
        return executor;
    }

    public InstrumentedDiscardOldestPolicy getRejectionPolicy() {
        return rejectionPolicy;
    }

    public Counter getShutdownDrainTimeoutDrops() {
        return shutdownDrainTimeoutDrops;
    }

    private static Context resolveParentContext(String traceparent) {
        W3cTraceContext.ParsedTraceparent parsed = W3cTraceContext.parse(traceparent);
        if (parsed == null) {
            return Context.current();
        }
        SpanContext remote = SpanContext.createFromRemoteParent(
                parsed.traceId(),
                parsed.spanId(),
                TraceFlags.fromHex(parsed.flags(), 0),
                TraceState.getDefault()
        );
        return remote.isValid() ? Context.root().with(Span.wrap(remote)) : Context.current();
    }
}

