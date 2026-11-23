package com.openautomate.service.execution.advanced;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.ResolvedLocator;
import com.openautomate.service.execution.TestObjectResolver;

/**
 * Execution context provided to an AdvancedElementStrategy during step execution.
 */
public record StrategyExecutionContext(
        BrowserSessionContext sessionContext,
        Page page,
        Locator targetLocator,
        ResolvedLocator resolvedLocator,
        ElementClassification classification,
        String projectId,
        TestStep step,
        int stepIndex,
        StepExecutionResult result,
        int timeoutMs,
        TestObjectResolver objectResolver
) {
}
