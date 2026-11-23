package com.openautomate.service.execution.assertion;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestStep;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.service.execution.AssertionFailureException;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.assertion.evaluator.*;
import com.openautomate.service.execution.wait.ScopedLocator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Primary coordinator in execution-core for Phase 7 assertion and verification actions.
 * Extracts parameters, constructs scoped locators, enforces cardinality,
 * dispatches point-in-time condition evaluation, and formats diagnostics.
 */
@Component
public class AssertionActionHandler {

    private static final Logger log = LoggerFactory.getLogger(AssertionActionHandler.class);

    private final PlaywrightLocatorResolver locatorResolver;
    private final Map<ActionType, AssertionEvaluator> evaluators = new EnumMap<>(ActionType.class);

    public AssertionActionHandler(PlaywrightLocatorResolver locatorResolver) {
        this.locatorResolver = locatorResolver;
        registerEvaluators();
    }

    private void registerEvaluators() {
        ElementExistenceAssertion existence = new ElementExistenceAssertion();
        evaluators.put(ActionType.VERIFY_ELEMENT_PRESENT, existence);
        evaluators.put(ActionType.VERIFY_ELEMENT_NOT_PRESENT, existence);

        ElementVisibilityAssertion visibility = new ElementVisibilityAssertion();
        evaluators.put(ActionType.VERIFY_ELEMENT_VISIBLE, visibility);
        evaluators.put(ActionType.VERIFY_ELEMENT_NOT_VISIBLE, visibility);

        ElementStateAssertion state = new ElementStateAssertion();
        evaluators.put(ActionType.VERIFY_ELEMENT_ENABLED, state);
        evaluators.put(ActionType.VERIFY_ELEMENT_DISABLED, state);
        evaluators.put(ActionType.VERIFY_CHECKED, state);
        evaluators.put(ActionType.VERIFY_NOT_CHECKED, state);
        evaluators.put(ActionType.VERIFY_RADIO_SELECTED, state);
        evaluators.put(ActionType.VERIFY_RADIO_NOT_SELECTED, state);

        evaluators.put(ActionType.VERIFY_SELECTED_OPTION, new ElementSelectAssertion());
        evaluators.put(ActionType.VERIFY_TEXT, new ElementTextAssertion());
        evaluators.put(ActionType.VERIFY_ATTRIBUTE, new ElementAttributeAssertion());
        evaluators.put(ActionType.VERIFY_INPUT_VALUE, new ElementInputValueAssertion());
        evaluators.put(ActionType.VERIFY_ELEMENT_COUNT, new ElementCountAssertion());
        evaluators.put(ActionType.VERIFY_PAGE_TITLE, new PageTitleAssertion());
        evaluators.put(ActionType.VERIFY_URL, new PageUrlAssertion());
    }

