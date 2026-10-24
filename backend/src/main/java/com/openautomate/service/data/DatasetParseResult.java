package com.openautomate.service.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class DatasetParseResult {

    private final String format;
    private final String filePath;
    private final String sha256;
    private final int totalRows;
    private final List<String> columns;
    private final List<Map<String, String>> rows;

    public DatasetParseResult(String format, String filePath, String sha256, int totalRows, List<String> columns, List<Map<String, String>> rows) {
        this.format = format;
        this.filePath = filePath;
        this.sha256 = sha256;
        this.totalRows = totalRows;
        this.columns = columns != null ? columns : new ArrayList<>();
        this.rows = rows != null ? rows : new ArrayList<>();
    }

    public String getFormat() {
        return format;
    }

    public String getFilePath() {
        return filePath;
    }

    public String getSha256() {
        return sha256;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public List<String> getColumns() {
        return columns;
    }

    public List<Map<String, String>> getRows() {
        return rows;
    }

    public com.openautomate.model.data.DataProviderType getType() {
        try {
            return format != null ? com.openautomate.model.data.DataProviderType.valueOf(format.toUpperCase(java.util.Locale.ROOT)) : null;
        } catch (Exception e) {
            return null;
        }
    }
}
