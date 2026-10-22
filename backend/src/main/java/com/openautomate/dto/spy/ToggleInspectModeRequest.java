package com.openautomate.dto.spy;

public class ToggleInspectModeRequest {

    private boolean enabled;

    public ToggleInspectModeRequest() {
    }

    public ToggleInspectModeRequest(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }
}
