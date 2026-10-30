package com.openautomate.dto.recorder;

import com.openautomate.model.LocatorStrategy;

public class ImportLocatorCandidateDto {

    private String strategy;
    private String value;
    private int priority = 1;
    private int score = 50;
    private String description;

    public ImportLocatorCandidateDto() {}

    public ImportLocatorCandidateDto(String strategy, String value, int priority) {
        this.strategy = strategy;
        this.value = value;
        this.priority = priority;
    }

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public int getScore() {
        return score;
    }

    public void setScore(int score) {
        this.score = score;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public LocatorStrategy toLocatorStrategy() {
        if (strategy == null) return LocatorStrategy.CSS;
        try {
            return LocatorStrategy.valueOf(strategy.toUpperCase().trim());
        } catch (IllegalArgumentException e) {
            return LocatorStrategy.CSS;
        }
    }
}

