package com.openautomate.exception;

/**
 * Thrown when a recovery worker's lease or authoritative transition is rejected because
 * its recovery claim generation has been superseded or its lease expired under Policy A.
 */
public class StaleRecoveryWorkerFencedException extends OpenAutomateException {

    private final String suiteExecutionId;
    private final Long recoveryGeneration;

    public StaleRecoveryWorkerFencedException(String suiteExecutionId, Long recoveryGeneration) {
        super(String.format("Recovery worker with generation %s is fenced out for suite execution '%s'.",
                recoveryGeneration, suiteExecutionId));
        this.suiteExecutionId = suiteExecutionId;
        this.recoveryGeneration = recoveryGeneration;
    }

    public StaleRecoveryWorkerFencedException(String message) {
        super(message);
        this.suiteExecutionId = null;
        this.recoveryGeneration = null;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public Long getRecoveryGeneration() {
        return recoveryGeneration;
    }
}

