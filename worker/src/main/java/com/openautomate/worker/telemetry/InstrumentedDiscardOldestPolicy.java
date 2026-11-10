package com.openautomate.worker.telemetry;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Custom RejectedExecutionHandler that discards the oldest queued telemetry task
 * when the bounded queue (256 batches) is saturated, incrementing
 * `openautomate_worker_telemetry_drops_total{reason="queue_full"}`.
 * If the executor has initiated shutdown, increments
 * `openautomate_worker_telemetry_drops_total{reason="shutdown_rejected"}`.
 */
public class InstrumentedDiscardOldestPolicy implements RejectedExecutionHandler {

    private static final Logger log = LoggerFactory.getLogger(InstrumentedDiscardOldestPolicy.class);

    private final Counter queueFullDrops;
    private final Counter shutdownDrops;

    public InstrumentedDiscardOldestPolicy(MeterRegistry registry) {
        this.queueFullDrops = Counter.builder("openautomate_worker_telemetry_drops_total")
                .tag("reason", "queue_full")
                .description("Cumulative trace batches dropped by worker daemon")
                .register(registry);
        this.shutdownDrops = Counter.builder("openautomate_worker_telemetry_drops_total")
                .tag("reason", "shutdown_rejected")
                .description("Cumulative trace batches dropped by worker daemon")
                .register(registry);
    }

    @Override
    public void rejectedExecution(Runnable r, ThreadPoolExecutor executor) {
        if (!executor.isShutdown()) {
            Runnable discarded = executor.getQueue().poll();
            if (discarded != null) {
                queueFullDrops.increment();
                log.warn("Worker telemetry queue full (256 batches). Discarded oldest trace batch.");
            }
            executor.execute(r);
        } else {
            shutdownDrops.increment();
            log.warn("Worker telemetry export task rejected because executor is shutdown.");
        }
    }

    public Counter getQueueFullDrops() {
        return queueFullDrops;
    }

    public Counter getShutdownDrops() {
        return shutdownDrops;
    }
}

