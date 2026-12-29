package com.openautomate.dto.localagent;

public class PairingTokenResponse {

    private String pairingCode;
    private String expiresAt;
    private int ttlSeconds;

    public PairingTokenResponse() {
    }

    public PairingTokenResponse(String pairingCode, String expiresAt, int ttlSeconds) {
        this.pairingCode = pairingCode;
        this.expiresAt = expiresAt;
        this.ttlSeconds = ttlSeconds;
    }

    public String getPairingCode() {
        return pairingCode;
    }

    public void setPairingCode(String pairingCode) {
        this.pairingCode = pairingCode;
    }

    public String getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(String expiresAt) {
        this.expiresAt = expiresAt;
    }

    public int getTtlSeconds() {
        return ttlSeconds;
    }

    public void setTtlSeconds(int ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }
}
