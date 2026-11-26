package com.openautomate.service.execution.flow;

import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.CallComponentNode;
import com.openautomate.model.flow.ComponentParameterDefinition;
import com.openautomate.model.flow.ComponentParameterType;
import com.openautomate.model.flow.FlowComponent;
import com.openautomate.model.flow.NodeType;
import com.openautomate.model.flow.VariableScope;
import com.openautomate.service.data.VariableInterpolator;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Executes {@link CallComponentNode} ({@code CALL_COMPONENT}) via {@link FlowExecutionEngine},
 * enforcing cycle detection, depth limits, isolated parameter scopes, and explicit output mappings.
 */
public class CallComponentNodeExecutor implements NodeExecutor {

    public static final int MAX_COMPONENT_DEPTH = 10;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final VariableInterpolator variableInterpolator;

    public CallComponentNodeExecutor(VariableInterpolator variableInterpolator) {
        this.variableInterpolator = variableInterpolator != null ? variableInterpolator : new VariableInterpolator();
    }

    @Override
    public NodeType supportedType() {
        return NodeType.CALL_COMPONENT;
    }

    @Override
    public InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine) {
        FlowExecutionContext flowContext = nodeContext.getFlowContext();
        CallComponentNode callNode = (CallComponentNode) nodeContext.getNode();
        String invocationId = nodeContext.getInvocationId();

        if (callNode.isDisabled()) {
            StepExecutionResult disabled = buildBaseResult(nodeContext, callNode, 1L);
            disabled.setStatus(StepExecutionStatus.SKIPPED);
            disabled.setSkipReason("NODE_DISABLED");
            flowContext.getTelemetrySink().onInvocationCompleted(disabled);
            return InvocationOutcome.normal(disabled);
        }

        if (flowContext.getGuard().isCancelled() || flowContext.getGuard().isFenced()) {
            StepExecutionResult cancelled = buildBaseResult(nodeContext, callNode, 1L);
            cancelled.setStatus(StepExecutionStatus.CANCELLED);
            cancelled.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            cancelled.setErrorMessage(flowContext.getGuard().cancellationReason()
                    .orElse(flowContext.getGuard().fencingReason().orElse("Execution cancelled")));
            flowContext.getTelemetrySink().onInvocationCompleted(cancelled);
            return InvocationOutcome.cancelled(cancelled);
        }

        if (flowContext.isDeadlineExceeded()) {
            StepExecutionResult err = buildErrorResult(nodeContext, callNode, "DEADLINE_EXCEEDED",
                    "DEADLINE_EXCEEDED", "Execution deadline exceeded before calling component '" + callNode.getComponentId() + "'");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        String targetComponentId = callNode.getComponentId();
        if (targetComponentId == null || targetComponentId.isBlank()) {
            StepExecutionResult err = buildErrorResult(nodeContext, callNode, "INVALID_COMPONENT_REFERENCE",
                    "COMPONENT_ID_MISSING", "CallComponentNode requires a componentId");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        if (flowContext.getActiveComponentStack().contains(targetComponentId)) {
            StepExecutionResult err = buildErrorResult(nodeContext, callNode, "COMPONENT_CYCLE_DETECTED",
                    "COMPONENT_CYCLE_DETECTED", "Circular component invocation detected for component '" + targetComponentId + "'");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        if (flowContext.getActiveComponentStack().size() >= MAX_COMPONENT_DEPTH) {
            StepExecutionResult err = buildErrorResult(nodeContext, callNode, "MAX_COMPONENT_DEPTH_EXCEEDED",
                    "MAX_COMPONENT_DEPTH_EXCEEDED", "Component invocation depth exceeded maximum (" + MAX_COMPONENT_DEPTH + ")");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        ComponentResolver resolver = flowContext.getComponentResolver();
        Optional<FlowComponent> componentOpt = resolver != null
                ? resolver.resolveComponent(flowContext.getProjectId(), targetComponentId)
                : Optional.empty();

        if (componentOpt.isEmpty()) {
            StepExecutionResult err = buildErrorResult(nodeContext, callNode, "COMPONENT_NOT_FOUND",
                    "COMPONENT_NOT_FOUND", "Reusable component '" + targetComponentId + "' could not be resolved");
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        FlowComponent component = componentOpt.get();
        Map<String, String> resolvedInputs = new LinkedHashMap<>();
        try {
            bindAndValidateInputs(component, callNode.getInputBindings(), flowContext, resolvedInputs);
        } catch (IllegalArgumentException ex) {
            StepExecutionResult err = buildErrorResult(nodeContext, callNode, "INVALID_COMPONENT_ARGUMENTS",
                    "INVALID_COMPONENT_ARGUMENTS", ex.getMessage());
            flowContext.getTelemetrySink().onInvocationCompleted(err);
            return InvocationOutcome.abortFailed(err);
        }

        // Validate output mappings against declared outputs if declared
        Map<String, String> outputMappings = callNode.getOutputBindings();
        if (!outputMappings.isEmpty() && !component.getOutputParameters().isEmpty()) {
            Set<String> declaredOutputs = component.getOutputParameters().stream()
                    .map(ComponentParameterDefinition::getName)
                    .collect(Collectors.toSet());
            for (String outKey : outputMappings.keySet()) {
                if (!declaredOutputs.contains(outKey)) {
                    StepExecutionResult err = buildErrorResult(nodeContext, callNode, "INVALID_COMPONENT_ARGUMENTS",
                            "UNKNOWN_OUTPUT_PARAMETER", "Component '" + targetComponentId + "' does not declare output parameter '" + outKey + "'");
                    flowContext.getTelemetrySink().onInvocationCompleted(err);
                    return InvocationOutcome.abortFailed(err);
                }
            }
        }

        // Revision 1: RUNNING (emitted before child invocations for parent_invocation_id FK integrity)
        StepExecutionResult running = buildBaseResult(nodeContext, callNode, 1L);
        running.setStatus(StepExecutionStatus.RUNNING);
        flowContext.getTelemetrySink().onInvocationStarted(running);

        StepExecutionResult parentResult = buildBaseResult(nodeContext, callNode, 2L);
        flowContext.getRecordedResults().add(parentResult);

        long startNano = System.nanoTime();
        ExecutionVariableStack varStack = flowContext.getVariableStack();
        varStack.pushLocalScope();
        flowContext.getActiveComponentStack().push(targetComponentId);

        for (Map.Entry<String, String> entry : resolvedInputs.entrySet()) {
            varStack.set(entry.getKey(), entry.getValue(), VariableScope.LOCAL);
        }
        for (ComponentParameterDefinition def : component.getInputParameters()) {
            if (def != null && def.getType() == ComponentParameterType.SECRET && def.getName() != null) {
                varStack.markSensitive(def.getName().trim());
            }
        }

        FlowControlSignal childSignal;
        Map<String, String> capturedOutputs = new LinkedHashMap<>();
        try {
            childSignal = engine.executeSequence(
                    component.getNodes(),
                    nodeContext.getExecutionPath() + ".componentNodes",
                    nodeContext.getDepth() + 1,
                    invocationId,
                    targetComponentId,
                    nodeContext.getLoopIteration(),
                    nodeContext.getAttemptNumber(),
                    flowContext
            );

            if (childSignal == FlowControlSignal.NORMAL && !outputMappings.isEmpty()) {
                for (Map.Entry<String, String> outMap : outputMappings.entrySet()) {
                    String compOutName = outMap.getKey();
                    String callerVar = outMap.getValue();
                    if (callerVar == null || callerVar.isBlank()) continue;
                    String val = varStack.get(compOutName);
                    if (val == null) {
                        val = component.getOutputParameters().stream()
                                .filter(p -> compOutName.equals(p.getName()))
                                .map(ComponentParameterDefinition::getDefaultValue)
                                .findFirst()
                                .orElse(null);
                    }
                    if (val != null) {
                        capturedOutputs.put(callerVar.trim(), val);
                    }
                }
            }
        } finally {
            flowContext.getActiveComponentStack().pop();
            varStack.popLocalScope();
        }

        if (childSignal == FlowControlSignal.CANCELLED) {
            parentResult.setStatus(StepExecutionStatus.CANCELLED);
            parentResult.setSkipReason(flowContext.getGuard().isFenced() ? "LEASE_FENCED" : "EXECUTION_CANCELLED");
            parentResult.setErrorMessage(flowContext.getFailureMessage());
            parentResult.setDurationMs(elapsedMs(startNano));
            flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
            return InvocationOutcome.cancelled(null);
        }

        if (childSignal == FlowControlSignal.ABORT_FAILED) {
            parentResult.setStatus(flowContext.isAbortedByError() ? StepExecutionStatus.ERROR : StepExecutionStatus.FAILED);
            parentResult.setErrorMessage(flowContext.getFailureMessage());
            parentResult.setDurationMs(elapsedMs(startNano));
            flowContext.getTelemetrySink().onInvocationCompleted(parentResult);
            return InvocationOutcome.abortFailed(null);
        }

        // Commit output mappings ONLY on normal completion
        for (Map.Entry<String, String> out : capturedOutputs.entrySet()) {
            varStack.set(out.getKey(), out.getValue(), VariableScope.FLOW);
        }

        parentResult.setStatus(StepExecutionStatus.PASSED);
        parentResult.setDiagnostic("Component '" + (component.getName() != null ? component.getName() : targetComponentId) + "' completed");
        parentResult.setDurationMs(elapsedMs(startNano));
        flowContext.getTelemetrySink().onInvocationCompleted(parentResult);

        if (childSignal == FlowControlSignal.BREAK_LOOP) {
            return InvocationOutcome.breakLoop(null);
        }
        if (childSignal == FlowControlSignal.CONTINUE_LOOP) {
            return InvocationOutcome.continueLoop(null);
        }
        return InvocationOutcome.normal(null);
    }

    private void bindAndValidateInputs(
            FlowComponent component,
            Map<String, Object> rawBindings,
            FlowExecutionContext flowContext,
            Map<String, String> outResolved
    ) {
        Map<String, ComponentParameterDefinition> declared = new LinkedHashMap<>();
        for (ComponentParameterDefinition def : component.getInputParameters()) {
            if (def != null && def.getName() != null && !def.getName().isBlank()) {
                declared.put(def.getName().trim(), def);
            }
        }

        if (!declared.isEmpty() && rawBindings != null) {
            for (String key : rawBindings.keySet()) {
                if (!declared.containsKey(key)) {
                    throw new IllegalArgumentException(
                            "Unknown input argument '" + key + "' for component '" + component.getId() + "'");
                }
            }
        }

        for (ComponentParameterDefinition def : declared.values()) {
            Object rawVal = rawBindings != null ? rawBindings.get(def.getName()) : null;
            String strVal = rawVal != null
                    ? variableInterpolator.interpolate(String.valueOf(rawVal), flowContext.getVariableStack().flattenForInterpolation(), flowContext.getColumnMapping())
                    : def.getDefaultValue();

            if (def.isRequired() && (strVal == null || strVal.isBlank())) {
                throw new IllegalArgumentException(
                        "Missing required input parameter '" + def.getName() + "' for component '" + component.getId() + "'");
            }
            if (strVal != null) {
                validateType(def.getName(), def.getType(), strVal);
                outResolved.put(def.getName(), strVal);
            }
        }

        // If component has no declared inputParameters, allow pass-through bindings
        if (declared.isEmpty() && rawBindings != null) {
            for (Map.Entry<String, Object> entry : rawBindings.entrySet()) {
                if (entry.getValue() != null) {
                    outResolved.put(entry.getKey(),
                            variableInterpolator.interpolate(String.valueOf(entry.getValue()), flowContext.getVariableStack().flattenForInterpolation(), flowContext.getColumnMapping()));
                }
            }
        }
    }

    private void validateType(String paramName, ComponentParameterType type, String value) {
        if (type == null || type == ComponentParameterType.STRING || type == ComponentParameterType.SECRET) {
            return;
        }
        if (type == ComponentParameterType.NUMBER) {
            try {
                Double.parseDouble(value.trim());
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Input parameter '" + paramName + "' expects NUMBER, got: " + value);
            }
        } else if (type == ComponentParameterType.BOOLEAN) {
            String v = value.trim().toLowerCase();
            if (!"true".equals(v) && !"false".equals(v)) {
                throw new IllegalArgumentException("Input parameter '" + paramName + "' expects BOOLEAN, got: " + value);
            }
        } else if (type == ComponentParameterType.JSON) {
            try {
                OBJECT_MAPPER.readTree(value);
            } catch (Exception ex) {
                throw new IllegalArgumentException("Input parameter '" + paramName + "' expects valid JSON: " + ex.getMessage());
            }
        }
    }

    private StepExecutionResult buildErrorResult(
            NodeExecutionContext ctx,
            CallComponentNode node,
            String category,
            String code,
            String msg
    ) {
        StepExecutionResult err = buildBaseResult(ctx, node, 2L);
        err.setStatus(StepExecutionStatus.ERROR);
        err.setErrorCode(code);
        err.setErrorMessage(msg);
        StepFailureDetails details = new StepFailureDetails();
        details.setErrorCategory(category);
        details.setDiagnosticCode(code);
        details.setMessage(msg);
        err.setFailureDetails(details);
        return err;
    }

    private StepExecutionResult buildBaseResult(NodeExecutionContext ctx, CallComponentNode node, long rev) {
        FlowExecutionContext fc = ctx.getFlowContext();
        StepExecutionResult r = new StepExecutionResult(
                node.getId(),
                ctx.getExecutionSeq(),
                node.getName() != null && !node.getName().isBlank()
                        ? node.getName()
                        : (node.getComponentName() != null && !node.getComponentName().isBlank()
                        ? "Call: " + node.getComponentName()
                        : "Call Component"),
                null
        );
        r.setInvocationId(ctx.getInvocationId());
        r.setInvocationRevision(rev);
        r.setEventId(UUID.randomUUID().toString());
        r.setAuthoredNodeId(node.getId());
        r.setParentInvocationId(ctx.getParentInvocationId());
        r.setComponentId(node.getComponentId());
        r.setExecutionPath(ctx.getExecutionPath());
        r.setDepth(ctx.getDepth());
        r.setNodeType(NodeType.CALL_COMPONENT);
        r.setLoopIteration(ctx.getLoopIteration());
        r.setAttemptNumber(ctx.getAttemptNumber());
        r.setExecutionSeq(ctx.getExecutionSeq());
        r.setStepIndex(ctx.getExecutionSeq());
        r.setDataIterationIndex(fc.getDataIterationIndex());
        r.setClaimGeneration(fc.getClaimGeneration());
        return r;
    }

    private long elapsedMs(long startNano) {
        return Math.max(0L, (System.nanoTime() - startNano) / 1_000_000L);
    }
}
