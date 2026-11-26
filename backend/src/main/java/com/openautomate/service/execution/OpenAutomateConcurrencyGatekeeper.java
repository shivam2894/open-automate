package com.openautomate.service.execution;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.exception.CapacityExceededException;
import com.openautomate.logging.LoggingContext;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Gatekeeper enforcing the two-tier parallel execution concurrency bounds:
 * 1. Global worker capacity ceiling (default 16 permits).
 * 2. Strict per-project concurrency ceiling (default 8 permits, 50% fairness quota).
 *
 * Provides bounded permit acquisition with automatic rollback, leak-free release guards,
 * and a dedicated worker thread pool sized to the global capacity.
 */
@Service
public class OpenAutomateConcurrencyGatekeeper {

    private static final Logger log = LoggerFactory.getLogger(OpenAutomateConcurrencyGatekeeper.class);

    private final int maxGlobalWorkers;
    private final int maxProjectWorkers;

    private final Semaphore globalSemaphore;
    private final ConcurrentHashMap<String, AtomicInteger> activeProjectWorkers = new ConcurrentHashMap<>();
    private final ExecutorService workerPool;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.openautomate.service.telemetry.PlatformExecutionMetricsService platformExecutionMetricsService;

    @Autowired
    public OpenAutomateConcurrencyGatekeeper(@Autowired(required = false) OpenAutomateProperties properties) {
        OpenAutomateProperties.ExecutionProperties execProps = properties != null ? properties.getExecution() : null;
        int global = execProps != null ? execProps.getMaxGlobalWorkers() : 16;
        int project = execProps != null ? execProps.getMaxProjectWorkers() : 8;

        this.maxGlobalWorkers = Math.max(2, global);
        this.maxProjectWorkers = Math.min(this.maxGlobalWorkers, Math.max(1, project));

        this.globalSemaphore = new Semaphore(this.maxGlobalWorkers, true);

        ThreadFactory threadFactory = new ThreadFactory() {
            private final AtomicInteger count = new AtomicInteger(1);
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "openautomate-worker-" + count.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        };

        this.workerPool = new ThreadPoolExecutor(
                this.maxGlobalWorkers,
                this.maxGlobalWorkers,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(100),
                threadFactory
        );

        log.info("Initialized OpenAutomateConcurrencyGatekeeper: maxGlobalWorkers={}, maxProjectWorkers={}",
                this.maxGlobalWorkers, this.maxProjectWorkers);
    }

