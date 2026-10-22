package com.openautomate.dto.git;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class ResolveConflictRequest {

    @NotBlank(message = "Relative path cannot be blank")
    private String relativePath;

    @NotNull(message = "Resolution strategy is required")
    private ResolutionStrategy strategy;

    private String manualContent;

    public enum ResolutionStrategy {
        OURS,
        THEIRS,
        BOTH,
        MANUAL
    }

    public ResolveConflictRequest() {
    }

    public ResolveConflictRequest(String relativePath, ResolutionStrategy strategy, String manualContent) {
        this.relativePath = relativePath;
        this.strategy = strategy;
        this.manualContent = manualContent;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public ResolutionStrategy getStrategy() {
        return strategy;
    }

    public void setStrategy(ResolutionStrategy strategy) {
        this.strategy = strategy;
    }

    public String getManualContent() {
        return manualContent;
    }

    public void setManualContent(String manualContent) {
        this.manualContent = manualContent;
    }
}
