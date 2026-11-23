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
 * Evaluates visibility assertions: VERIFY_ELEMENT_VISIBLE and VERIFY_ELEMENT_NOT_VISIBLE.
 */
public class ElementVisibilityAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();
        ActionType action = stepContext.action();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for element visibility assertion",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, 0, "root", "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        Locator locator = scopedLocator.getPrimaryLocator();
        int count = locator.count();

        if (action == ActionType.VERIFY_ELEMENT_VISIBLE) {
            if (count == 0) {
                return AssertionResult.fail(
                        "ASSERTION_VISIBILITY_MISMATCH",
                        "visible",
                        "not present in DOM",
                        "EQUALS",
                        "Element was expected to be visible, but it is not present in the DOM."
                );
            }
            if (count > 1) {
                throw new LocatorResolutionException(
                        targetObject != null ? targetObject.getId() : null,
                        targetObject != null ? targetObject.getName() : null,
                        "Expected unique element for VERIFY_ELEMENT_VISIBLE but found " + count + " matches.",
                        List.of(), List.of(),
                        LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                        0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
                );
            }

            boolean visible = locator.isVisible();
            if (visible) {
                return AssertionResult.pass();
            } else {
                return AssertionResult.fail(
                        "ASSERTION_VISIBILITY_MISMATCH",
                        "visible",
                        "hidden",
                        "EQUALS",
                        "Element was expected to be visible, but it is hidden in the DOM."
                );
            }
        } else if (action == ActionType.VERIFY_ELEMENT_NOT_VISIBLE) {
            if (count == 0) {
                // Element not in DOM, therefore not visible
                return AssertionResult.pass();
            }
            if (count > 1) {
                throw new LocatorResolutionException(
                        targetObject != null ? targetObject.getId() : null,
                        targetObject != null ? targetObject.getName() : null,
                        "Cannot verify target is not visible: locator matched " + count + " ambiguous elements.",
                        List.of(), List.of(),
                        LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                        0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
                );
            }

            boolean visible = locator.isVisible();
            if (!visible) {
                return AssertionResult.pass();
            } else {
                return AssertionResult.fail(
                        "ASSERTION_VISIBILITY_MISMATCH",
                        "hidden",
                        "visible",
                        "EQUALS",
                        "Element was expected to be hidden (not visible), but it is visible in the DOM."
                );
            }
        }

        throw new IllegalArgumentException("Unsupported action for ElementVisibilityAssertion: " + action);
    }
}
