package com.openautomate.worker.net;

import com.openautomate.worker.config.WorkerProperties.RetryProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Calculates exponential backoff intervals with jitter for network retries.
 */
public class RetryPolicy {

    private static final Logger log = LoggerFactory.getLogger(RetryPolicy.class);

    private final int maxAttempts;
    private final long initialIntervalMs;
    private final long maxIntervalMs;
    private final double multiplier;
    private final double jitterFactor;

    public RetryPolicy(RetryProperties properties) {
        this(
                properties.getMaxAttempts(),
                properties.getInitialIntervalMs(),
                properties.getMaxIntervalMs(),
                properties.getMultiplier(),
                properties.getJitterFactor()
        );
    }

    public RetryPolicy(int maxAttempts, long initialIntervalMs, long maxIntervalMs, double multiplier, double jitterFactor) {
        this.maxAttempts = Math.max(1, maxAttempts);
        this.initialIntervalMs = Math.max(0, initialIntervalMs);
        this.maxIntervalMs = Math.max(this.initialIntervalMs, maxIntervalMs);
        this.multiplier = Math.max(1.0, multiplier);
        this.jitterFactor = Math.max(0.0, Math.min(1.0, jitterFactor));
    }

    public int getMaxAttempts() {
        return maxAttempts;
    }

    /**
     * Computes the backoff delay for the given attempt index (1-based).
     *
     * @param attempt Attempt number (1 for the first retry after attempt 1 fails)
     * @return delay in milliseconds
     */
    public long computeBackoffDelayMs(int attempt) {
        if (attempt <= 0) {
            return 0;
        }
        // Base exponential interval: initial * (multiplier ^ (attempt - 1))
        double exponential = initialIntervalMs * Math.pow(multiplier, attempt - 1);
        double capped = Math.min(exponential, maxIntervalMs);

        // Apply symmetric random jitter: +/- (capped * jitterFactor)
        if (jitterFactor > 0.0) {
            double randomSpread = (ThreadLocalRandom.current().nextDouble() * 2.0 - 1.0) * jitterFactor;
            capped = capped * (1.0 + randomSpread);
        }

        return Math.max(0, Math.round(capped));
    }

    /**
     * Pauses the current thread for the duration computed for the given attempt.
     *
     * @param attempt Attempt number (1-based)
     * @throws InterruptedException if interrupted while sleeping
     */
    public void backoff(int attempt) throws InterruptedException {
        long delayMs = computeBackoffDelayMs(attempt);
        if (delayMs > 0) {
            log.debug("Backing off for {} ms before retry attempt {}/{}", delayMs, attempt + 1, maxAttempts);
            Thread.sleep(delayMs);
        }
    }
}

