package com.openautomate.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Optional payload when duplicating a test case.
 */
public class DuplicateTestCaseRequest {

    @Size(max = 120, message = "Test case name cannot exceed 120 characters")
    @Pattern(regexp = "^$|^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,119}$",
            message = "Test case name must contain only letters, numbers, hyphens, underscores, or spaces, and cannot start with space")
    private String name;

    public DuplicateTestCaseRequest() {
    }

    public DuplicateTestCaseRequest(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
