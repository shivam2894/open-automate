package com.openautomate.service.execution.flow;

import java.util.Objects;

/**
 * Canonical tri-state condition evaluation result (Phase 2+).
 */
public final class ConditionEvaluationResult {

    public enum Outcome {
        TRUE,
        FALSE,
        EVALUATION_ERROR
    }

    private final Outcome outcome;
    private final String summary;
    private final String errorCategory;
    private final String diagnosticCode;
    private final String errorMessage;

    private ConditionEvaluationResult(
            Outcome outcome,
            String summary,
            String errorCategory,
            String diagnosticCode,
            String errorMessage
    ) {
        this.outcome = Objects.requireNonNull(outcome, "outcome cannot be null");
        this.summary = summary;
        this.errorCategory = errorCategory;
        this.diagnosticCode = diagnosticCode;
        this.errorMessage = errorMessage;
    }

    public static ConditionEvaluationResult ofTrue(String summary) {
        return new ConditionEvaluationResult(Outcome.TRUE, summary, null, null, null);
    }

    public static ConditionEvaluationResult ofFalse(String summary) {
        return new ConditionEvaluationResult(Outcome.FALSE, summary, null, null, null);
    }

    public static ConditionEvaluationResult error(
            String errorCategory,
            String diagnosticCode,
            String errorMessage,
            String summary
    ) {
        return new ConditionEvaluationResult(
                Outcome.EVALUATION_ERROR,
                summary != null ? summary : errorMessage,
                errorCategory,
                diagnosticCode,
                errorMessage
        );
    }

    public Outcome getOutcome() {
        return outcome;
    }

    public boolean matched() {
        return outcome == Outcome.TRUE;
    }

    public boolean isError() {
        return outcome == Outcome.EVALUATION_ERROR;
    }

    public String getSummary() {
        return summary;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
