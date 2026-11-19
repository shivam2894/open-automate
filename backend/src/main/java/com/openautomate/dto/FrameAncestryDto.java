package com.openautomate.dto;

import com.openautomate.model.FrameAncestryEntry;
import com.openautomate.model.TestObjectLocator;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class FrameAncestryDto {

    @Min(value = 1, message = "Frame level must be at least 1")
    private int level;

    private String frameName;

    private String expectedUrlPattern;

    @NotEmpty(message = "At least one locator is required for each frame in ancestry")
    @Valid
    private List<TestObjectLocatorDto> locators = new ArrayList<>();

    public FrameAncestryDto() {
    }

    public FrameAncestryDto(int level, String frameName, String expectedUrlPattern, List<TestObjectLocatorDto> locators) {
        this.level = level;
        this.frameName = frameName;
        this.expectedUrlPattern = expectedUrlPattern;
        this.locators = locators != null ? locators : new ArrayList<>();
    }

    public static FrameAncestryDto from(FrameAncestryEntry entry) {
        if (entry == null) return null;
        List<TestObjectLocatorDto> locDtos = entry.getLocators() != null
                ? entry.getLocators().stream().map(TestObjectLocatorDto::from).collect(Collectors.toList())
                : new ArrayList<>();
        return new FrameAncestryDto(entry.getLevel(), entry.getFrameName(), entry.getExpectedUrlPattern(), locDtos);
    }

    public FrameAncestryEntry toModel() {
        List<TestObjectLocator> modelLocs = this.locators != null
                ? this.locators.stream().map(TestObjectLocatorDto::toModel).collect(Collectors.toList())
                : new ArrayList<>();
        return new FrameAncestryEntry(this.level, this.frameName, this.expectedUrlPattern, modelLocs);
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

    public List<TestObjectLocatorDto> getLocators() {
        return locators;
    }

    public void setLocators(List<TestObjectLocatorDto> locators) {
        this.locators = locators;
    }
}
