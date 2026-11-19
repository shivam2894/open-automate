package com.openautomate.dto;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.TestObject;
import com.openautomate.model.TestObjectLocator;

import java.util.Comparator;

public class TestObjectSummaryResponse {

    private String id;
    private String name;
    private String description;
    private String category;
    private com.openautomate.model.TargetScope targetScope = com.openautomate.model.TargetScope.ROOT_DOCUMENT;
    private boolean isIframeContainer = false;
    private int locatorsCount;
    private LocatorStrategy primaryStrategy;
    private String primaryValue;
    private String createdAt;
    private String updatedAt;

    public TestObjectSummaryResponse() {
    }

    public TestObjectSummaryResponse(String id, String name, String description, String category,
                                     com.openautomate.model.TargetScope targetScope, boolean isIframeContainer,
                                     int locatorsCount,
                                     LocatorStrategy primaryStrategy, String primaryValue, String createdAt, String updatedAt) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.targetScope = targetScope != null ? targetScope : com.openautomate.model.TargetScope.ROOT_DOCUMENT;
        this.isIframeContainer = isIframeContainer;
        this.locatorsCount = locatorsCount;
        this.primaryStrategy = primaryStrategy;
        this.primaryValue = primaryValue;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public static TestObjectSummaryResponse from(TestObject obj) {
        TestObjectLocator primary = obj.getLocators().stream()
                .filter(TestObjectLocator::isEnabled)
                .min(Comparator.comparingInt(TestObjectLocator::getPriority))
                .orElse(obj.getLocators().isEmpty() ? null : obj.getLocators().get(0));

        return new TestObjectSummaryResponse(
                obj.getId(),
                obj.getName(),
                obj.getDescription(),
                obj.getCategory(),
                obj.getTargetScope(),
                obj.isIframeContainer(),
                obj.getLocators().size(),
                primary != null ? primary.getStrategy() : null,
                primary != null ? primary.getValue() : null,
                obj.getCreatedAt(),
                obj.getUpdatedAt()
        );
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

    public com.openautomate.model.TargetScope getTargetScope() {
        return targetScope;
    }

    public void setTargetScope(com.openautomate.model.TargetScope targetScope) {
        this.targetScope = targetScope;
    }

    public boolean isIframeContainer() {
        return isIframeContainer;
    }

    public void setIframeContainer(boolean iframeContainer) {
        isIframeContainer = iframeContainer;
    }

    public int getLocatorsCount() {
        return locatorsCount;
    }

    public void setLocatorsCount(int locatorsCount) {
        this.locatorsCount = locatorsCount;
    }

    public LocatorStrategy getPrimaryStrategy() {
        return primaryStrategy;
    }

    public void setPrimaryStrategy(LocatorStrategy primaryStrategy) {
        this.primaryStrategy = primaryStrategy;
    }

    public String getPrimaryValue() {
        return primaryValue;
    }

    public void setPrimaryValue(String primaryValue) {
        this.primaryValue = primaryValue;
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
}
