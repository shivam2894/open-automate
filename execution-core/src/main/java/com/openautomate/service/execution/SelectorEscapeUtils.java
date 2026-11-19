package com.openautomate.service.execution;

/**
 * Context-aware selector escaping utility strictly following W3C CSS and XPath 1.0 specifications.
 * Distinctly segregates CSS identifier escaping, CSS quoted-string attribute escaping, and XPath literal construction.
 */
public final class SelectorEscapeUtils {

    private SelectorEscapeUtils() {
    }

    /**
     * W3C CSS.escape() implementation for CSS identifiers (#id, tag names, class names).
     */
    public static String escapeCssIdentifier(String ident) {
        if (ident == null || ident.isEmpty()) {
            return "";
        }
        int length = ident.length();
        StringBuilder sb = new StringBuilder(length * 2);
        char first = ident.charAt(0);

        for (int i = 0; i < length; i++) {
            char ch = ident.charAt(i);

            // Null character
            if (ch == 0) {
                sb.append('\uFFFD');
                continue;
            }

            // Control characters
            if ((ch >= 0x0001 && ch <= 0x001F) || ch == 0x007F) {
                sb.append('\\').append(Integer.toHexString(ch)).append(' ');
                continue;
            }

            // First character is digit, or first is '-' and second is digit
            if (i == 0 && ch >= '0' && ch <= '9') {
                sb.append('\\').append(Integer.toHexString(ch)).append(' ');
                continue;
            }
            if (i == 1 && ch >= '0' && ch <= '9' && first == '-') {
                sb.append('\\').append(Integer.toHexString(ch)).append(' ');
                continue;
            }

            // Safe characters: alphanumeric, hyphen, underscore, non-ASCII (>= 0x0080)
            if (ch >= 0x0080 || ch == '-' || ch == '_' ||
                    (ch >= '0' && ch <= '9') ||
                    (ch >= 'a' && ch <= 'z') ||
                    (ch >= 'A' && ch <= 'Z')) {
                sb.append(ch);
            } else {
                sb.append('\\').append(ch);
            }
        }
        return sb.toString();
    }

    /**
     * Context-specific escaping for quoted attribute values inside CSS selectors: [attr="..."]
     * Escapes only backslashes, double quotes, and control newlines/returns.
     * Crucially preserves literal dots, colons, spaces, and supplementary Unicode.
     */
    public static String escapeCssString(String attributeValue) {
        if (attributeValue == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(attributeValue.length() + 16);
        for (int i = 0; i < attributeValue.length(); i++) {
            char ch = attributeValue.charAt(i);
            if (ch == '\\') {
                sb.append("\\\\");
            } else if (ch == '"') {
                sb.append("\\\"");
            } else if (ch == '\n') {
                sb.append("\\A ");
            } else if (ch == '\r') {
                sb.append("\\D ");
            } else if (ch == '\0') {
                sb.append('\uFFFD');
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    /**
     * Constructs a valid XPath 1.0 string literal.
     * Uses single quotes if no single quote is present, double quotes if no double quote is present,
     * or concat() when both quote types exist.
     */
    public static String escapeXPathLiteral(String s) {
        if (s == null) {
            return "''";
        }
        if (!s.contains("'")) {
            return "'" + s + "'";
        }
        if (!s.contains("\"")) {
            return "\"" + s + "\"";
        }

        // Contains both single and double quotes: split into concat('...', '"', '...')
        StringBuilder sb = new StringBuilder("concat(");
        String[] parts = s.split("'", -1);
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append(", \"'\", ");
            }
            sb.append("'").append(parts[i]).append("'");
        }
        sb.append(")");
        return sb.toString();
    }

    /**
     * Validates whether a string contains only legal XML/XPath 1.0 characters.
     */
    public static boolean isSafeXPathString(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 && c != '\t' && c != '\r' && c != '\n') return false;
            if (c >= 0x7F && c <= 0x84) return false;
            if (c >= 0x86 && c <= 0x9F) return false;
        }
        return true;
    }
}
