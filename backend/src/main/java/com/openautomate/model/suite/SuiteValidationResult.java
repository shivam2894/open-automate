package com.openautomate.model.suite;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ValidationIssue;
import com.openautomate.model.ValidationSeverity;

import java.util.ArrayList;
import java.util.List;

/**
 * Result payload containing the outcome of test suite validation.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SuiteValidationResult {

    private boolean valid;
    private int errorCount;
    private int warningCount;
    private List<ValidationIssue> issues = new ArrayList<>();

    public SuiteValidationResult() {
    }

    public SuiteValidationResult(List<ValidationIssue> issues) {
        if (issues != null) {
            this.issues = new ArrayList<>(issues);
            for (ValidationIssue issue : issues) {
                if (issue.getSeverity() == ValidationSeverity.ERROR) {
                    this.errorCount++;
                } else if (issue.getSeverity() == ValidationSeverity.WARNING) {
                    this.warningCount++;
                }
            }
        }
        this.valid = (this.errorCount == 0);
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public int getErrorCount() {
        return errorCount;
    }

    public void setErrorCount(int errorCount) {
        this.errorCount = errorCount;
    }

    public int getWarningCount() {
        return warningCount;
    }

    public void setWarningCount(int warningCount) {
        this.warningCount = warningCount;
    }

    public List<ValidationIssue> getIssues() {
        return issues;
    }

    public void setIssues(List<ValidationIssue> issues) {
        this.issues = issues != null ? issues : new ArrayList<>();
    }
}
