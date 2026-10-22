package com.openautomate.dto.git;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class GitDiffEntryDto {

    private String relativePath;
    private String oldPath;
    private String changeType; // ADD, MODIFY, DELETE, RENAME
    private String patchDiff;
    private String oldContent;
    private String newContent;

    public GitDiffEntryDto() {
    }

    public GitDiffEntryDto(String relativePath, String oldPath, String changeType,
                           String patchDiff, String oldContent, String newContent) {
        this.relativePath = relativePath;
        this.oldPath = oldPath;
        this.changeType = changeType;
        this.patchDiff = patchDiff;
        this.oldContent = oldContent;
        this.newContent = newContent;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public String getOldPath() {
        return oldPath;
    }

    public void setOldPath(String oldPath) {
        this.oldPath = oldPath;
    }

    public String getChangeType() {
        return changeType;
    }

    public void setChangeType(String changeType) {
        this.changeType = changeType;
    }

    public String getPatchDiff() {
        return patchDiff;
    }

    public void setPatchDiff(String patchDiff) {
        this.patchDiff = patchDiff;
    }

    public String getOldContent() {
        return oldContent;
    }

    public void setOldContent(String oldContent) {
        this.oldContent = oldContent;
    }

    public String getNewContent() {
        return newContent;
    }

    public void setNewContent(String newContent) {
        this.newContent = newContent;
    }
}
