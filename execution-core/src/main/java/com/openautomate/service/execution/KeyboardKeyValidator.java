package com.openautomate.service.execution;

import com.microsoft.playwright.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Validates, normalizes, and manages keyboard key names and modifier combinations
 * according to Playwright keyboard specifications for OpenAutomate Phase 3.
 */
public final class KeyboardKeyValidator {

    private static final Logger log = LoggerFactory.getLogger(KeyboardKeyValidator.class);

    private static final Set<String> VALID_MODIFIERS = Set.of("Control", "Alt", "Shift", "Meta");

    private static final Map<String, String> MODIFIER_ALIASES = Map.of(
            "ctrl", "Control",
            "control", "Control",
            "alt", "Alt",
            "shift", "Shift",
            "meta", "Meta",
            "cmd", "Meta",
            "command", "Meta"
    );

    private static final Map<String, String> CANONICAL_NAMED_KEYS = new HashMap<>();

    static {
        // Navigation keys
        registerNamedKey("Enter");
        registerNamedKey("Tab");
        registerNamedKey("Escape");
        registerNamedKey("Space");
        registerNamedKey("ArrowUp");
        registerNamedKey("ArrowDown");
        registerNamedKey("ArrowLeft");
        registerNamedKey("ArrowRight");
        registerNamedKey("Home");
        registerNamedKey("End");
        registerNamedKey("PageUp");
        registerNamedKey("PageDown");

        // Editing keys
        registerNamedKey("Backspace");
        registerNamedKey("Delete");
        registerNamedKey("Insert");

        // Function keys F1-F12
        for (int i = 1; i <= 12; i++) {
            registerNamedKey("F" + i);
        }

        // Lock & misc keys
        registerNamedKey("CapsLock");
        registerNamedKey("NumLock");
        registerNamedKey("ScrollLock");
        registerNamedKey("PrintScreen");
        registerNamedKey("Pause");
    }

    private static void registerNamedKey(String key) {
        CANONICAL_NAMED_KEYS.put(key.toLowerCase(Locale.ROOT), key);
    }

    private KeyboardKeyValidator() {
        // Utility class
    }

