package com.openautomate.service.execution.advanced;

import com.openautomate.model.ActionType;
import com.openautomate.model.execution.StepExecutionResult;

/**
 * Standard interface for all specialized advanced element interaction strategies.
 */
public interface AdvancedElementStrategy {

    /**
     * The canonical ActionType supported by this strategy.
     */
    ActionType getSupportedAction();

    /**
     * The strategy priority (ARIA > Native HTML > Semantic DOM > Behavioral).
     */
    StrategyPriority getPriority();

    /**
     * Determines whether this strategy can handle the target element given its classification
     * and step parameters.
     */
    boolean canHandle(ElementClassification classification, StrategyExecutionContext context);

    /**
     * Executes the interaction on the target element and performs read-back state verification.
     */
    StepExecutionResult execute(StrategyExecutionContext context);
}
