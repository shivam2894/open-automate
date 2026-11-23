package com.openautomate.model.data;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Configuration for binding managed datasets and mapping profiles to test cases or suite links.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DataProviderConfig {

    public enum IterationFailurePolicy {
        CONTINUE_ON_FAILURE,
        STOP_ON_FAILURE
    }

    private String datasetId;
    private String mappingId;
    private Map<String, String> mappingOverrides = new LinkedHashMap<>();
    private IterationFailurePolicy iterationFailurePolicy = IterationFailurePolicy.CONTINUE_ON_FAILURE;
    private Integer maxIterations;

    public DataProviderConfig() {
    }

    public DataProviderConfig(String datasetId) {
        this.datasetId = datasetId;
    }

    public DataProviderConfig(String datasetId, String mappingId) {
        this.datasetId = datasetId;
        this.mappingId = mappingId;
    }

    public DataProviderConfig(String datasetId, String mappingId, Map<String, String> mappingOverrides) {
        this.datasetId = datasetId;
        this.mappingId = mappingId;
        if (mappingOverrides != null) {
            this.mappingOverrides = new LinkedHashMap<>(mappingOverrides);
        }
    }

    public String getDatasetId() {
        return datasetId;
    }

    public void setDatasetId(String datasetId) {
        this.datasetId = datasetId;
    }

    public String getMappingId() {
        return mappingId;
    }

    public void setMappingId(String mappingId) {
        this.mappingId = mappingId;
    }

    public Map<String, String> getMappingOverrides() {
        return mappingOverrides;
    }

    public void setMappingOverrides(Map<String, String> mappingOverrides) {
        this.mappingOverrides = mappingOverrides != null ? new LinkedHashMap<>(mappingOverrides) : new LinkedHashMap<>();
    }

    public IterationFailurePolicy getIterationFailurePolicy() {
        return iterationFailurePolicy != null ? iterationFailurePolicy : IterationFailurePolicy.CONTINUE_ON_FAILURE;
    }

    public void setIterationFailurePolicy(IterationFailurePolicy iterationFailurePolicy) {
        this.iterationFailurePolicy = iterationFailurePolicy != null ? iterationFailurePolicy : IterationFailurePolicy.CONTINUE_ON_FAILURE;
    }

    public Integer getMaxIterations() {
        return maxIterations;
    }

    public void setMaxIterations(Integer maxIterations) {
        this.maxIterations = maxIterations;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DataProviderConfig that = (DataProviderConfig) o;
        return Objects.equals(datasetId, that.datasetId) &&
                Objects.equals(mappingId, that.mappingId) &&
                Objects.equals(mappingOverrides, that.mappingOverrides);
    }

    @Override
    public int hashCode() {
        return Objects.hash(datasetId, mappingId, mappingOverrides);
    }

    @Override
    public String toString() {
        return "DataProviderConfig{" +
                "datasetId='" + datasetId + '\'' +
                ", mappingId='" + mappingId + '\'' +
                ", mappingOverrides=" + mappingOverrides +
                '}';
    }
}
