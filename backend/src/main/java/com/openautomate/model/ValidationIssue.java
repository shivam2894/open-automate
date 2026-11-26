package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Objects;

/**
 * Details of a structural, parameter, or reference issue within a test case node.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ValidationIssue {

    private String authoredNodeId;
    private String nodePath;
    private String stepId;
    private Integer stepIndex;
    private String field;
    private String message;
    private ValidationSeverity severity;

    public ValidationIssue() {
    }

    public ValidationIssue(String stepId, Integer stepIndex, String field, String message, ValidationSeverity severity) {
        this.authoredNodeId = stepId;
        this.stepId = stepId;
        this.stepIndex = stepIndex;
        this.field = field;
        this.message = message;
        this.severity = severity;
    }

    public ValidationIssue(String authoredNodeId, String nodePath, Integer stepIndex, String field, String message, ValidationSeverity severity) {
        this.authoredNodeId = authoredNodeId;
        this.nodePath = nodePath;
        this.stepId = authoredNodeId;
        this.stepIndex = stepIndex;
        this.field = field;
        this.message = message;
        this.severity = severity;
    }

    public ValidationIssue(String field, String message, ValidationSeverity severity) {
        this(null, (Integer) null, field, message, severity);
    }

    public static ValidationIssue error(String stepId, Integer stepIndex, String field, String message) {
        return new ValidationIssue(stepId, stepIndex, field, message, ValidationSeverity.ERROR);
    }

    public static ValidationIssue error(String authoredNodeId, String nodePath, Integer stepIndex, String field, String message) {
        return new ValidationIssue(authoredNodeId, nodePath, stepIndex, field, message, ValidationSeverity.ERROR);
    }

    public static ValidationIssue warning(String stepId, Integer stepIndex, String field, String message) {
        return new ValidationIssue(stepId, stepIndex, field, message, ValidationSeverity.WARNING);
    }

    public static ValidationIssue warning(String authoredNodeId, String nodePath, Integer stepIndex, String field, String message) {
        return new ValidationIssue(authoredNodeId, nodePath, stepIndex, field, message, ValidationSeverity.WARNING);
    }

    public String getAuthoredNodeId() {
        return authoredNodeId;
    }

    public void setAuthoredNodeId(String authoredNodeId) {
        this.authoredNodeId = authoredNodeId;
    }

    public String getNodePath() {
        return nodePath;
    }

    public void setNodePath(String nodePath) {
        this.nodePath = nodePath;
    }

    public String getStepId() {
        return stepId;
    }

    public void setStepId(String stepId) {
        this.stepId = stepId;
    }

    public Integer getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(Integer stepIndex) {
        this.stepIndex = stepIndex;
    }

    public String getField() {
        return field;
    }

    public void setField(String field) {
        this.field = field;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public ValidationSeverity getSeverity() {
        return severity;
    }

    public void setSeverity(ValidationSeverity severity) {
        this.severity = severity;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ValidationIssue that = (ValidationIssue) o;
        return Objects.equals(authoredNodeId, that.authoredNodeId) &&
                Objects.equals(nodePath, that.nodePath) &&
                Objects.equals(stepId, that.stepId) &&
                Objects.equals(stepIndex, that.stepIndex) &&
                Objects.equals(field, that.field) &&
                Objects.equals(message, that.message) &&
                severity == that.severity;
    }

    @Override
    public int hashCode() {
        return Objects.hash(authoredNodeId, nodePath, stepId, stepIndex, field, message, severity);
    }

    @Override
    public String toString() {
        return "ValidationIssue{" +
                "authoredNodeId='" + authoredNodeId + '\'' +
                ", nodePath='" + nodePath + '\'' +
                ", field='" + field + '\'' +
                ", message='" + message + '\'' +
                ", severity=" + severity +
                '}';
    }
}
