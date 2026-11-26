package com.openautomate.service.execution.flow;

import com.openautomate.model.flow.NodeType;

/**
 * Strategy contract for executing a single AST {@link com.openautomate.model.flow.TestNode} type.
 */
public interface NodeExecutor {

    NodeType supportedType();

    InvocationOutcome execute(NodeExecutionContext nodeContext, FlowExecutionEngine engine);
}
