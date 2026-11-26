package com.openautomate.service.execution.flow;

import com.openautomate.model.flow.FlowComponent;
import com.openautomate.model.flow.TestNode;

import java.util.List;
import java.util.Optional;

/**
 * Service Provider Interface (SPI) for resolving reusable flow components (implemented in Phase 7).
 */
public interface ComponentResolver {

    Optional<List<TestNode>> resolveComponentNodes(String projectId, String componentId);

    default Optional<FlowComponent> resolveComponent(String projectId, String componentId) {
        return resolveComponentNodes(projectId, componentId).map(nodes -> {
            FlowComponent c = new FlowComponent();
            c.setId(componentId);
            c.setProjectId(projectId);
            c.setNodes(nodes);
            return c;
        });
    }
}
