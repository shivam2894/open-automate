package com.openautomate.model.data;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Configuration for binding external CSV/JSON datasets to test cases or suite links.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DataProviderConfig {

    private DataProviderType type = DataProviderType.CSV;
    private String file;
    private Map<String, String> mapping = new LinkedHashMap<>();

    public DataProviderConfig() {
    }

    public DataProviderConfig(DataProviderType type, String file) {
        this.type = type;
        this.file = file;
    }

    public DataProviderConfig(DataProviderType type, String file, Map<String, String> mapping) {
        this.type = type;
        this.file = file;
        if (mapping != null) {
            this.mapping = new LinkedHashMap<>(mapping);
        }
    }

    public DataProviderType getType() {
        return type;
    }

    public void setType(DataProviderType type) {
        this.type = type;
    }

    public String getFile() {
        return file;
    }

    public void setFile(String file) {
        this.file = file;
    }

    public Map<String, String> getMapping() {
        return mapping;
    }

    public void setMapping(Map<String, String> mapping) {
        this.mapping = mapping != null ? new LinkedHashMap<>(mapping) : new LinkedHashMap<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DataProviderConfig that = (DataProviderConfig) o;
        return type == that.type &&
                Objects.equals(file, that.file) &&
                Objects.equals(mapping, that.mapping);
    }

    @Override
    public int hashCode() {
        return Objects.hash(type, file, mapping);
    }

    @Override
    public String toString() {
        return "DataProviderConfig{" +
                "type=" + type +
                ", file='" + file + '\'' +
                ", mapping=" + mapping +
                '}';
    }
}
