package com.openautomate.model.data;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum DataProviderType {
    CSV,
    JSON;

    @JsonCreator
    public static DataProviderType fromString(String value) {
        if (value == null) return null;
        String normalized = value.trim().toUpperCase();
        for (DataProviderType type : values()) {
            if (type.name().equals(normalized)) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unsupported data provider type: " + value + ". Supported: CSV, JSON");
    }

    @JsonValue
    public String toValue() {
        return this.name().toLowerCase();
    }
}