    public void executeAssertionStep(
            BrowserSessionContext sessionContext,
            String projectId,
            TestStep step,
            int stepIndex,
            StepExecutionResult result,
            int timeoutMs,
            TestObjectResolver objectResolver
    ) {
        if (sessionContext == null) {
            throw new IllegalArgumentException("BrowserSessionContext cannot be null");
        }
        if (step == null || step.getAction() == null) {
            throw new IllegalArgumentException("TestStep or Action cannot be null");
        }

        if (sessionContext.isCancelled()) {
            throw new AssertionCancellationException("Execution was cancelled before step could execute");
        }

        ActionType action = step.getAction();
        AssertionEvaluator evaluator = evaluators.get(action);
        if (evaluator == null) {
            throw new UnsupportedOperationException("Action type '" + action + "' is not supported by AssertionActionHandler");
        }

        Page page = sessionContext.getActivePage();
        if (page == null || page.isClosed()) {
            throw new IllegalStateException("Target page is null or closed for assertion: " + action);
        }

        long stepResultId = result != null ? (long) result.getStepIndex() : (long) stepIndex;
        TestObject targetObject = null;
        ScopedLocator scopedLocator = null;

        if (action.requiresObject()) {
            targetObject = requireTestObject(step, objectResolver);

            if (targetObject.isIframeContainer()) {
                throw new LocatorResolutionException(
                        targetObject.getId(),
                        targetObject.getName(),
                        "Action '" + action + "' cannot be performed on an iframe container object.",
                        List.of(), List.of(),
                        LocatorResolutionException.Category.UNSUPPORTED_ACTION_FOR_CONTAINER_OBJECT,
                        stepResultId, 0, "root", "CONTAINER_OBJECT_AS_TARGET"
                );
            }

            scopedLocator = locatorResolver.buildScopedLocator(page, sessionContext, targetObject, stepResultId);
            if (result != null) {
                result.setResolvedObjectId(targetObject.getId());
                result.setResolvedObjectName(targetObject.getName());
                result.setFrameLevel(scopedLocator.getFrameLevel());
                result.setFramePath(scopedLocator.getFramePath());
            }
        }

        AssertionExecutionContext execContext = new AssertionExecutionContext(
                sessionContext, page, objectResolver, timeoutMs
        );

        int dataIterationIndex = result != null ? result.getDataIterationIndex() : 1;
        Map<String, ParameterSensitivity> sensMap = new LinkedHashMap<>();
        if (step.getSensitiveParameterKeys() != null) {
            for (String k : step.getSensitiveParameterKeys()) {
                sensMap.put(k, ParameterSensitivity.SENSITIVE);
            }
        }
        if (step.getNonSensitiveParameterKeys() != null) {
            for (String k : step.getNonSensitiveParameterKeys()) {
                sensMap.put(k, ParameterSensitivity.NON_SENSITIVE);
            }
        }

        ResolvedStepContext stepContext = ResolvedStepContext.fromTestStep(
                step, stepIndex, dataIterationIndex, step.getSensitiveParameterKeys(), sensMap
        );

        AssertionResult evalResult = evaluator.evaluate(execContext, stepContext, targetObject, scopedLocator);

        if (result != null && scopedLocator != null && scopedLocator.getMatchedLocatorDef() != null) {
            result.setMatchedLocatorStrategy(scopedLocator.getMatchedLocatorDef().getStrategy());
            result.setMatchedLocatorValue(scopedLocator.getMatchedLocatorDef().getValue());
        }

        if (!evalResult.isPassed()) {
            Locator primaryLocator = scopedLocator != null ? scopedLocator.getPrimaryLocator() : null;
            boolean isSensitive = AssertionSensitivityClassifier.isAssertionValueSensitive(
                    stepContext, evalResult.getEvaluatedParamKey(), targetObject, primaryLocator
            );

            String expectedSerialized = BoundedDiagnosticSerializer.serialize(evalResult.getExpectedValue(), isSensitive);
            String actualSerialized = BoundedDiagnosticSerializer.serialize(evalResult.getActualValue(), isSensitive);

            throw new AssertionFailureException(
                    evalResult.getFailureMessage(),
                    expectedSerialized,
                    actualSerialized,
                    evalResult.getDiagnosticCode(),
                    evalResult.getComparisonMode()
            );
        }
    }

    private TestObject requireTestObject(TestStep step, TestObjectResolver objectResolver) {
        String objectId = step.getObjectId();
        if (objectId == null || objectId.isBlank()) {
            throw new IllegalArgumentException("Action '" + step.getAction() + "' requires a target object, but objectId was null or blank.");
        }
        if (objectResolver == null) {
            throw new IllegalStateException("TestObjectResolver is not configured in this execution context.");
        }
        TestObject testObject = objectResolver.resolveObject(objectId);
        if (testObject == null) {
            throw new LocatorResolutionException(
                    objectId, objectId,
                    "Target object '" + objectId + "' could not be resolved from repository.",
                    Collections.emptyList()
            );
        }
        return testObject;
    }
}
