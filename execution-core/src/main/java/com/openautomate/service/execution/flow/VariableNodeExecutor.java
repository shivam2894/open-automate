package com.openautomate.service.execution.flow;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.MatchPolicy;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.VariableNode;
import com.openautomate.model.flow.VariableOperation;
import com.openautomate.model.flow.VariableScope;
import com.openautomate.service.data.VariableInterpolator;
import com.openautomate.service.execution.BrowserSessionContext;
import com.openautomate.service.execution.LocatorResolutionException;
import com.openautomate.service.execution.PlaywrightLocatorResolver;
import com.openautomate.service.execution.TestObjectResolver;
import com.openautomate.service.execution.wait.ScopedLocator;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Executes {@link VariableNode} assignments and DOM capture/count operations through
 * the shared {@link FlowExecutionEngine} with strict sensitive-value masking.
 */
public class VariableNodeExecutor implements NodeExecutor {

    private final PlaywrightLocatorResolver locatorResolver;
    private final VariableInterpolator variableInterpolator;

    public VariableNodeExecutor(
            PlaywrightLocatorResolver locatorResolver,
            VariableInterpolator variableInterpolator
    ) {
        this.locatorResolver = locatorResolver != null ? locatorResolver : new PlaywrightLocatorResolver();
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
    }

