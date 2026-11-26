package com.openautomate.service.execution.flow;

/**
 * Control flow signal returned by a {@link NodeExecutor} to guide parent containers in {@link FlowExecutionEngine}.
 */
public enum FlowControlSignal {
    NORMAL,
    BREAK_LOOP,
    CONTINUE_LOOP,
    RETURN,
    ABORT_FAILED,
    CANCELLED
}
