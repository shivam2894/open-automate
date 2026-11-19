package com.openautomate.service.execution;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeyboardKeyValidatorTest {

    @Test
    @DisplayName("Validates standard navigation and editing keys")
    void testStandardKeys() {
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Enter")).isEqualTo("Enter");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("enter")).isEqualTo("Enter");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Tab")).isEqualTo("Tab");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("tab")).isEqualTo("Tab");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Escape")).isEqualTo("Escape");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("escape")).isEqualTo("Escape");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Space")).isEqualTo("Space");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("space")).isEqualTo("Space");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Backspace")).isEqualTo("Backspace");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Delete")).isEqualTo("Delete");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Insert")).isEqualTo("Insert");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("ArrowUp")).isEqualTo("ArrowUp");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("arrowdown")).isEqualTo("ArrowDown");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("ArrowLeft")).isEqualTo("ArrowLeft");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("ArrowRight")).isEqualTo("ArrowRight");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Home")).isEqualTo("Home");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("End")).isEqualTo("End");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("PageUp")).isEqualTo("PageUp");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("PageDown")).isEqualTo("PageDown");
    }

    @Test
    @DisplayName("Validates function keys F1-F12")
    void testFunctionKeys() {
        for (int i = 1; i <= 12; i++) {
            assertThat(KeyboardKeyValidator.validateAndNormalizeKey("f" + i)).isEqualTo("F" + i);
            assertThat(KeyboardKeyValidator.validateAndNormalizeKey("F" + i)).isEqualTo("F" + i);
        }
    }

    @Test
    @DisplayName("Validates single printable character keys")
    void testSingleCharacterKeys() {
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("a")).isEqualTo("A");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Z")).isEqualTo("Z");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("1")).isEqualTo("1");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("/")).isEqualTo("/");
    }

    @Test
    @DisplayName("Validates modifier combinations")
    void testModifierCombinations() {
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+A")).isEqualTo("Control+A");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("ctrl+a")).isEqualTo("Control+A");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+C")).isEqualTo("Control+C");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+V")).isEqualTo("Control+V");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+X")).isEqualTo("Control+X");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+Z")).isEqualTo("Control+Z");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+Y")).isEqualTo("Control+Y");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Control+Shift+A")).isEqualTo("Control+Shift+A");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("ctrl+shift+a")).isEqualTo("Control+Shift+A");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Shift+Tab")).isEqualTo("Shift+Tab");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("shift+tab")).isEqualTo("Shift+Tab");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("Alt+ArrowDown")).isEqualTo("Alt+ArrowDown");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("alt+arrowdown")).isEqualTo("Alt+ArrowDown");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("cmd+a")).isEqualTo("Meta+A");
        assertThat(KeyboardKeyValidator.validateAndNormalizeKey("command+c")).isEqualTo("Meta+C");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "   ",
            "+",
            "++",
            "Control+",
            "+A",
            "Control++A",
            "FooKey",
            "Control+FakeModifier+A",
            "Control+Control+A",
            "Shift+Shift+Tab",
            "Control+Control",
            "invalid_key_name"
    })
    @DisplayName("Rejects empty, malformed, unsupported, or duplicate modifier keys")
    void testInvalidKeys(String invalidKey) {
        assertThatThrownBy(() -> KeyboardKeyValidator.validateAndNormalizeKey(invalidKey))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("Extracts modifier keys correctly from canonical key combinations")
    void testGetModifiers() {
        assertThat(KeyboardKeyValidator.getModifiers("Enter")).isEmpty();
        assertThat(KeyboardKeyValidator.getModifiers("Escape")).isEmpty();
        assertThat(KeyboardKeyValidator.getModifiers("Control+A")).containsExactly("Control");
        assertThat(KeyboardKeyValidator.getModifiers("Control+Shift+Tab")).containsExactly("Control", "Shift");
        assertThat(KeyboardKeyValidator.getModifiers("Alt+Meta+F4")).containsExactly("Alt", "Meta");
        assertThat(KeyboardKeyValidator.getModifiers(null)).isEmpty();
    }
}
