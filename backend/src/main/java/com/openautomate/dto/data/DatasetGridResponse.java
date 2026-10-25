package com.openautomate.dto.data;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DatasetGridResponse {

    private String id;
    private String name;
    private String format;
    private int version;
    private List<String> columns = new ArrayList<>();
    private List<Map<String, String>> rows = new ArrayList<>();
    private int totalRows;

    public DatasetGridResponse() {
    }

    public DatasetGridResponse(String id, String name, String format, int version,
                               List<String> columns, List<Map<String, String>> rows, int totalRows) {
        this.id = id;
        this.name = name;
        this.format = format;
        this.version = version;
        this.columns = columns != null ? columns : new ArrayList<>();
        this.rows = rows != null ? rows : new ArrayList<>();
        this.totalRows = totalRows;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public int getVersion() {
        return version;
    }

    public void setVersion(int version) {
        this.version = version;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns;
    }

    public List<Map<String, String>> getRows() {
        return rows;
    }

    public void setRows(List<Map<String, String>> rows) {
        this.rows = rows;
    }

    public int getTotalRows() {
        return totalRows;
    }

    public void setTotalRows(int totalRows) {
        this.totalRows = totalRows;
    }
}
