package com.openautomate.dto.data;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DatasetPreviewResponse {

    private boolean valid;
    private String format;
    private String filePath;
    private String sha256;
    private int rowCount;
    private List<String> columns = new ArrayList<>();
    private List<Map<String, String>> previewRows = new ArrayList<>();
    private String errorMessage;

    public DatasetPreviewResponse() {
    }

    public static DatasetPreviewResponse success(String format, String filePath, String sha256, int rowCount, List<String> columns, List<Map<String, String>> previewRows) {
        DatasetPreviewResponse response = new DatasetPreviewResponse();
        response.setValid(true);
        response.setFormat(format);
        response.setFilePath(filePath);
        response.setSha256(sha256);
        response.setRowCount(rowCount);
        response.setColumns(columns != null ? columns : new ArrayList<>());
        response.setPreviewRows(previewRows != null ? previewRows : new ArrayList<>());
        return response;
    }

    public static DatasetPreviewResponse failure(String format, String filePath, String errorMessage) {
        DatasetPreviewResponse response = new DatasetPreviewResponse();
        response.setValid(false);
        response.setFormat(format);
        response.setFilePath(filePath);
        response.setErrorMessage(errorMessage);
        return response;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public String getFilePath() {
        return filePath;
    }

    public void setFilePath(String filePath) {
        this.filePath = filePath;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public int getRowCount() {
        return rowCount;
    }

    public void setRowCount(int rowCount) {
        this.rowCount = rowCount;
    }

    public List<String> getColumns() {
        return columns;
    }

    public void setColumns(List<String> columns) {
        this.columns = columns != null ? columns : new ArrayList<>();
    }

    public List<Map<String, String>> getPreviewRows() {
        return previewRows;
    }

    public void setPreviewRows(List<Map<String, String>> previewRows) {
        this.previewRows = previewRows != null ? previewRows : new ArrayList<>();
    }

    public String getErrorMessage() {
        return errorMessage;
    }

    public void setErrorMessage(String errorMessage) {
        this.errorMessage = errorMessage;
    }
}