    @Override
    public NodeType supportedType() {
        return NodeType.VARIABLE;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        VariableNode varNode = (VariableNode) nodeContext.getNode();

        if (varNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, varNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelled = buildBaseResult(nodeContext, varNode, 1L);
            cancelled.setStatus(StepExecutionStatus.CANCELLED);
            cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelled.setErrorMessage(
                    flowContext.getGuard().cancellationReason()
                            .orElse(flowContext.getGuard().fencingReason().orElse("Execution was cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
            return InvocationOutcome.cancelled(cancelled);
        }

        String varName = varNode.getVariableName() != null ? varNode.getVariableName().trim() : "";
        VariableOperation op = varNode.getOperation();
        ExecutionVariableStack stack = flowContext.getVariableStack();
        boolean isSensitive = varNode.isSensitive() || stack.isSensitive(varName);
        if (isSensitive && !varName.isBlank()) {
            stack.markSensitive(varName);
        }

        StepExecutionResult running = buildBaseResult(nodeContext, varNode, 1L);
        running.setStatus(StepExecutionStatus.RUNNING);
        if (isSensitive) {
            running.setSensitive(true);
        }
        flowContext.getTelemetrySink().onInvocationStarted(running);

        long startNano = System.nanoTime();
        StepExecutionResult terminal = buildBaseResult(nodeContext, varNode, 2L);
        if (isSensitive) {
            terminal.setSensitive(true);
        }

        if (varName.isBlank()) {
            return fail(terminal, flowContext, startNano, "INVALID_VARIABLE_PARAMETER",
                    "VARIABLE_NAME_MISSING", "Variable name is required");
        }
        if (op == null) {
            return fail(terminal, flowContext, startNano, "INVALID_VARIABLE_PARAMETER",
                    "VARIABLE_OPERATION_MISSING", "Variable operation is required for '" + varName + "'");
        }

        try {
            VariableScope scope = varNode.getScope() != null ? varNode.getScope() : VariableScope.FLOW;
            Map<String, String> vars = stack.flattenForInterpolation();
            Map<String, String> cols = flowContext.getColumnMapping();

            switch (op) {
                case SET, SET_VARIABLE -> {
                    String rawVal = varNode.getValue() != null ? varNode.getValue() : "";
                    boolean refsSensitive = containsSensitiveToken(rawVal, stack);
                    String resolved = variableInterpolator.interpolate(rawVal, vars, cols);
                    if (refsSensitive) {
                        stack.markSensitive(varName);
                        isSensitive = true;
                        terminal.setSensitive(true);
                    }
                    stack.set(varName, resolved, scope);
                    String displayVal = isSensitive ? "[PROTECTED]" : resolved;
                    terminal.setStatus(StepExecutionStatus.PASSED);
                    terminal.setDiagnostic("Set variable '" + varName + "' (" + scope + ") = " + displayVal);
                }
                case CLEAR -> {
                    stack.remove(varName, scope);
                    terminal.setStatus(StepExecutionStatus.PASSED);
                    terminal.setDiagnostic("Cleared variable '" + varName + "' from " + scope + " scope");
                }
                case INCREMENT, DECREMENT -> {
                    String currentStr = stack.get(varName);
                    BigDecimal currentVal;
                    if (currentStr == null || currentStr.isBlank()) {
                        currentVal = BigDecimal.ZERO;
                    } else {
                        currentVal = new BigDecimal(currentStr.trim());
                    }
                    BigDecimal delta = BigDecimal.ONE;
                    if (varNode.getValue() != null && !varNode.getValue().isBlank()) {
                        String interpolatedDelta = variableInterpolator.interpolate(varNode.getValue(), vars, cols);
                        delta = new BigDecimal(interpolatedDelta.trim());
                    }
                    BigDecimal nextVal = (op == VariableOperation.INCREMENT)
                            ? currentVal.add(delta)
                            : currentVal.subtract(delta);
                    String nextStr = nextVal.stripTrailingZeros().toPlainString();
                    stack.set(varName, nextStr, scope);
                    String displayVal = isSensitive ? "[PROTECTED]" : nextStr;
                    terminal.setStatus(StepExecutionStatus.PASSED);
                    terminal.setDiagnostic(op.name() + " '" + varName + "' -> " + displayVal);
                }
                case EXTRACT_TEXT, CAPTURE_TEXT,
                     EXTRACT_ATTRIBUTE, CAPTURE_ATTRIBUTE,
                     EXTRACT_VALUE, CAPTURE_VALUE,
                     EXTRACT_COUNT, COUNT_ELEMENTS -> {
                    executeDomCapture(varNode, op, varName, scope, isSensitive, vars, cols, flowContext, terminal);
                }
            }
        } catch (NumberFormatException nfe) {
            return fail(terminal, flowContext, startNano, "INVALID_NUMERIC_VALUE",
                    "VARIABLE_NUMERIC_PARSE_ERROR",
                    "Numeric operation failed for variable '" + varName + "': " + nfe.getMessage());
        } catch (Exception ex) {
            String msg = isSensitive ? "Variable operation failed for '" + varName + "' ([PROTECTED])" : ex.getMessage();
            return fail(terminal, flowContext, startNano, "VARIABLE_EXECUTION_ERROR",
                    "VARIABLE_OPERATION_FAILED", msg);
        }

        terminal.setDurationMs(Math.max(0L, (System.nanoTime() - startNano) / 1_000_000L));
        flowContext.getTelemetrySink().onInvocationCompleted(terminal);
        if (terminal.getStatus() == StepExecutionStatus.ERROR || terminal.getStatus() == StepExecutionStatus.FAILED) {
            return InvocationOutcome.abortFailed(terminal);
        }
        return InvocationOutcome.normal(terminal);
    }

    private void executeDomCapture(
            VariableNode varNode,
            VariableOperation op,
            String varName,
            VariableScope scope,
            boolean isSensitive,
            Map<String, String> vars,
            Map<String, String> cols,
            FlowExecutionContext flowContext,
            StepExecutionResult terminal
    ) {
        BrowserSessionContext session = flowContext.getSessionContext();
        Page page = session != null ? session.getActivePage() : null;
        if (page == null || page.isClosed()) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("PAGE_CLOSED");
            terminal.setErrorMessage("Browser page is null or closed during variable capture");
            return;
        }

        String objectId = varNode.getObjectId();
        if (objectId == null || objectId.isBlank()) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("MISSING_OBJECT_REFERENCE");
            terminal.setErrorMessage("Target objectId is required for " + op.name());
            return;
        }

        TestObjectResolver resolver = flowContext.getObjectResolver();
        TestObject testObject = resolver != null ? resolver.resolveObject(objectId) : null;
        if (testObject == null) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("OBJECT_NOT_FOUND");
            terminal.setErrorMessage("TestObject '" + objectId + "' could not be resolved");
            return;
        }

        List<TestObjectLocator> locators = testObject.getLocators();
        if (locators == null || locators.stream().noneMatch(TestObjectLocator::isEnabled)) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("NO_ENABLED_LOCATORS");
            terminal.setErrorMessage("TestObject '" + testObject.getName() + "' has no enabled locators");
            return;
        }

