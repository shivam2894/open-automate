package com.openautomate.dto;

import java.time.Instant;

/**
 * Metadata DTO for a project resource file (test dummy asset) stored in <projectDir>/resources/.
 */
public class ProjectResourceDto {

    private String name;
    private String relativePath;
    private long size;
    private Instant lastModified;
    private String extension;

    public ProjectResourceDto() {
    }

    public ProjectResourceDto(String name, String relativePath, long size, Instant lastModified, String extension) {
        this.name = name;
        this.relativePath = relativePath;
        this.size = size;
        this.lastModified = lastModified;
        this.extension = extension;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getRelativePath() {
        return relativePath;
    }

    public void setRelativePath(String relativePath) {
        this.relativePath = relativePath;
    }

    public long getSize() {
        return size;
    }

    public void setSize(long size) {
        this.size = size;
    }

    public Instant getLastModified() {
        return lastModified;
    }

    public void setLastModified(Instant lastModified) {
        this.lastModified = lastModified;
    }

    public String getExtension() {
        return extension;
    }

    public void setExtension(String extension) {
        this.extension = extension;
    }
}
