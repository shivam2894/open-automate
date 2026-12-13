package com.openautomate.localagent.net;

import com.openautomate.localagent.security.SecretMasker;

public class ControlPlaneException extends RuntimeException {
    private final int statusCode;
    private final boolean authInvalid;
    private final boolean fenced;

    public ControlPlaneException(int statusCode, String message, boolean authInvalid, boolean fenced) {
        super(SecretMasker.mask(message));
        this.statusCode = statusCode;
        this.authInvalid = authInvalid;
        this.fenced = fenced;
    }

    public ControlPlaneException(String message, Throwable cause) {
        super(SecretMasker.mask(message), cause);
        this.statusCode = 0;
        this.authInvalid = false;
        this.fenced = false;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public boolean isAuthInvalid() {
        return authInvalid;
    }

    public boolean isFenced() {
        return fenced;
    }
}
