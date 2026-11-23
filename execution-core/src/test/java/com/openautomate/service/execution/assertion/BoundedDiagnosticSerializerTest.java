package com.openautomate.service.execution.assertion;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@DisplayName("BoundedDiagnosticSerializer Unit Tests")
class BoundedDiagnosticSerializerTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("1. Null value serializes to literal 'null'")
    void testNullSerialization() {
        String result = BoundedDiagnosticSerializer.serialize(null, false);
        assertThat(result).isEqualTo("null");
    }

    @Test
    @DisplayName("2. Short string serializes as valid JSON string")
    void testShortString() {
        String result = BoundedDiagnosticSerializer.serialize("Welcome to OpenAutomate", false);
        assertThat(result).isEqualTo("\"Welcome to OpenAutomate\"");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("3. Long string truncates safely under 4,000 characters")
    void testLongStringTruncation() {
        String longStr = "A".repeat(5000);
        String result = BoundedDiagnosticSerializer.serialize(longStr, false);

        assertThat(result.length()).isLessThanOrEqualTo(4000);
        assertThat(result).contains("[TRUNCATED]");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("4. UTF-16 surrogate pairs (emojis) are never split at boundary")
    void testSurrogatePairSafety() {
        // High/low surrogate pair: 🚀 (U+1F680)
        String emoji = "🚀";
        String longWithEmojis = emoji.repeat(2500);
        String result = BoundedDiagnosticSerializer.serialize(longWithEmojis, false);

        assertThat(result.length()).isLessThanOrEqualTo(4000);
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
        // Ensure no lone high or low surrogates
        for (int i = 0; i < result.length(); i++) {
            char c = result.charAt(i);
            if (Character.isHighSurrogate(c)) {
                assertThat(i + 1).isLessThan(result.length());
                assertThat(Character.isLowSurrogate(result.charAt(i + 1))).isTrue();
                i++;
            } else {
                assertThat(Character.isLowSurrogate(c)).isFalse();
            }
        }
    }

    @Test
    @DisplayName("5. Native numbers serialize as valid JSON numbers")
    void testNativeNumbers() {
        String intResult = BoundedDiagnosticSerializer.serialize(42, false);
        assertThat(intResult).isEqualTo("42");
        assertThatCode(() -> mapper.readTree(intResult)).doesNotThrowAnyException();

        String doubleResult = BoundedDiagnosticSerializer.serialize(99.95, false);
        assertThat(doubleResult).isEqualTo("99.95");
        assertThatCode(() -> mapper.readTree(doubleResult)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("6. Native booleans serialize as valid JSON booleans")
    void testNativeBooleans() {
        String trueResult = BoundedDiagnosticSerializer.serialize(true, false);
        assertThat(trueResult).isEqualTo("true");
        assertThatCode(() -> mapper.readTree(trueResult)).doesNotThrowAnyException();

        String falseResult = BoundedDiagnosticSerializer.serialize(false, false);
        assertThat(falseResult).isEqualTo("false");
        assertThatCode(() -> mapper.readTree(falseResult)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("7. Pre-redacted sensitive string serializes to '\"[REDACTED]\"'")
    void testSensitiveStringRedaction() {
        String result = BoundedDiagnosticSerializer.serialize("SuperSecretPassword123!", true);
        assertThat(result).isEqualTo("\"[REDACTED]\"");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("8. Pre-redacted sensitive collection serializes to '\"[REDACTED]\"'")
    void testSensitiveCollectionRedaction() {
        List<String> secrets = List.of("token-1", "token-2");
        String result = BoundedDiagnosticSerializer.serialize(secrets, true);
        assertThat(result).isEqualTo("\"[REDACTED]\"");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("9. Pre-redacted sensitive map serializes to '\"[REDACTED]\"'")
    void testSensitiveMapRedaction() {
        Map<String, String> creds = Map.of("apiKey", "xyz-123");
        String result = BoundedDiagnosticSerializer.serialize(creds, true);
        assertThat(result).isEqualTo("\"[REDACTED]\"");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("10. Small list serializes to valid JSON array")
    void testSmallList() {
        List<String> items = List.of("apple", "banana", "cherry");
        String result = BoundedDiagnosticSerializer.serialize(items, false);

        assertThat(result).isEqualTo("[\"apple\",\"banana\",\"cherry\"]");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("11. Large list truncates at element boundary preserving valid JSON")
    void testLargeListElementBoundaryTruncation() {
        List<String> largeList = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            largeList.add("Item-Number-" + i + "-With-Descriptive-Payload-Text");
        }

        String result = BoundedDiagnosticSerializer.serialize(largeList, false);

        assertThat(result.length()).isLessThanOrEqualTo(4000);
        assertThat(result).startsWith("[");
        assertThat(result).endsWith("]");
        assertThat(result).contains("items omitted]");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("12. Small map serializes to valid JSON object")
    void testSmallMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", 101);
        map.put("status", "ACTIVE");
        String result = BoundedDiagnosticSerializer.serialize(map, false);

        assertThat(result).isEqualTo("{\"id\":101,\"status\":\"ACTIVE\"}");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("13. Large map truncates at entry boundary preserving valid JSON")
    void testLargeMapEntryBoundaryTruncation() {
        Map<String, Object> largeMap = new LinkedHashMap<>();
        for (int i = 0; i < 200; i++) {
            largeMap.put("key_" + i, "LongValuePayloadForEntry-" + i + "-Detailed-Information");
        }

        String result = BoundedDiagnosticSerializer.serialize(largeMap, false);

        assertThat(result.length()).isLessThanOrEqualTo(4000);
        assertThat(result).startsWith("{");
        assertThat(result).endsWith("}");
        assertThat(result).contains("entries omitted]");
        assertThatCode(() -> mapper.readTree(result)).doesNotThrowAnyException();
    }
}
