package com.openautomate.service.execution.advanced;

/**
 * Priority order for resolving advanced element interaction strategies:
 * 1. W3C ARIA semantics (first priority)
 * 2. Native HTML capabilities
 * 3. Semantic DOM relationships
 * 4. Behavioral synthetic keyboard/mouse interaction (fallback)
 */
public enum StrategyPriority {
    W3C_ARIA(1),
    NATIVE_HTML(2),
    SEMANTIC_DOM(3),
    BEHAVIORAL_SYNTHETIC(4);

    private final int rank;

    StrategyPriority(int rank) {
        this.rank = rank;
    }

    public int getRank() {
        return rank;
    }
}
