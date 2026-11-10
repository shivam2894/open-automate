package com.openautomate.worker.telemetry;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class WorkerTelemetryExportServiceTest {

    private MeterRegistry meterRegistry;
    private WorkerTelemetryExportService exportService;

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        exportService = new WorkerTelemetryExportService(meterRegistry);
    }

    @Test
    @DisplayName("Should discard oldest batch and increment queue_full drops when 256 queue is saturated")
    void shouldDiscardOldestWhenQueueIsSaturated() throws InterruptedException {
        CountDownLatch blockerLatch = new CountDownLatch(1);
        CountDownLatch releaseLatch = new CountDownLatch(1);
        AtomicInteger executedCount = new AtomicInteger(0);

        // 1. Submit a task that blocks the single worker thread
        exportService.submitBatch(() -> {
            blockerLatch.countDown();
            try {
                releaseLatch.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
        });

        // Wait until worker thread is blocked
        boolean blocked = blockerLatch.await(2, TimeUnit.SECONDS);
        assertThat(blocked).isTrue();

        // 2. Fill the queue up to 256 items
        for (int i = 0; i < WorkerTelemetryExportService.QUEUE_CAPACITY; i++) {
            exportService.submitBatch(executedCount::incrementAndGet);
        }

        assertThat(exportService.getQueuedBatchCount()).isEqualTo(WorkerTelemetryExportService.QUEUE_CAPACITY);

        // 3. Submit 5 additional items to trigger InstrumentedDiscardOldestPolicy
        for (int i = 0; i < 5; i++) {
            exportService.submitBatch(executedCount::incrementAndGet);
        }

        // Queue should remain at exactly 256
        assertThat(exportService.getQueuedBatchCount()).isEqualTo(WorkerTelemetryExportService.QUEUE_CAPACITY);

        // Verify drops counter
        double drops = meterRegistry.get("openautomate_worker_telemetry_drops_total")
                .tag("reason", "queue_full")
                .counter().count();
        assertThat(drops).isEqualTo(5.0);

        // Clean up
        releaseLatch.countDown();
        exportService.getExecutor().shutdownNow();
    }

    @Test
    @DisplayName("Should increment shutdown_rejected drops when task is submitted after shutdown")
    void shouldIncrementShutdownRejectedAfterShutdown() {
        exportService.getExecutor().shutdown();

        exportService.submitBatch(() -> {});

        double drops = meterRegistry.get("openautomate_worker_telemetry_drops_total")
                .tag("reason", "shutdown_rejected")
                .counter().count();
        assertThat(drops).isEqualTo(1.0);
    }

    @Test
    @DisplayName("ExecutionSpanBuffer should enforce 1000-span capacity and ring buffer truncation")
    void shouldEnforceSpanBufferCapacity() {
        ExecutionSpanBuffer buffer = new ExecutionSpanBuffer();
        String executionId = "exec-test-123";

        // Record 1,050 null-dummy spans (represented as mock or custom SpanData)
        // Since SpanData is an interface, let's test using SessionSpanCollector
        ExecutionSpanBuffer.SessionSpanCollector collector = new ExecutionSpanBuffer.SessionSpanCollector();

        for (int i = 0; i < 1050; i++) {
            collector.addSpan(null);
        }

        assertThat(collector.getTotalCount()).isEqualTo(1050);
        assertThat(collector.isTruncated()).isTrue();
        assertThat(collector.getSpans()).hasSize(1000);
    }
}

