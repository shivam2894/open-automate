package com.openautomate.telemetry;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lightweight, zero-dependency W3C Trace Context (traceparent) parser and formatter
 * shared across Control Plane and Grid Worker modules.
 *
 * Format: {@code 00-<32-hex-trace-id>-<16-hex-span-id>-<2-hex-flags>}
 */
public final class W3cTraceContext {

    public static final String HEADER_NAME = "traceparent";
    private static final Pattern TRACEPARENT_PATTERN =
            Pattern.compile("^([0-9a-f]{2})-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$");
    private static final String ZERO_TRACE_ID = "00000000000000000000000000000000";
    private static final String ZERO_SPAN_ID = "0000000000000000";

    private W3cTraceContext() {
    }

    public static boolean isValid(String traceparent) {
        return parse(traceparent) != null;
    }

    public static ParsedTraceparent parse(String traceparent) {
        if (traceparent == null) {
            return null;
        }
        String normalized = traceparent.trim().toLowerCase(Locale.ROOT);
        Matcher matcher = TRACEPARENT_PATTERN.matcher(normalized);
        if (!matcher.matches()) {
            return null;
        }
        String version = matcher.group(1);
        String traceId = matcher.group(2);
        String spanId = matcher.group(3);
        String flags = matcher.group(4);
        if ("ff".equals(version) || ZERO_TRACE_ID.equals(traceId) || ZERO_SPAN_ID.equals(spanId)) {
            return null;
        }
        return new ParsedTraceparent(version, traceId, spanId, flags);
    }

    public static String format(String traceId, String spanId, boolean sampled) {
        if (traceId == null || spanId == null) {
            return null;
        }
        String t = traceId.trim().toLowerCase(Locale.ROOT);
        String s = spanId.trim().toLowerCase(Locale.ROOT);
        String candidate = "00-" + t + "-" + s + "-" + (sampled ? "01" : "00");
        return isValid(candidate) ? candidate : null;
    }

    public static String extractTraceId(String traceparent) {
        ParsedTraceparent parsed = parse(traceparent);
        return parsed != null ? parsed.traceId() : null;
    }

    public static String extractSpanId(String traceparent) {
        ParsedTraceparent parsed = parse(traceparent);
        return parsed != null ? parsed.spanId() : null;
    }

    public record ParsedTraceparent(String version, String traceId, String spanId, String flags) {
        public boolean isSampled() {
            int flagVal = Integer.parseInt(flags, 16);
            return (flagVal & 0x01) == 0x01;
        }
    }
}
