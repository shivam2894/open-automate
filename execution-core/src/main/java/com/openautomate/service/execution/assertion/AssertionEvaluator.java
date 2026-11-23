package com.openautomate.service.execution.assertion;

import com.openautomate.model.TestObject;
import com.openautomate.service.execution.wait.ScopedLocator;

/**
 * Functional evaluator for Phase 7 point-in-time assertion execution.
 */
public interface AssertionEvaluator {

    /**
     * Evaluates the assertion condition against the provided execution context,
     * resolved step context, and target locator.
     *
     * @param context       active execution context
     * @param stepContext   immutable resolved step parameters and metadata
     * @param targetObject  the target object from repository (null for target-less assertions)
     * @param scopedLocator the resolved scoped locator (null for target-less assertions)
     * @return AssertionResult indicating pass/fail with diagnostics
     */
    AssertionResult evaluate(
            AssertionExecutionContext context,
            ResolvedStepContext stepContext,
            TestObject targetObject,
            ScopedLocator scopedLocator
    );
}
