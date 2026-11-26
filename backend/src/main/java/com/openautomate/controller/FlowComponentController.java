package com.openautomate.controller;

import com.openautomate.model.flow.FlowComponent;
import com.openautomate.service.FlowComponentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for project-scoped reusable {@link FlowComponent} definitions.
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}/components")
public class FlowComponentController {

    private final FlowComponentService componentService;

    @Autowired
    public FlowComponentController(FlowComponentService componentService) {
        this.componentService = componentService;
    }

    @GetMapping
    public ResponseEntity<List<FlowComponent>> listComponents(@PathVariable String projectId) {
        return ResponseEntity.ok(componentService.listComponents(projectId));
    }

    @GetMapping("/{componentId}")
    public ResponseEntity<FlowComponent> getComponent(
            @PathVariable String projectId,
            @PathVariable String componentId
    ) {
        return ResponseEntity.ok(componentService.getComponent(projectId, componentId));
    }

    @PostMapping
    public ResponseEntity<FlowComponent> createComponent(
            @PathVariable String projectId,
            @RequestBody FlowComponent request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(componentService.createComponent(projectId, request));
    }

    @PutMapping("/{componentId}")
    public ResponseEntity<FlowComponent> updateComponent(
            @PathVariable String projectId,
            @PathVariable String componentId,
            @RequestBody FlowComponent request
    ) {
        return ResponseEntity.ok(componentService.updateComponent(projectId, componentId, request));
    }

    @DeleteMapping("/{componentId}")
    public ResponseEntity<Void> deleteComponent(
            @PathVariable String projectId,
            @PathVariable String componentId
    ) {
        componentService.deleteComponent(projectId, componentId);
        return ResponseEntity.noContent().build();
    }
}
