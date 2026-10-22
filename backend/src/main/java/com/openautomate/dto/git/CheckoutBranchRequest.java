package com.openautomate.dto.git;

import jakarta.validation.constraints.NotBlank;

public class CheckoutBranchRequest {

    @NotBlank(message = "Branch name is required")
    private String name;

    private boolean createBranch = false;
    private String startPoint;

    public CheckoutBranchRequest() {
    }

    public CheckoutBranchRequest(String name) {
        this.name = name;
    }

    public CheckoutBranchRequest(String name, boolean createBranch, String startPoint) {
        this.name = name;
        this.createBranch = createBranch;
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

    public boolean isCreateBranch() {
        return createBranch;
    }

    public void setCreateBranch(boolean createBranch) {
        this.createBranch = createBranch;
    }

    public String getStartPoint() {
        return startPoint;
    }

    public void setStartPoint(String startPoint) {
        this.startPoint = startPoint;
    }
}
