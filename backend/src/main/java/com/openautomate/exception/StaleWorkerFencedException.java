package com.openautomate.exception;

/**
 * Thrown when a worker's write or lifecycle transition is rejected because
 * its claim generation has been superseded by a newer recovery or cancellation generation.
 */
public class StaleWorkerFencedException extends OpenAutomateException {

    private final String executionId;
    private final Long workerGeneration;
    private final Long currentGeneration;

    public StaleWorkerFencedException(String executionId, Long workerGeneration, Long currentGeneration) {
        super(String.format("Worker with generation %s is fenced out for execution '%s'. Current generation is %s.",
                workerGeneration, executionId, currentGeneration));
        this.executionId = executionId;
        this.workerGeneration = workerGeneration;
        this.currentGeneration = currentGeneration;
    }

    public StaleWorkerFencedException(String message) {
        super(message);
        this.executionId = null;
        this.workerGeneration = null;
        this.currentGeneration = null;
    }

    public String getExecutionId() {
        return executionId;
    }

    public Long getWorkerGeneration() {
        return workerGeneration;
    }

    public Long getCurrentGeneration() {
        return currentGeneration;
    }
}
