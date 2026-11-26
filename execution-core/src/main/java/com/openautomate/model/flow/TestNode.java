package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.Collections;
import java.util.List;

/**
 * Canonical polymorphic AST node contract for all OpenAutomate test cases.
 * Uses Jackson {@code nodeType} discriminator so frontend, backend, worker,
 * and execution-core share one lossless hierarchical definition.
 */
@JsonTypeInfo(
        use = JsonTypeInfo.Id.NAME,
        include = JsonTypeInfo.As.EXISTING_PROPERTY,
        property = "nodeType",
        visible = true
)
@JsonSubTypes({
        @JsonSubTypes.Type(value = ActionNode.class, name = "ACTION"),
        @JsonSubTypes.Type(value = ConditionalNode.class, name = "CONDITIONAL"),
        @JsonSubTypes.Type(value = VariableNode.class, name = "VARIABLE"),
        @JsonSubTypes.Type(value = WaitNode.class, name = "WAIT"),
        @JsonSubTypes.Type(value = RetryNode.class, name = "RETRY"),
        @JsonSubTypes.Type(value = TryCatchNode.class, name = "TRY_CATCH"),
        @JsonSubTypes.Type(value = LoopNode.class, name = "LOOP"),
        @JsonSubTypes.Type(value = LoopControlNode.class, name = "LOOP_CONTROL"),
        @JsonSubTypes.Type(value = CallComponentNode.class, name = "CALL_COMPONENT")
})
public interface TestNode {

    String getId();

    void setId(String id);

    String getName();

    void setName(String name);

    NodeType getNodeType();

    String getDescription();

    void setDescription(String description);

    boolean isDisabled();

    void setDisabled(boolean disabled);

    /**
     * Returns direct child nodes owned by this node in authored traversal order.
     */
    default List<TestNode> directChildNodes() {
        return Collections.emptyList();
    }
}
