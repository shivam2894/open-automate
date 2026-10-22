package com.openautomate.dto.recorder;

import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Request payload to update or reorder steps in a recording session.
 */
public class UpdateRecordedStepsRequest {

    @NotNull(message = "Steps list must not be null")
    private List<RecordedStepDto> steps = new ArrayList<>();

    public UpdateRecordedStepsRequest() {}

    public UpdateRecordedStepsRequest(List<RecordedStepDto> steps) {
        this.steps = steps != null ? steps : new ArrayList<>();
    }

    public List<RecordedStepDto> getSteps() {
        return steps;
    }

    public void setSteps(List<RecordedStepDto> steps) {
        this.steps = steps != null ? steps : new ArrayList<>();
    }
}
