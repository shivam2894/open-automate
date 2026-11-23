package com.openautomate.model;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Canonical TestObject Schema 2.0.
 * Represents an identifiable web element or frame container in OpenAutomate.
 * Under the strict no-backward-compatibility policy, Schema 2.0 is the sole supported contract.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class TestObject {

    public static final String SCHEMA_VERSION_2_0 = "2.0";

    private String schemaVersion = SCHEMA_VERSION_2_0;
    private String id;
    private String name;
    private String description;
    private String category;
    private TargetScope targetScope = TargetScope.ROOT_DOCUMENT;
    private boolean isIframeContainer = false;
    private Boolean isSensitive = false;
    private List<FrameAncestryEntry> frameAncestry = new ArrayList<>();
    private List<TestObjectLocator> locators = new ArrayList<>();
    private String createdAt;
    private String updatedAt;
    private String originOperationId;

    /**
     * Transient live DOM identity token used only during in-flight step execution
     * to detect live element replacement/swapping within a single step.
     * Strictly excluded from JSON persistence and object repository schemas.
     */
    @com.fasterxml.jackson.annotation.JsonIgnore
    private transient String transientDomToken;

    public TestObject() {
    }

    public TestObject(String id, String name, List<TestObjectLocator> locators) {
        this.id = id;
        this.name = name;
        this.locators = locators != null ? locators : new ArrayList<>();
        this.targetScope = TargetScope.ROOT_DOCUMENT;
        this.isIframeContainer = false;
    }

    public TestObject(String schemaVersion, String id, String name, String description, String category,
                      TargetScope targetScope, boolean isIframeContainer,
                      List<FrameAncestryEntry> frameAncestry, List<TestObjectLocator> locators,
                      String createdAt, String updatedAt) {
        this.schemaVersion = schemaVersion != null ? schemaVersion : SCHEMA_VERSION_2_0;
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.targetScope = targetScope != null ? targetScope : TargetScope.ROOT_DOCUMENT;
        this.isIframeContainer = isIframeContainer;
        this.frameAncestry = frameAncestry != null ? frameAncestry : new ArrayList<>();
        this.locators = locators != null ? locators : new ArrayList<>();
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion;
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

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public TargetScope getTargetScope() {
        return targetScope;
    }

    public void setTargetScope(TargetScope targetScope) {
        this.targetScope = targetScope != null ? targetScope : TargetScope.ROOT_DOCUMENT;
    }

    public boolean isIframeContainer() {
        return isIframeContainer;
    }

    public void setIframeContainer(boolean iframeContainer) {
        this.isIframeContainer = iframeContainer;
    }

    public Boolean getIsSensitive() {
        return isSensitive != null && isSensitive;
    }

    public void setIsSensitive(Boolean isSensitive) {
        this.isSensitive = isSensitive != null ? isSensitive : false;
    }

    public List<FrameAncestryEntry> getFrameAncestry() {
        return frameAncestry;
    }

    public void setFrameAncestry(List<FrameAncestryEntry> frameAncestry) {
        this.frameAncestry = frameAncestry != null ? frameAncestry : new ArrayList<>();
    }

    public List<TestObjectLocator> getLocators() {
        return locators;
    }

    public void setLocators(List<TestObjectLocator> locators) {
        this.locators = locators != null ? locators : new ArrayList<>();
    }

    public String getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(String createdAt) {
        this.createdAt = createdAt;
    }

    public String getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(String updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String getOriginOperationId() {
        return originOperationId;
    }

    public void setOriginOperationId(String originOperationId) {
        this.originOperationId = originOperationId;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public String getTransientDomToken() {
        return transientDomToken;
    }

    @com.fasterxml.jackson.annotation.JsonIgnore
    public void setTransientDomToken(String transientDomToken) {
        this.transientDomToken = transientDomToken;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        TestObject that = (TestObject) o;
        return isIframeContainer == that.isIframeContainer &&
                Objects.equals(schemaVersion, that.schemaVersion) &&
                Objects.equals(id, that.id) &&
                Objects.equals(name, that.name) &&
                Objects.equals(description, that.description) &&
                Objects.equals(category, that.category) &&
                targetScope == that.targetScope &&
                Objects.equals(frameAncestry, that.frameAncestry) &&
                Objects.equals(locators, that.locators);
    }

    @Override
    public int hashCode() {
        return Objects.hash(schemaVersion, id, name, description, category, targetScope, isIframeContainer, frameAncestry, locators);
    }

    @Override
    public String toString() {
        return "TestObject{" +
                "schemaVersion='" + schemaVersion + '\'' +
                ", id='" + id + '\'' +
                ", name='" + name + '\'' +
                ", targetScope=" + targetScope +
                ", isIframeContainer=" + isIframeContainer +
                ", frameAncestry=" + frameAncestry +
                ", locators=" + locators +
                '}';
    }
}