    public OpenAutomateConcurrencyGatekeeper(int maxGlobalWorkers, int maxProjectWorkers) {
        this.maxGlobalWorkers = Math.max(2, maxGlobalWorkers);
        this.maxProjectWorkers = Math.min(this.maxGlobalWorkers, Math.max(1, maxProjectWorkers));

        this.globalSemaphore = new Semaphore(this.maxGlobalWorkers, true);

        ThreadFactory threadFactory = new ThreadFactory() {
            private final AtomicInteger count = new AtomicInteger(1);
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "openautomate-worker-" + count.getAndIncrement());
                t.setDaemon(true);
                return t;
            }
        };

        this.workerPool = new ThreadPoolExecutor(
                this.maxGlobalWorkers,
                this.maxGlobalWorkers,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(100),
                threadFactory
        );
    }

    public int getMaxGlobalWorkers() {
        return maxGlobalWorkers;
    }

    public int getMaxProjectWorkers() {
        return maxProjectWorkers;
    }

    public int getAvailableGlobalPermits() {
        return globalSemaphore.availablePermits();
    }

    public int getActiveProjectWorkers(String projectId) {
        if (projectId == null) return 0;
        AtomicInteger counter = activeProjectWorkers.get(projectId);
        return counter != null ? counter.get() : 0;
    }

    public interface WorkerPermit extends AutoCloseable {
        @Override
        void close();

        default void quarantine(Thread workerThread) {
            close();
        }
    }

    private static class QuarantinedPermit {
        final AtomicInteger projectCounter;
        final Thread workerThread;

        QuarantinedPermit(AtomicInteger projectCounter, Thread workerThread) {
            this.projectCounter = projectCounter;
            this.workerThread = workerThread;
        }
    }

    private final java.util.concurrent.ConcurrentLinkedQueue<QuarantinedPermit> quarantinedPermits = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private final ScheduledExecutorService quarantineMonitor = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "quarantine-monitor");
        t.setDaemon(true);
        return t;
    });

    {
        quarantineMonitor.scheduleWithFixedDelay(this::sweepQuarantinedPermits, 500, 500, TimeUnit.MILLISECONDS);
    }

    private void sweepQuarantinedPermits() {
        var it = quarantinedPermits.iterator();
        while (it.hasNext()) {
            QuarantinedPermit qp = it.next();
            if (qp.workerThread == null || !qp.workerThread.isAlive()) {
                globalSemaphore.release();
                qp.projectCounter.updateAndGet(val -> Math.max(0, val - 1));
                it.remove();
                log.info("Quarantined worker thread confirmed dead; released permit back to pool. Remaining quarantined: {}",
                        quarantinedPermits.size());
            }
        }
    }

    public int getQuarantinedPermitsCount() {
        return quarantinedPermits.size();
    }

    /**
     * Acquires 1 project permit and 1 global permit within the given timeout.
     * Automatically rolls back project permit if global acquisition fails or times out.
     */
    public WorkerPermit acquirePermit(String projectId, long timeout, TimeUnit unit) throws InterruptedException, CapacityExceededException {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId must not be null or blank");
        }

        long timeoutMs = unit.toMillis(timeout);
        long deadline = System.currentTimeMillis() + timeoutMs;

        AtomicInteger projectCounter = activeProjectWorkers.computeIfAbsent(projectId, k -> new AtomicInteger(0));

        // 1. Acquire project permit with bounded wait
        boolean projectAcquired = false;
        while (System.currentTimeMillis() < deadline) {
            int current = projectCounter.get();
            if (current < maxProjectWorkers && projectCounter.compareAndSet(current, current + 1)) {
                projectAcquired = true;
                break;
            }
            Thread.sleep(10);
        }

        if (!projectAcquired) {
            if (platformExecutionMetricsService != null) {
                platformExecutionMetricsService.recordQuotaStarvation("PROJECT_PERMIT_TIMEOUT");
            }
            throw new CapacityExceededException(
                    "Project worker ceiling (" + maxProjectWorkers + ") reached for project '" + projectId + "'; timed out waiting for permit"
            );
        }

        // 2. Acquire global permit with remaining time
        long remainingMs = Math.max(1, deadline - System.currentTimeMillis());
        boolean globalAcquired = false;
        try {
            globalAcquired = globalSemaphore.tryAcquire(remainingMs, TimeUnit.MILLISECONDS);
            if (!globalAcquired) {
                if (platformExecutionMetricsService != null) {
                    platformExecutionMetricsService.recordQuotaStarvation("GLOBAL_PERMIT_TIMEOUT");
                }
                throw new CapacityExceededException(
                        "Global worker capacity (" + maxGlobalWorkers + ") reached; timed out waiting for permit"
                );
            }
        } catch (Throwable t) {
            // Roll back project permit immediately on failure
            projectCounter.updateAndGet(val -> Math.max(0, val - 1));
            if (t instanceof InterruptedException) {
                Thread.currentThread().interrupt();
                throw (InterruptedException) t;
            }
            if (t instanceof CapacityExceededException) {
                throw (CapacityExceededException) t;
            }
            throw new CapacityExceededException("Error acquiring global worker permit: " + t.getMessage(), t);
        }

        // 3. Return managed permit that releases both on close() safely and idempotently
        AtomicBoolean released = new AtomicBoolean(false);
        return new WorkerPermit() {
            @Override
            public void close() {
                if (released.compareAndSet(false, true)) {
                    globalSemaphore.release();
                    projectCounter.updateAndGet(val -> Math.max(0, val - 1));
                }
            }

            @Override
            public void quarantine(Thread workerThread) {
                if (workerThread == null || !workerThread.isAlive()) {
                    close();
                    return;
                }
                if (released.compareAndSet(false, true)) {
                    log.warn("Permit quarantined for live worker thread '{}'. Withholding from pool until thread terminates.",
                            workerThread.getName());
                    quarantinedPermits.add(new QuarantinedPermit(projectCounter, workerThread));
                }
            }
        };
    }

    public <T> Future<T> submitTask(Callable<T> task) {
        return workerPool.submit(LoggingContext.wrap(task));
    }

    public Future<?> submitTask(Runnable task) {
        return workerPool.submit(LoggingContext.wrap(task));
    }

    public ExecutorService getExecutor() {
        return workerPool;
    }

    @PreDestroy
    public void shutdown() {
        quarantineMonitor.shutdown();
        workerPool.shutdown();
        try {
            if (!workerPool.awaitTermination(5, TimeUnit.SECONDS)) {
                workerPool.shutdownNow();
            }
        } catch (InterruptedException e) {
            workerPool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
