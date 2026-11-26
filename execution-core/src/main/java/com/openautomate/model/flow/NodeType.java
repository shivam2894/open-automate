package com.openautomate.model.flow;

/**
 * Canonical AST node discriminator types for hierarchical test cases.
 * Only ACTION is executable in Phase 1; all other node types are reserved
 * schema contracts for Phases 2 through 8 and fail explicitly if executed
 * before their respective phases are implemented.
 */
public enum NodeType {
    ACTION,
    CONDITIONAL,
    VARIABLE,
    WAIT,
    RETRY,
    TRY_CATCH,
    LOOP,
    LOOP_CONTROL,
    CALL_COMPONENT;

    public boolean isImplementedInPhase1() {
        return this == ACTION;
    }
}