        ScopedLocator scoped;
        try {
            scoped = locatorResolver.buildScopedLocator(page, session, testObject, 0L);
        } catch (LocatorResolutionException ex) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode(ex.getDiagnosticCode() != null ? ex.getDiagnosticCode() : "LOCATOR_RESOLUTION_ERROR");
            terminal.setErrorMessage(ex.getMessage());
            return;
        }

        List<TestObjectLocator> candidates = scoped.getEnabledLocators();
        if (candidates == null || candidates.isEmpty()) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("NO_ENABLED_LOCATORS");
            terminal.setErrorMessage("TestObject '" + testObject.getName() + "' has no enabled locators");
            return;
        }

        Locator locator = null;
        int count = 0;
        for (TestObjectLocator locDef : candidates) {
            Locator candidate = scoped.getLocator(locDef);
            if (candidate == null) continue;
            int c = candidate.count();
            if (c > 0) {
                locator = candidate;
                count = c;
                break;
            }
        }

        if (op == VariableOperation.EXTRACT_COUNT || op == VariableOperation.COUNT_ELEMENTS) {
            String countStr = String.valueOf(count);
            flowContext.getVariableStack().set(varName, countStr, scope);
            String displayVal = isSensitive ? "[PROTECTED]" : countStr;
            terminal.setStatus(StepExecutionStatus.PASSED);
            terminal.setDiagnostic("Captured count for '" + varName + "' (" + testObject.getName() + ") = " + displayVal);
            return;
        }

        if (count == 0) {
            terminal.setStatus(StepExecutionStatus.FAILED);
            terminal.setErrorCode("ELEMENT_NOT_FOUND");
            terminal.setErrorMessage("Target element '" + testObject.getName() + "' not found for " + op.name());
            return;
        }
        if (count > 1) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("LOCATOR_AMBIGUOUS");
            terminal.setErrorMessage("Target element '" + testObject.getName() + "' matched " + count + " elements (expected 1)");
            return;
        }

        String captured;
        try {
            if (op == VariableOperation.EXTRACT_TEXT || op == VariableOperation.CAPTURE_TEXT) {
                String txt = locator.innerText();
                if (txt == null) {
                    txt = locator.textContent();
                }
                captured = txt != null ? txt : "";
            } else if (op == VariableOperation.EXTRACT_VALUE || op == VariableOperation.CAPTURE_VALUE) {
                String val = locator.inputValue();
                captured = val != null ? val : "";
            } else {
                String rawAttr = varNode.getAttributeName();
                String attrName = rawAttr != null ? variableInterpolator.interpolate(rawAttr, vars, cols) : "";
                if (attrName.isBlank()) {
                    terminal.setStatus(StepExecutionStatus.ERROR);
                    terminal.setErrorCode("ATTRIBUTE_NAME_MISSING");
                    terminal.setErrorMessage("Attribute name is required for " + op.name());
                    return;
                }
                String attrVal = locator.getAttribute(attrName);
                captured = attrVal != null ? attrVal : "";
            }
        } catch (PlaywrightException pe) {
            terminal.setStatus(StepExecutionStatus.ERROR);
            terminal.setErrorCode("CAPTURE_FAILED");
            terminal.setErrorMessage(isSensitive
                    ? "Failed to capture sensitive value for '" + varName + "'"
                    : pe.getMessage());
            return;
        }

        flowContext.getVariableStack().set(varName, captured, scope);
        String displayVal = isSensitive ? "[PROTECTED]" : captured;
        terminal.setStatus(StepExecutionStatus.PASSED);
        terminal.setDiagnostic("Captured '" + varName + "' (" + op.name() + ") = " + displayVal);
    }

    private boolean containsSensitiveToken(String rawVal, ExecutionVariableStack stack) {
        if (rawVal == null || !rawVal.contains("{")) {
            return false;
        }
        for (String key : stack.getSensitiveKeys()) {
            if (rawVal.contains("${" + key + "}") || rawVal.contains("${data." + key + "}")) {
                return true;
            }
        }
        return false;
    }

    private InvocationOutcome fail(
            StepExecutionResult terminal,
            FlowExecutionContext flowContext,
            long startNano,
            String category,
            String code,
            String message
    ) {
        terminal.setStatus(StepExecutionStatus.ERROR);
        terminal.setErrorCode(code);
        terminal.setErrorMessage(message);
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory(category);
        details.setDiagnosticCode(code);
        details.setMessage(message);
        terminal.setFailureDetails(details);
        terminal.setDurationMs(Math.max(0L, (System.nanoTime() - startNano) / 1_000_000L));
        flowContext.getTelemetrySink().onInvocationCompleted(terminal);
        return InvocationOutcome.abortFailed(terminal);
    }

    private StepExecutionResult buildBaseResult(
            NodeExecutionContext nodeContext,
            VariableNode varNode,
            long revision
    ) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        StepExecutionResult r = new StepExecutionResult(
                varNode.getId(),
                nodeContext.getExecutionSeq(),
                varNode.getName() != null && !varNode.getName().isBlank()
                        ? varNode.getName()
                        : ("Variable: " + (varNode.getVariableName() != null ? varNode.getVariableName() : varNode.getId())),
                null
        );
        r.setInvocationId(nodeContext.getInvocationId());
        r.setInvocationRevision(revision);
        r.setEventId(UUID.randomUUID().toString());
        r.setAuthoredNodeId(varNode.getId());
        r.setParentInvocationId(nodeContext.getParentInvocationId());
        r.setComponentId(nodeContext.getComponentId());
        r.setExecutionPath(nodeContext.getExecutionPath());
        r.setDepth(nodeContext.getDepth());
        r.setNodeType(NodeType.VARIABLE);
        r.setLoopIteration(nodeContext.getLoopIteration());
        r.setAttemptNumber(nodeContext.getAttemptNumber());
        r.setExecutionSeq(nodeContext.getExecutionSeq());
        r.setStepIndex(nodeContext.getExecutionSeq());
        r.setDataIterationIndex(flowContext.getDataIterationIndex());
        r.setClaimGeneration(flowContext.getClaimGeneration());
        return r;
    }
}
