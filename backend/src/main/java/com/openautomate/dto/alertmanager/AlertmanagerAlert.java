package com.openautomate.dto.alertmanager;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;

/**
 * Single alert item within an Alertmanager v4 JSON webhook payload.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AlertmanagerAlert {

    private String status; // "firing" or "resolved"
    private Map<String, String> labels = Collections.emptyMap();
    private Map<String, String> annotations = Collections.emptyMap();
    private Instant startsAt;
    private Instant endsAt;
    private String generatorURL;
    private String fingerprint;

    public AlertmanagerAlert() {
    }

    public AlertmanagerAlert(String status, Map<String, String> labels, Map<String, String> annotations,
                             Instant startsAt, Instant endsAt, String generatorURL, String fingerprint) {
        this.status = status;
        this.labels = labels != null ? labels : Collections.emptyMap();
        this.annotations = annotations != null ? annotations : Collections.emptyMap();
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.generatorURL = generatorURL;
        this.fingerprint = fingerprint;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Map<String, String> getLabels() {
        return labels;
    }

    public void setLabels(Map<String, String> labels) {
        this.labels = labels != null ? labels : Collections.emptyMap();
    }

    public Map<String, String> getAnnotations() {
        return annotations;
    }

    public void setAnnotations(Map<String, String> annotations) {
        this.annotations = annotations != null ? annotations : Collections.emptyMap();
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public void setStartsAt(Instant startsAt) {
        this.startsAt = startsAt;
    }

    public Instant getEndsAt() {
        return endsAt;
    }

    public void setEndsAt(Instant endsAt) {
        this.endsAt = endsAt;
    }

    public String getGeneratorURL() {
        return generatorURL;
    }

    public void setGeneratorURL(String generatorURL) {
        this.generatorURL = generatorURL;
    }

    public String getFingerprint() {
        return fingerprint;
    }

    public void setFingerprint(String fingerprint) {
        this.fingerprint = fingerprint;
    }
}

