package com.openautomate.repository.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "dataset_execution_snapshots")
public class DatasetExecutionSnapshotEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @Column(name = "execution_id", length = 64)
    private String executionId;

    @Column(name = "dataset_id", length = 64)
    private String datasetId;

    @Column(name = "iteration_index", nullable = false)
    private int iterationIndex = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "row_data_json", columnDefinition = "jsonb", nullable = false)
    private String rowDataJson = "{}";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "suite_execution_id", length = 64)
    private String suiteExecutionId;

    @Column(name = "dataset_name", length = 255)
    private String datasetName;

    @Column(name = "dataset_version", nullable = false)
    private int datasetVersion = 1;

    @Column(name = "dataset_sha256", length = 64)
    private String datasetSha256;

    @Column(name = "format", length = 32)
    private String format;

    @Column(name = "row_count", nullable = false)
    private int rowCount = 0;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "columns", columnDefinition = "jsonb", nullable = false)
    private String columns = "[]";

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "normalized_rows", columnDefinition = "jsonb", nullable = false)
    private String normalizedRows = "[]";

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt = Instant.now();

    public DatasetExecutionSnapshotEntity() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSuiteExecutionId() {
        return suiteExecutionId;
    }

    public void setSuiteExecutionId(String suiteExecutionId) {
        this.suiteExecutionId = suiteExecutionId;
    }

    public String getDatasetId() {
        return datasetId;
    }

    public void setDatasetId(String datasetId) {
        this.datasetId = datasetId;
    }

    public String getDatasetName() {
        return datasetName;
    }

    public void setDatasetName(String datasetName) {
        this.datasetName = datasetName;
    }

    public int getDatasetVersion() {
        return datasetVersion;
    }

    public void setDatasetVersion(int datasetVersion) {
        this.datasetVersion = datasetVersion;
    }

    public String getDatasetSha256() {
        return datasetSha256;
    }

    public void setDatasetSha256(String datasetSha256) {
        this.datasetSha256 = datasetSha256;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public int getRowCount() {
        return rowCount;
    }

    public void setRowCount(int rowCount) {
        this.rowCount = rowCount;
    }

    public String getColumns() {
        return columns;
    }

    public void setColumns(String columns) {
        this.columns = columns;
    }

    public String getNormalizedRows() {
        return normalizedRows;
    }

    public void setNormalizedRows(String normalizedRows) {
        this.normalizedRows = normalizedRows;
    }

    public Instant getCapturedAt() {
        return capturedAt;
    }

    public void setCapturedAt(Instant capturedAt) {
        this.capturedAt = capturedAt;
    }

    public String getExecutionId() {
        return executionId;
    }

    public void setExecutionId(String executionId) {
        this.executionId = executionId;
    }

    public int getIterationIndex() {
        return iterationIndex;
    }

    public void setIterationIndex(int iterationIndex) {
        this.iterationIndex = iterationIndex;
    }

    public String getRowDataJson() {
        return rowDataJson;
    }

    public void setRowDataJson(String rowDataJson) {
        this.rowDataJson = rowDataJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
