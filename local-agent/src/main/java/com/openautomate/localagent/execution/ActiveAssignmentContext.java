package com.openautomate.localagent.execution;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class ActiveAssignmentContext {
    private final String assignmentId;
    private final String executionId;
    private final long claimGeneration;
    private final String cancelAckToken;
    private final String uploadToken;

    private final AtomicBoolean cancellationRequested = new AtomicBoolean(false);
    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean cancelAckSent = new AtomicBoolean(false);
    private final AtomicInteger progressSequence = new AtomicInteger(0);

    private volatile Thread executionThread;
    private volatile Runnable cancelHook;

    public ActiveAssignmentContext(
            String assignmentId,
            String executionId,
            long claimGeneration,
            String cancelAckToken,
            String uploadToken) {
        this.assignmentId = assignmentId;
        this.executionId = executionId;
        this.claimGeneration = claimGeneration;
        this.cancelAckToken = cancelAckToken;
        this.uploadToken = uploadToken;
    }

    public String getAssignmentId() {
        return assignmentId;
    }

    public String getExecutionId() {
        return executionId;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public String getCancelAckToken() {
        return cancelAckToken;
    }

    public String getUploadToken() {
        return uploadToken;
    }

    public boolean isCancellationRequested() {
        return cancellationRequested.get();
    }

    public void requestCancellation() {
        if (cancellationRequested.compareAndSet(false, true)) {
            Runnable hook = this.cancelHook;
            if (hook != null) {
                try {
                    hook.run();
                } catch (Exception ignored) {
                }
            }
            Thread t = this.executionThread;
            if (t != null) {
                t.interrupt();
            }
        }
    }

    public boolean markStarted() {
        return started.compareAndSet(false, true);
    }

    public boolean isStarted() {
        return started.get();
    }

    public boolean markCancelAckSent() {
        return cancelAckSent.compareAndSet(false, true);
    }

    public int nextProgressSequence() {
        return progressSequence.incrementAndGet();
    }

    public void setExecutionThread(Thread executionThread) {
        this.executionThread = executionThread;
    }

    public void setCancelHook(Runnable cancelHook) {
        this.cancelHook = cancelHook;
    }
}