    /**
     * Validates and normalizes a key name or modifier combination.
     *
     * @param rawKey the raw key string (e.g., "Enter", "Control+A", "Shift+Tab")
     * @return the canonical, normalized key representation
     * @throws IllegalArgumentException if the key is empty, malformed, or unsupported
     */
    public static String validateAndNormalizeKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalArgumentException("Action PRESS_KEY requires a non-empty 'key' parameter.");
        }

        String trimmed = rawKey.trim();

        // Reject leading, trailing, or double '+'
        if (trimmed.startsWith("+") || trimmed.endsWith("+") || trimmed.contains("++")) {
            throw new IllegalArgumentException("Malformed modifier combination for PRESS_KEY: '" + rawKey + "'");
        }

        String[] parts = trimmed.split("\\+");
        if (parts.length == 0) {
            throw new IllegalArgumentException("Action PRESS_KEY requires a valid key name.");
        }

        if (parts.length == 1) {
            // Single key (can be a named key or a single printable character)
            return validateSingleKey(parts[0].trim());
        }

        // Modifier combination: all parts except the last must be valid modifiers
        Set<String> seenModifiers = new LinkedHashSet<>();
        List<String> canonicalModifiers = new ArrayList<>();

        for (int i = 0; i < parts.length - 1; i++) {
            String modPart = parts[i].trim();
            if (modPart.isEmpty()) {
                throw new IllegalArgumentException("Malformed modifier combination for PRESS_KEY: empty modifier segment in '" + rawKey + "'");
            }
            String modLower = modPart.toLowerCase(Locale.ROOT);
            String canonicalMod = MODIFIER_ALIASES.get(modLower);
            if (canonicalMod == null) {
                throw new IllegalArgumentException("Unsupported modifier '" + modPart + "' in PRESS_KEY combination '" + rawKey + "'. Supported modifiers: Control, Alt, Shift, Meta.");
            }
            if (!seenModifiers.add(canonicalMod)) {
                throw new IllegalArgumentException("Duplicate modifier '" + canonicalMod + "' in PRESS_KEY combination '" + rawKey + "'");
            }
            canonicalModifiers.add(canonicalMod);
        }

        String baseKeyPart = parts[parts.length - 1].trim();
        if (baseKeyPart.isEmpty()) {
            throw new IllegalArgumentException("Malformed modifier combination for PRESS_KEY: missing base key in '" + rawKey + "'");
        }

        // Cannot have a modifier as the base key if that modifier was already used as a prefix
        String baseKeyLower = baseKeyPart.toLowerCase(Locale.ROOT);
        if (MODIFIER_ALIASES.containsKey(baseKeyLower) && seenModifiers.contains(MODIFIER_ALIASES.get(baseKeyLower))) {
            throw new IllegalArgumentException("Contradictory/duplicate modifier as base key in '" + rawKey + "'");
        }

        String canonicalBaseKey = validateSingleKey(baseKeyPart);

        StringBuilder sb = new StringBuilder();
        for (String mod : canonicalModifiers) {
            sb.append(mod).append("+");
        }
        sb.append(canonicalBaseKey);
        return sb.toString();
    }

    private static String validateSingleKey(String keyPart) {
        String lower = keyPart.toLowerCase(Locale.ROOT);

        // Check if it's a known named key
        if (CANONICAL_NAMED_KEYS.containsKey(lower)) {
            return CANONICAL_NAMED_KEYS.get(lower);
        }

        // Check if it's a standalone modifier key
        if (MODIFIER_ALIASES.containsKey(lower)) {
            return MODIFIER_ALIASES.get(lower);
        }

        // Single printable character (e.g. 'a', 'Z', '1', '/')
        if (keyPart.length() == 1) {
            char c = keyPart.charAt(0);
            if (!Character.isISOControl(c)) {
                // If it's a letter, preserve or uppercase
                if (Character.isLetter(c)) {
                    return String.valueOf(Character.toUpperCase(c));
                }
                return keyPart;
            }
        }

        throw new IllegalArgumentException("Unsupported key name '" + keyPart + "' for PRESS_KEY.");
    }

    /**
     * Extracts modifier keys present in a canonical key or shortcut string.
     *
     * @param canonicalKey canonical key string (e.g. "Control+Shift+A" or "Enter")
     * @return Set of modifier key names present
     */
    public static Set<String> getModifiers(String canonicalKey) {
        if (canonicalKey == null || !canonicalKey.contains("+")) {
            return Collections.emptySet();
        }
        Set<String> mods = new LinkedHashSet<>();
        String[] parts = canonicalKey.split("\\+");
        for (int i = 0; i < parts.length - 1; i++) {
            String p = parts[i].trim();
            if (VALID_MODIFIERS.contains(p)) {
                mods.add(p);
            }
        }
        return mods;
    }

    /**
     * Safely releases any stuck modifier keys in the browser context.
     * Prevents stuck modifier states after exceptions or aborted test steps.
     *
     * @param page the active Playwright Page
     */
    public static void releaseModifiers(Page page) {
        releaseModifiers(page, null);
    }

    /**
     * Safely releases stuck modifier keys for the specified key or shortcut.
     * If the key specified particular modifiers (e.g., Control in "Control+A"),
     * only those modifiers are released to avoid emitting spurious keyup events
     * for unrelated modifiers. If null or empty, all valid modifiers are released defensively.
     *
     * @param page the active Playwright Page
     * @param canonicalKey the canonical key string that failed, or null to release all modifiers
     */
    public static void releaseModifiers(Page page, String canonicalKey) {
        if (page == null) {
            return;
        }
        Set<String> mods = getModifiers(canonicalKey);
        Set<String> targets = mods.isEmpty() ? VALID_MODIFIERS : mods;
        for (String modifier : targets) {
            try {
                page.keyboard().up(modifier);
            } catch (Exception ex) {
                log.debug("Safe modifier release for '{}' ignored exception: {}", modifier, ex.getMessage());
            }
        }
    }
}
