package com.openautomate.dto.trace;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class RenameTraceRequest {

    @NotBlank(message = "Trace name must not be blank")
    @Size(min = 1, max = 255, message = "Trace name must be between 1 and 255 characters")
    private String name;

    public RenameTraceRequest() {
    }

    public RenameTraceRequest(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
