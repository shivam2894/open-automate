package com.openautomate.dto.git;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public class CreateBranchRequest {

    @NotBlank(message = "Branch name is required")
    @Pattern(regexp = "^[a-zA-Z0-9/_-]+$", message = "Branch name must contain only alphanumeric characters, underscores, hyphens, and slashes")
    private String name;

    private String startPoint; // optional commit SHA or branch name

    public CreateBranchRequest() {
    }

    public CreateBranchRequest(String name, String startPoint) {
        this.name = name;
        this.startPoint = startPoint;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getBranchName() {
        return name;
    }

    public void setBranchName(String name) {
        this.name = name;
    }

    public String getStartPoint() {
        return startPoint;
    }

    public void setStartPoint(String startPoint) {
        this.startPoint = startPoint;
    }

    public String getStartPointSha() {
        return startPoint;
    }

    public void setStartPointSha(String startPointSha) {
        this.startPoint = startPointSha;
    }
}
