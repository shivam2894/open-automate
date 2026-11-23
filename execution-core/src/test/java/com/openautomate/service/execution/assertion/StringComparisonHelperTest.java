package com.openautomate.service.execution.assertion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("StringComparisonHelper Comparison Mode Tests")
class StringComparisonHelperTest {

    @Test
    @DisplayName("EQUALS mode with case and whitespace variants")
    void testEqualsMode() {
        assertThat(StringComparisonHelper.compare("hello", "hello", AssertionComparisonMode.EQUALS, false, false)).isTrue();
        assertThat(StringComparisonHelper.compare("  hello  ", "hello", AssertionComparisonMode.EQUALS, false, true)).isTrue();
        assertThat(StringComparisonHelper.compare("HELLO", "hello", AssertionComparisonMode.EQUALS, true, false)).isTrue();
        assertThat(StringComparisonHelper.compare("hello", "world", AssertionComparisonMode.EQUALS, false, false)).isFalse();
    }

    @Test
    @DisplayName("CONTAINS mode with case and whitespace variants")
    void testContainsMode() {
        assertThat(StringComparisonHelper.compare("Welcome to OpenAutomate", "OpenAutomate", AssertionComparisonMode.CONTAINS, false, false)).isTrue();
        assertThat(StringComparisonHelper.compare("Welcome to OpenAutomate", "openautomate", AssertionComparisonMode.CONTAINS, true, false)).isTrue();
        assertThat(StringComparisonHelper.compare("Welcome to OpenAutomate", "Selenium", AssertionComparisonMode.CONTAINS, false, false)).isFalse();
    }

    @Test
    @DisplayName("NOT_CONTAINS mode with case variants")
    void testNotContainsMode() {
        assertThat(StringComparisonHelper.compare("Welcome to OpenAutomate", "Selenium", AssertionComparisonMode.NOT_CONTAINS, false, false)).isTrue();
        assertThat(StringComparisonHelper.compare("Welcome to OpenAutomate", "openautomate", AssertionComparisonMode.NOT_CONTAINS, false, false)).isTrue();
        assertThat(StringComparisonHelper.compare("Welcome to OpenAutomate", "openautomate", AssertionComparisonMode.NOT_CONTAINS, true, false)).isFalse();
    }

    @Test
    @DisplayName("MATCHES_REGEX mode with pattern matching and flags")
    void testMatchesRegexMode() {
        assertThat(StringComparisonHelper.compare("Order #12345 completed", "\\b\\d{5}\\b", AssertionComparisonMode.MATCHES_REGEX, false, false)).isTrue();
        assertThat(StringComparisonHelper.compare("Error: NOT_FOUND", "not_found", AssertionComparisonMode.MATCHES_REGEX, true, false)).isTrue();
        assertThat(StringComparisonHelper.compare("Order #abc completed", "\\b\\d{5}\\b", AssertionComparisonMode.MATCHES_REGEX, false, false)).isFalse();
    }

    @Test
    @DisplayName("MATCHES_REGEX mode throws IllegalArgumentException on malformed syntax")
    void testMalformedRegexThrows() {
        assertThatThrownBy(() -> StringComparisonHelper.compare("text", "[unclosed-bracket", AssertionComparisonMode.MATCHES_REGEX, false, false))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Malformed regular expression");
    }
}
