package com.openautomate.repository.entity;

import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.LocatorAttempt;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "step_execution_results", uniqueConstraints = {
        @UniqueConstraint(name = "uq_step_results_event_identity", columnNames = {
                "execution_id", "claim_generation", "data_iteration_index", "step_index"
        })
})
public class StepExecutionResultEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id", nullable = false)
    private ExecutionEntity execution;

    @Column(name = "step_id", length = 64)
    private String stepId;

    @Column(name = "step_index", nullable = false)
    private int stepIndex;

    @Column(name = "step_name", length = 255, nullable = false)
    private String stepName;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", length = 32, nullable = false)
    private ActionType action;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private StepExecutionStatus status;

    @Column(name = "resolved_object_id", length = 64)
    private String resolvedObjectId;

    @Column(name = "resolved_object_name", length = 255)
    private String resolvedObjectName;

    @Enumerated(EnumType.STRING)
    @Column(name = "matched_locator_strategy", length = 32)
    private LocatorStrategy matchedLocatorStrategy;

    @Column(name = "matched_locator_value", columnDefinition = "TEXT")
    private String matchedLocatorValue;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "diagnostic", columnDefinition = "TEXT")
    private String diagnostic;

    @Column(name = "claim_generation", nullable = false)
    private long claimGeneration = 1L;

    @Column(name = "data_iteration_index", nullable = false)
    private int dataIterationIndex = 1;

    @Column(name = "error_category", length = 64)
    private String errorCategory;

    @Column(name = "diagnostic_code", length = 64)
    private String diagnosticCode;

    @Column(name = "expected_value", length = 4000)
    private String expectedValue;

    @Column(name = "actual_value", length = 4000)
    private String actualValue;

    @Column(name = "comparison_mode", length = 32)
    private String comparisonMode;

    @OneToMany(mappedBy = "stepResult", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("priority ASC")
    private List<StepLocatorAttemptEntity> locatorAttempts = new ArrayList<>();

    public StepExecutionResultEntity() {
    }

    public static StepExecutionResultEntity fromModel(StepExecutionResult model, ExecutionEntity parent) {
        if (model == null) return null;
        StepExecutionResultEntity entity = new StepExecutionResultEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setExecution(parent);
        entity.setStepId(model.getStepId());
        entity.setStepIndex(model.getStepIndex());
        entity.setStepName(model.getStepName());
        entity.setAction(model.getAction());
        entity.setStatus(model.getStatus());
        entity.setResolvedObjectId(model.getResolvedObjectId());
        entity.setResolvedObjectName(model.getResolvedObjectName());
        entity.setMatchedLocatorStrategy(model.getMatchedLocatorStrategy());
        entity.setMatchedLocatorValue(model.getMatchedLocatorValue());
        entity.setDurationMs(model.getDurationMs());
        entity.setErrorMessage(model.getErrorMessage());
        entity.setDiagnostic(model.getDiagnostic());
        entity.setClaimGeneration(model.getClaimGeneration() > 0 ? model.getClaimGeneration() : (parent != null ? parent.getClaimGeneration() : 1L));
        entity.setDataIterationIndex(model.getDataIterationIndex() > 0 ? model.getDataIterationIndex() : 1);

        if (model.getFailureDetails() != null) {
            StepFailureDetails failure = model.getFailureDetails();
            entity.setErrorCategory(failure.getErrorCategory());
            entity.setDiagnosticCode(failure.getDiagnosticCode());
            entity.setExpectedValue(failure.getExpectedValue());
            entity.setActualValue(failure.getActualValue());
            entity.setComparisonMode(failure.getComparisonMode());
            if (failure.getLocatorAttempts() != null) {
                for (LocatorAttempt attempt : failure.getLocatorAttempts()) {
                    StepLocatorAttemptEntity attemptEntity = StepLocatorAttemptEntity.fromModel(attempt, entity);
                    if (attemptEntity != null) {
                        entity.getLocatorAttempts().add(attemptEntity);
                    }
                }
            }
        }

        return entity;
    }

    public StepExecutionResult toModel() {
        StepExecutionResult model = new StepExecutionResult();
        model.setStepId(this.stepId);
        model.setStepIndex(this.stepIndex);
        model.setStepName(this.stepName);
        model.setAction(this.action);
        model.setStatus(this.status);
        model.setClaimGeneration(this.claimGeneration);
        model.setDataIterationIndex(this.dataIterationIndex > 0 ? this.dataIterationIndex : 1);
        model.setResolvedObjectId(this.resolvedObjectId);
        model.setResolvedObjectName(this.resolvedObjectName);
        model.setMatchedLocatorStrategy(this.matchedLocatorStrategy);
        model.setMatchedLocatorValue(this.matchedLocatorValue);
        model.setDurationMs(this.durationMs);
        model.setErrorMessage(this.errorMessage);
        model.setDiagnostic(this.diagnostic);

        if (this.errorCategory != null || this.diagnosticCode != null || this.expectedValue != null || this.actualValue != null || this.comparisonMode != null) {
            if (model.getFailureDetails() == null) {
                model.setFailureDetails(new StepFailureDetails());
            }
            model.getFailureDetails().setErrorCategory(this.errorCategory);
            model.getFailureDetails().setDiagnosticCode(this.diagnosticCode);
            model.getFailureDetails().setExpectedValue(this.expectedValue);
            model.getFailureDetails().setActualValue(this.actualValue);
            model.getFailureDetails().setComparisonMode(this.comparisonMode);
        }

        try {
            if (this.locatorAttempts != null && org.hibernate.Hibernate.isInitialized(this.locatorAttempts) && !this.locatorAttempts.isEmpty()) {
                if (model.getFailureDetails() == null) {
                    model.setFailureDetails(new StepFailureDetails());
                }
                List<LocatorAttempt> attempts = this.locatorAttempts.stream()
                        .map(StepLocatorAttemptEntity::toModel)
                        .collect(Collectors.toList());
                model.getFailureDetails().setLocatorAttempts(attempts);
                model.getFailureDetails().setAttemptedLocatorCount(attempts.size());
            }
        } catch (Exception ignored) {
            // Prevent LazyInitializationException if Hibernate session is closed
        }

        return model;
    }

    public List<StepLocatorAttemptEntity> getLocatorAttempts() {
        return locatorAttempts;
    }

    public void setLocatorAttempts(List<StepLocatorAttemptEntity> locatorAttempts) {
        this.locatorAttempts = locatorAttempts;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public ExecutionEntity getExecution() {
        return execution;
    }

    public void setExecution(ExecutionEntity execution) {
        this.execution = execution;
    }

    public String getStepId() {
        return stepId;
    }

    public void setStepId(String stepId) {
        this.stepId = stepId;
    }

    public int getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(int stepIndex) {
        this.stepIndex = stepIndex;
    }

    public String getStepName() {
        return stepName;
    }

    public void setStepName(String stepName) {
        this.stepName = stepName;
    }

    public ActionType getAction() {
        return action;
    }

    public void setAction(ActionType action) {
        this.action = action;
    }

    public StepExecutionStatus getStatus() {
        return status;
    }

    public void setStatus(StepExecutionStatus status) {
        this.status = status;
    }

    public String getResolvedObjectId() {
        return resolvedObjectId;
    }

    public void setResolvedObjectId(String resolvedObjectId) {
        this.resolvedObjectId = resolvedObjectId;
    }

    public String getResolvedObjectName() {
        return resolvedObjectName;
    }

    public void setResolvedObjectName(String resolvedObjectName) {
        this.resolvedObjectName = resolvedObjectName;
    }

    public LocatorStrategy getMatchedLocatorStrategy() {
        return matchedLocatorStrategy;
    }

    public void setMatchedLocatorStrategy(LocatorStrategy matchedLocatorStrategy) {
        this.matchedLocatorStrategy = matchedLocatorStrategy;
    }

    public String getMatchedLocatorValue() {
        return matchedLocatorValue;
    }

    public void setMatchedLocatorValue(String matchedLocatorValue) {
        this.matchedLocatorValue = matchedLocatorValue;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public void setDurationMs(long durationMs) {
        this.durationMs = durationMs;
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }

    public String getDiagnostic() {
        return diagnostic;
    }

    public void setDiagnostic(String diagnostic) {
        this.diagnostic = diagnostic;
    }

    public long getClaimGeneration() {
        return claimGeneration;
    }

    public void setClaimGeneration(long claimGeneration) {
        this.claimGeneration = claimGeneration;
    }

    public int getDataIterationIndex() {
        return dataIterationIndex;
    }

    public void setDataIterationIndex(int dataIterationIndex) {
        this.dataIterationIndex = dataIterationIndex;
    }

    public String getErrorCategory() {
        return errorCategory;
    }

    public void setErrorCategory(String errorCategory) {
        this.errorCategory = errorCategory;
    }

    public String getDiagnosticCode() {
        return diagnosticCode;
    }

    public void setDiagnosticCode(String diagnosticCode) {
        this.diagnosticCode = diagnosticCode;
    }

    public String getExpectedValue() {
        return expectedValue;
    }

    public void setExpectedValue(String expectedValue) {
        this.expectedValue = expectedValue;
    }

    public String getActualValue() {
        return actualValue;
    }

    public void setActualValue(String actualValue) {
        this.actualValue = actualValue;
    }

    public String getComparisonMode() {
        return comparisonMode;
    }

    public void setComparisonMode(String comparisonMode) {
        this.comparisonMode = comparisonMode;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        StepExecutionResultEntity that = (StepExecutionResultEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
