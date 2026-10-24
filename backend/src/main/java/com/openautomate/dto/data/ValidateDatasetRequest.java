package com.openautomate.dto.data;

import jakarta.validation.constraints.NotBlank;

public class ValidateDatasetRequest {

    @NotBlank(message = "Dataset file path cannot be blank")
    private String file;

    private String type; // Optional override or hint: "csv" or "json"

    public ValidateDatasetRequest() {
    }

    public ValidateDatasetRequest(String file) {
        this.file = file;
    }

    public ValidateDatasetRequest(String file, String type) {
        this.file = file;
        this.type = type;
    }

    public ValidateDatasetRequest(String file, com.openautomate.model.data.DataProviderType type) {
        this.file = file;
        this.type = type != null ? type.name() : null;
    }

    public String getFile() {
        return file;
    }

    public void setFile(String file) {
        this.file = file;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }
}
