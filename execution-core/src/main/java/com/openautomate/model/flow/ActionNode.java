package com.openautomate.model.flow;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ActionType;
import com.openautomate.model.TestStep;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Leaf executable AST node representing a single browser action dispatched through Playwright StepExecutor.
 * Active and executable in Phase 1.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ActionNode implements TestNode {

    private String id;
    private String name;
    private String description;
    private boolean disabled;
    private ActionType action;
    private String objectId;
    private Map<String, Object> parameters = new LinkedHashMap<>();
    private Set<String> sensitiveParameterKeys = new LinkedHashSet<>();
    private Set<String> nonSensitiveParameterKeys = new LinkedHashSet<>();

    public ActionNode() {
    }

    public ActionNode(String id, String name, ActionType action, String objectId, Map<String, Object> parameters) {
        this.id = id;
        this.name = name;
        this.action = action;
        this.objectId = objectId;
        if (parameters != null) {
            this.parameters = new LinkedHashMap<>(parameters);
        }
    }

    public static ActionNode fromTestStep(TestStep step) {
        if (step == null) {
            return null;
        }
        ActionNode node = new ActionNode(step.getId(), step.getName(), step.getAction(), step.getObjectId(), step.getParameters());
        if (step.getSensitiveParameterKeys() != null) {
            node.setSensitiveParameterKeys(step.getSensitiveParameterKeys());
        }
        if (step.getNonSensitiveParameterKeys() != null) {
            node.setNonSensitiveParameterKeys(step.getNonSensitiveParameterKeys());
        }
        return node;
    }

    @JsonIgnore
    public TestStep toTestStep() {
        TestStep step = new TestStep(id, name, action, objectId, parameters);
        if (sensitiveParameterKeys != null) {
            step.setSensitiveParameterKeys(sensitiveParameterKeys);
        }
        if (nonSensitiveParameterKeys != null) {
            step.setNonSensitiveParameterKeys(nonSensitiveParameterKeys);
        }
        return step;
    }

    @Override
    public NodeType getNodeType() {
        return NodeType.ACTION;
    }

    /**
     * No-op setter to allow Jackson EXISTING_PROPERTY binding cleanly if provided in payloads.
     */
    public void setNodeType(NodeType ignored) {
        if (ignored != null && ignored != NodeType.ACTION) {
            throw new IllegalArgumentException("ActionNode cannot have nodeType " + ignored);
        }
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public void setId(String id) {
        this.id = id;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public void setName(String name) {
        this.name = name;
    }

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public boolean isDisabled() {
        return disabled;
    }

    @Override
    public void setDisabled(boolean disabled) {
        this.disabled = disabled;
    }

    public ActionType getAction() {
        return action;
    }

    public void setAction(ActionType action) {
        this.action = action;
    }

    public String getObjectId() {
        return objectId;
    }

    public void setObjectId(String objectId) {
        this.objectId = objectId;
    }

    public Map<String, Object> getParameters() {
        return parameters;
    }

    public void setParameters(Map<String, Object> parameters) {
        this.parameters = parameters != null ? new LinkedHashMap<>(parameters) : new LinkedHashMap<>();
    }

    public Set<String> getSensitiveParameterKeys() {
        return sensitiveParameterKeys != null ? sensitiveParameterKeys : Set.of();
    }

    public void setSensitiveParameterKeys(Set<String> sensitiveParameterKeys) {
        this.sensitiveParameterKeys = sensitiveParameterKeys != null
                ? new LinkedHashSet<>(sensitiveParameterKeys)
                : new LinkedHashSet<>();
    }

    public Set<String> getNonSensitiveParameterKeys() {
        return nonSensitiveParameterKeys != null ? nonSensitiveParameterKeys : Set.of();
    }

    public void setNonSensitiveParameterKeys(Set<String> nonSensitiveParameterKeys) {
        this.nonSensitiveParameterKeys = nonSensitiveParameterKeys != null
                ? new LinkedHashSet<>(nonSensitiveParameterKeys)
                : new LinkedHashSet<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ActionNode that)) return false;
        return disabled == that.disabled
                && Objects.equals(id, that.id)
                && Objects.equals(name, that.name)
                && Objects.equals(description, that.description)
                && action == that.action
                && Objects.equals(objectId, that.objectId)
                && Objects.equals(parameters, that.parameters)
                && Objects.equals(sensitiveParameterKeys, that.sensitiveParameterKeys)
                && Objects.equals(nonSensitiveParameterKeys, that.nonSensitiveParameterKeys);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, description, disabled, action, objectId, parameters,
                sensitiveParameterKeys, nonSensitiveParameterKeys);
    }
}
