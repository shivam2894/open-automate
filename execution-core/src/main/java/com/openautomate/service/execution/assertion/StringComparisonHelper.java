package com.openautomate.service.execution.assertion;

import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Standardized string comparison utility for text, attribute, input value, title, and URL assertions.
 */
public final class StringComparisonHelper {

    private StringComparisonHelper() {}

    /**
     * Compares actual string against expected string using the specified comparison mode and options.
     *
     * @param actual         the actual string extracted from the browser/DOM (may be null)
     * @param expected       the expected string from step parameters
     * @param mode           the comparison mode (EQUALS, CONTAINS, NOT_CONTAINS, MATCHES_REGEX)
     * @param ignoreCase     whether to perform case-insensitive comparison
     * @param trimWhitespace whether to trim leading and trailing whitespace
     * @return true if comparison succeeds, false otherwise
     */
    public static boolean compare(String actual, String expected, AssertionComparisonMode mode,
                                  boolean ignoreCase, boolean trimWhitespace) {
        if (mode == null) {
            mode = AssertionComparisonMode.EQUALS;
        }

        String safeActual = actual != null ? actual : "";
        String safeExpected = expected != null ? expected : "";

        if (trimWhitespace && mode != AssertionComparisonMode.MATCHES_REGEX) {
            safeActual = safeActual.trim();
            safeExpected = safeExpected.trim();
        } else if (trimWhitespace && mode == AssertionComparisonMode.MATCHES_REGEX) {
            safeActual = safeActual.trim();
        }

        switch (mode) {
            case EQUALS:
                return ignoreCase ? safeActual.equalsIgnoreCase(safeExpected) : safeActual.equals(safeExpected);

            case CONTAINS:
                if (ignoreCase) {
                    return safeActual.toLowerCase().contains(safeExpected.toLowerCase());
                } else {
                    return safeActual.contains(safeExpected);
                }

            case NOT_CONTAINS:
                if (ignoreCase) {
                    return !safeActual.toLowerCase().contains(safeExpected.toLowerCase());
                } else {
                    return !safeActual.contains(safeExpected);
                }

            case MATCHES_REGEX:
                try {
                    int flags = Pattern.DOTALL;
                    if (ignoreCase) {
                        flags |= Pattern.CASE_INSENSITIVE;
                    }
                    Pattern pattern = Pattern.compile(safeExpected, flags);
                    return pattern.matcher(safeActual).find();
                } catch (PatternSyntaxException pse) {
                    throw new IllegalArgumentException("Malformed regular expression: " + safeExpected, pse);
                }

            default:
                throw new IllegalArgumentException("Unsupported comparison mode for string evaluation: " + mode);
        }
    }
}
