package com.openautomate.repository.entity;

import com.openautomate.model.suite.TestCaseExecutionSummary;
import com.openautomate.model.suite.TestCaseExecutionSummaryStatus;
import jakarta.persistence.*;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "suite_test_case_executions")
public class SuiteTestCaseExecutionEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "suite_execution_id", nullable = false)
    private SuiteExecutionEntity suiteExecution;

    @Column(name = "project_id", length = 64, nullable = false)
    private String projectId;

    @Column(name = "run_order", nullable = false)
    private int runOrder;

    @Column(name = "test_case_id", length = 64, nullable = false)
    private String testCaseId;

    @Column(name = "test_case_name", length = 255, nullable = false)
    private String testCaseName;

    @Column(name = "execution_id", length = 64)
    private String executionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", length = 32, nullable = false)
    private TestCaseExecutionSummaryStatus status;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    @Column(name = "iteration_index", nullable = false)
    private int iterationIndex = 1;

    @Column(name = "total_iterations", nullable = false)
    private int totalIterations = 1;

    @Column(name = "iteration_data_summary", columnDefinition = "TEXT")
    private String iterationDataSummary;

    @Column(name = "dataset_id", length = 64)
    private String datasetId;

    @Column(name = "dataset_snapshot_id", length = 64)
    private String datasetSnapshotId;

    @Column(name = "mapping_id", length = 64)
    private String mappingId;

    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "resolved_mapping", columnDefinition = "jsonb")
    private String resolvedMapping;

    public SuiteTestCaseExecutionEntity() {
    }

    public static SuiteTestCaseExecutionEntity fromModel(TestCaseExecutionSummary model, SuiteExecutionEntity parent) {
        if (model == null) return null;
        SuiteTestCaseExecutionEntity entity = new SuiteTestCaseExecutionEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setSuiteExecution(parent);
        if (parent != null && parent.getProject() != null) {
            entity.setProjectId(parent.getProject().getId());
        }
        entity.setRunOrder(model.getOrder());
        entity.setTestCaseId(model.getTestCaseId());
        entity.setTestCaseName(model.getTestCaseName());
        entity.setExecutionId(model.getExecutionId());
        entity.setStatus(model.getStatus());
        entity.setDurationMs(model.getDurationMs());
        entity.setErrorMessage(model.getErrorMessage());
        entity.setIterationIndex(model.getIterationIndex() != null && model.getIterationIndex() > 0 ? model.getIterationIndex() : 1);
        entity.setTotalIterations(model.getTotalIterations() != null && model.getTotalIterations() > 0 ? model.getTotalIterations() : 1);
        entity.setIterationDataSummary(model.getIterationDataSummary());
        entity.setDatasetId(model.getDatasetId());
        entity.setDatasetSnapshotId(model.getDatasetSnapshotId());
        entity.setMappingId(model.getMappingId());
        entity.setResolvedMapping(model.getResolvedMapping());
        return entity;
    }

    public TestCaseExecutionSummary toModel() {
        TestCaseExecutionSummary model = new TestCaseExecutionSummary();
        model.setOrder(this.runOrder);
        model.setTestCaseId(this.testCaseId);
        model.setTestCaseName(this.testCaseName);
        model.setExecutionId(this.executionId);
        model.setStatus(this.status);
        model.setDurationMs(this.durationMs);
        model.setErrorMessage(this.errorMessage);
        model.setIterationIndex(this.iterationIndex);
        model.setTotalIterations(this.totalIterations);
        model.setIterationDataSummary(this.iterationDataSummary);
        model.setDatasetId(this.datasetId);
        model.setDatasetSnapshotId(this.datasetSnapshotId);
        model.setMappingId(this.mappingId);
        model.setResolvedMapping(this.resolvedMapping);
        return model;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public SuiteExecutionEntity getSuiteExecution() {
        return suiteExecution;
    }

    public void setSuiteExecution(SuiteExecutionEntity suiteExecution) {
        this.suiteExecution = suiteExecution;
        if (this.projectId == null && suiteExecution != null && suiteExecution.getProject() != null) {
            this.projectId = suiteExecution.getProject().getId();
        }
    }

    public String getProjectId() {
        return projectId;
    }

    public void setProjectId(String projectId) {
        this.projectId = projectId;
    }

    @PrePersist
    @PreUpdate
    private void syncProjectIdFromParent() {
        if (this.projectId == null && this.suiteExecution != null && this.suiteExecution.getProject() != null) {
            this.projectId = this.suiteExecution.getProject().getId();
        }
    }

    public int getRunOrder() {
        return runOrder;
    }

    public void setRunOrder(int runOrder) {
        this.runOrder = runOrder;
    }

    public String getTestCaseId() {
        return testCaseId;
    }

    public void setTestCaseId(String testCaseId) {
        this.testCaseId = testCaseId;
    }

    public String getTestCaseName() {
        return testCaseName;
    }

    public void setTestCaseName(String testCaseName) {
        this.testCaseName = testCaseName;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public TestCaseExecutionSummaryStatus getStatus() {
        return status;
    }

    public void setStatus(TestCaseExecutionSummaryStatus status) {
        this.status = status;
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

    public int getIterationIndex() {
        return iterationIndex;
    }

    public void setIterationIndex(int iterationIndex) {
        this.iterationIndex = iterationIndex;
    }

    public int getTotalIterations() {
        return totalIterations;
    }

    public void setTotalIterations(int totalIterations) {
        this.totalIterations = totalIterations;
    }

    public String getIterationDataSummary() {
        return iterationDataSummary;
    }

    public void setIterationDataSummary(String iterationDataSummary) {
        this.iterationDataSummary = iterationDataSummary;
    }

    public String getDatasetId() {
        return datasetId;
    }

    public void setDatasetId(String datasetId) {
        this.datasetId = datasetId;
    }

    public String getDatasetSnapshotId() {
        return datasetSnapshotId;
    }

    public void setDatasetSnapshotId(String datasetSnapshotId) {
        this.datasetSnapshotId = datasetSnapshotId;
    }

    public String getMappingId() {
        return mappingId;
    }

    public void setMappingId(String mappingId) {
        this.mappingId = mappingId;
    }

    public String getResolvedMapping() {
        return resolvedMapping;
    }

    public void setResolvedMapping(String resolvedMapping) {
        this.resolvedMapping = resolvedMapping;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        SuiteTestCaseExecutionEntity that = (SuiteTestCaseExecutionEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
