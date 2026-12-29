package com.openautomate.localagent.security;

import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Revision 2.6 keyset freshness, rollback floor, and anti-equivocation validator.
 * Distinguishes serverMinKeysetSequence (floor) from serverKeysetSequence (current)
 * and compares digest when sequences match.
 */
@Component
public class KeysetTrustValidator {

    private volatile long cachedSequence = 0L;
    private volatile String cachedDigest = null;

    public ValidationResult validateServerKeysetMetadata(
            long serverKeysetSequence,
            String serverKeysetPayloadDigest,
            long serverMinKeysetSequence) {

        if (serverKeysetSequence < 1L || serverMinKeysetSequence < 1L) {
            return ValidationResult.rejected("Invalid negative or zero keyset sequence");
        }
        if (serverKeysetSequence < serverMinKeysetSequence) {
            return ValidationResult.rejected(
                    "Server keyset sequence " + serverKeysetSequence
                            + " is below server minimum floor " + serverMinKeysetSequence);
        }
        if (cachedSequence > 0L && serverKeysetSequence < cachedSequence) {
            return ValidationResult.rejected(
                    "Keyset rollback detected: server sequence " + serverKeysetSequence
                            + " < cached sequence " + cachedSequence);
        }
        String normalizedDigest = (serverKeysetPayloadDigest != null && !serverKeysetPayloadDigest.isBlank())
                ? serverKeysetPayloadDigest.trim() : null;

        if (cachedSequence > 0L && serverKeysetSequence == cachedSequence) {
            if (cachedDigest != null && normalizedDigest != null
                    && !Objects.equals(cachedDigest, normalizedDigest)) {
                return ValidationResult.rejected(
                        "Same-sequence keyset equivocation detected at sequence " + serverKeysetSequence);
            }
            return ValidationResult.accepted(serverKeysetSequence, cachedDigest != null ? cachedDigest : normalizedDigest);
        }

        cachedSequence = serverKeysetSequence;
        if (normalizedDigest != null) {
            cachedDigest = normalizedDigest;
        }
        return ValidationResult.accepted(cachedSequence, cachedDigest);
    }

    public long getCachedSequence() {
        return cachedSequence;
    }

    public String getCachedDigest() {
        return cachedDigest;
    }

    public record ValidationResult(boolean accepted, long sequence, String digest, String reason) {
        public static ValidationResult accepted(long sequence, String digest) {
            return new ValidationResult(true, sequence, digest, null);
        }

        public static ValidationResult rejected(String reason) {
            return new ValidationResult(false, 0L, null, reason);
        }
    }
}
