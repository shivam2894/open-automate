package com.openautomate.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * Centralized browser cookie security policy for JSESSIONID and XSRF-TOKEN (Stage 7B / F7-04).
 * Ensures creation, renewal, and deletion emit identical Path, HttpOnly, Secure, and SameSite attributes.
 */
@Component
public class BrowserCookiePolicy {

    private final boolean secure;
    private final String sameSite;

    public BrowserCookiePolicy(
            @Value("${server.servlet.session.cookie.secure:false}") boolean secure,
            @Value("${server.servlet.session.cookie.same-site:lax}") String sameSite) {
        this.secure = secure;
        this.sameSite = normalizeSameSite(sameSite);
    }

    public boolean isSecure() {
        return secure;
    }

    public String getSameSite() {
        return sameSite;
    }

    /**
     * XSRF-TOKEN must remain HttpOnly=false so the React SPA can read it and send X-XSRF-TOKEN.
     */
    public ResponseCookie buildCsrfCookie(String token) {
        return ResponseCookie.from("XSRF-TOKEN", token != null ? token : "")
                .path("/")
                .httpOnly(false)
                .secure(secure)
                .sameSite(sameSite)
                .build();
    }

    public ResponseCookie expireCsrfCookie() {
        return ResponseCookie.from("XSRF-TOKEN", "")
                .path("/")
                .httpOnly(false)
                .secure(secure)
                .sameSite(sameSite)
                .maxAge(0)
                .build();
    }

    public ResponseCookie expireSessionCookie() {
        return ResponseCookie.from("JSESSIONID", "")
                .path("/")
                .httpOnly(true)
                .secure(secure)
                .sameSite(sameSite)
                .maxAge(0)
                .build();
    }

    private static String normalizeSameSite(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Lax";
        }
        return switch (raw.trim().toLowerCase()) {
            case "strict" -> "Strict";
            case "none" -> "None";
            default -> "Lax";
        };
    }
}
