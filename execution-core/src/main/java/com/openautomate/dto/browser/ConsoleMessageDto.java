package com.openautomate.dto.browser;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * Canonical telemetry DTO for captured browser console messages and uncaught exceptions.
 * Adheres strictly to the Phase 10 schema contract:
 * timestamp (ISO-8601 UTC), level (DEBUG, INFO, WARN, ERROR), text, location (nullable),
 * and stepIndex (nullable Integer; canonical null for out-of-step events).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ConsoleMessageDto {

    private Instant timestamp;
    private String level;
    private String text;
    private String location;
    private Integer stepIndex;

    public ConsoleMessageDto() {
    }

    public ConsoleMessageDto(Instant timestamp, String level, String text, String location, Integer stepIndex) {
        this.timestamp = timestamp;
        this.level = level;
        this.text = text;
        this.location = location;
        this.stepIndex = stepIndex;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public String getLevel() {
        return level;
    }

    public void setLevel(String level) {
        this.level = level;
    }

    public String getText() {
        return text;
    }

    public void setText(String text) {
        this.text = text;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public Integer getStepIndex() {
        return stepIndex;
    }

    public void setStepIndex(Integer stepIndex) {
        this.stepIndex = stepIndex;
    }
}
