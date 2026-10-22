package com.openautomate.dto.git;

public record DecryptedGitCredentials(String username, String token, String authType) {
    @Override
    public String toString() {
        return "DecryptedGitCredentials[username=" + username + ", token=[REDACTED], authType=" + authType + "]";
    }
}
