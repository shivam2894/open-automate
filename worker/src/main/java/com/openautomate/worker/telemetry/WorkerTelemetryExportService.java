package com.openautomate.worker.telemetry;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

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

    public WorkerTelemetryExportService(@Autowired(required = false) MeterRegistry meterRegistry) {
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
}

