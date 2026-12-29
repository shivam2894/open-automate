package com.openautomate.dto.localagent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RenameLocalAgentRequest {

    @NotBlank(message = "displayName is required")
    @Size(min = 1, max = 80, message = "displayName must be between 1 and 80 characters")
    private String displayName;

    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
}
