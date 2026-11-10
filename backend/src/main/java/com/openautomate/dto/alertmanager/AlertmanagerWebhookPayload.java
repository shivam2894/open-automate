package com.openautomate.dto.alertmanager;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Root structure for Alertmanager v4 JSON webhook payloads.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AlertmanagerWebhookPayload {

    private String version;
    private String groupKey;
    private int truncatedAlerts;
    private String status; // "firing" or "resolved"
    private String receiver;
    private Map<String, String> groupLabels = Collections.emptyMap();
    private Map<String, String> commonLabels = Collections.emptyMap();
    private Map<String, String> commonAnnotations = Collections.emptyMap();
    private String externalURL;
    private List<AlertmanagerAlert> alerts = Collections.emptyList();

    public AlertmanagerWebhookPayload() {
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public String getGroupKey() {
        return groupKey;
    }

    public void setGroupKey(String groupKey) {
        this.groupKey = groupKey;
    }

    public int getTruncatedAlerts() {
        return truncatedAlerts;
    }

    public void setTruncatedAlerts(int truncatedAlerts) {
        this.truncatedAlerts = truncatedAlerts;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getReceiver() {
        return receiver;
    }

    public void setReceiver(String receiver) {
        this.receiver = receiver;
    }

    public Map<String, String> getGroupLabels() {
        return groupLabels;
    }

    public void setGroupLabels(Map<String, String> groupLabels) {
        this.groupLabels = groupLabels != null ? groupLabels : Collections.emptyMap();
    }

    public Map<String, String> getCommonLabels() {
        return commonLabels;
    }

    public void setCommonLabels(Map<String, String> commonLabels) {
        this.commonLabels = commonLabels != null ? commonLabels : Collections.emptyMap();
    }

    public Map<String, String> getCommonAnnotations() {
        return commonAnnotations;
    }

    public void setCommonAnnotations(Map<String, String> commonAnnotations) {
        this.commonAnnotations = commonAnnotations != null ? commonAnnotations : Collections.emptyMap();
    }

    public String getExternalURL() {
        return externalURL;
    }

    public void setExternalURL(String externalURL) {
        this.externalURL = externalURL;
    }

    public List<AlertmanagerAlert> getAlerts() {
        return alerts;
    }

    public void setAlerts(List<AlertmanagerAlert> alerts) {
        this.alerts = alerts != null ? alerts : Collections.emptyList();
    }
}

