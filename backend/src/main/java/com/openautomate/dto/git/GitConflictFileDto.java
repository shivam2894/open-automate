package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitConflictFileDto {

    private String relativePath;
    private String conflictType;
    private String localContent;
    private String remoteContent;
    private boolean resolved;

    public GitConflictFileDto() {
    }

    public GitConflictFileDto(String relativePath, String conflictType, String localContent, String remoteContent, boolean resolved) {
        this.relativePath = relativePath;
        this.conflictType = conflictType;
        this.localContent = localContent;
        this.remoteContent = remoteContent;
        this.resolved = resolved;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getConflictType() {
        return conflictType;
    }

    public void setConflictType(String conflictType) {
        this.conflictType = conflictType;
    }

    public String getLocalContent() {
        return localContent;
    }

    public void setLocalContent(String localContent) {
        this.localContent = localContent;
    }

    public String getRemoteContent() {
        return remoteContent;
    }

    public void setRemoteContent(String remoteContent) {
        this.remoteContent = remoteContent;
    }

    public boolean isResolved() {
        return resolved;
    }

    public void setResolved(boolean resolved) {
        this.resolved = resolved;
    }
}
