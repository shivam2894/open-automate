package com.openautomate.service.execution.healing;

import com.openautomate.service.execution.ConsoleLogMasker;

import java.net.URI;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Enforces capture-time privacy filtering and sensitive data redaction for ElementFingerprint.
 * Reuses ConsoleLogMasker and extends coverage for emails, API keys, URLs, and sensitive DOM fields.
 */
public final class FingerprintPrivacyFilter {

    public static final int MAX_TEXT_LENGTH = 120;
    public static final int MAX_URL_LENGTH = 256;
    public static final int MAX_ATTR_LENGTH = 120;
    public static final int MAX_APPROVED_ATTRS = 10;

    private static final Pattern SENSITIVE_FIELD_PATTERN = Pattern.compile(
            "(?i)(password|passwd|pwd|secret|token|api[_-]?key|auth|credential|cvv|cvc|ssn|pin|otp|one[-_]?time)"
    );
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[\\w.+-]+@[\\w.-]+\\.[A-Za-z]{2,}"
    );
    private static final Pattern SK_KEY_PATTERN = Pattern.compile(
            "\\bsk-[A-Za-z0-9_-]{8,}\\b"
    );
    private static final Pattern HEADER_SECRET_PATTERN = Pattern.compile(
            "(?i)\\b(authorization|cookie|set-cookie|x-api-key|session(?:id)?)\\s*[:=]\\s*[^\\s,;]+"
    );

    private static final Set<String> APPROVED_STABLE_ATTRIBUTES = Set.of(
            "role", "aria-label", "aria-labelledby", "type", "name",
            "for", "alt", "title", "placeholder", "href",
            "data-testid", "data-test-id", "data-test", "data-qa", "data-cy", "data-automation-id"
    );

    private static final Pattern UUID_PATTERN = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern HASHED_CLASS_PATTERN = Pattern.compile(
            "^(?:css-[a-z0-9]{5,}|sc-[a-zA-Z0-9]{4,}(?:-\\d+)?|jss\\d+|.*__[a-zA-Z0-9_-]{5,})$"
    );

    private FingerprintPrivacyFilter() {
    }

    public static boolean isSensitiveElement(
            String tagName,
            String inputType,
            String autocomplete,
            String name,
            String id,
            String ariaLabel,
            String placeholder
    ) {
        String type = inputType != null ? inputType.toLowerCase(Locale.ROOT) : "";
        if ("password".equals(type) || "hidden".equals(type) || "file".equals(type)) {
            return true;
        }
        String ac = autocomplete != null ? autocomplete.toLowerCase(Locale.ROOT) : "";
        if (ac.contains("password") || ac.contains("cc-") || ac.contains("cvc") || ac.contains("one-time-code")) {
            return true;
        }
        String combined = String.join(" ",
                safe(name), safe(id), safe(ariaLabel), safe(placeholder));
        return SENSITIVE_FIELD_PATTERN.matcher(combined).find();
    }

    public static String redactText(String input) {
        return redactText(input, MAX_TEXT_LENGTH);
    }

    public static String redactText(String input, int maxLen) {
        if (input == null) {
            return null;
        }
        String normalized = input.replaceAll("\\s+", " ").trim();
        if (normalized.isEmpty()) {
            return "";
        }
        String masked = ConsoleLogMasker.mask(normalized);
        masked = SK_KEY_PATTERN.matcher(masked).replaceAll("[MASKED]");
        masked = HEADER_SECRET_PATTERN.matcher(masked).replaceAll("$1=[MASKED]");
        masked = EMAIL_PATTERN.matcher(masked).replaceAll("[MASKED_EMAIL]");
        if (masked.length() > maxLen) {
            return masked.substring(0, maxLen);
        }
        return masked;
    }

    /**
     * Strips query parameters and fragments from URLs so session tokens or PII in query strings never persist.
     */
    public static String sanitizeUrl(String rawUrl) {
        if (rawUrl == null || rawUrl.isBlank()) {
            return "";
        }
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("data:") || trimmed.startsWith("javascript:")) {
            return "";
        }
        try {
            URI uri = URI.create(trimmed);
            String scheme = uri.getScheme();
            String host = uri.getHost();
            int port = uri.getPort();
            String path = uri.getPath() != null ? uri.getPath() : "";
            if (scheme != null && host != null) {
                StringBuilder sb = new StringBuilder();
                sb.append(scheme).append("://").append(host);
                if (port != -1) {
                    sb.append(':').append(port);
                }
                sb.append(path);
                String clean = sb.toString();
                return clean.length() > MAX_URL_LENGTH ? clean.substring(0, MAX_URL_LENGTH) : clean;
            }
            // Relative path: strip query and fragment
            String cleanPath = path.isEmpty() ? trimmed.split("[?#]", 2)[0] : path;
            cleanPath = redactText(cleanPath, MAX_URL_LENGTH);
            return cleanPath;
        } catch (Exception e) {
            String noQuery = trimmed.split("[?#]", 2)[0];
            return redactText(noQuery, MAX_URL_LENGTH);
        }
    }

    public static boolean isStableClassName(String className) {
        if (className == null || className.isBlank()) {
            return false;
        }
        String trimmed = className.trim();
        if (HASHED_CLASS_PATTERN.matcher(trimmed).matches()) {
            return false;
        }
        return !UUID_PATTERN.matcher(trimmed).find();
    }

    public static List<String> filterStableClasses(List<String> classes, int limit) {
        if (classes == null || classes.isEmpty()) {
            return List.of();
        }
        return classes.stream()
                .filter(FingerprintPrivacyFilter::isStableClassName)
                .map(String::trim)
                .distinct()
                .limit(limit)
                .toList();
    }

    public static Map<String, String> filterApprovedAttributes(Map<String, String> rawAttrs, boolean sensitiveElement) {
        if (rawAttrs == null || rawAttrs.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : rawAttrs.entrySet()) {
            if (result.size() >= MAX_APPROVED_ATTRS) {
                break;
            }
            String key = entry.getKey() != null ? entry.getKey().toLowerCase(Locale.ROOT).trim() : "";
            if (!APPROVED_STABLE_ATTRIBUTES.contains(key)) {
                continue;
            }
            String val = entry.getValue();
            if (val == null || val.isBlank()) {
                continue;
            }
            if (sensitiveElement && ("placeholder".equals(key) || "aria-label".equals(key) || "title".equals(key))) {
                result.put(key, "[MASKED]");
                continue;
            }
            if ("href".equals(key)) {
                String cleanHref = sanitizeUrl(val);
                if (!cleanHref.isEmpty()) {
                    result.put(key, cleanHref);
                }
            } else {
                result.put(key, redactText(val, MAX_ATTR_LENGTH));
            }
        }
        return Collections.unmodifiableMap(result);
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }
}
