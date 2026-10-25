package com.openautomate.dto.data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SaveDatasetEditsRequest {

    private int expectedVersion;
    private List<String> columns = new ArrayList<>();
    private List<Map<String, String>> rows = new ArrayList<>();

    public SaveDatasetEditsRequest() {
    }

    public SaveDatasetEditsRequest(int expectedVersion, List<Map<String, String>> rows) {
        this(expectedVersion, null, rows);
    }

    public SaveDatasetEditsRequest(int expectedVersion, List<String> columns, List<Map<String, String>> rows) {
        this.expectedVersion = expectedVersion;
        if (columns != null) {
            this.columns = new ArrayList<>(columns);
        }
        if (rows != null) {
            this.rows = new ArrayList<>(rows);
        }
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns != null ? new ArrayList<>(columns) : new ArrayList<>();
    }

    public int getExpectedVersion() {
        return expectedVersion;
    }

    public void setExpectedVersion(int expectedVersion) {
        this.expectedVersion = expectedVersion;
    }

    public List<Map<String, String>> getRows() {
        return rows;
    }

    public void setRows(List<Map<String, String>> rows) {
        this.rows = rows != null ? new ArrayList<>(rows) : new ArrayList<>();
    }
}
