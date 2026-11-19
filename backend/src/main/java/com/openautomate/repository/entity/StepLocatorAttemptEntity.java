package com.openautomate.repository.entity;

import com.openautomate.model.LocatorStrategy;
import com.openautomate.model.execution.LocatorAttempt;
import jakarta.persistence.*;

import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "step_locator_attempts")
public class StepLocatorAttemptEntity {

    @Id
    @Column(name = "id", length = 64, nullable = false)
    private String id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "step_result_id", nullable = false)
    private StepExecutionResultEntity stepResult;

    @Column(name = "priority", nullable = false)
    private int priority;

    @Column(name = "strategy", length = 32, nullable = false)
    private String strategy;

    @Column(name = "locator_value", columnDefinition = "TEXT", nullable = false)
    private String locatorValue;

    @Column(name = "status", length = 32, nullable = false)
    private String status;

    @Column(name = "message", columnDefinition = "TEXT")
    private String message;

    @Column(name = "frame_level", nullable = false)
    private int frameLevel = 0;

    @Column(name = "frame_path", columnDefinition = "TEXT")
    private String framePath;

    public StepLocatorAttemptEntity() {
    }

    public static StepLocatorAttemptEntity fromModel(LocatorAttempt model, StepExecutionResultEntity parent) {
        if (model == null) return null;
        StepLocatorAttemptEntity entity = new StepLocatorAttemptEntity();
        entity.setId(UUID.randomUUID().toString());
        entity.setStepResult(parent);
        entity.setPriority(model.getPriority());
        entity.setStrategy(model.getStrategy());
        entity.setLocatorValue(model.getLocatorValue());
        entity.setStatus(model.getStatus());
        entity.setMessage(model.getMessage());
        entity.setFrameLevel(model.getFrameLevel());
        entity.setFramePath(model.getFramePath());
        return entity;
    }

    public LocatorAttempt toModel() {
        return new LocatorAttempt(
                this.priority,
                this.strategy,
                this.locatorValue,
                this.status,
                this.message,
                this.frameLevel,
                this.framePath
        );
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public StepExecutionResultEntity getStepResult() {
        return stepResult;
    }

    public void setStepResult(StepExecutionResultEntity stepResult) {
        this.stepResult = stepResult;
    }

    public int getPriority() {
        return priority;
    }

    public void setPriority(int priority) {
        this.priority = priority;
    }

    public String getStrategy() {
        return strategy;
    }

    public void setStrategy(String strategy) {
        this.strategy = strategy;
    }

    public String getLocatorValue() {
        return locatorValue;
    }

    public void setLocatorValue(String locatorValue) {
        this.locatorValue = locatorValue;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public int getFrameLevel() {
        return frameLevel;
    }

    public void setFrameLevel(int frameLevel) {
        this.frameLevel = frameLevel;
    }

    public String getFramePath() {
        return framePath;
    }

    public void setFramePath(String framePath) {
        this.framePath = framePath;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        StepLocatorAttemptEntity that = (StepLocatorAttemptEntity) o;
        return Objects.equals(id, that.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
