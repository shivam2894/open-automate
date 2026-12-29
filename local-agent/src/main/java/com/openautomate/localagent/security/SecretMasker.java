package com.openautomate.localagent.security;

import java.util.regex.Pattern;

/**
 * Redacts Personal Agent secrets (pairing tokens, agent credentials, session tokens,
 * cancel-ack tokens, and artifact upload tokens) before any logging or error output.
 */
public final class SecretMasker {

    private static final Pattern TOKEN_PATTERN = Pattern.compile(
            "(oap_[A-Za-z0-9_\\-]+|oat_pa_[A-Za-z0-9_\\-]+|owk_sess_[A-Za-z0-9_\\-]+|cat_[A-Za-z0-9_\\-]+|aut_[A-Za-z0-9_\\-]+)");

    private SecretMasker() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        return TOKEN_PATTERN.matcher(input).replaceAll("[REDACTED_TOKEN]");
    }
}
