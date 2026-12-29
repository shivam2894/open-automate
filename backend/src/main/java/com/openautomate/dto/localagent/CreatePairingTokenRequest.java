package com.openautomate.dto.localagent;

import jakarta.validation.constraints.Size;

public class CreatePairingTokenRequest {

    @Size(max = 80, message = "suggestedDisplayName must be at most 80 characters")
    private String suggestedDisplayName;

    public String getSuggestedDisplayName() {
        return suggestedDisplayName;
    }

    public void setSuggestedDisplayName(String suggestedDisplayName) {
        this.suggestedDisplayName = suggestedDisplayName;
    }
}
