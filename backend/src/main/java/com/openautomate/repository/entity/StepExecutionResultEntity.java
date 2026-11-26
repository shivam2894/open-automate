package com.openautomate.repository.entity;

import com.openautomate.model.ActionType;
import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.LocatorAttempt;
import com.openautomate.model.execution.StepExecutionResult;
import com.openautomate.model.execution.StepExecutionStatus;
import com.openautomate.model.execution.StepFailureDetails;
import com.openautomate.model.flow.NodeType;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

@Entity
@Table(name = "step_execution_results", uniqueConstraints = {
        @UniqueConstraint(name = "uq_invocation_exec_seq", columnNames = {
                "execution_id", "claim_generation", "data_iteration_index", "execution_seq"
        })
})
public class StepExecutionResultEntity {

    @Id
    @Column(name = "invocation_id", length = 64, nullable = false)
    private String invocationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "execution_id", nullable = false)
    private ExecutionEntity execution;

    @Column(name = "authored_node_id", length = 64)
    private String authoredNodeId;

    @Column(name = "parent_invocation_id", length = 64)
    private String parentInvocationId;

    @Column(name = "component_id", length = 64)
    private String componentId;

    @Column(name = "execution_path", length = 512)
    private String executionPath;

    @Column(name = "depth", nullable = false)
    private int depth = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "node_type", length = 32, nullable = false)
    private NodeType nodeType = NodeType.ACTION;

    @Column(name = "branch_key", length = 64)
    private String branchKey;

    @Column(name = "loop_iteration")
    private Integer loopIteration;

    @Column(name = "attempt_number")
    private Integer attemptNumber;

    @Column(name = "execution_seq", nullable = false)
    private int executionSeq;

    @Column(name = "step_id", length = 64)
    private String stepId;

    @Column(name = "step_index", nullable = false)
    private int stepIndex;

    @Column(name = "step_name", length = 255, nullable = false)
    private String stepName;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", length = 64)
    private ActionType action;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private StepExecutionStatus status;

    @Column(name = "skip_reason", length = 64)
    private String skipReason;

    @Column(name = "condition_outcome")
    private Boolean conditionOutcome;

    @Column(name = "condition_summary", columnDefinition = "TEXT")
    private String conditionSummary;

    @Column(name = "claim_generation", nullable = false)
    private long claimGeneration = 1L;

    @Column(name = "data_iteration_index", nullable = false)
    private int dataIterationIndex = 1;

    @Column(name = "invocation_revision", nullable = false)
    private long invocationRevision = 1L;

    @Column(name = "last_event_id", length = 64)
    private String lastEventId;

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

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "diagnostic", columnDefinition = "TEXT")
    private String diagnostic;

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

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    @OneToMany(mappedBy = "stepResult", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @OrderBy("priority ASC")
    private List<StepLocatorAttemptEntity> locatorAttempts = new ArrayList<>();

    public StepExecutionResultEntity() {
    }

    public static StepExecutionResultEntity fromModel(StepExecutionResult model, ExecutionEntity parent) {
        if (model == null) return null;
        StepExecutionResultEntity entity = new StepExecutionResultEntity();
        String invId = model.getInvocationId() != null && !model.getInvocationId().isBlank()
                ? model.getInvocationId()
                : UUID.randomUUID().toString();
        entity.setInvocationId(invId);
        entity.setExecution(parent);
        entity.setAuthoredNodeId(model.getAuthoredNodeId() != null ? model.getAuthoredNodeId() : model.getStepId());
        entity.setParentInvocationId(model.getParentInvocationId());
        entity.setComponentId(model.getComponentId());
        entity.setExecutionPath(model.getExecutionPath());
        entity.setDepth(model.getDepth());
        entity.setNodeType(model.getNodeType() != null ? model.getNodeType() : NodeType.ACTION);
        entity.setBranchKey(model.getBranchKey());
        entity.setLoopIteration(model.getLoopIteration());
        entity.setAttemptNumber(model.getAttemptNumber());
        int seq = model.getExecutionSeq() > 0 ? model.getExecutionSeq() : model.getStepIndex();
        entity.setExecutionSeq(seq);
        entity.setStepId(model.getStepId() != null ? model.getStepId() : entity.getAuthoredNodeId());
        entity.setStepIndex(model.getStepIndex() > 0 ? model.getStepIndex() : seq);
        entity.setStepName(model.getStepName() != null ? model.getStepName() : ("Step " + seq));
        entity.setAction(model.getAction());
        entity.setStatus(model.getStatus());
        entity.setSkipReason(model.getSkipReason());
        entity.setConditionOutcome(model.getConditionOutcome());
        entity.setConditionSummary(model.getConditionSummary());
        entity.setClaimGeneration(model.getClaimGeneration() > 0 ? model.getClaimGeneration() : (parent != null ? parent.getClaimGeneration() : 1L));
        entity.setDataIterationIndex(model.getDataIterationIndex() > 0 ? model.getDataIterationIndex() : 1);
        entity.setInvocationRevision(Math.max(1L, model.getInvocationRevision()));
        entity.setLastEventId(model.getEventId());
        entity.setResolvedObjectId(model.getResolvedObjectId());
        entity.setResolvedObjectName(model.getResolvedObjectName());
        entity.setMatchedLocatorStrategy(model.getMatchedLocatorStrategy());
        entity.setMatchedLocatorValue(model.getMatchedLocatorValue());
        entity.setDurationMs(model.getDurationMs());
        entity.setErrorCode(model.getErrorCode());
        entity.setErrorMessage(model.getErrorMessage());
        entity.setDiagnostic(model.getDiagnostic());

        if (model.getFailureDetails() != null) {
            entity.setErrorCategory(model.getFailureDetails().getErrorCategory());
            entity.setDiagnosticCode(model.getFailureDetails().getDiagnosticCode());
            entity.setExpectedValue(model.getFailureDetails().getExpectedValue());
            entity.setActualValue(model.getFailureDetails().getActualValue());
            entity.setComparisonMode(model.getFailureDetails().getComparisonMode());

            if (model.getFailureDetails().getLocatorAttempts() != null) {
                for (LocatorAttempt attempt : model.getFailureDetails().getLocatorAttempts()) {
                    StepLocatorAttemptEntity attEntity = StepLocatorAttemptEntity.fromModel(attempt, entity);
                    if (attEntity != null) {
                        entity.getLocatorAttempts().add(attEntity);
                    }
                }
            }
        }
        return entity;
    }

    public StepExecutionResult toModel() {
        StepExecutionResult model = new StepExecutionResult();
        model.setInvocationId(this.invocationId);
        model.setAuthoredNodeId(this.authoredNodeId);
        model.setParentInvocationId(this.parentInvocationId);
        model.setComponentId(this.componentId);
        model.setExecutionPath(this.executionPath);
        model.setDepth(this.depth);
        model.setNodeType(this.nodeType);
        model.setBranchKey(this.branchKey);
        model.setLoopIteration(this.loopIteration);
        model.setAttemptNumber(this.attemptNumber);
        model.setExecutionSeq(this.executionSeq);
        model.setStepId(this.stepId != null ? this.stepId : this.authoredNodeId);
        model.setStepIndex(this.stepIndex);
        model.setStepName(this.stepName);
        model.setAction(this.action);
        model.setStatus(this.status);
        model.setSkipReason(this.skipReason);
        model.setConditionOutcome(this.conditionOutcome);
        model.setConditionSummary(this.conditionSummary);
        model.setClaimGeneration(this.claimGeneration);
        model.setDataIterationIndex(this.dataIterationIndex);
        model.setInvocationRevision(this.invocationRevision);
        model.setEventId(this.lastEventId);
        model.setResolvedObjectId(this.resolvedObjectId);
        model.setResolvedObjectName(this.resolvedObjectName);
        model.setMatchedLocatorStrategy(this.matchedLocatorStrategy);
        model.setMatchedLocatorValue(this.matchedLocatorValue);
        model.setDurationMs(this.durationMs);
        model.setErrorCode(this.errorCode);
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
        }
        return model;
    }

    public String getInvocationId() {
        return invocationId;
    }

    public void setInvocationId(String invocationId) {
        this.invocationId = invocationId;
    }

    public String getId() {
        return invocationId;
    }

    public void setId(String id) {
        this.invocationId = id;
    }

    public ExecutionEntity getExecution() {
        return execution;
    }

    public void setExecution(ExecutionEntity execution) {
        this.execution = execution;
    }

    public String getAuthoredNodeId() {
        return authoredNodeId;
    }

    public void setAuthoredNodeId(String authoredNodeId) {
        this.authoredNodeId = authoredNodeId;
    }

    public String getParentInvocationId() {
        return parentInvocationId;
    }

    public void setParentInvocationId(String parentInvocationId) {
        this.parentInvocationId = parentInvocationId;
    }

    public String getComponentId() {
        return componentId;
    }

    public void setComponentId(String componentId) {
        this.componentId = componentId;
    }

    public String getExecutionPath() {
        return executionPath;
    }

    public void setExecutionPath(String executionPath) {
        this.executionPath = executionPath;
    }

    public int getDepth() {
        return depth;
    }

    public void setDepth(int depth) {
        this.depth = depth;
    }

    public NodeType getNodeType() {
        return nodeType;
    }

    public void setNodeType(NodeType nodeType) {
        this.nodeType = nodeType;
    }

    public String getBranchKey() {
        return branchKey;
    }

    public void setBranchKey(String branchKey) {
        this.branchKey = branchKey;
    }

    public Integer getLoopIteration() {
        return loopIteration;
    }

    public void setLoopIteration(Integer loopIteration) {
        this.loopIteration = loopIteration;
    }

    public Integer getAttemptNumber() {
        return attemptNumber;
    }

    public void setAttemptNumber(Integer attemptNumber) {
        this.attemptNumber = attemptNumber;
    }

    public int getExecutionSeq() {
        return executionSeq;
    }

    public void setExecutionSeq(int executionSeq) {
        this.executionSeq = executionSeq;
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

    public String getSkipReason() {
        return skipReason;
    }

    public void setSkipReason(String skipReason) {
        this.skipReason = skipReason;
    }

    public Boolean getConditionOutcome() {
        return conditionOutcome;
    }

    public void setConditionOutcome(Boolean conditionOutcome) {
        this.conditionOutcome = conditionOutcome;
    }

    public String getConditionSummary() {
        return conditionSummary;
    }

    public void setConditionSummary(String conditionSummary) {
        this.conditionSummary = conditionSummary;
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

    public long getInvocationRevision() {
        return invocationRevision;
    }

    public void setInvocationRevision(long invocationRevision) {
        this.invocationRevision = Math.max(1L, invocationRevision);
    }

    public String getLastEventId() {
        return lastEventId;
    }

    public void setLastEventId(String lastEventId) {
        this.lastEventId = lastEventId;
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

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public List<StepLocatorAttemptEntity> getLocatorAttempts() {
        return locatorAttempts;
    }

    public void setLocatorAttempts(List<StepLocatorAttemptEntity> locatorAttempts) {
        this.locatorAttempts = locatorAttempts;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof StepExecutionResultEntity that)) return false;
        return Objects.equals(invocationId, that.invocationId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(invocationId);
    }
}
