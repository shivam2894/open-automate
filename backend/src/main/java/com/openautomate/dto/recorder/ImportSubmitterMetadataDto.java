package com.openautomate.dto.recorder;

import java.util.ArrayList;
import java.util.List;

public class ImportSubmitterMetadataDto {

    private String tagName;
    private String id;
    private String name;
    private String text;
    private List<ImportLocatorCandidateDto> locators = new ArrayList<>();

    public ImportSubmitterMetadataDto() {}

    public String getTagName() {
        return tagName;
    }

    public void setTagName(String tagName) {
        this.tagName = tagName;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public List<ImportLocatorCandidateDto> getLocators() {
        return locators;
    }

    public void setLocators(List<ImportLocatorCandidateDto> locators) {
        this.locators = locators != null ? locators : new ArrayList<>();
    }
}

