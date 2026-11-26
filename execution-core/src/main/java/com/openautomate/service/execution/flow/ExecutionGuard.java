package com.openautomate.service.execution.flow;

import java.util.Optional;

/**
 * Runtime safety guard queried before and between node executions for cancellation,
 * fencing loss, and overall deadline exhaustion.
 */
public interface ExecutionGuard {

    ExecutionGuard NOOP = new ExecutionGuard() {
        @Override
        public boolean isCancelled() {
            return false;
        }

        @Override
        public Optional<String> cancellationReason() {
            return Optional.empty();
        }
    };

    boolean isCancelled();

    default Optional<String> cancellationReason() {
        return Optional.empty();
    }

    default boolean isFenced() {
        return false;
    }

    default Optional<String> fencingReason() {
        return Optional.empty();
    }

    default boolean isDeadlineExceeded() {
        return false;
    }
}
