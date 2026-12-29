package com.openautomate.dto.localagent;

public class LocalAgentRegisterResponse {

    private String workerId;
    private String workerIncarnationId;
    private String agentCredential;
    private String sessionToken;
    private int sessionExpiresInSeconds;
    private long serverKeysetSequence;
    private String serverKeysetPayloadDigest;
    private long serverMinKeysetSequence;

    public String getWorkerId() { return workerId; }
    public void setWorkerId(String workerId) { this.workerId = workerId; }
    public String getWorkerIncarnationId() { return workerIncarnationId; }
    public void setWorkerIncarnationId(String workerIncarnationId) { this.workerIncarnationId = workerIncarnationId; }
    public String getAgentCredential() { return agentCredential; }
    public void setAgentCredential(String agentCredential) { this.agentCredential = agentCredential; }
    public String getSessionToken() { return sessionToken; }
    public void setSessionToken(String sessionToken) { this.sessionToken = sessionToken; }
    public int getSessionExpiresInSeconds() { return sessionExpiresInSeconds; }
    public void setSessionExpiresInSeconds(int sessionExpiresInSeconds) { this.sessionExpiresInSeconds = sessionExpiresInSeconds; }
    public long getServerKeysetSequence() { return serverKeysetSequence; }
    public void setServerKeysetSequence(long serverKeysetSequence) { this.serverKeysetSequence = serverKeysetSequence; }
    public String getServerKeysetPayloadDigest() { return serverKeysetPayloadDigest; }
    public void setServerKeysetPayloadDigest(String serverKeysetPayloadDigest) { this.serverKeysetPayloadDigest = serverKeysetPayloadDigest; }
    public long getServerMinKeysetSequence() { return serverMinKeysetSequence; }
    public void setServerMinKeysetSequence(long serverMinKeysetSequence) { this.serverMinKeysetSequence = serverMinKeysetSequence; }
}
