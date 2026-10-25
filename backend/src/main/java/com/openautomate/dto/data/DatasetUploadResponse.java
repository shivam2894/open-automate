package com.openautomate.dto.data;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class DatasetUploadResponse {

    private boolean valid;
    private String fileName;
    private String relativePath;
    private String format;
    private long sizeBytes;
    private int rowCount;
    private List<String> columns = new ArrayList<>();
    private String sha256;
    private List<Map<String, String>> previewRows = new ArrayList<>();
    private String errorMessage;

    public DatasetUploadResponse() {
    }

    public DatasetUploadResponse(String relativePath, String fileName, String format,
                                 long sizeBytes, int rowCount, List<String> columns,
                                 String sha256, boolean valid, String errorMessage,
                                 List<Map<String, String>> previewRows) {
        this.relativePath = relativePath;
        this.fileName = fileName;
        this.format = format;
        this.sizeBytes = sizeBytes;
        this.rowCount = rowCount;
        this.columns = columns != null ? columns : new ArrayList<>();
        this.sha256 = sha256;
        this.valid = valid;
        this.errorMessage = errorMessage;
        this.previewRows = previewRows != null ? previewRows : new ArrayList<>();
    }

    public static DatasetUploadResponse success(String fileName, String relativePath, String format,
                                                long sizeBytes, int rowCount, List<String> columns,
                                                String sha256, List<Map<String, String>> previewRows) {
        DatasetUploadResponse response = new DatasetUploadResponse();
        response.setValid(true);
        response.setFileName(fileName);
        response.setRelativePath(relativePath);
        response.setFormat(format);
        response.setSizeBytes(sizeBytes);
        response.setRowCount(rowCount);
        response.setColumns(columns != null ? columns : new ArrayList<>());
        response.setSha256(sha256);
        response.setPreviewRows(previewRows != null ? previewRows : new ArrayList<>());
        return response;
    }

    public static DatasetUploadResponse failure(String fileName, String relativePath, String format, String errorMessage) {
        DatasetUploadResponse response = new DatasetUploadResponse();
        response.setValid(false);
        response.setFileName(fileName);
        response.setRelativePath(relativePath);
        response.setFormat(format);
        response.setErrorMessage(errorMessage);
        return response;
    }

    public boolean isValid() {
        return valid;
    }

    public void setValid(boolean valid) {
        this.valid = valid;
    }

    public String getFileName() {
        return fileName;
    }

    public void setFileName(String fileName) {
        this.fileName = fileName;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getFormat() {
        return format;
    }

    public void setFormat(String format) {
        this.format = format;
    }

    public long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(long sizeBytes) {
        this.sizeBytes = sizeBytes;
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

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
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
