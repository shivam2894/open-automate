package com.openautomate.service.execution.flow;

import com.openautomate.model.flow.ConditionGroup;

/**
 * Service Provider Interface (SPI) for runtime condition evaluation (Phase 2+).
 */
public interface ConditionEvaluator {

    ConditionEvaluationResult evaluate(ConditionGroup conditionGroup, FlowExecutionContext context);
}
