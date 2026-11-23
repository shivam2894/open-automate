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
import java.util.Map;

/**
 * Evaluates element state assertions:
 * VERIFY_ELEMENT_ENABLED, VERIFY_ELEMENT_DISABLED,
 * VERIFY_CHECKED, VERIFY_NOT_CHECKED,
 * VERIFY_RADIO_SELECTED, VERIFY_RADIO_NOT_SELECTED.
 */
public class ElementStateAssertion implements AssertionEvaluator {

    @Override
    public AssertionResult evaluate(AssertionExecutionContext context, ResolvedStepContext stepContext,
                                    TestObject targetObject, ScopedLocator scopedLocator) {
        context.checkCancelled();
        ActionType action = stepContext.action();

        if (scopedLocator == null || scopedLocator.getPrimaryLocator() == null) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "No locator available for element state assertion",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, 0, "root", "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        Locator locator = scopedLocator.getPrimaryLocator();
        int count = locator.count();

        if (count == 0) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Element not found in DOM for state assertion: " + action,
                    List.of(), List.of(),
                    LocatorResolutionException.Category.LOCATOR_RESOLUTION_FAILED,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "ASSERTION_TARGET_NOT_FOUND"
            );
        }

        if (count > 1) {
            throw new LocatorResolutionException(
                    targetObject != null ? targetObject.getId() : null,
                    targetObject != null ? targetObject.getName() : null,
                    "Expected unique element for " + action + " but found " + count + " matches.",
                    List.of(), List.of(),
                    LocatorResolutionException.Category.AMBIGUOUS_ELEMENT,
                    0L, scopedLocator.getFrameLevel(), scopedLocator.getFramePath(), "LOCATOR_AMBIGUOUS"
            );
        }

        switch (action) {
            case VERIFY_ELEMENT_ENABLED: {
                boolean enabled = locator.isEnabled(new Locator.IsEnabledOptions().setTimeout(0));
                if (enabled) {
                    return AssertionResult.pass();
                } else {
                    return AssertionResult.fail(
                            "ASSERTION_STATE_MISMATCH",
                            "enabled",
                            "disabled",
                            "EQUALS",
                            "Element was expected to be enabled, but it is disabled."
                    );
                }
            }

            case VERIFY_ELEMENT_DISABLED: {
                boolean disabled = locator.isDisabled(new Locator.IsDisabledOptions().setTimeout(0));
                if (disabled) {
                    return AssertionResult.pass();
                } else {
                    return AssertionResult.fail(
                            "ASSERTION_STATE_MISMATCH",
                            "disabled",
                            "enabled",
                            "EQUALS",
                            "Element was expected to be disabled, but it is enabled."
                    );
                }
            }

            case VERIFY_CHECKED:
            case VERIFY_NOT_CHECKED:
            case VERIFY_RADIO_SELECTED:
            case VERIFY_RADIO_NOT_SELECTED: {
                Map<?, ?> controlInfo = (Map<?, ?>) locator.evaluate(
                        """
                        (el) => {
                            const tagName = el.tagName.toLowerCase();
                            const type = (el.getAttribute('type') || '').toLowerCase();
                            const role = (el.getAttribute('role') || '').toLowerCase();
                            const ariaChecked = el.getAttribute('aria-checked');
                            if (tagName === 'input' && (type === 'checkbox' || type === 'radio')) {
                                return { kind: 'native', checked: Boolean(el.checked), mixed: false };
                            }
                            if (['checkbox', 'switch', 'radio', 'menuitemcheckbox', 'menuitemradio'].includes(role) || ariaChecked !== null) {
                                return { kind: 'aria', checked: ariaChecked === 'true', mixed: ariaChecked === 'mixed' };
                            }
                            return { kind: 'incompatible' };
                        }
                        """
                );

                String kind = controlInfo != null ? String.valueOf(controlInfo.get("kind")) : "incompatible";
                if ("incompatible".equals(kind)) {
                    throw new IllegalArgumentException("Target element is not a toggle or radio control (native <input> or ARIA checkable role)");
                }

                boolean checked = Boolean.TRUE.equals(controlInfo.get("checked"));
                boolean mixed = Boolean.TRUE.equals(controlInfo.get("mixed"));

                if (action == ActionType.VERIFY_CHECKED) {
                    if (checked && !mixed) {
                        return AssertionResult.pass();
                    }
                    return AssertionResult.fail(
                            "ASSERTION_STATE_MISMATCH",
                            "checked",
                            mixed ? "mixed" : "unchecked",
                            "EQUALS",
                            "Element was expected to be checked, but it is " + (mixed ? "mixed" : "unchecked") + "."
                    );
                } else if (action == ActionType.VERIFY_NOT_CHECKED) {
                    if (!checked && !mixed) {
                        return AssertionResult.pass();
                    }
                    return AssertionResult.fail(
                            "ASSERTION_STATE_MISMATCH",
                            "unchecked",
                            checked ? "checked" : "mixed",
                            "EQUALS",
                            "Element was expected to be unchecked, but it is " + (checked ? "checked" : "mixed") + "."
                    );
                } else if (action == ActionType.VERIFY_RADIO_SELECTED) {
                    if (checked && !mixed) {
                        return AssertionResult.pass();
                    }
                    return AssertionResult.fail(
                            "ASSERTION_STATE_MISMATCH",
                            "selected",
                            "unselected",
                            "EQUALS",
                            "Radio button was expected to be selected, but it is unselected."
                    );
                } else { // VERIFY_RADIO_NOT_SELECTED
                    if (!checked && !mixed) {
                        return AssertionResult.pass();
                    }
                    return AssertionResult.fail(
                            "ASSERTION_STATE_MISMATCH",
                            "unselected",
                            "selected",
                            "EQUALS",
                            "Radio button was expected to be unselected, but it is selected."
                    );
                }
            }

            default:
                throw new IllegalArgumentException("Unsupported action for ElementStateAssertion: " + action);
        }
    }
}
