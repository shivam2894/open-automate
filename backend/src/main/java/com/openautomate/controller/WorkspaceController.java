package com.openautomate.controller;

import com.openautomate.config.OpenAutomateProperties;
import com.openautomate.dto.WorkspaceConfigResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/workspace")
public class WorkspaceController {

    private final OpenAutomateProperties properties;

    public WorkspaceController(OpenAutomateProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/default-location")
    public ResponseEntity<WorkspaceConfigResponse> getDefaultLocation() {
        WorkspaceConfigResponse response = new WorkspaceConfigResponse(
                properties.getDefaultWorkspace(),
                properties.getAllowedWorkspaces()
        );
        return ResponseEntity.ok(response);
    }
}
