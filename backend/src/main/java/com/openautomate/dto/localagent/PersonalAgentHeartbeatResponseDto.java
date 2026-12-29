package com.openautomate.dto.localagent;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class PersonalAgentHeartbeatResponseDto {
    private boolean acknowledged;
    private Instant serverTime;
    private Instant sessionExpiresAt;
    private int heartbeatIntervalSeconds = 15;
    private int leaseTtlSeconds = 90;
    private int recoveryWindowSeconds = 120;
    private long serverKeysetSequence;
    private String serverKeysetPayloadDigest;
    private long serverMinKeysetSequence;

    public boolean isAcknowledged() {
        return acknowledged;
    }

    public void setAcknowledged(boolean acknowledged) {
        this.acknowledged = acknowledged;
    }

    public Instant getServerTime() {
        return serverTime;
    }

    public void setServerTime(Instant serverTime) {
        this.serverTime = serverTime;
    }

    public Instant getSessionExpiresAt() {
        return sessionExpiresAt;
    }

    public void setSessionExpiresAt(Instant sessionExpiresAt) {
        this.sessionExpiresAt = sessionExpiresAt;
    }

    public int getHeartbeatIntervalSeconds() {
        return heartbeatIntervalSeconds;
    }

    public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
        this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
    }

    public int getLeaseTtlSeconds() {
        return leaseTtlSeconds;
    }

    public void setLeaseTtlSeconds(int leaseTtlSeconds) {
        this.leaseTtlSeconds = leaseTtlSeconds;
    }

    public int getRecoveryWindowSeconds() {
        return recoveryWindowSeconds;
    }

    public void setRecoveryWindowSeconds(int recoveryWindowSeconds) {
        this.recoveryWindowSeconds = recoveryWindowSeconds;
    }

    public long getServerKeysetSequence() {
        return serverKeysetSequence;
    }

    public void setServerKeysetSequence(long serverKeysetSequence) {
        this.serverKeysetSequence = serverKeysetSequence;
    }

    public String getServerKeysetPayloadDigest() {
        return serverKeysetPayloadDigest;
    }

    public void setServerKeysetPayloadDigest(String serverKeysetPayloadDigest) {
        this.serverKeysetPayloadDigest = serverKeysetPayloadDigest;
    }

    public long getServerMinKeysetSequence() {
        return serverMinKeysetSequence;
    }

    public void setServerMinKeysetSequence(long serverMinKeysetSequence) {
        this.serverMinKeysetSequence = serverMinKeysetSequence;
    }
}
