package com.openautomate.service.execution.flow;

/**
 * Terminal outcome of executing a canonical flow tree inside {@link FlowExecutionEngine}.
 */
public enum FlowExecutionStatus {
    PASSED,
    FAILED,
    CANCELLED,
    ERROR
}
