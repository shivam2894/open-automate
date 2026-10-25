package com.openautomate.model.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Normalized tabular representation of a parsed dataset across all 8 supported formats.
 */
public class TabularDataset {

    private String format;
    private String sourceFilePath;
    private String sha256;
    private List<String> columns = new ArrayList<>();
    private List<Map<String, String>> rows = new ArrayList<>();
    private Map<String, Object> formatMetadata = new LinkedHashMap<>();

    public TabularDataset() {
    }

    public TabularDataset(String format, String sha256, List<String> columns, List<Map<String, String>> rows) {
        this.format = format;
        this.sha256 = sha256;
        if (columns != null) {
            this.columns = new ArrayList<>(columns);
        }
        if (rows != null) {
            this.rows = new ArrayList<>(rows);
        }
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public String getSourceFilePath() {
        return sourceFilePath;
    }

    public void setSourceFilePath(String sourceFilePath) {
        this.sourceFilePath = sourceFilePath;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns != null ? new ArrayList<>(columns) : new ArrayList<>();
    }

    public List<Map<String, String>> getRows() {
        return rows;
    }

    public void setRows(List<Map<String, String>> rows) {
        this.rows = rows != null ? new ArrayList<>(rows) : new ArrayList<>();
    }

    public Map<String, Object> getFormatMetadata() {
        return formatMetadata;
    }

    public void setFormatMetadata(Map<String, Object> formatMetadata) {
        this.formatMetadata = formatMetadata != null ? new LinkedHashMap<>(formatMetadata) : new LinkedHashMap<>();
    }
}
