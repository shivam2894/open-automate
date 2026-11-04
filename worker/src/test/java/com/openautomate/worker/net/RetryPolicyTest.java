package com.openautomate.worker.net;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    @Test
    @DisplayName("Should calculate exponential backoff within bounds")
    void testExponentialBackoffWithoutJitter() {
        // Zero jitter for deterministic testing
        RetryPolicy policy = new RetryPolicy(5, 1000L, 8000L, 2.0, 0.0);

        assertThat(policy.computeBackoffDelayMs(0)).isEqualTo(0);
        assertThat(policy.computeBackoffDelayMs(-1)).isEqualTo(0);

        // Attempt 1: 1000 * 2^0 = 1000
        assertThat(policy.computeBackoffDelayMs(1)).isEqualTo(1000L);

        // Attempt 2: 1000 * 2^1 = 2000
        assertThat(policy.computeBackoffDelayMs(2)).isEqualTo(2000L);

        // Attempt 3: 1000 * 2^2 = 4000
        assertThat(policy.computeBackoffDelayMs(3)).isEqualTo(4000L);

        // Attempt 4: 1000 * 2^3 = 8000 (reaches cap)
        assertThat(policy.computeBackoffDelayMs(4)).isEqualTo(8000L);

        // Attempt 5: capped at 8000
        assertThat(policy.computeBackoffDelayMs(5)).isEqualTo(8000L);
    }

    @Test
    @DisplayName("Should apply jitter within specified factor range")
    void testJitterBounds() {
        double jitterFactor = 0.2;
        RetryPolicy policy = new RetryPolicy(5, 1000L, 10000L, 2.0, jitterFactor);

        long baseInterval = 1000L;
        long minAllowed = Math.round(baseInterval * (1.0 - jitterFactor));
        long maxAllowed = Math.round(baseInterval * (1.0 + jitterFactor));

        for (int i = 0; i < 50; i++) {
            long delay = policy.computeBackoffDelayMs(1);
            assertThat(delay).isBetween(minAllowed, maxAllowed);
        }
    }
}

