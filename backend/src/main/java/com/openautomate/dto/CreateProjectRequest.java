package com.openautomate.dto;

import com.openautomate.model.ProjectType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public class CreateProjectRequest {

    @NotBlank(message = "Project name is required")
    @Size(min = 1, max = 64, message = "Project name must be between 1 and 64 characters")
    @Pattern(
            regexp = "^[a-zA-Z0-9_-][a-zA-Z0-9_ -]{0,63}$",
            message = "Project name must contain only alphanumeric characters, underscores, hyphens, and spaces, and cannot start with a space"
    )
    private String name;

    @Size(max = 500, message = "Description cannot exceed 500 characters")
    private String description;

    @NotNull(message = "Project type is required")
    private ProjectType projectType = ProjectType.WEB;

    /**
     * Optional parent directory location. If omitted or blank, the default workspace location is used.
     */
    private String location;

    /**
     * Git setup option:
     * - INIT_LOCAL: Initialize local Git repo with default branch 'main' and initial commit (default).
     * - CONNECT_REMOTE: Initialize local Git repo, configure remote URL, optional initial push.
     * - DEFERRED: Defer Git initialization. Local .git is not created until explicitly requested.
     */
    private GitInitOption gitOption = GitInitOption.INIT_LOCAL;

    private String remoteUrl;
    private String remoteName = "origin";
    private String initialBranch = "main";
    private String syncUsername;
    private String syncToken;
    private boolean saveCredentials = false;

    public enum GitInitOption {
        INIT_LOCAL,
        CONNECT_REMOTE,
        DEFERRED
    }

    public CreateProjectRequest() {
    }

    public CreateProjectRequest(String name, String description, ProjectType projectType, String location) {
        this.name = name;
        this.description = description;
        this.projectType = projectType;
        this.location = location;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public ProjectType getProjectType() {
        return projectType;
    }

    public void setProjectType(ProjectType projectType) {
        this.projectType = projectType;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public GitInitOption getGitOption() {
        return gitOption != null ? gitOption : GitInitOption.INIT_LOCAL;
    }

    public void setGitOption(GitInitOption gitOption) {
        this.gitOption = gitOption;
    }

    public String getRemoteUrl() {
        return remoteUrl;
    }

    public void setRemoteUrl(String remoteUrl) {
        this.remoteUrl = remoteUrl;
    }

    public String getRemoteName() {
        return remoteName != null && !remoteName.isBlank() ? remoteName : "origin";
    }

    public void setRemoteName(String remoteName) {
        this.remoteName = remoteName;
    }

    public String getInitialBranch() {
        return initialBranch != null && !initialBranch.isBlank() ? initialBranch : "main";
    }

    public void setInitialBranch(String initialBranch) {
        this.initialBranch = initialBranch;
    }

    public String getSyncUsername() {
        return syncUsername;
    }

    public void setSyncUsername(String syncUsername) {
        this.syncUsername = syncUsername;
    }

    public String getSyncToken() {
        return syncToken;
    }

    public void setSyncToken(String syncToken) {
        this.syncToken = syncToken;
    }

    public boolean isSaveCredentials() {
        return saveCredentials;
    }

    public void setSaveCredentials(boolean saveCredentials) {
        this.saveCredentials = saveCredentials;
    }

    @Override
    public String toString() {
        return "CreateProjectRequest{" +
                "name='" + name + '\'' +
                ", projectType=" + projectType +
                ", gitOption=" + gitOption +
                ", remoteUrl='" + remoteUrl + '\'' +
                ", initialBranch='" + initialBranch + '\'' +
                ", syncUsername='" + syncUsername + '\'' +
                ", syncToken='[REDACTED]'" +
                ", saveCredentials=" + saveCredentials +
                '}';
    }
}
