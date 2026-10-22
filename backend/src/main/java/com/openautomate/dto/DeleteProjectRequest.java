package com.openautomate.dto;

public class DeleteProjectRequest {

    /**
     * false: Option A - Remove from OpenAutomate (unregister only, preserve files on disk).
     * true:  Option B - Delete Project from Disk (permanently delete files and directory).
     */
    private boolean deleteFromDisk = false;

    /**
     * If true, push local commits to remote/upstream before deleting directory.
     */
    private boolean pushBeforeDelete = false;

    /**
     * Explicit confirmation that uncommitted working tree changes will be permanently lost.
     */
    private boolean confirmDeleteUncommitted = false;

    /**
     * Explicit confirmation that unpushed commits (or unverified push state) will be lost.
     */
    private boolean confirmDeleteUnpushed = false;

    private String remote;
    private String branch;
    private String username;
    private String token;

    public DeleteProjectRequest() {
    }

    public DeleteProjectRequest(boolean deleteFromDisk) {
        this.deleteFromDisk = deleteFromDisk;
    }

    public boolean isDeleteFromDisk() {
        return deleteFromDisk;
    }

    public void setDeleteFromDisk(boolean deleteFromDisk) {
        this.deleteFromDisk = deleteFromDisk;
    }

    public boolean isPushBeforeDelete() {
        return pushBeforeDelete;
    }

    public void setPushBeforeDelete(boolean pushBeforeDelete) {
        this.pushBeforeDelete = pushBeforeDelete;
    }

    public boolean isConfirmDeleteUncommitted() {
        return confirmDeleteUncommitted;
    }

    public void setConfirmDeleteUncommitted(boolean confirmDeleteUncommitted) {
        this.confirmDeleteUncommitted = confirmDeleteUncommitted;
    }

    public boolean isConfirmDeleteUnpushed() {
        return confirmDeleteUnpushed;
    }

    public void setConfirmDeleteUnpushed(boolean confirmDeleteUnpushed) {
        this.confirmDeleteUnpushed = confirmDeleteUnpushed;
    }

    public String getRemote() {
        return remote;
    }

    public void setRemote(String remote) {
        this.remote = remote;
    }

    public String getBranch() {
        return branch;
    }

    public void setBranch(String branch) {
        this.branch = branch;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getToken() {
        return token;
    }

    public void setToken(String token) {
        this.token = token;
    }
}
