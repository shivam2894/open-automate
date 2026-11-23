package com.openautomate.service.execution.assertion.evaluator;

import com.microsoft.playwright.Locator;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.assertion.AssertionExecutionContext;
import com.openautomate.service.execution.assertion.AssertionEvaluator;
import com.openautomate.service.execution.assertion.AssertionResult;
import com.openautomate.service.execution.assertion.ResolvedStepContext;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.util.List;

/**
 * Evaluates DOM presence assertions: VERIFY_ELEMENT_PRESENT and VERIFY_ELEMENT_NOT_PRESENT.
 */
public class ElementExistenceAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();
        ActionType action = stepContext.action();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for element existence assertion",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, 0, "root", "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        Locator locator = scopedLocator.getPrimaryLocator();
        int count = locator.count();

        if (action == ActionType.VERIFY_ELEMENT_PRESENT) {
            if (count == 0) {
                return AssertionResult.fail(
                        "ASSERTION_PRESENCE_MISMATCH",
                        "present (1)",
                        "not present (0)",
                        "EQUALS",
                        "Element was expected to be present in the DOM, but 0 matches were found."
                );
            }
            if (count > 1) {
                throw new LocatorResolutionException(
                        targetObject != null ? targetObject.getId() : null,
                        targetObject != null ? targetObject.getName() : null,
                        "Expected unique element for VERIFY_ELEMENT_PRESENT but found " + count + " matches.",
                        List.of(), List.of(),
                        LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                        0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
                );
            }
            return AssertionResult.pass();
        } else if (action == ActionType.VERIFY_ELEMENT_NOT_PRESENT) {
            if (count == 0) {
                return AssertionResult.pass();
            }
            return AssertionResult.fail(
                    "ASSERTION_PRESENCE_MISMATCH",
                    "not present (0)",
                    "present (" + count + ")",
                    "EQUALS",
                    "Element was expected not to be present in the DOM, but " + count + " match(es) were found."
            );
        }

        throw new IllegalArgumentException("Unsupported action for ElementExistenceAssertion: " + action);
    }
}
