package com.openautomate.dto;

public class InspectDestinationResponse {

    private String targetPath;
    private boolean directoryExists;
    private boolean registered;
    private String registeredProjectId;
    private String registeredProjectName;
    private boolean validProject;
    private boolean gitRepo;
    private String projectDescription;
    private GitHeadComparisonResult headComparison;

    public InspectDestinationResponse() {
    }

    public InspectDestinationResponse(String targetPath, boolean directoryExists, boolean registered,
                                    String registeredProjectId, String registeredProjectName,
                                    boolean validProject, boolean gitRepo, String projectDescription,
                                    GitHeadComparisonResult headComparison) {
        this.targetPath = targetPath;
        this.directoryExists = directoryExists;
        this.registered = registered;
        this.registeredProjectId = registeredProjectId;
        this.registeredProjectName = registeredProjectName;
        this.validProject = validProject;
        this.gitRepo = gitRepo;
        this.projectDescription = projectDescription;
        this.headComparison = headComparison;
    }

    public String getTargetPath() {
        return targetPath;
    }

    public void setTargetPath(String targetPath) {
        this.targetPath = targetPath;
    }

    public boolean isDirectoryExists() {
        return directoryExists;
    }

    public void setDirectoryExists(boolean directoryExists) {
        this.directoryExists = directoryExists;
    }

    public boolean isRegistered() {
        return registered;
    }

    public void setRegistered(boolean registered) {
        this.registered = registered;
    }

    public String getRegisteredProjectId() {
        return registeredProjectId;
    }

    public void setRegisteredProjectId(String registeredProjectId) {
        this.registeredProjectId = registeredProjectId;
    }

    public String getRegisteredProjectName() {
        return registeredProjectName;
    }

    public void setRegisteredProjectName(String registeredProjectName) {
        this.registeredProjectName = registeredProjectName;
    }

    public boolean isValidProject() {
        return validProject;
    }

    public void setValidProject(boolean validProject) {
        this.validProject = validProject;
    }

    public boolean isGitRepo() {
        return gitRepo;
    }

    public void setGitRepo(boolean gitRepo) {
        this.gitRepo = gitRepo;
    }

    public String getProjectDescription() {
        return projectDescription;
    }

    public void setProjectDescription(String projectDescription) {
        this.projectDescription = projectDescription;
    }

    public GitHeadComparisonResult getHeadComparison() {
        return headComparison;
    }

    public void setHeadComparison(GitHeadComparisonResult headComparison) {
        this.headComparison = headComparison;
    }
}
