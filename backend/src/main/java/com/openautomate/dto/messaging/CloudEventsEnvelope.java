package com.openautomate.dto.messaging;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.UUID;

/**
 * Standard CloudEvents v1.0 JSON Envelope.
 * Conforms strictly to Phase 04 Revision 04D (§3.1).
 * Extension attribute names consist exclusively of lowercase letters and digits (^[a-z0-9]+$).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class CloudEventsEnvelope<T> {

    @JsonProperty("specversion")
    private String specversion = "1.0";

    @JsonProperty("id")
    private String id;

    @JsonProperty("source")
    private String source;

    @JsonProperty("type")
    private String type;

    @JsonProperty("datacontenttype")
    private String datacontenttype = "application/json";

    @JsonProperty("time")
    private String time;

    @JsonProperty("correlationid")
    private String correlationid;

    @JsonProperty("traceparent")
    private String traceparent;

    @JsonProperty("data")
    private T data;

    public CloudEventsEnvelope() {}

    public CloudEventsEnvelope(String id, String source, String type, Instant time, String correlationid, T data) {
        this.id = id != null ? id : UUID.randomUUID().toString();
        this.source = source != null ? source : "openautomate/control-plane";
        this.type = type;
        this.time = time != null ? DateTimeFormatter.ISO_INSTANT.format(time) : DateTimeFormatter.ISO_INSTANT.format(Instant.now());
        this.correlationid = sanitizeCorrelationId(correlationid);
        this.data = data;
    }

    public static <T> CloudEventsEnvelope<T> of(String id, String source, String type, Instant time, String correlationid, T data) {
        return new CloudEventsEnvelope<>(id, source, type, time, correlationid, data);
    }

    public static String sanitizeCorrelationId(String rawCorrelationId) {
        if (rawCorrelationId == null || rawCorrelationId.isBlank()) {
            return "corr" + UUID.randomUUID().toString().replace("-", "");
        }
        // Strict CloudEvents v1.0 regex: ^[a-z0-9]+$
        return rawCorrelationId.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    public String getSpecversion() {
        return specversion;
    }

    public void setSpecversion(String specversion) {
        this.specversion = specversion;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDatacontenttype() {
        return datacontenttype;
    }

    public void setDatacontenttype(String datacontenttype) {
        this.datacontenttype = datacontenttype;
    }

    public String getTime() {
        return time;
    }

    public void setTime(String time) {
        this.time = time;
    }

    public String getCorrelationid() {
        return correlationid;
    }

    public void setCorrelationid(String correlationid) {
        this.correlationid = correlationid;
    }

    public String getTraceparent() {
        return traceparent;
    }

    public void setTraceparent(String traceparent) {
        this.traceparent = traceparent;
    }

    public T getData() {
        return data;
    }

    public void setData(T data) {
        this.data = data;
    }

    public Instant parseEventTimestamp() {
        if (time == null || time.isBlank()) {
            return Instant.now();
        }
        return Instant.parse(time);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        CloudEventsEnvelope<?> that = (CloudEventsEnvelope<?>) o;
        return Objects.equals(id, that.id) && Objects.equals(type, that.type);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, type);
    }
}

