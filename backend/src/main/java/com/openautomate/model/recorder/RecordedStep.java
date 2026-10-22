package com.openautomate.model.recorder;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.openautomate.model.ActionType;
import com.openautomate.model.spy.InspectedElementMetadata;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Represents an individual recorded action step in a Web Recorder session.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class RecordedStep {

    private String id;
    private int sequence;
    private ActionType actionType;
    private String name;
    private String targetObjectId;
    private String targetObjectName;
    private Map<String, Object> parameters;
    private InspectedElementMetadata elementMetadata;
    private String status; // VALID, WARNING, NEEDS_REVIEW
    private Instant timestamp;
    private long clientSequence;
    private long clientTimestamp;

    public RecordedStep() {
        this.id = UUID.randomUUID().toString();
        this.parameters = new HashMap<>();
        this.status = "VALID";
        this.timestamp = Instant.now();
    }

    public RecordedStep(int sequence, ActionType actionType, String name, String targetObjectId,
                        String targetObjectName, Map<String, Object> parameters) {
        this();
        this.sequence = sequence;
        this.actionType = actionType;
        this.name = name;
        this.targetObjectId = targetObjectId;
        this.targetObjectName = targetObjectName;
        if (parameters != null) {
            this.parameters = new HashMap<>(parameters);
        }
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
