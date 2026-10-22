package com.openautomate.dto.recorder;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ActionType;
import com.openautomate.model.recorder.RecordedStep;
import com.openautomate.model.spy.InspectedElementMetadata;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * DTO representation of a recorded step.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RecordedStepDto {

    private String id;
    private int sequence;
    private ActionType actionType;
    private String name;
    private String targetObjectId;
    private String targetObjectName;
    private Map<String, Object> parameters;
    private InspectedElementMetadata elementMetadata;
    private String status;
    private Instant timestamp;
    private long clientSequence;
    private long clientTimestamp;

    public RecordedStepDto() {
        this.parameters = new HashMap<>();
    }

    public static RecordedStepDto fromModel(RecordedStep step) {
        if (step == null) return null;
        RecordedStepDto dto = new RecordedStepDto();
        dto.setId(step.getId());
        dto.setSequence(step.getSequence());
        dto.setActionType(step.getActionType());
        dto.setName(step.getName());
        dto.setTargetObjectId(step.getTargetObjectId());
        dto.setTargetObjectName(step.getTargetObjectName());
        dto.setParameters(step.getParameters() != null ? new HashMap<>(step.getParameters()) : new HashMap<>());
        dto.setElementMetadata(step.getElementMetadata());
        dto.setStatus(step.getStatus());
        dto.setTimestamp(step.getTimestamp());
        dto.setClientSequence(step.getClientSequence());
        dto.setClientTimestamp(step.getClientTimestamp());
        return dto;
    }

    public RecordedStep toModel() {
        RecordedStep step = new RecordedStep();
        step.setId(this.id);
        step.setSequence(this.sequence);
        step.setActionType(this.actionType);
        step.setName(this.name);
        step.setTargetObjectId(this.targetObjectId);
        step.setTargetObjectName(this.targetObjectName);
        step.setParameters(this.parameters != null ? new HashMap<>(this.parameters) : new HashMap<>());
        step.setElementMetadata(this.elementMetadata);
        step.setStatus(this.status != null ? this.status : "VALID");
        step.setTimestamp(this.timestamp != null ? this.timestamp : Instant.now());
        step.setClientSequence(this.clientSequence);
        step.setClientTimestamp(this.clientTimestamp);
        return step;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public int getSequence() {
        return sequence;
    }

    public void setSequence(int sequence) {
        this.sequence = sequence;
    }

    public ActionType getActionType() {
        return actionType;
    }

    public void setActionType(ActionType actionType) {
        this.actionType = actionType;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getTargetObjectId() {
        return targetObjectId;
    }

    public void setTargetObjectId(String targetObjectId) {
        this.targetObjectId = targetObjectId;
    }

    public String getTargetObjectName() {
        return targetObjectName;
    }

    public void setTargetObjectName(String targetObjectName) {
        this.targetObjectName = targetObjectName;
    }

    public Map<String, Object> getParameters() {
        return parameters;
    }

    public void setParameters(Map<String, Object> parameters) {
        this.parameters = parameters != null ? parameters : new HashMap<>();
    }

    public InspectedElementMetadata getElementMetadata() {
        return elementMetadata;
    }

    public void setElementMetadata(InspectedElementMetadata elementMetadata) {
        this.elementMetadata = elementMetadata;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Instant getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(Instant timestamp) {
        this.timestamp = timestamp;
    }

    public long getClientSequence() {
        return clientSequence;
    }

    public void setClientSequence(long clientSequence) {
        this.clientSequence = clientSequence;
    }

    public long getClientTimestamp() {
        return clientTimestamp;
    }

    public void setClientTimestamp(long clientTimestamp) {
        this.clientTimestamp = clientTimestamp;
    }
}
