package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Represents a single frame boundary in an ordered frame ancestry chain (root-to-target).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FrameAncestryEntry {

    private int level;
    private String frameName;
    private String expectedUrlPattern;
    private List<TestObjectLocator> locators = new ArrayList<>();

    public FrameAncestryEntry() {
    }

    public FrameAncestryEntry(int level, String frameName, String expectedUrlPattern, List<TestObjectLocator> locators) {
        this.level = level;
        this.frameName = frameName;
        this.expectedUrlPattern = expectedUrlPattern;
        this.locators = locators != null ? locators : new ArrayList<>();
    }

    public int getLevel() {
        return level;
    }

    public void setLevel(int level) {
        this.level = level;
    }

    public String getFrameName() {
        return frameName;
    }

    public void setFrameName(String frameName) {
        this.frameName = frameName;
    }

    public String getExpectedUrlPattern() {
        return expectedUrlPattern;
    }

    public void setExpectedUrlPattern(String expectedUrlPattern) {
        this.expectedUrlPattern = expectedUrlPattern;
    }

    public List<TestObjectLocator> getLocators() {
        return locators;
    }

    public void setLocators(List<TestObjectLocator> locators) {
        this.locators = locators != null ? locators : new ArrayList<>();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        FrameAncestryEntry that = (FrameAncestryEntry) o;
        return level == that.level &&
                Objects.equals(frameName, that.frameName) &&
                Objects.equals(expectedUrlPattern, that.expectedUrlPattern) &&
                Objects.equals(locators, that.locators);
    }

    @Override
    public int hashCode() {
        return Objects.hash(level, frameName, expectedUrlPattern, locators);
    }

    @Override
    public String toString() {
        return "FrameAncestryEntry{" +
                "level=" + level +
                ", frameName='" + frameName + '\'' +
                ", expectedUrlPattern='" + expectedUrlPattern + '\'' +
                ", locators=" + locators +
                '}';
    }
}
